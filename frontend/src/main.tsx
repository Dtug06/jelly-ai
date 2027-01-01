import { ReceiptContext, unresolved, type PrivacyReceipt } from './receiptContext'
import { useRef, useLayoutEffect, useCallback, useEffect, useState, type FormEvent } from 'react'
import { flushSync } from 'react-dom'
import { createRoot } from 'react-dom/client'
import { Conversation } from './ConversationPanel'
import { atlasPreview } from './atlasProfile'
import { loadSettings, serverSettings, type Settings } from './accountSettings'

type Owner = { displayName: string; settingsVersion: number; profile?: Settings }
type Csrf = { headerName: string; token: string }
type View = { kind: 'masked' } | { kind: 'loading' } | { kind: 'login' } | { kind: 'timeline'; owner: Owner }

async function loadTimeline(signal: AbortSignal): Promise<View> {
  const owner = await fetch('/api/v1/me', { signal, cache: 'no-store' })
  if (owner.status === 401) return { kind: 'login' }
  if (!owner.ok) throw new Error('Không thể tải tài khoản.')
  const identity=await owner.json() as Owner
  try {
    const profile=serverSettings ? await loadSettings(signal) : undefined
    return { kind:'timeline',owner:{...identity,profile} }
  }catch(error){
    if(error instanceof Error && error.message==='401')return {kind:'login'}
    throw error
  }
}

async function readCsrf(signal: AbortSignal): Promise<Csrf> {
  const response = await fetch('/api/v1/csrf', {signal, cache:'no-store'})
  if (!response.ok) throw new Error('Không thể xác minh phiên.')
  return await response.json() as Csrf
}

