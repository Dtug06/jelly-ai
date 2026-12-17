import {execFileSync} from 'node:child_process'
import {verifyFixture} from './s1-03-fixture-safety.mjs'
const env={DB_URL:process.env.JELLY_TEST_DB_URL}
const fixtureDb = /^jdbc:postgresql:\/\/127\.0\.0\.1:\d+\/(jelly_fixture[a-z0-9_]*)$/.exec(env.DB_URL ?? '')
const fixtureContainer = process.env.JELLY_TEST_CONTAINER
if (!fixtureDb || fixtureContainer !== 'jelly-s1-03-verify') {
  throw Error('Use the disposable jelly-s1-03-verify container and a fresh jelly_fixture database')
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
verifyFixture({ url: env.DB_URL, container: fixtureContainer, fixtureId: process.env.JELLY_TEST_FIXTURE_ID,
  inspect: inspected, image, state, dockerHost })
console.log('Fixture safety PASS: inspected PostgreSQL 17.7 image, loopback port, tmpfs, identity and empty database')
console.log('Fixture metadata: ' + JSON.stringify({ containerId: fixtureContainerId, image: inspected.Config.Image,
  imageId: inspected.Image, bindings: inspected.NetworkSettings.Ports, tmpfs: inspected.HostConfig.Tmpfs,
  mounts: inspected.Mounts, autoRemove: inspected.HostConfig.AutoRemove, fixtureId: process.env.JELLY_TEST_FIXTURE_ID, state }))
