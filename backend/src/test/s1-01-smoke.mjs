// Runs against an isolated synthetic PostgreSQL database specified in DB_*.
import assert from 'node:assert/strict'
import { execFileSync, spawn } from 'node:child_process'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
import { browserSmoke } from './s1-01-browser.mjs'
import { verifyFixture, applicationEnvironment } from './fixture-safety.mjs'

const java = process.env.JAVA_HOME ? process.env.JAVA_HOME + '/bin/java' : 'java'
const jar = 'target/jelly-ai-backend-0.0.1-SNAPSHOT.jar'
let port = Number(process.env.JELLY_SMOKE_PORT ?? 18089)
const base = () => 'http://127.0.0.1:' + port
const password = 'synthetic-' + crypto.randomUUID()
const sensitiveValues = new Set([password])
const env = {
  ...applicationEnvironment(process.env),
  DB_URL: process.env.DB_URL, DB_USER: process.env.DB_USER, DB_PASSWORD: process.env.DB_PASSWORD,
  SPRING_PROFILES_ACTIVE: 'local',
  SPRING_DATASOURCE_HIKARI_CONNECTION_TIMEOUT: '2000',
  JELLY_OWNER_USERNAME: 'Synthetic-Owner', JELLY_OWNER_DISPLAY_NAME: 'Synthetic owner',
  JELLY_OWNER_PASSWORD: password
}
const fixtureDb = /^jdbc:postgresql:\/\/127\.0\.0\.1:\d+\/(jelly_fixture[a-z0-9_]*)$/.exec(env.DB_URL ?? '')
const fixtureContainer = process.env.JELLY_SMOKE_CONTAINER
if (!fixtureDb || fixtureContainer !== 'jelly-s1-01-verify') {
  throw Error('Use the disposable jelly-s1-01-verify container and a fresh jelly_fixture database')
}
const dockerJson = args => JSON.parse(execFileSync('docker', args, { encoding: 'utf8' }))
const inspected = dockerJson(['inspect', fixtureContainer])[0]
const fixtureContainerId = inspected.Id
const image = dockerJson(['image', 'inspect', 'postgres:17.7'])[0]
const dockerHost = process.env.DOCKER_HOST || dockerJson(['context', 'inspect'])[0].Endpoints.docker.Host
function sql(statement) {
  return execFileSync('docker', ['exec', fixtureContainerId, 'psql', '-U', 'postgres', '-d',
    fixtureDb[1], '-v', 'ON_ERROR_STOP=1', '-Atc', statement], { encoding: 'utf8' }).trim()
}
// Read-only identity/state probe precedes application startup (including Flyway).
const state = JSON.parse(sql(`SELECT json_build_object(
  'database', current_database(), 'user', current_user,
  'version', current_setting('server_version_num'), 'dataDirectory', current_setting('data_directory'),
  'relations', (SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
    WHERE n.nspname NOT IN ('pg_catalog','information_schema') AND n.nspname NOT LIKE 'pg_toast%'
      AND c.relkind IN ('r','p','S','v','m','f')))`))
verifyFixture({ url: env.DB_URL, container: fixtureContainer, fixtureId: process.env.JELLY_SMOKE_FIXTURE_ID,
  inspect: inspected, image, state, dockerHost })
console.log('Fixture safety PASS: inspected PostgreSQL 17.7 image, loopback port, tmpfs, identity and empty database')
console.log('Fixture metadata: ' + JSON.stringify({ containerId: fixtureContainerId, image: inspected.Config.Image,
  imageId: inspected.Image, bindings: inspected.NetworkSettings.Ports, tmpfs: inspected.HostConfig.Tmpfs,
  mounts: inspected.Mounts, autoRemove: inspected.HostConfig.AutoRemove, fixtureId: process.env.JELLY_SMOKE_FIXTURE_ID, state }))
