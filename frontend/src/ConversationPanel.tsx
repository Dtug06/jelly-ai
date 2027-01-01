import { useContext, useMemo } from 'react'
import { ProfileEditor } from './ProfileEditor'
import { observeAnswer } from './observeAnswer'
import type { Settings } from './accountSettings'
import { ReceiptContext, unresolved } from './receiptContext'
import { AnswerView } from './AnswerView'
import { PaperSound } from './PaperSound'
import { AtlasOcean } from './AtlasOcean'
import { AtlasJelly } from './AtlasJelly'
import { useThemeControl } from './useThemeControl'
import { AtlasDays } from './AtlasDays'
import { atlasPreview as preview } from './atlasProfile'
import { MemoryPanel } from './MemoryPanel'
import { citation } from './conversation'
import { useCallback, useEffect, useLayoutEffect, useRef, useState, type FormEvent } from 'react'
import { isActive, latestRetryable, pollingDelay, retryOperation, sendOperation, OperationRejected, SessionExpired, submitCancellation, submitOperation, type AttemptStatus, type HistoryItem, type Operation, type Snapshot } from './conversation'


type Page = { items: HistoryItem[]; nextCursor: string | null }
function Citation({ item }: { item: HistoryItem }) {
  const source = citation(item)
  if (!source) return null
  return <small>Nguồn · {source.href
    ? <a href={source.href} rel="noreferrer noopener" target="_blank">{source.label}</a>
    : source.label}</small>
}
function rejectionMessage(code: string) {
  switch (code) {
    case 'INVALID_INPUT': return 'Tin nhắn không hợp lệ. Hãy sửa nội dung và gửi lại.'
    case 'GENERATION_BUSY': return 'Đang có phản hồi được tạo. Hãy chờ đến khi hoàn tất.'
    case 'IDEMPOTENCY_CONFLICT': return 'Mã yêu cầu đã dùng cho tin nhắn khác nội dung. Hãy kiểm tra lịch sử trước khi gửi lại.'
    case 'RATE_LIMIT': return 'Bạn gửi yêu cầu quá nhanh. Hãy chờ một lát rồi thử lại.'
    default: return 'Yêu cầu bị từ chối. Hãy kiểm tra trạng thái hội thoại.'
  }
}

type Projection = { id: string; status: AttemptStatus }

