import assert from 'node:assert/strict'
import { test } from 'node:test'
import { inspectStream } from './stream.mjs'

const delta = 'data: {"choices":[{"delta":{"content":"x"}}]}\r\n\r\n'
const finish = 'data: {"choices":[{"finish_reason":"stop"}]}\r\n\r\n'
const done = 'data: [DONE]\r\n\r\n'

function response(parts, { disconnect = false, type = 'text/event-stream' } = {}) {
  const encoded = new TextEncoder()
  let i = 0
  return new Response(new ReadableStream({
    pull(controller) {
      if (i < parts.length) controller.enqueue(encoded.encode(parts[i++]))
      else if (disconnect) controller.error(new Error('fixture disconnect'))
      else controller.close()
    }
  }), { headers: { 'content-type': type } })
}

test('complete stream, including CRLF split across chunks', async () => {
  const wire = delta + delta + finish + done
  const result = await inspectStream(response([...wire]))
  assert.equal(result.status, 'PASS')
  assert.equal(result.contentChunks, 2)
})

for (const [name, fixture] of [
  ['malformed JSON before otherwise valid completion', () => response([delta, 'data: {bad}\n\n', delta, finish, done])],
  ['provider error before otherwise valid completion', () => response([delta, 'data: {"error":{"message":"fixture"}}\n\n', delta, finish, done])],
  ['missing [DONE]', () => response([delta, delta, finish])],
  ['truncated finish', () => response([delta, delta, finish.replace('stop', 'length'), done])],
  ['unfinished trailing frame', () => response([delta, delta, finish, done, 'data: {'])],
  ['data event after completion', () => response([delta, delta, finish, done, delta])],
  ['disconnect after partial output', () => response([delta], { disconnect: true })],
  ['wrong media type', () => response([delta, delta, finish, done], { type: 'application/json' })]
]) {
  test(name, async () => assert.equal((await inspectStream(fixture())).status, 'FAIL'))
}