async function post(signal: AbortSignal, path: string, body?: { username: string; password: string }) {
  const csrf = await readCsrf(signal)
  signal.throwIfAborted()
  return fetch('/api/v1/auth/' + path, {
    method: 'POST', signal,
    headers: { [csrf.headerName]: csrf.token, ...(body ? { 'Content-Type': 'application/json' } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  })
}

const changes = atlasPreview ? new BroadcastChannel('jelly-session-change') : null

function SessionBoundary() {
  const ticket = useRef<string | undefined>(undefined)
  const [generation, reset] = useState(0)
  const [masked, mask] = useState(document.hidden)
  useEffect(() => {
    function invalidate(event: Event) {
      if (event instanceof PageTransitionEvent && event.type === 'pageshow' && !event.persisted) return
      flushSync(() => {
        mask(document.hidden || event.type === 'pagehide')
        reset(n => n + 1)
      })
    }
    document.addEventListener('visibilitychange', invalidate)
    window.addEventListener('pagehide', invalidate)
    window.addEventListener('pageshow', invalidate)
    changes?.addEventListener('message', invalidate)
    return () => {
      document.removeEventListener('visibilitychange', invalidate)
      window.removeEventListener('pagehide', invalidate)
      window.removeEventListener('pageshow', invalidate)
      changes?.removeEventListener('message', invalidate)
    }
  }, [])
  return masked ? null : <OwnerView key={generation} ticket={ticket}/>
}

function OwnerView({ ticket }: { ticket?: { current: string | undefined } }) {
  const [lifetime] = useState(() => new AbortController())
  useLayoutEffect(() => () => lifetime.abort(), [lifetime])
  const [restored, restore] = useState<PrivacyReceipt>()
  const [view, setView] = useState<View>({ kind: 'loading' })
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [revision, setRevision] = useState(0)
  // The approved offline profile has a 60-minute timeout. Never poll /me to keep a session alive.
  useEffect(() => {
    if (!atlasPreview || view.kind !== 'timeline') return
    const timer = setTimeout(() => setView({kind:'masked'}), 60 * 60 * 1000)
    return () => clearTimeout(timer)
  }, [view])
  // Only the authenticated view that issued a read can expire itself.
  const expired = useCallback(() => {
    if (lifetime.signal.aborted) return
    if (ticket) ticket.current = undefined
    setView(current => current === view ? { kind: 'login' } : current)
  }, [view, lifetime, ticket])

  useEffect(() => {
    const controller = new AbortController()
    const signal = controller.signal
    loadTimeline(signal).then(async result => {
      signal.throwIfAborted()
      restore(undefined)
      const id = ticket?.current
      if (ticket && id && result.kind === 'timeline') {
        const response = await fetch('/api/v1/privacy/operations/' + encodeURIComponent(id), {signal, cache:'no-store'})
        signal.throwIfAborted()
        if (response.status === 401) result = {kind:'login'}
        else if (response.status === 404) ticket.current = undefined
        else {
          if (!response.ok) throw new Error()
          const value: PrivacyReceipt = await response.json()
          signal.throwIfAborted()
          if (value.requestId !== id) throw new Error()
          restore(value)
          if (!unresolved(value)) ticket.current = undefined
        }
      }
      if (ticket && result.kind === 'login') ticket.current = undefined
      if (!controller.signal.aborted) setView(result)
    }).catch(() => {
      if (!controller.signal.aborted) setError('Không thể kết nối để tải phiên. Hãy thử lại.')
    })
    return () => controller.abort()
  }, [revision, ticket])

  async function login(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const form = event.currentTarget
    const fields = new FormData(form)
    setBusy(true)
    setError('')
    try {
      const response = await post(lifetime.signal, 'login', {
        username: String(fields.get('username') ?? ''),
        password: String(fields.get('password') ?? ''),
      })
      form.reset()
      if (response.status === 401) throw new Error('Tên đăng nhập hoặc mật khẩu không đúng.')
      if (response.status === 429) throw new Error('Bạn đã thử quá nhiều lần. Hãy chờ rồi thử lại.')
      if (!response.ok) throw new Error('Không thể đăng nhập. Hãy thử lại.')
      lifetime.signal.throwIfAborted()
      changes?.postMessage('invalidate')
      // Login rotates the session and invalidates the previous CSRF token.
      await readCsrf(lifetime.signal)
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
      const response = await post(lifetime.signal, 'logout')
      if (!(response.ok || response.status === 401)) throw new Error('Không thể đăng xuất.')
      lifetime.signal.throwIfAborted()
      changes?.postMessage('invalidate')
      if (ticket) ticket.current = undefined
      setView({ kind: 'login' })
    } catch {
      setError('Không thể đăng xuất. Hãy thử lại.')
    } finally {
      setBusy(false)
    }
  }

  return <section aria-label="Tài khoản Jelly AI">
    {error && <p role="alert">{error}</p>}
    {view.kind === 'masked' && <button data-session="resume" onClick={()=>{
      setView({kind:'loading'})
      setRevision(value=>value+1)
    }}>Xác minh lại phiên</button>}
    {view.kind === 'loading' && (error
      ? <button onClick={() => { setError(''); setRevision(value => value + 1) }}>Thử lại</button>
      : <p role="status">Đang tải phiên…</p>)}
    {view.kind === 'login' && <form onSubmit={login}>
      <label>Tên đăng nhập <input autoFocus name="username" autoComplete="username" required /></label>{' '}
      <label>Mật khẩu <input name="password" type="password" autoComplete="current-password" required /></label>{' '}
      <button disabled={busy}>Đăng nhập</button>
    </form>}
    {view.kind === 'timeline' && <>
      <h2>Dòng thời gian</h2>
      <ReceiptContext.Provider value={{restored, remember: id => { if (ticket) ticket.current = id }}}>
      <Conversation initialProfile={view.owner.profile} onSessionExpired={expired} account={<footer>
        <p>{view.owner.displayName}</p>
        <button onClick={logout} disabled={busy}>Đăng xuất</button>
      </footer>} />
      </ReceiptContext.Provider>
    </>}
  </section>
}

function Diagnostics() {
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
  return <><p>Backend: {connection}</p><p>Health: {health}</p><p>Error: {error}</p></>
}

export function App() {
  return <main><h1>Jelly AI</h1>{atlasPreview ? <SessionBoundary/> : <OwnerView />}{!atlasPreview && <Diagnostics />}</main>
}

createRoot(document.getElementById('root')!).render(<App />)
