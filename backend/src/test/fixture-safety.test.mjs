import test from 'node:test'
import assert from 'node:assert/strict'
import { verifyFixture, applicationEnvironment } from './fixture-safety.mjs'
const fixtureId = '5c661e06-1136-4d41-a3e8-73e3c18fc114'
test('inherited datasource/profile/JVM overrides cannot redirect fixture application', () => {
  const clean = applicationEnvironment({ PATH: 'path', SystemRoot: 'system',
    SPRING_DATASOURCE_URL: 'private', SPRING_APPLICATION_JSON: 'private',
    DB_URL: 'private', SERVER_PORT: 'private', JELLY_PROVIDER_API_KEY: 'private',
    JAVA_TOOL_OPTIONS: 'private', JDK_JAVA_OPTIONS: 'private', _JAVA_OPTIONS: 'private' })
  assert.deepEqual(clean, { PATH: 'path', SystemRoot: 'system' })
})
function fixture() {
  return {
    url: 'jdbc:postgresql://127.0.0.1:55439/jelly_fixture_review', container: 'jelly-s1-01-verify', fixtureId,
    dockerHost: 'npipe:////./pipe/dockerDesktopLinuxEngine',
    image: { Id: 'sha256:expected' },
    inspect: { Id: 'expected-container', Name: '/jelly-s1-01-verify', Image: 'sha256:expected',
      State: { Running: true }, Config: { Image: 'postgres:17.7', Env: ['PGDATA=/var/lib/postgresql/data', 'POSTGRES_DB=jelly_fixture_review'], Labels: { 'com.jellyai.fixture-id': fixtureId } },
      HostConfig: { AutoRemove: true, Tmpfs: { '/var/lib/postgresql/data': 'rw,size=256m' }, Binds: null, NetworkMode: 'bridge' },
      Mounts: [{ Type: 'tmpfs', Destination: '/var/lib/postgresql/data' }],
      NetworkSettings: { Ports: { '5432/tcp': [{ HostIp: '127.0.0.1', HostPort: '55439' }] } } },
    state: { database: 'jelly_fixture_review', user: 'postgres', version: '170007', dataDirectory: '/var/lib/postgresql/data', relations: 0 }
  }
}
test('accepts an inspected, pinned, empty tmpfs PostgreSQL fixture', () => {
  assert.doesNotThrow(() => verifyFixture(fixture()))
})
for (const [name, change] of [
  ['wrong image tag', f => { f.inspect.Config.Image = 'postgres:16' }],
  ['wrong image identity', f => { f.inspect.Image = 'sha256:other' }],
  ['wrong server version', f => { f.state.version = '160000' }],
  ['host port mismatch', f => { f.inspect.NetworkSettings.Ports['5432/tcp'][0].HostPort = '5432' }],
  ['public host binding', f => { f.inspect.NetworkSettings.Ports['5432/tcp'][0].HostIp = '0.0.0.0' }],
  ['additional public binding', f => { f.inspect.NetworkSettings.Ports['5432/tcp'].push({ HostIp: '::', HostPort: '55439' }) }],
  ['persistent volume', f => { f.inspect.Mounts[0].Type = 'volume' }],
  ['bind mount', f => { f.inspect.Mounts.push({ Type: 'bind', Destination: '/backup' }) }],
  ['missing tmpfs', f => { f.inspect.HostConfig.Tmpfs = {} }],
  ['wrong data directory', f => { f.state.dataDirectory = '/persistent' }],
  ['wrong PGDATA', f => { f.inspect.Config.Env[0] = 'PGDATA=/persistent' }],
  ['non-ephemeral container', f => { f.inspect.HostConfig.AutoRemove = false }],
  ['wrong database identity', f => { f.state.database = 'jelly_fixture_other' }],
  ['wrong initialized database', f => { f.inspect.Config.Env[1] = 'POSTGRES_DB=jelly_fixture_other' }],
  ['preexisting relations', f => { f.state.relations = 1 }],
  ['wrong role', f => { f.state.user = 'other' }],
  ['stopped container', f => { f.inspect.State.Running = false }],
  ['wrong fixture identity', f => { f.inspect.Config.Labels['com.jellyai.fixture-id'] = 'other' }],
  ['missing identity', f => { delete f.fixtureId }],
  ['remote Docker daemon', f => { f.dockerHost = 'tcp://remote:2375' }],
  ['missing Docker endpoint', f => { delete f.dockerHost }],
  ['missing mount inventory', f => { delete f.inspect.Mounts }],
  ['invalid URL', f => { f.url = 'jdbc:postgresql://127.0.0.1:55439/development' }]
]) test('refuses ' + name, () => {
  const f = fixture(); change(f)
  assert.throws(() => verifyFixture(f), /Unsafe fixture/)
})

// S1-02 fixture remains disposable and subject to every inspected safety constraint.
test('accepts dedicated S1-02 inspected empty tmpfs fixture', () => {
  const f = fixture();
  f.container = 'jelly-s1-02-verify';
  f.inspect.Name = '/jelly-s1-02-verify';
  assert.doesNotThrow(() => verifyFixture(f));
});
test('refuses persistent storage on dedicated S1-02 fixture', () => {
  const f = fixture();
  f.container = 'jelly-s1-02-verify';
  f.inspect.Name = '/jelly-s1-02-verify';
  f.inspect.Mounts[0].Type = 'volume';
  assert.throws(() => verifyFixture(f), /Unsafe fixture/);
});