const children = []
function launch(args = [], overrides = {}) {
  const child = spawn(java, ['-jar', jar, ...args], {
    // Same verified host/port/database; driver timeouts bound only this failure fixture.
    env: { ...env, DB_URL: env.DB_URL + '?socketTimeout=2&connectTimeout=2',
      SERVER_PORT: String(port), ...overrides }, stdio: ['ignore', 'pipe', 'pipe']
  })
  child.diagnostics = ''
  children.push(child)
  for (const stream of [child.stdout, child.stderr]) {
    stream.on('data', data => { child.diagnostics += data })
  }
  return child
}
async function provision(overrides) {
  return (await once(launch(['provision-owner'], overrides), 'exit'))[0]
}
async function ready(app) {
  for (let i = 0; i < 120; i++) {
    if (app.exitCode !== null) {
      throw Error('Backend exited before health was ready\n' + app.diagnostics.replaceAll(password, '[redacted]'))
    }
    try {
      if ((await fetch(base() + '/actuator/health')).ok) return
    } catch { /* wait for the socket */ }
    await delay(150)
  }
  throw Error('Backend health timeout')
}
async function stop(app) {
  if (app.exitCode !== null) return
  const stopped = once(app, 'exit')
  app.kill()
  await stopped
}
function client() {
  let cookie, csrf
  return {
    get cookie() { return cookie },
    async request(path, { method = 'GET', body, token = csrf, signal } = {}) {
      const headers = { ...(cookie ? { Cookie: cookie } : {}), ...(token ? { 'X-CSRF-TOKEN': token } : {}) }
      if (body) headers['Content-Type'] = 'application/json'
      const result = await fetch(base() + '/api/v1' + path, { method, headers, signal, body: body && JSON.stringify(body) })
      const setCookie = result.headers.get('set-cookie')
      if (setCookie) {
        cookie = setCookie.split(';')[0]
        if (cookie.split('=')[1]) sensitiveValues.add(cookie.split('=')[1])
      }
      return result
    },
    async csrf() {
      const result = await this.request('/csrf')
      assert.equal(result.status, 200)
      assert.match(result.headers.get('cache-control'), /no-store/)
      csrf = (await result.json()).token
      sensitiveValues.add(csrf)
    }
  }
}
async function hasError(response, status, code) {
  assert.equal(response.status, status)
  assert.match(response.headers.get('cache-control'), /no-store/)
  const value = await response.json()
  assert.deepEqual(Object.keys(value).sort(), ['code', 'message', 'requestId', 'retryable'])
  assert.equal(value.code, code)
  assert.ok(value.requestId)
}

async function concurrentProvision(candidates = [{}, {}]) {
  // Hold the same database lock until both real CLI transactions are waiting.
  const barrier = spawn('docker', ['exec', '-i', fixtureContainerId, 'psql', '-U', 'postgres',
    '-d', fixtureDb[1], '-v', 'ON_ERROR_STOP=1', '-At'], { stdio: ['pipe', 'pipe', 'pipe'] })
  let output = ''
  barrier.stdout.on('data', chunk => { output += chunk })
  barrier.stdin.write("BEGIN; SELECT pg_advisory_xact_lock(741374, 1); SELECT 'barrier-ready';\n")
  const wait = async predicate => {
    for (let i = 0; i < 200; i++) {
      if (predicate()) return
      await delay(100)
    }
    throw Error('Concurrent provisioning barrier timed out')
  }
  try {
    await wait(() => output.includes('barrier-ready'))
    const attempts = candidates.map(candidate => launch(['provision-owner'], candidate))
    const results = Promise.all(attempts.map(async child => ({
      child, code: (await once(child, 'exit'))[0]
    })))
    await wait(() => Number(sql("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND classid = 741374 AND objid = 1 AND NOT granted")) === 2)
    barrier.stdin.end('COMMIT;\n')
    return await results
  } finally {
    if (!barrier.stdin.writableEnded) barrier.stdin.end('ROLLBACK;\n')
  }
}

