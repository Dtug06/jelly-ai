import { performance } from 'node:perf_hooks'

export async function inspectStream(response, started = performance.now()) {
  const reader = response.body?.getReader()
  if (!reader) return { status: 'FAIL', error: 'MISSING_STREAM' }
  const decoder = new TextDecoder('utf-8', { fatal: true })
  let buffer = '', chunks = 0, contentChunks = 0, firstByteMs = null
  let done = false, finish = null, events = 0, usage = null, error = null
  try {
    while (true) {
      const part = await reader.read()
      if (part.done) break
      chunks++
      firstByteMs ??= Math.round(performance.now() - started)
      buffer = (buffer + decoder.decode(part.value, { stream: true })).replace(/\r\n/g, '\n')
      let end
      while ((end = buffer.indexOf('\n\n')) >= 0) {
        const frame = buffer.slice(0, end)
        buffer = buffer.slice(end + 2)
        const lines = frame.split('\n').filter(line => line.startsWith('data:'))
        if (!lines.length) continue
        const data = lines.map(line => line.slice(5).trimStart()).join('\n')
        events++
        if (done) { error ??= 'EVENT_AFTER_DONE'; continue }
        if (data === '[DONE]') { done = true; continue }
        try {
          const event = JSON.parse(data)
          if (!event || typeof event !== 'object' || Array.isArray(event)) {
            error ??= 'MALFORMED_EVENT'
            continue
          }
          if ('error' in event) { error ??= 'PROVIDER_ERROR'; continue }
          const choice = event.choices?.[0]
          if (typeof choice?.delta?.content === 'string' && choice.delta.content) contentChunks++
          finish = choice?.finish_reason ?? finish
          usage = event.usage ?? usage
        } catch { error ??= 'MALFORMED_EVENT' }
      }
    }
    buffer += decoder.decode()
  } catch (cause) {
    error = cause?.name === 'AbortError' ? 'TIMEOUT' : 'STREAM_INTERRUPTED'
  } finally {
    reader.releaseLock()
  }
  const type = response.headers.get('content-type')?.split(';')[0].trim().toLowerCase()
  if (type !== 'text/event-stream') error ??= 'UNEXPECTED_MEDIA_TYPE'
  if (buffer.length) error ??= 'INCOMPLETE_FRAME'
  if (!done || finish !== 'stop') error ??= 'INCOMPLETE_STREAM'
  if (contentChunks < 2) error ??= 'INSUFFICIENT_TEXT_DELTAS'
  const status = response.status === 200 && !error ? 'PASS' : 'FAIL'
  return { status, error, elapsedMs: Math.round(performance.now() - started), firstByteMs, transportChunks: chunks, events, contentChunks, done, finish, usage, trailingBytes: Buffer.byteLength(buffer) }
}
