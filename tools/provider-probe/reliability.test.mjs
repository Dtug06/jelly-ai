import assert from 'node:assert/strict'
import { test } from 'node:test'

// Independent contract fixtures. These do not exercise a production adapter.
for (const [status, expected] of [[400,'request'],[401,'auth'],[429,'throttle'],[500,'unavailable'],[503,'unavailable']]) {
  test(`HTTP ${status}`, () => {
    const response = new Response(null, { status })
    const category = response.status >= 500 ? 'unavailable'
      : ({ 400: 'request', 401: 'auth', 429: 'throttle' })[response.status]
    assert.equal(response.ok, false)
    assert.equal(category, expected)
  })
}

for (const phase of ['connection', 'read', 'client cancellation']) {
  test(phase, async () => {
    const controller = new AbortController()
    const pending = new Promise((_, reject) => {
      controller.signal.addEventListener('abort', () => reject(controller.signal.reason), { once: true })
    })
    const reason = phase === 'client cancellation' ? 'AbortError' : 'TimeoutError'
    const timer = setTimeout(() => controller.abort(new DOMException(phase, reason)), 5)
    try { await assert.rejects(pending, { name: reason }) }
    finally { clearTimeout(timer) }
  })
}

async function readFixture(stream) {
  let text = ''
  try {
    for await (const frame of stream) {
      if (frame === '[DONE]') return { text, outcome: 'completed' }
      text += JSON.parse(frame).delta
    }
    return { text, outcome: 'incomplete' }
  } catch {
    return { text, outcome: 'failed' }
  }
}
test('EOF without completion', async () => {
  assert.deepEqual(await readFixture(['{"delta":"hello"}']), { text: 'hello', outcome: 'incomplete' })
})
test('interruption after partial text', async () => {
  async function* interrupted() {
    yield '{"delta":"hello"}'
    throw new Error('simulated disconnect')
  }
  assert.deepEqual(await readFixture(interrupted()), { text: 'hello', outcome: 'failed' })
})

function blockOutcome(raw) {
  try {
    const value = JSON.parse(raw)
    return value?.operation === 'CREATE' && typeof value.content === 'string'
      && value.knowledgeType === 'USER_REPORTED' && Array.isArray(value.sourceIds)
      && value.sourceIds.every(id => typeof id === 'string') ? 'valid' : 'schema'
  } catch { return 'parse' }
}
for (const [name, raw, outcome] of [
  ['valid control', '{"operation":"CREATE","content":"x","knowledgeType":"USER_REPORTED","sourceIds":["s1"]}', 'valid'],
  ['malformed JSON', '{invalid}', 'parse'],
  ['truncated JSON', '{"operation":"CREATE"', 'parse'],
  ['missing required field', '{"operation":"CREATE","knowledgeType":"USER_REPORTED","sourceIds":[]}', 'schema'],
  ['invalid enum', '{"operation":"DELETE","content":"x","knowledgeType":"USER_REPORTED","sourceIds":[]}', 'schema'],
]) test(name, () => assert.equal(blockOutcome(raw), outcome))

function validateCalls(calls) {
  return calls.map(call => {
    if (call.name !== 'get_test_temperature') throw new Error('unknown tool')
    const args = JSON.parse(call.arguments)
    if (typeof args?.city !== 'string' || Object.keys(args).length !== 1) throw new Error('invalid arguments')
    return call.id
  })
}
const call = { id: '1', name: 'get_test_temperature', arguments: '{"city":"Hanoi"}' }
test('unknown tool', () => assert.throws(() => validateCalls([{ ...call, name: 'unknown' }]), /unknown tool/))
test('invalid arguments', () => assert.throws(() => validateCalls([{ ...call, arguments: '{"city":5}' }]), /invalid arguments/))
test('multiple calls retain distinct IDs', () => assert.deepEqual(validateCalls([call, { ...call, id: '2' }]), ['1', '2']))
test('missing usage is unknown', () => assert.equal(JSON.parse('{"choices":[]}').usage ?? null, null))
