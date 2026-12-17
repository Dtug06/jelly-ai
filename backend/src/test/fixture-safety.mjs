export const applicationEnvironment = input => Object.fromEntries(Object.entries(input).filter(([name]) =>
  !/^(SPRING_|SERVER_|JELLY_|DB_|JAVA_TOOL_OPTIONS$|JDK_JAVA_OPTIONS$|_JAVA_OPTIONS$)/i.test(name)))

export function verifyFixture({ url, container, fixtureId, inspect, image, state, dockerHost }) {
  const unsafe = () => { throw Error('Unsafe fixture: require inspected loopback-only PostgreSQL 17.7, matching identity and empty tmpfs storage') }
  const match = /^jdbc:postgresql:\/\/127\.0\.0\.1:(\d+)\/(jelly_fixture[a-z0-9_]*)$/.exec(url ?? '')
  if (!match || !/^jelly-s1-0[12]-verify$/.test(container ?? '') || !/^[a-f0-9-]{36}$/.test(fixtureId ?? '')
      || !dockerHost || (!dockerHost.startsWith('npipe://') && !dockerHost.startsWith('unix://'))) unsafe()
  const config = inspect?.Config
  const host = inspect?.HostConfig
  const bindings = inspect?.NetworkSettings?.Ports?.['5432/tcp']
  const variables = new Map((config?.Env ?? []).map(entry => {
    const separator = entry.indexOf('='); return [entry.slice(0, separator), entry.slice(separator + 1)]
  }))
  if (inspect?.Name !== '/' + container || !inspect.State?.Running || !inspect.Id
      || config?.Image !== 'postgres:17.7' || !image?.Id || inspect.Image !== image.Id
      || config.Labels?.['com.jellyai.fixture-id'] !== fixtureId
      || variables.get('POSTGRES_DB') !== match[2]
      || variables.get('PGDATA') !== '/var/lib/postgresql/data'
      || !host?.AutoRemove || host.NetworkMode === 'host'
      || host.Binds?.length || !host.Tmpfs?.['/var/lib/postgresql/data']
      || !Array.isArray(inspect.Mounts) || inspect.Mounts.some(mount => mount.Type !== 'tmpfs')
      || !bindings?.length || bindings.some(binding => binding.HostIp !== '127.0.0.1' || binding.HostPort !== match[1])
      || Object.entries(inspect.NetworkSettings.Ports).some(([port, value]) => port !== '5432/tcp' && value?.length)
      || state?.database !== match[2] || state.user !== 'postgres' || String(state.version) !== '170007'
      || state.dataDirectory !== '/var/lib/postgresql/data' || state.relations !== 0) unsafe()
  return { database: match[2], containerId: inspect.Id }
}
