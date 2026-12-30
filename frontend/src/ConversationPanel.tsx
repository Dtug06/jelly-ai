import { MemoryPanel } from './MemoryPanel'
import { citation } from './conversation'
import { useCallback, useEffect, useRef, useState, type FormEvent } from 'react'
import { isActive, latestRetryable, pollingDelay, retryOperation, sendOperation, OperationRejected, SessionExpired, submitCancellation, submitOperation, type AttemptStatus, type HistoryItem, type Operation, type Snapshot } from './conversation'

type Page = { items: HistoryItem[]; nextCursor: string | null }
function Citation({ item }: { item: HistoryItem }) {
  const source = citation(item)
  if (!source) return null
  return <small>Nguồn · {source.href
    ? <a href={source.href} rel="noreferrer noopener" target="_blank">{source.label}</a>
    : source.label}</small>
}
type Projection = { id: string; status: AttemptStatus }

export function Conversation({ onSessionExpired }: { onSessionExpired: () => void }) {
  const [items, setItems] = useState<HistoryItem[]>([])
  const [cursor, setCursor] = useState<string | null>(null)
  const [attempt, setAttempt] = useState<Projection | null>(null)
  const [pending, setPending] = useState<Operation | null>(null)
  const [busy, setBusy] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const composer = useRef<HTMLFormElement>(null)
  const historyVersion = useRef(0)

  const read = useCallback(async <T,>(path: string, signal?: AbortSignal): Promise<T> => {
    const response = await fetch(path, { signal, cache: 'no-store' })
    if (response.status === 401) { onSessionExpired(); throw new SessionExpired('Phiên đã hết hạn.') }
    if (!response.ok) throw new Error('Không thể tải trạng thái. Hãy thử lại.')
    return await response.json() as T
  }, [onSessionExpired])

  const history = useCallback(async (signal?: AbortSignal) => {
    const version = ++historyVersion.current
    const page = await read<Page>('/api/v1/chat/messages?limit=20', signal)
    if (signal?.aborted || version !== historyVersion.current) return
    setItems(page.items); setCursor(page.nextCursor); setLoading(false)
    const active = page.items.filter(item => item.role === 'USER' && isActive(item.attemptStatus)).sort((a, b) => b.seq - a.seq)[0]
    setAttempt(active ? { id: active.attemptId, status: active.attemptStatus } : null)
  }, [read])

  useEffect(() => {
    const controller = new AbortController()
    history(controller.signal).catch(() => { if (!controller.signal.aborted) { setLoading(false); setError('Không thể tải lịch sử.') } })
    return () => controller.abort()
  }, [history])

  useEffect(() => {
    if (!attempt || !isActive(attempt.status)) return
    const controller = new AbortController()
    let timer: ReturnType<typeof setTimeout>
    let failures = 0
    let stopped = false
    let inFlight = false
    const tick = async () => {
      if (stopped || document.hidden || inFlight) return
      inFlight = true
      try {
        const snapshot = await read<Snapshot>('/api/v1/chat/attempts/' + encodeURIComponent(attempt.id), controller.signal)
        if (stopped) return
        failures = 0
        if (!isActive(snapshot.status)) {
          stopped = true
          try {
            await history(controller.signal)
          } catch (failure) {
            if (!controller.signal.aborted && !(failure instanceof SessionExpired)) {
              setAttempt({ id: snapshot.attemptId, status: snapshot.status })
              setError('Đã có kết quả nhưng chưa tải được lịch sử. Hãy tải lại.')
            }
          }
          return
        }
      } catch (failure) {
        if (stopped || controller.signal.aborted) return
        if (failure instanceof SessionExpired) { stopped = true; return }
        failures++
      }
      inFlight = false
      if (!stopped && !document.hidden) timer = setTimeout(tick, pollingDelay(failures))
    }
    const visible = () => { clearTimeout(timer); if (!document.hidden && !stopped) void tick() }
    timer = setTimeout(tick, pollingDelay(0))
    document.addEventListener('visibilitychange', visible)
    return () => { stopped = true; clearTimeout(timer); controller.abort(); document.removeEventListener('visibilitychange', visible) }
  }, [attempt, history, read])

  async function refreshAfterPost() {
    try {
      await history()
    } catch (failure) {
      if (!(failure instanceof SessionExpired)) setError('Không thể tải lịch sử. Hãy tải lại.')
    }
  }
  async function submit(operation: Operation) {
    setBusy(true); setError(''); setPending(operation)
    try {
      const receipt = await submitOperation(operation)
      setPending(null)
      if (operation.path === '/api/v1/chat/turns') composer.current?.reset()
      setAttempt({ id: receipt.attemptId, status: receipt.status })
      await refreshAfterPost()
    } catch (failure) {
      if (failure instanceof SessionExpired) onSessionExpired()
      else if (failure instanceof OperationRejected) {
        setPending(null)
        setError(failure.code === 'INVALID_INPUT'
          ? 'Tin nhắn không hợp lệ. Hãy sửa nội dung và gửi lại.'
          : 'Yêu cầu bị từ chối. Hãy kiểm tra trạng thái hội thoại.')
        if (['GENERATION_BUSY', 'INVALID_STATE', 'NOT_FOUND'].includes(failure.code)) await refreshAfterPost()
      } else setError('Chưa xác nhận được thao tác. Có thể xác nhận lại bằng cùng mã yêu cầu.')
    } finally { setBusy(false) }
  }
  function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy || pending || (attempt && isActive(attempt.status))) return
    const text = String(new FormData(event.currentTarget).get('text') ?? '')
    void submit(sendOperation(text, crypto.randomUUID()))
  }
  async function cancel() {
    if (!attempt) return
    setBusy(true); setError('')
    try {
      const snapshot = await submitCancellation(attempt.id)
      setAttempt({ id: snapshot.attemptId, status: snapshot.status })
      await refreshAfterPost()
    } catch (failure) {
      if (failure instanceof SessionExpired) onSessionExpired()
      else setError('Chưa xác nhận được hủy. Hãy tải lại trạng thái.')
    } finally { setBusy(false) }
  }
  async function older() {
    if (!cursor) return
    setBusy(true)
    try {
      const page = await read<Page>('/api/v1/chat/messages?limit=20&before=' + encodeURIComponent(cursor))
      setItems(current => [...page.items, ...current].filter((item, index, all) => all.findIndex(other => other.id === item.id) === index).sort((a, b) => a.seq - b.seq))
      setCursor(page.nextCursor)
    } catch (failure) { if (!(failure instanceof SessionExpired)) setError('Không thể tải tin nhắn trước.') }
    finally { setBusy(false) }
  }
  const [selection, select] = useState<{id:string,key:string}>()
  const retryTurn = latestRetryable(items)
  const active = Boolean(attempt && isActive(attempt.status))
  return <section aria-label="Hội thoại">
    {loading && <p role="status">Đang tải lịch sử…</p>}
    {error && <><p role="alert">{error}</p><button onClick={() => { setError(''); void history().catch(() => setError('Không thể tải lịch sử.')) }} disabled={busy}>Tải lại lịch sử</button></>}
    {cursor && <button onClick={older} disabled={busy}>Tin nhắn trước</button>}
    <ol aria-label="Lịch sử hội thoại">{items.map(item => <li key={item.id}><strong>{item.role === 'USER' ? 'Bạn' : 'Jelly'}</strong><p style={{ whiteSpace: 'pre-wrap' }}>{item.text}</p><Citation item={item} />{item.role === 'USER' && <button data-memory="source" onClick={() => select({id:item.id,key:crypto.randomUUID()})}>Qu&#7843;n l&#253; ngu&#7891;n</button>}{item.role === 'USER' && (item.attemptStatus === 'FAILED' || item.attemptStatus === 'CANCELLED') && <p>{item.attemptStatus === 'FAILED' ? 'Chưa tạo được phản hồi.' : 'Đã hủy phản hồi.'}</p>}</li>)}</ol>
    {!loading && items.length === 0 && <p>Chưa có tin nhắn.</p>}
    {active && <><p role="status">Đang chờ phản hồi…</p><button onClick={cancel} disabled={busy}>Hủy phản hồi</button></>}
    {!active && retryTurn && <button onClick={() => void submit(retryOperation(retryTurn, crypto.randomUUID()))} disabled={busy || Boolean(pending)}>Thử lại lượt</button>}
    {pending && <button onClick={() => void submit(pending)} disabled={busy}>Xác nhận lại thao tác</button>}
    <form ref={composer} aria-label="Gửi tin nhắn" onSubmit={send}>
      <label>Tin nhắn <textarea name="text" required disabled={busy || active || Boolean(pending)} /></label>
      <button disabled={loading || busy || active || Boolean(pending)}>Gửi</button>
    </form>
    <MemoryPanel key={selection?.key} message={selection?.id} expired={onSessionExpired} clear={() => { historyVersion.current++; setItems([]); setCursor(null); setAttempt(null); setPending(null) }} refresh={() => history()} />
  </section>
}
