import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { createRoot } from 'react-dom/client'
import { Conversation } from './ConversationPanel'

type Owner = { displayName: string; settingsVersion: number }
type Csrf = { headerName: string; token: string }
type View = { kind: 'loading' } | { kind: 'login' } | { kind: 'timeline'; owner: Owner }

async function loadTimeline(signal?: AbortSignal): Promise<View> {
  const owner = await fetch('/api/v1/me', { signal })
  if (owner.status === 401) return { kind: 'login' }
  if (!owner.ok) throw new Error('Không thể tải tài khoản.')
  const history = await fetch('/api/v1/chat/messages?limit=20', { signal })
  if (history.status === 401) return { kind: 'login' }
  if (!history.ok) throw new Error('Không thể tải dòng thời gian.')
  await history.json()
  return { kind: 'timeline', owner: await owner.json() as Owner }
}

async function readCsrf(): Promise<Csrf> {
  const response = await fetch('/api/v1/csrf')
  if (!response.ok) throw new Error('Không thể xác minh phiên.')
  return await response.json() as Csrf
}

async function post(path: string, body?: { username: string; password: string }) {
  const csrf = await readCsrf()
  return fetch('/api/v1/auth/' + path, {
    method: 'POST',
    headers: { [csrf.headerName]: csrf.token, ...(body ? { 'Content-Type': 'application/json' } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  })
}

function OwnerView() {
  const [view, setView] = useState<View>({ kind: 'loading' })
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)
  const expired = useCallback(() => setView({ kind: 'login' }), [])

  useEffect(() => {
    const controller = new AbortController()
    loadTimeline(controller.signal).then(result => {
      if (!controller.signal.aborted) setView(result)
    }).catch(() => {
      if (!controller.signal.aborted) setError('Không thể kết nối để tải phiên. Hãy thử lại.')
    })
    return () => controller.abort()
  }, [revision])

  async function login(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = new FormData(form)
    setBusy(true)
    setError('')
    try {
      const response = await post('login', {
        username: String(fields.get('username') ?? ''),
        password: String(fields.get('password') ?? ''),
      })
      form.reset()
      if (response.status === 401) throw new Error('Tên đăng nhập hoặc mật khẩu không đúng.')
      if (response.status === 429) throw new Error('Bạn đã thử quá nhiều lần. Hãy chờ rồi thử lại.')
      if (!response.ok) throw new Error('Không thể đăng nhập. Hãy thử lại.')
      // Login rotates the session and invalidates the previous CSRF token.
      await readCsrf()
      setView({ kind: 'loading' })
      setRevision(value => value + 1)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Không thể đăng nhập.')
    } finally {
      setBusy(false)
    }
  }

  async function logout() {
    setBusy(true)
    setError('')
    try {
      const response = await post('logout')
      if (!(response.ok || response.status === 401)) throw new Error('Không thể đăng xuất.')
      setView({ kind: 'login' })
    } catch {
      setError('Không thể đăng xuất. Hãy thử lại.')
    } finally {
      setBusy(false)
    }
  }

  return <section aria-label="Tài khoản Jelly AI">
    {error && <p role="alert">{error}</p>}
    {view.kind === 'loading' && (error
      ? <button onClick={() => { setError(''); setRevision(value => value + 1) }}>Thử lại</button>
      : <p role="status">Đang tải phiên…</p>)}
    {view.kind === 'login' && <form onSubmit={login}>
      <label>Tên đăng nhập <input name="username" autoComplete="username" required /></label>{' '}
      <label>Mật khẩu <input name="password" type="password" autoComplete="current-password" required /></label>{' '}
      <button disabled={busy}>Đăng nhập</button>
    </form>}
    {view.kind === 'timeline' && <>
      <h2>Dòng thời gian</h2>
      <p>{view.owner.displayName}</p>
      <Conversation onSessionExpired={expired} />
      <button onClick={logout} disabled={busy}>Đăng xuất</button>
    </>}
  </section>
}

function App() {
  const [connection, setConnection] = useState('Checking')
  const [health, setHealth] = useState('Unknown')
  const [error, setError] = useState('None')
  useEffect(() => {
    const controller = new AbortController()
    fetch(`${import.meta.env.VITE_API_BASE_URL ?? ''}/actuator/health`, { signal: controller.signal })
      .then(async response => {
        setConnection('Connected')
        const body: unknown = await response.json()
        if (typeof body !== 'object' || body === null || !('status' in body) || typeof body.status !== 'string') throw new Error('Invalid health response')
        setHealth(body.status)
        if (!response.ok) setError(`Health request failed (HTTP ${response.status})`)
      }).catch((err: unknown) => {
        if (controller.signal.aborted) return
        setConnection('Unavailable')
        setError(err instanceof Error ? err.message : 'Request failed')
      })
    return () => controller.abort()
  }, [])
  return <main><h1>Jelly AI</h1><OwnerView /><p>Backend: {connection}</p><p>Health: {health}</p><p>Error: {error}</p></main>
}

createRoot(document.getElementById('root')!).render(<App />)