let app = launch()
try {
  await ready(app)
  assert.equal(sql('SELECT count(*) FROM account'), '0')
  assert.equal(sql("SELECT count(*) FROM flyway_schema_history WHERE version = '1' AND success"), '1')
  sql('ALTER TABLE timeline ADD CONSTRAINT fixture_reject_insert CHECK (false)')
  try {
    assert.notEqual(await provision(), 0)
    assert.equal(sql('SELECT (SELECT count(*) FROM account), (SELECT count(*) FROM settings), (SELECT count(*) FROM timeline)'), '0|0|0')
  } finally {
    sql('ALTER TABLE timeline DROP CONSTRAINT fixture_reject_insert')
  }
  // Distinct valid candidates compete for the first owner on this verified empty fixture.
  const candidates = [
    { JELLY_OWNER_USERNAME: ' Race-Alpha ', JELLY_OWNER_DISPLAY_NAME: 'Race alpha' },
    { JELLY_OWNER_USERNAME: 'RACE-BETA', JELLY_OWNER_DISPLAY_NAME: 'Race beta' }
  ]
  assert.equal(sql('SELECT (SELECT count(*) FROM account), (SELECT count(*) FROM settings), (SELECT count(*) FROM timeline)'), '0|0|0')
  const race = await concurrentProvision(candidates)
  assert.deepEqual(race.map(result => result.code).sort(), [0, 1])
  const winner = race.findIndex(result => result.code === 0)
  const loser = 1 - winner
  const normalized = ['race-alpha', 'race-beta']
  const assertRejectedOwner = result => {
    assert.equal(result.code, 1)
    // Both transactions reached the DB lock; reject startup/SQL failures, not just any nonzero exit.
    assert.match(result.child.diagnostics, /Started JellyAiApplication/)
    assert.match(result.child.diagnostics, /Owner provisioning failed; verify configuration and persisted owner state\./)
    assert.doesNotMatch(result.child.diagnostics, /Owner provisioning verified|\b(?:ERROR|FATAL)\b|Application run failed|SQLState:|Exception in thread/)
  }
  assertRejectedOwner(race[loser])
  assert.match(race[winner].child.diagnostics, /Owner provisioning verified/)
  assert.equal(sql('SELECT (SELECT count(*) FROM account), (SELECT count(*) FROM settings), (SELECT count(*) FROM timeline)'), '1|1|1')
  assert.equal(sql('SELECT a.username, a.display_name, a.status, s.version, t.next_seq FROM account a JOIN settings s ON s.owner=a.id JOIN timeline t ON t.owner=a.id'),
    normalized[winner] + '|' + candidates[winner].JELLY_OWNER_DISPLAY_NAME + '|ACTIVE|1|1')
  assert.equal(sql(`SELECT count(*) FROM account WHERE username = '${normalized[loser]}'`), '0')
  const winnerGraph = sql('SELECT a.id, a.credential_hash, s.owner, s.version, t.id, t.owner, t.next_seq FROM account a JOIN settings s ON s.owner=a.id JOIN timeline t ON t.owner=a.id')
  sensitiveValues.add(winnerGraph.split('|')[1])
  // Healthy normal CLI replay proves the winner is usable; loser rejection is repeatable with DB available.
  assert.equal(await provision(candidates[winner]), 0)
  const loserReplay = launch(['provision-owner'], candidates[loser])
  assertRejectedOwner({ child: loserReplay, code: (await once(loserReplay, 'exit'))[0] })
  assert.equal(sql('SELECT a.id, a.credential_hash, s.owner, s.version, t.id, t.owner, t.next_seq FROM account a JOIN settings s ON s.owner=a.id JOIN timeline t ON t.owner=a.id'), winnerGraph)
  assert.equal(sql('SELECT (SELECT count(*) FROM settings s LEFT JOIN account a ON a.id=s.owner WHERE a.id IS NULL), (SELECT count(*) FROM timeline t LEFT JOIN account a ON a.id=t.owner WHERE a.id IS NULL)'), '0|0')
  console.log('Distinct-owner concurrency PASS: two normalized candidates waited at the lock; exactly one normal CLI success, one policy rejection, complete winner defaults, no loser rows; healthy replays preserve graph')
  // Only this inspected disposable fixture is cleared; retain the original same-owner/rollback/sequential cases.
  sql('DELETE FROM timeline; DELETE FROM settings; DELETE FROM account')
  assert.deepEqual((await concurrentProvision()).map(result => result.code), [0, 0])
  assert.equal(await provision({ JELLY_OWNER_PASSWORD: 'synthetic-replacement' }), 0)
  assert.notEqual(await provision({ JELLY_OWNER_USERNAME: 'second-synthetic-owner' }), 0)
  assert.equal(sql('SELECT (SELECT count(*) FROM account), (SELECT version FROM settings), (SELECT next_seq FROM timeline)'), '1|1|1')
  const persisted = sql('SELECT a.id, a.username, a.credential_hash, s.version, t.id, t.next_seq FROM account a JOIN settings s ON s.owner=a.id JOIN timeline t ON t.owner=a.id')
  assert.match(persisted, /\|synthetic-owner\|\$2[aby]\$\d\d\$/)
  assert.ok(!persisted.includes(password))
  sensitiveValues.add(persisted.split('|')[2])
  const rejected = (statement, condition) => sql(`DO $$ BEGIN ${statement}; RAISE EXCEPTION 'Invariant accepted invalid state'; EXCEPTION WHEN ${condition} THEN NULL; END $$`)
  rejected("INSERT INTO account SELECT '40b7df6a-4607-4f4c-be43-da380609bda4', username, display_name, credential_hash, status FROM account", 'unique_violation')
  rejected('INSERT INTO settings SELECT * FROM settings', 'unique_violation')
  rejected("INSERT INTO timeline SELECT '40b7df6a-4607-4f4c-be43-da380609bda4', owner, next_seq FROM timeline", 'unique_violation')
  rejected("INSERT INTO settings(owner) VALUES ('40b7df6a-4607-4f4c-be43-da380609bda4')", 'foreign_key_violation')
  rejected("INSERT INTO timeline(id,owner) VALUES ('40b7df6a-4607-4f4c-be43-da380609bda4','40b7df6a-4607-4f4c-be43-da380609bda4')", 'foreign_key_violation')
  rejected('UPDATE settings SET version = 0', 'check_violation')
  rejected('UPDATE timeline SET next_seq = 0', 'check_violation')
  const c = client()
  await hasError(await c.request('/me'), 401, 'UNAUTHENTICATED')
  await hasError(await c.request('/auth/logout', { method: 'POST' }), 401, 'UNAUTHENTICATED')
  await hasError(await c.request('/auth/login', { method: 'POST', body: { username: 'synthetic-owner', password } }), 403, 'CSRF_INVALID')
  await c.csrf()
  await hasError(await c.request('/auth/login', { method: 'POST', body: { username: '', password } }), 400, 'INVALID_INPUT')
  await hasError(await c.request('/auth/login', { method: 'POST', body: { username: 'synthetic-owner', password: 'é'.repeat(37) } }), 400, 'INVALID_INPUT')
  const previous = c.cookie
  const signedIn = await c.request('/auth/login', { method: 'POST', body: { username: ' SYNTHETIC-OWNER ', password } })
  assert.equal(signedIn.status, 204)
  assert.notEqual(c.cookie, previous)
  assert.match(signedIn.headers.get('set-cookie'), /HttpOnly/i)
  assert.match(signedIn.headers.get('set-cookie'), /SameSite=Lax/i)
  await hasError(await fetch(base() + '/api/v1/me', { headers: { Cookie: previous } }), 401, 'UNAUTHENTICATED')
  await hasError(await c.request('/auth/logout', { method: 'POST' }), 403, 'CSRF_INVALID')
  await c.csrf()
  assert.deepEqual(await (await c.request('/me')).json(), { displayName: 'Synthetic owner', settingsVersion: 1 })
  for (let i = 0; i < 2; i++) {
    const history = await c.request('/chat/messages?limit=20')
    assert.equal(history.status, 200)
    assert.deepEqual(await history.json(), { items: [], nextCursor: null })
  }
  await hasError(await c.request('/chat/messages?limit=51'), 400, 'INVALID_INPUT')
  await hasError(await c.request('/chat/messages?before=foreign-fixture'), 400, 'INVALID_INPUT')
  assert.equal(sql('SELECT a.id, a.username, a.credential_hash, s.version, t.id, t.next_seq FROM account a JOIN settings s ON s.owner=a.id JOIN timeline t ON t.owner=a.id'), persisted)
  sql('DELETE FROM settings')
  try {
    await hasError(await c.request('/me'), 503, 'OWNER_STATE_INVALID')
    await hasError(await c.request('/chat/messages'), 503, 'OWNER_STATE_INVALID')
    assert.notEqual(await provision(), 0)
    assert.equal(sql('SELECT count(*) FROM settings'), '0')
  } finally {
    sql('INSERT INTO settings(owner) SELECT id FROM account')
  }
  sql('DELETE FROM timeline')
  try {
    await hasError(await c.request('/me'), 503, 'OWNER_STATE_INVALID')
    await hasError(await c.request('/chat/messages'), 503, 'OWNER_STATE_INVALID')
    assert.notEqual(await provision(), 0)
    assert.equal(sql('SELECT count(*) FROM timeline'), '0')
  } finally {
    sql(`INSERT INTO timeline(id,owner) SELECT '${persisted.split('|')[4]}', id FROM account`)
  }
  sql("UPDATE timeline SET next_seq = 2; INSERT INTO account SELECT '40b7df6a-4607-4f4c-be43-da380609bda4', 'foreign-fixture', 'Foreign fixture', credential_hash, status FROM account WHERE username = 'synthetic-owner'; INSERT INTO settings(owner) VALUES ('40b7df6a-4607-4f4c-be43-da380609bda4')")
  try {
    const foreign = client()
    await foreign.csrf()
    assert.equal((await foreign.request('/auth/login', { method: 'POST', body: { username: 'foreign-fixture', password } })).status, 204)
    sql("INSERT INTO timeline(id, owner) VALUES ('40b7df6a-4607-4f4c-be43-da380609bda4','40b7df6a-4607-4f4c-be43-da380609bda4')")
    assert.deepEqual(await (await foreign.request('/me')).json(), { displayName: 'Foreign fixture', settingsVersion: 1 })
    assert.deepEqual(await (await c.request('/me')).json(), { displayName: 'Synthetic owner', settingsVersion: 1 })
    sql("DELETE FROM timeline WHERE owner = '40b7df6a-4607-4f4c-be43-da380609bda4'")
    await hasError(await foreign.request('/chat/messages'), 503, 'OWNER_STATE_INVALID')
    assert.equal(sql('SELECT count(*) FROM timeline'), '1')
    assert.equal(sql('SELECT next_seq FROM timeline'), '2')
    assert.equal((await c.request('/chat/messages')).status, 200)
  } finally {
    sql("DELETE FROM settings WHERE owner = '40b7df6a-4607-4f4c-be43-da380609bda4'; DELETE FROM account WHERE username = 'foreign-fixture'")
  }
  sql('ALTER TABLE timeline RENAME TO fixture_unavailable')
  try {
    const unavailable = await c.request('/chat/messages', { signal: AbortSignal.timeout(10000) })
    await hasError(unavailable.clone(), 500, 'INTERNAL_ERROR')
    const error = await unavailable.json()
    assert.equal(error.code, 'INTERNAL_ERROR')
    assert.equal(error.retryable, false)
    assert.equal(error.message, 'An internal error occurred')
  } finally {
    sql('ALTER TABLE fixture_unavailable RENAME TO timeline')
  }
  execFileSync('docker', ['pause', fixtureContainerId])
  try {
    const unavailable = await c.request('/chat/messages', { signal: AbortSignal.timeout(10000) })
    await hasError(unavailable.clone(), 503, 'SERVICE_UNAVAILABLE')
    assert.equal((await unavailable.json()).retryable, true)
  } finally {
    execFileSync('docker', ['unpause', fixtureContainerId])
  }
  for (let retry = 0; ; retry++) {
    const recovered = await c.request('/chat/messages')
    if (recovered.ok) break
    assert.ok(retry < 10, 'Database did not recover')
    await delay(250)
  }
  assert.deepEqual(await (await c.request('/me')).json(), { displayName: 'Synthetic owner', settingsVersion: 1 })
  console.log('Database failure classification PASS: missing relation 500/non-retryable, real outage 503/retryable, recovery 200')
  if (process.env.JELLY_SMOKE_BROWSER && process.env.JELLY_SMOKE_FRONTEND && process.env.JELLY_SMOKE_FRONTEND !== 'integrated-s102') {
    await browserSmoke(process.env.JELLY_SMOKE_BROWSER, process.env.JELLY_SMOKE_FRONTEND, password)
  }
  const revokedCookie = c.cookie
  const loggedOut = await c.request('/auth/logout', { method: 'POST' })
  assert.equal(loggedOut.status, 204)
  assert.match(loggedOut.headers.get('set-cookie'), /Max-Age=0/i)
  await hasError(await fetch(base() + '/api/v1/me', { headers: { Cookie: revokedCookie } }), 401, 'UNAUTHENTICATED')
  await hasError(await c.request('/me'), 401, 'UNAUTHENTICATED')
  await c.csrf()
  assert.equal((await c.request('/auth/login', { method: 'POST', body: { username: 'synthetic-owner', password } })).status, 204)
  await stop(app)
  port = 18090
  app = launch()
  await ready(app)
  await hasError(await c.request('/me'), 401, 'UNAUTHENTICATED')
  assert.equal(sql('SELECT a.id, a.username, a.credential_hash, s.version, t.id, t.next_seq FROM account a JOIN settings s ON s.owner=a.id JOIN timeline t ON t.owner=a.id'), persisted.replace(/\|1$/, '|2'))
  await c.csrf()
  assert.equal((await c.request('/auth/login', { method: 'POST', body: { username: 'synthetic-owner', password } })).status, 204)
  if (process.env.JELLY_SMOKE_FRONTEND === 'integrated-s102') {
    sensitiveValues.add('synthetic-browser-s102')
    const { preview } = await import('../../../frontend/node_modules/vite/dist/node/index.js')
    const server = await preview({ root: '../frontend', configFile: false, envFile: false,
      preview: { host: '127.0.0.1', port: 18122, strictPort: true, proxy: { '/api': base(), '/actuator': base() } } })
    try {
      await browserSmoke(process.env.JELLY_SMOKE_BROWSER, 'http://127.0.0.1:18122', password, true)
      const page = await (await c.request('/chat/messages?limit=1')).json()
      assert.equal(page.items.length, 1)
      const fields = ['attemptId','attemptStatus','citations','createdAt','id','role','seq','text','turnId']
      assert.deepEqual(Object.keys(page.items[0]).sort(), fields)
      assert.deepEqual(page.items[0].citations, [])
      assert.equal(page.items[0].role, 'ASSISTANT')
      assert.equal(page.items[0].attemptStatus, 'COMPLETED')
      assert.ok(page.nextCursor)
      const older = await (await c.request('/chat/messages?before=' + page.nextCursor)).json()
      assert.equal(older.items.length, 1)
      assert.deepEqual(Object.keys(older.items[0]).sort(), fields)
      await c.csrf()
      const replay = await c.request('/chat/turns', { method: 'POST', body: {
        clientMessageId: sql('SELECT client_id FROM turn'), text: 'synthetic-browser-s102' } })
      assert.equal(replay.status, 200)
      const original = await replay.json()
      assert.equal(original.attemptId, sql('SELECT id FROM attempt ORDER BY ordinal LIMIT 1'))
      assert.notEqual(original.attemptId, older.items[0].attemptId)
      assert.equal(sql('SELECT count(*) FROM evidence'), '1')
      assert.equal(older.items[0].attemptId, page.items[0].attemptId)
      assert.equal(older.items[0].role, 'USER')
      assert.equal(older.nextCursor, null)
      assert.equal(sql("SELECT string_agg(status,',' ORDER BY ordinal) FROM attempt"), 'CANCELLED,COMPLETED')
      console.log('S1-02 HTTP PASS: cursor, latest retry identity and durable attempt order')
    } finally { await server.close() }
  }
  const failed = client()
  await failed.csrf()
  const wrong = { method: 'POST', body: { username: 'synthetic-owner', password: 'incorrect-synthetic' } }
  for (let i = 0; i < 5; i++) await hasError(await failed.request('/auth/login', wrong), 401, 'UNAUTHENTICATED')
  const limited = await failed.request('/auth/login', wrong)
  assert.ok(Number(limited.headers.get('retry-after')) > 0)
  await hasError(limited, 429, 'RATE_LIMIT')
  await stop(app)
  port = 18091
  app = launch([], { JELLY_SESSION_TIMEOUT: '2s' })
  await ready(app)
  const expiring = client()
  await expiring.csrf()
  assert.equal((await expiring.request('/auth/login', { method: 'POST', body: { username: 'synthetic-owner', password } })).status, 204)
  if (process.env.JELLY_SMOKE_FRONTEND === 'integrated-s102') {
    const persistedPage = await (await expiring.request('/chat/messages')).json()
    assert.equal(persistedPage.items.length, 2)
    assert.equal(persistedPage.items[1].attemptStatus, 'COMPLETED')
    assert.equal(persistedPage.items[1].attemptId, persistedPage.items[0].attemptId)
    console.log('S1-02 process restart PASS: persisted completed retry and no duplicate message')
  }
  await delay(2400)
  await hasError(await expiring.request('/me'), 401, 'UNAUTHENTICATED')
  console.log('S1-01 HTTP smoke PASS: atomic CLI, owner policy, session/CSRF, reload, logout, restart and throttle')
} finally {
  await stop(app)
  for (const child of children) {
    for (const value of sensitiveValues) {
      assert.ok(!child.diagnostics.includes(value), 'Credential, hash or session/CSRF token appeared in process logs')
    }
  }
}