export function Conversation({ onSessionExpired, account, initialProfile }: { onSessionExpired: () => void; account: React.ReactNode; initialProfile?:Settings }) {
  const [profile,setProfile]=useState(initialProfile)
  const [editing,edit]=useState(false)
  const editor=useRef<HTMLDialogElement>(null)
  const timeZone=profile?.timezone??'Asia/Ho_Chi_Minh'
  const locale=profile?.locale??'vi-VN'
  const calendar=useMemo(()=>new Intl.DateTimeFormat(locale,{timeZone,day:'2-digit',month:'2-digit',year:'numeric'}),[locale,timeZone])
  const clock=useMemo(()=>new Intl.DateTimeFormat(locale,{timeZone,hour:'2-digit',minute:'2-digit',hourCycle:'h23'}),[locale,timeZone])
  function messageTime(instant:string){
    const date=new Date(instant)
    return preview?calendar.format(date)+' · '+clock.format(date):instant
  }
  const [reconciling, setReconciling] = useState(unresolved(useContext(ReceiptContext).restored))
  const book = useRef<HTMLDialogElement>(null)
  const theme = useThemeControl(preview)
  const [paused, setPaused] = useState(false)
  const [items, setItems] = useState<HistoryItem[]>([])
  const [cursor, setCursor] = useState<string | null>(null)
  const [attempt, setAttempt] = useState<Projection | null>(null)
  const [provisional, setProvisional] = useState<{attempt:Projection;text:string}|null>(null)
  const [pending, setPending] = useState<string | null>(null)
  const replayable = useRef<Operation | null>(null)
  const [cancelling, setCancelling] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const composer = useRef<HTMLFormElement>(null)
  const [lifetime] = useState(() => new AbortController())
  useLayoutEffect(() => () => { replayable.current = null; lifetime.abort() }, [lifetime])
  const transport = useCallback<typeof fetch>((input, init) => {
    const signal = init?.signal ? AbortSignal.any([lifetime.signal, init.signal]) : lifetime.signal
    return fetch(input, { ...init, signal })
  }, [lifetime])
  const historyVersion = useRef(0)

  const read = useCallback(async <T,>(path: string, signal?: AbortSignal): Promise<T> => {
    const response = await transport(path, { signal, cache: 'no-store' })
    if (response.status === 401) { onSessionExpired(); throw new SessionExpired('Phiên đã hết hạn.') }
    if (!response.ok) throw new Error('Không thể tải trạng thái. Hãy thử lại.')
    return await response.json() as T
  }, [onSessionExpired, transport])

  const end = useRef<HTMLDivElement>(null)
  const followReply = useRef(false)
  const loadedCount = useRef(0)
  const history = useCallback(async (signal?: AbortSignal, completed = false) => {
    const version = ++historyVersion.current
    // Refresh the loaded window from authorized pages, including the new reply.
    const size = completed && preview ? Math.max(20, loadedCount.current + 1) : 20
    const url = '/api/v1/chat/messages?limit='
    const page = await read<Page>(url + Math.min(size, 50), signal)
    if (signal?.aborted || version !== historyVersion.current) return
    while (completed && preview && page.nextCursor && page.items.length < size) {
      const remaining = Math.min(50, size - page.items.length)
      const olderPage = await read<Page>(url + remaining + '&before=' + encodeURIComponent(page.nextCursor), signal)
      if (signal?.aborted || version !== historyVersion.current) return
      if (!olderPage.items.length) { page.nextCursor = null; break }
      page.items = [...olderPage.items, ...page.items]
      page.nextCursor = olderPage.nextCursor
    }
    const marker = end.current
    followReply.current = completed && !!marker && marker.getBoundingClientRect().top <= window.innerHeight + 1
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
        if (snapshot.attemptId !== attempt.id) throw new Error('Unexpected attempt snapshot')
        failures = 0
        if (!isActive(snapshot.status)) {
          stopped = true
          try {
            await history(controller.signal, snapshot.status === 'COMPLETED')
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
    if (initialProfile && !document.hidden) {
      void observeAnswer(attempt.id, AbortSignal.any([controller.signal,lifetime.signal]),
        text => setProvisional(text ? {attempt,text} : null)).then(result => {
        if (stopped || controller.signal.aborted || lifetime.signal.aborted) return
        if (result === 'expired') return onSessionExpired()
        if (result === 'masked') {
          setItems([]); setAttempt(null); replayable.current=null; setPending(null)
          void history(controller.signal).catch(() => { if(!controller.signal.aborted)setError('Không thể xác minh lịch sử.') })
        } else if(result === 'refresh') void tick()
        else timer = setTimeout(tick, pollingDelay(0))
      })
    } else timer = setTimeout(tick, pollingDelay(0))
    document.addEventListener('visibilitychange', visible)
    return () => { stopped = true; clearTimeout(timer); controller.abort(); document.removeEventListener('visibilitychange', visible) }
  }, [attempt, history, read, initialProfile, lifetime, onSessionExpired])

  async function refreshAfterPost() {
    try {
      await history()
    } catch (failure) {
      if (!(failure instanceof SessionExpired)) setError('Không thể tải lịch sử. Hãy tải lại.')
    }
  }
  const composing = useRef(false)
  const submitting = useRef(false)
  async function submit(operation: Operation) {
    if (submitting.current || reconciling || lifetime.signal.aborted) return
    submitting.current = true
    replayable.current = operation
    setBusy(true); setError(''); setPending(operation.body.clientMessageId ?? operation.body.retryRequestId)
    try {
      const receipt = await submitOperation(operation, transport, () => replayable.current === operation)
      if (replayable.current !== operation) return
      replayable.current = null
      setPending(null)
      if (operation.path === '/api/v1/chat/turns') composer.current?.reset()
      setAttempt({ id: receipt.attemptId, status: receipt.status })
      await refreshAfterPost()
    } catch (failure) {
      if (replayable.current !== operation) return
      if (failure instanceof SessionExpired) onSessionExpired()
      else if (failure instanceof OperationRejected) {
        replayable.current = null
        setPending(null)
        setError(rejectionMessage(failure.code))
        if (['GENERATION_BUSY', 'INVALID_STATE', 'NOT_FOUND'].includes(failure.code)) await refreshAfterPost()
      } else {
        setError('Chưa xác nhận được thao tác. Có thể xác nhận lại bằng cùng mã yêu cầu.')
        await refreshAfterPost()
      }
    } finally {
      submitting.current = false
      setBusy(false)
    }
  }
  function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (composing.current || busy || pending || (attempt && isActive(attempt.status))) return
    const text = String(new FormData(event.currentTarget).get('text') ?? '')
    void submit(sendOperation(text, crypto.randomUUID()))
  }
  async function cancel() {
    if (!attempt || busy || !isActive(attempt.status)) return
    setCancelling(attempt.id)
    setBusy(true); setError('')
    try {
      const snapshot = await submitCancellation(attempt.id, transport)
      if (snapshot.attemptId !== attempt.id) throw new Error('Unexpected cancellation')
      setAttempt({ id: snapshot.attemptId, status: snapshot.status })
      await refreshAfterPost()
    } catch (failure) {
      if (failure instanceof SessionExpired) onSessionExpired()
      else {
        setError('Chưa xác nhận được hủy. Hãy kiểm tra trạng thái lượt.')
        await refreshAfterPost()
      }
    } finally { setCancelling(null); setBusy(false) }
  }
  const anchor = useRef<{ element: HTMLElement; top: number } | null>(null)
  const [displaced, setDisplaced] = useState(false)
  useEffect(() => {
    const marker = end.current
    if (!marker) return
    const observer = new IntersectionObserver(entries => {
      const last = entries[entries.length - 1]
      setDisplaced(last.boundingClientRect.top > window.innerHeight + 1)
    }, { rootMargin: '0px 0px 1px' })
    observer.observe(marker)
    return () => observer.disconnect()
  }, [])
  function returnToLatest() {
    const last = items.at(-1)
    if (!last) return
    document.getElementById('message-' + last.id)?.focus({ preventScroll: true })
    end.current?.scrollIntoView({ block: 'end' })
  }
  useLayoutEffect(() => {
    if (followReply.current) {
      followReply.current = false
      end.current?.scrollIntoView({ block: 'end' })
    }
    loadedCount.current = items.length
    const saved = anchor.current
    anchor.current = null
    if (saved?.element.isConnected) {
      window.scrollBy({ top: saved.element.getBoundingClientRect().top - saved.top, behavior: 'instant' })
    }
  }, [items])

  async function older() {
    const version = historyVersion.current
    if (!cursor) return
    setBusy(true)
    try {
      const page = await read<Page>('/api/v1/chat/messages?limit=20&before=' + encodeURIComponent(cursor))
      if (version !== historyVersion.current) return
      const visible = items.map(item => document.getElementById('message-' + item.id)).find(element => {
        const rect = element?.getBoundingClientRect()
        return rect && rect.bottom > 0 && rect.top < window.innerHeight
      })
      if (visible) anchor.current = { element: visible, top: visible.getBoundingClientRect().top }
      setItems(current => [...page.items, ...current].filter((item, index, all) => all.findIndex(other => other.id === item.id) === index).sort((a, b) => a.seq - b.seq))
      setCursor(page.nextCursor)
    } catch (failure) { if (!(failure instanceof SessionExpired)) setError('Không thể tải tin nhắn trước.') }
    finally { setBusy(false) }
  }
  const [selection, select] = useState<{id:string,key:string}>()
  const days = new Map<string, string>()
  if (preview) {
    for (const item of items) {
      const day = calendar.format(new Date(item.createdAt))
      if (!days.has(day)) days.set(day, item.id)
    }
  }
  const retryTurn = latestRetryable(items)
  const active = Boolean(attempt && isActive(attempt.status))
  function closeBook() {
    book.current?.close()
    if (document.activeElement === document.body || book.current?.contains(document.activeElement)) {
      document.querySelector<HTMLButtonElement>('.atlas-open, [data-atlas=open-book]')?.focus()
    }
  }
  function clearProjection(reason?: 'settings') {
    historyVersion.current++
    setItems([])
    setCursor(null)
    setAttempt(null)
    if (replayable.current) {
      composer.current?.reset()
      // History has no client operation ID. Never infer scope from message text.
      if (reason !== 'settings') {
        replayable.current = null
        setPending(null)
        setError('Quyền riêng tư đã thay đổi. Hãy kiểm tra lịch sử trước khi gửi tin mới.')
      }
    }
  }
  const memory = <MemoryPanel onUnsettled={preview ? setReconciling : undefined} key={selection?.key} message={selection?.id} expired={onSessionExpired} clear={clearProjection} refresh={() => history()} />
  return <section aria-label="Hội thoại">
    <div className={preview ? 'atlas-reading' : undefined}>
    {loading && <p role="status">Đang tải lịch sử…</p>}
    {error && <><p role="alert">{error}</p><button onClick={() => { setError(''); void history().catch(() => setError('Không thể tải lịch sử.')) }} disabled={busy}>Tải lại lịch sử</button></>}
    {cursor && <button onClick={older} disabled={busy}>Tin nhắn trước</button>}
    {preview ? <AtlasDays days={days} zone={timeZone} locale={locale}>
      <button data-atlas="open-book" aria-haspopup="dialog" onClick={event => {
        event.currentTarget.closest('dialog')?.close()
        book.current?.showModal()
      }}>Sổ ký ức</button>
      <button type="button" data-atlas="pause" aria-pressed={paused} aria-label="Tạm dừng chuyển động"
        onClick={() => setPaused(value => !value)}>
        {paused ? 'Tiếp tục chuyển động' : 'Tạm dừng chuyển động'}
      </button>
      {profile && <button data-profile="open" disabled={reconciling || busy} aria-haspopup="dialog" onClick={event=>{
        event.currentTarget.closest('dialog')?.close()
        edit(true)
        editor.current?.showModal()
      }}>Cài đặt tài khoản</button>}
      {account}
      {theme}
    </AtlasDays> : account}
    {profile && <dialog ref={editor} data-profile="dialog" aria-label="Cài đặt tài khoản"
      onCancel={e=>{if(editor.current?.querySelector('fieldset:disabled'))e.preventDefault()}}
      onClose={()=>{edit(false);document.querySelector<HTMLButtonElement>('.atlas-open, [data-profile=open]')?.focus()}}>
      {editing && <ProfileEditor signal={lifetime.signal} expired={onSessionExpired}
        invalidate={()=>{clearProjection('settings'); select(undefined)}}
        refresh={async fresh=>{setProfile(fresh);await history()}}
        close={()=>editor.current?.close()}/>}
    </dialog>}
    {preview && <AtlasOcean paused={paused} />}
    {preview && <AtlasJelly />}
    {reconciling && <div role="status" className="atlas-receipt">
      <button data-atlas="reconcile" onClick={() => book.current?.showModal()}>
        Yêu cầu riêng tư chưa hoàn tất · Kiểm tra trạng thái
      </button>
    </div>}
    <ol aria-label="Lịch sử hội thoại">{items.map(item => <li key={item.id} data-speaker={item.role} id={'message-' + item.id} tabIndex={-1}><time dateTime={item.createdAt}>{messageTime(item.createdAt)}</time> <strong>{item.role === 'USER' ? 'Bạn' : 'Jelly'}</strong>{preview && item.role==='ASSISTANT' && item.attemptStatus==='COMPLETED' ? <AnswerView text={item.text}/> : <p style={{ whiteSpace: 'pre-wrap' }}>{item.text}</p>}<Citation item={item} />{item.role === 'USER' && <button disabled={reconciling} data-memory="source" onClick={() => { select({id:item.id,key:crypto.randomUUID()}); book.current?.showModal() }}>Qu&#7843;n l&#253; ngu&#7891;n</button>}{item.role === 'USER' && (item.attemptStatus === 'FAILED' || item.attemptStatus === 'CANCELLED') && <p>{item.attemptStatus === 'FAILED' ? 'Chưa tạo được phản hồi.' : 'Đã hủy phản hồi.'}</p>}</li>)}</ol>
    <div ref={end} className="atlas-end" aria-hidden="true" />

    {!loading && items.length === 0 && <p>Chưa có tin nhắn.</p>}
    {active && provisional && provisional.attempt===attempt && <p>{provisional.text}</p>}
    {active && <><p role="status">{cancelling === attempt?.id ? 'Đang yêu cầu hủy…' : 'Đang chờ phản hồi…'}</p><button onClick={cancel} disabled={busy}>Hủy phản hồi</button></>}
    {!active && retryTurn && <button onClick={() => void submit(retryOperation(retryTurn, crypto.randomUUID()))} disabled={busy || Boolean(pending)}>Thử lại lượt</button>}
    {pending && <button onClick={() => {
      const operation = replayable.current
      if (operation && (operation.body.clientMessageId ?? operation.body.retryRequestId) === pending) void submit(operation)
    }} disabled={busy || reconciling}>Xác nhận lại thao tác</button>}
    <form ref={composer} aria-label="Gửi tin nhắn" onSubmit={send}>
      <label><span>Tin nhắn</span> <textarea
        onCompositionStart={() => { composing.current = preview }}
        onCompositionEnd={() => { composing.current = false }}
        onKeyDown={event => {
          if (!preview || event.key !== 'Enter' || event.shiftKey || event.altKey || event.ctrlKey || event.metaKey ||
              composing.current || event.nativeEvent.isComposing || event.nativeEvent.keyCode === 229) return
          event.preventDefault()
          if (!event.repeat && !loading) event.currentTarget.form?.requestSubmit()
        }}
        placeholder={preview ? 'Nhắn cho Jelly…' : undefined} name="text" required disabled={reconciling || busy || active || Boolean(pending)} /></label>
      <button disabled={reconciling || loading || busy || active || Boolean(pending)}>Gửi</button>
      {items.length > 0 && displaced && <button type="button" className="atlas-latest" aria-label="Về tin mới nhất" title="Về tin mới nhất" onClick={returnToLatest}><span>Về tin mới nhất</span></button>}
    </form>
    </div>
    {preview ? <dialog ref={book} data-atlas="book" aria-label="Sổ ký ức" onCancel={event => {
      event.preventDefault()
      closeBook()
    }}>
      <header>
        <strong>Sổ ký ức</strong>
        {theme}
        <PaperSound />
        <button onClick={closeBook}>Đóng sổ</button>
      </header>
      {memory}
    </dialog> : memory}
  </section>
}
