// Bounded OpenAI Chat Completions protocol probe; synthetic inputs only.
// Metadata only is printed. The server response and authorization are never logged.
import { performance } from 'node:perf_hooks'
import { inspectStream } from './stream.mjs'

const key = process.env.JELLY_PROVIDER_API_KEY
const base = process.env.JELLY_PROVIDER_BASE_URL
const model = process.env.JELLY_PROVIDER_MODEL
if (!key || !base || !model) {
  console.log(JSON.stringify({ status: 'BLOCKED', reason: 'Set JELLY_PROVIDER_API_KEY, JELLY_PROVIDER_BASE_URL and JELLY_PROVIDER_MODEL' }))
  process.exit(2)
}
const url = new URL(base.replace(/\/$/, '') + '/chat/completions')
if (url.protocol !== 'https:' || url.hostname !== 'modelapi.vn') throw new Error('Only the owner-selected HTTPS provider host is permitted')
const timeoutMs = 30000
const basicMessages = [{ role: 'system', content: 'Trả lời ngắn bằng tiếng Việt.' }, { role: 'user', content: 'Chào bạn. Nói một câu ngắn.' }]
const blockSchema = { type: 'object', properties: { operation: { type: 'string', enum: ['CREATE'] }, content: { type: 'string' }, sourceIds: { type: 'array', items: { type: 'string' } }, knowledgeType: { type: 'string', enum: ['USER_REPORTED'] } }, required: ['operation', 'content', 'sourceIds', 'knowledgeType'], additionalProperties: false }
const tool = { type: 'function', function: { name: 'get_test_temperature', description: 'Synthetic fixed test temperature only', parameters: { type: 'object', properties: { city: { type: 'string' } }, required: ['city'], additionalProperties: false } } }
function validateBlock(x) { return x && typeof x === 'object' && !Array.isArray(x) && Object.keys(x).sort().join(',') === 'content,knowledgeType,operation,sourceIds' && x.operation === 'CREATE' && typeof x.content === 'string' && Array.isArray(x.sourceIds) && x.sourceIds.every(v => typeof v === 'string') && x.knowledgeType === 'USER_REPORTED' }
function usage(u) { return u ? { input: u.prompt_tokens ?? null, output: u.completion_tokens ?? null, cached: u.prompt_tokens_details?.cached_tokens ?? null, reasoning: u.completion_tokens_details?.reasoning_tokens ?? null } : null }
async function request(payload, auth = key, stream = false) {
  const start = performance.now(), controller = new AbortController(), timer = setTimeout(() => controller.abort(), timeoutMs)
  try {
    const r = await fetch(url, { method: 'POST', redirect: 'error', headers: { 'content-type': 'application/json', authorization: `Bearer ${auth}` }, body: JSON.stringify({ model, max_tokens: 128, ...payload }), signal: controller.signal })
    const meta = { http: r.status, contentType: r.headers.get('content-type'), requestIdPresent: Boolean(r.headers.get('x-request-id') || r.headers.get('x-oneapi-request-id')), rateLimitHeadersPresent: [...r.headers.keys()].some(k => k.includes('ratelimit')) }
    if (!r.ok) { await r.body?.cancel(); return { meta, elapsedMs: Math.round(performance.now() - start) } }
    if (!stream) return { meta, data: await r.json(), elapsedMs: Math.round(performance.now() - start) }
    const observed = await inspectStream(r, start)
    return { meta, ...observed, usage: usage(observed.usage) }
  } catch (e) { return { error: e?.name === 'AbortError' ? 'TIMEOUT' : 'NETWORK_OR_PARSE_ERROR', elapsedMs: Math.round(performance.now() - start) } } finally { clearTimeout(timer) }
}
function result(id, data) {
  if (data.status === 'FAIL') process.exitCode = 1
  console.log(JSON.stringify({ id, ...data }))
}
const basic = await request({ messages: basicMessages })
const choice = basic.data?.choices?.[0]
result('M01', { status: basic.meta?.http === 200 && typeof choice?.message?.content === 'string' && choice.message.content.length > 0 ? 'PASS' : 'FAIL', http: basic.meta?.http ?? null, error: basic.error ?? null, responseModelPresent: Boolean(basic.data?.model), finish: choice?.finish_reason ?? null, contentPresent: Boolean(choice?.message?.content), instructionCompliance: 'MANUAL_REVIEW_REQUIRED', elapsedMs: basic.elapsedMs, usage: usage(basic.data?.usage), requestIdPresent: basic.meta?.requestIdPresent ?? false, rateLimitHeadersPresent: basic.meta?.rateLimitHeadersPresent ?? false })
const s = await request({ messages: basicMessages, stream: true, stream_options: { include_usage: true } }, key, true)
result('M02', { ...s, status: s.status ?? 'FAIL', note: 'firstByteMs is not TTFT; content timing not measured' })
const structured = await request({ messages: [{ role: 'system', content: 'Return the requested synthetic JSON.' }, { role: 'user', content: 'Create a knowledge block: the user studies Java, source synthetic-source-001.' }], response_format: { type: 'json_schema', json_schema: { name: 'knowledge_block', strict: true, schema: blockSchema } } })
let parsed = null; try { parsed = JSON.parse(structured.data?.choices?.[0]?.message?.content) } catch { /* invalid JSON */ }
result('M03', { status: validateBlock(parsed) ? 'PASS' : 'FAIL', scope: 'one native-schema valid example only; enforcement against adversarial, truncated and refusal cases unproven', http: structured.meta?.http ?? null, parseAndSchemaValid: Boolean(validateBlock(parsed)), finish: structured.data?.choices?.[0]?.finish_reason ?? null, error: structured.error ?? null })
const toolMessages = [{ role: 'user', content: 'Use get_test_temperature for Hanoi and report its result.' }]
const t = await request({ messages: toolMessages, tools: [tool], tool_choice: 'required' })
const message = t.data?.choices?.[0]?.message, call = message?.tool_calls?.[0]
let args = null; try { args = JSON.parse(call?.function?.arguments) } catch { /* invalid arguments */ }
const validCall = call?.type === 'function' && typeof call.id === 'string' && call.function?.name === 'get_test_temperature' && args && Object.keys(args).length === 1 && typeof args.city === 'string'
let follow = null
if (validCall) follow = await request({ messages: [...toolMessages, message, { role: 'tool', tool_call_id: call.id, content: JSON.stringify({ temperatureC: 25, synthetic: true }) }], tools: [tool] })
result('M04', { status: validCall && Boolean(follow?.data?.choices?.[0]?.message?.content) ? 'PASS' : 'FAIL', http: t.meta?.http ?? null, validCall: Boolean(validCall), continuationHttp: follow?.meta?.http ?? null, continuationContentPresent: Boolean(follow?.data?.choices?.[0]?.message?.content), streamingTools: 'NOT RUN', error: t.error ?? follow?.error ?? null })
const badAuth = await request({ messages: basicMessages }, 'synthetic-invalid-key')
result('M05-invalid-auth', { status: badAuth.meta?.http === 401 || badAuth.meta?.http === 403 ? 'PASS' : 'FAIL', http: badAuth.meta?.http ?? null, otherFailuresAndCancellation: 'NOT RUN' })
result('M06', { status: basic.data?.usage ? 'PASS' : 'NOT RUN', scope: 'usage fields observed only; accuracy and pricing unverified', usage: usage(basic.data?.usage), streamUsage: s.usage ?? null, requestIdPresent: basic.meta?.requestIdPresent ?? false, rateLimitHeadersPresent: basic.meta?.rateLimitHeadersPresent ?? false })
