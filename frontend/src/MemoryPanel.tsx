import { ReadingPages } from './ReadingPages'
import { ReceiptContext, unresolved } from './receiptContext'
import { useContext, useLayoutEffect, useEffect, useEffectEvent, useRef, useState } from 'react'
import './memory.css'
import { localMatch } from './memorySearch'
import { atlasPreview } from './atlasProfile'

type Flags = {autoEnabled:boolean, recallEnabled:boolean, version:number}
type Source = {sourceRef:string, revision:number, label:string, consent:string, consentVersion:number, allowedActions:string[]}
type Block = {id:string, version:number, text:string, pinned:boolean, priority:string, eligible:boolean, allowed:boolean, epistemic:string, sourceRefs:Source[], pageCursor?:string}
type Entry = {id:string, title:string, version:number}
type Page = {items:Entry[], nextCursor:string}
type Detail = Entry & {version:number,aliases:string[],blocks:Block[], nextCursor:string}
type Trace = { blockId:string, origin:HTMLButtonElement, top:number }

function excerpt(block: Block) {
  const [source] = block.sourceRefs
  return block.epistemic === 'USER_REPORTED' && block.eligible &&
    block.sourceRefs.length === 1 && !!source.sourceRef && source.revision > 0 &&
    ['Owner text', 'User message'].includes(source.label) &&
    /^(?:Tôi|Mình|I|The user (?:now )?reports preferring) [^.!?\n]{1,160}[.!]$/u.test(block.text)
}

function overview(opened: Map<string, Detail>) {
  return [...opened.values()].sort((a,b) => a.id.localeCompare(b.id)).flatMap(doc => {
    const block = [...doc.blocks].sort((a,b) => a.id.localeCompare(b.id)).find(excerpt)
    return block ? [{ doc, block }] : []
  }).slice(0, 3)
}
type Job = {jobId:string, state:string, reason:string, outcome:string, blockIds:string[]}
type Preview = {previewId:string, operation:string, expiresAt:number, affectedCounts:{sources:number,blocks:number,attempts:number}}
type Receipt = {status:string, purgeStatus:string,requestId:string}
const labels:Record<string,string> = {DENY:'Từ chối lưu',ALLOW:'Cho phép gợi nhớ',WITHDRAW:'Rút quyền gợi nhớ',REMOVE:'Gỡ khỏi bộ nhớ',REVOKE:'Thu hồi đồng ý',FORGET:'Quên nguồn',DELETE_HISTORY:'Xóa lịch sử'}
const uuid = () => crypto.randomUUID()

type PanelProps = {onUnsettled?:(pending:boolean)=>void,message?:string,expired:()=>void,clear:(reason?:'settings')=>void,refresh:()=>Promise<void>}

export function MemoryPanel(props: PanelProps) {
  const {restored, remember} = useContext(ReceiptContext)
  const [receipt, setReceipt] = useState<Receipt | undefined>(restored)
  const [visibility, setVisibility] = useState({ hidden: document.hidden, generation: 0 })
  useEffect(() => {
    const changed = () => {
      const hidden = document.hidden
      setVisibility(previous => ({ hidden, generation: previous.generation + 1 }))
    }
    document.addEventListener('visibilitychange', changed)
    return () => document.removeEventListener('visibilitychange', changed)
  }, [])
  if(visibility.hidden) return null
  return <MemorySession key={visibility.generation} {...props} receipt={receipt} R={value => {
    setReceipt(value)
    remember?.(unresolved(value) ? value?.requestId : undefined)
    props.onUnsettled?.(unresolved(value))
  }}
    message={visibility.generation ? undefined : props.message}/>
}

function MemorySession({message, expired, clear, refresh, receipt, R}: PanelProps & {
  receipt?: Receipt, R:(value?:Receipt)=>void
}) {
  const [session] = useState(() => new AbortController())
  useEffect(() => () => session.abort(), [session])
  const [flags,F] = useState<Flags>()
  const [source,S] = useState<Source>()
  const [page,P] = useState<Page>()
  const [detail,D] = useState<Detail>()
  const [opened, setOpened] = useState(new Map<string, Detail>())
  const results = useRef<HTMLDivElement>(null)
  const position = useRef(-1)
  const [trace, setTrace] = useState<Trace>()
  const traceTarget = useRef<HTMLElement>(null)
  const [job,J] = useState<Job>()
  const [preview,V] = useState<Preview>()
  const unsettled = receipt && (receipt.status !== 'EFFECTIVE' || receipt.purgeStatus === 'PENDING')
  const [busy,B] = useState(false)
  useEffect(() => {
    if(trace && !busy) traceTarget.current?.focus()
  }, [trace, busy])
  const [error,E] = useState('')
  function expirePreview(){
    V(undefined)
    E('Bản xem trước đã hết hạn. Hãy chọn lại thao tác để xem trước.')
  }
  useEffect(() => {
    if(!preview) return
    const timer = setTimeout(expirePreview, Math.max(0, preview.expiresAt - Date.now()))
    return () => clearTimeout(timer)
  }, [preview])
  const [notice,N] = useState('')
  const [query,Q] = useState('')
  const [search, setSearch] = useState('')
  const [core,C] = useState(false)
  const [jobs,L] = useState<Job[]>([])
  const [draft,T] = useState('')
  const [edit,A] = useState('')
  const [value,U] = useState('')

  async function api<T>(path:string, body?:object, method=body?'POST':'GET', beforeSend?:()=>void):Promise<T> {
    const headers:Record<string,string> = {}
    if(body){
      const csrf = await api<{headerName:string,token:string}>('/csrf')
      headers[csrf.headerName]=csrf.token
      headers['Content-Type']='application/json'
    }
    session.signal.throwIfAborted()
    beforeSend?.()
    const res=await fetch('/api/v1'+path,{method,headers,body:JSON.stringify(body),cache:'no-store',signal:session.signal})
    session.signal.throwIfAborted()
    if(res.status===401) expired()
    if(!res.ok) throw new Error(String(res.status))
    const data = await res.json()
    session.signal.throwIfAborted()
    return data
  }
  const [reading, read] = useState('')
  const origin = useRef<HTMLButtonElement|null>(null)
  useLayoutEffect(()=>{
    if (!reading && origin.current) {
      origin.current.focus()
      origin.current=null
    }
  },[reading])
  function reset(){ origin.current=null; read(''); setOpened(new Map()); position.current = -1; Q(''); setSearch(''); L([]); S(undefined); P(undefined); D(undefined); J(undefined); V(undefined); A(''); U(''); T('') }
  async function run(work:()=>Promise<void>){
    if(busy) return
    B(true); E(''); N(''); V(undefined); setTrace(undefined)
    if(!unsettled) R(undefined)
    try { await work() }
    catch(e){
      if(session.signal.aborted) return
      reset(); F(undefined)
      if(e instanceof Error && e.message==='503') clear()
      E(e instanceof Error && e.message==='409'?'Dữ liệu đã thay đổi. Mở lại và xem trước lần nữa.':'Chưa xác nhận được trạng thái. Hãy tải lại trước khi tiếp tục.')
    } finally { B(false) }
  }
  const settings=async()=>F(await api<Flags>('/settings/memory'))
  async function loadSource(){
    S(await api<Source>('/chat/messages/'+message+'/memory-source'))
    await settings()
  }
  const onSource=useEffectEvent(()=>{void run(loadSource)})
  useEffect(()=>{ if(message) onSource() },[message])
  async function library(cursor='', coreOnly=core){
    if(!cursor) reset()
    const next = await api<Page>('/memories?'+new URLSearchParams({core:String(coreOnly),...(cursor?{cursor}:{})}))
    if(cursor && page){
      const loaded = new Map(page.items.map(row => [row.id, row]))
      for(const row of next.items){
        const prior = loaded.get(row.id)
        if(prior && prior.version !== row.version){
          reset()
          throw new Error('409')
        }
        loaded.set(row.id, row)
      }
      P({items:[...loaded.values()], nextCursor:next.nextCursor})
      return
    }
    P(next)
    L(await api<Job[]>('/memory-jobs'))
    await settings()
  }
  async function readDetail(id:string,cursor=''){
    const doc = await api<Detail>('/memories/'+id+(cursor?'?cursor='+encodeURIComponent(cursor):''))
    return { ...doc, blocks: doc.blocks.map((block):Block => ({ ...block, pageCursor:cursor })) }
  }
  async function open(id:string,cursor='', currentPage:Page|null|undefined=page){
    A(''); U('')
    const doc = await readDetail(id, cursor)
    const row = currentPage?.items.find(item => item.id === id)
    if(doc.id !== id || (row && row.version !== doc.version)) throw new Error('409')
    if(cursor && detail?.id === id && detail.version === doc.version){
      const blocks = new Map(detail.blocks.map(b => [b.id, b]))
      for(const b of doc.blocks){
        const prior = blocks.get(b.id)
        if(prior && prior.version !== b.version) throw new Error('409')
        blocks.set(b.id, b)
      }
      doc.blocks = [...blocks.values()]
    }
    D(doc)
    if(row) setOpened(previous => new Map(previous).set(id, doc))
  }
  async function flag(key:'recallEnabled'|'autoEnabled'){
    if(!flags) return
    const reloadSource = Boolean(source && message)
    reset()
    clear('settings')
    await api('/settings/memory',{requestId:uuid(),expectedVersion:flags.version,autoEnabled:flags.autoEnabled,recallEnabled:flags.recallEnabled,[key]:!flags[key]},'PATCH')
    if(reloadSource) await loadSource()
    else await settings()
    await refresh()
  }
  async function followSource(doc:Detail, block:Block, origin:HTMLButtonElement){
    const top = window.scrollY
    D(undefined); A(''); U('')
    const fresh = await readDetail(doc.id, block.pageCursor)
    const current = fresh.blocks.find(b => b.id === block.id)
    const [source] = block.sourceRefs
    if(fresh.id !== doc.id || fresh.version !== doc.version || !current || !excerpt(current) ||
       current.version !== block.version || current.text !== block.text ||
       current.sourceRefs[0].sourceRef !== source.sourceRef ||
       current.sourceRefs[0].revision !== source.revision) throw new Error('409')
    D(fresh)
    setOpened(previous => new Map(previous).set(doc.id, fresh))
    setTrace({blockId:block.id, origin, top})
  }
  async function remember(input:object){
    const j=await api<Job>('/memories/remember',{requestId:uuid(),input})
    reset(); J(j)
  }
  async function status(id:string){
    const j=await api<Job>('/memory-jobs/'+id)
    J(j)
    if(!atlasPreview && j.blockIds.length){
      const list=await api<Page>('/memories')
      for(const row of list.items){
        const doc=await api<Detail>('/memories/'+row.id)
        const blocks=doc.blocks.filter(b=>j.blockIds.includes(b.id))
        if(blocks.length){ D({...doc,blocks}); break }
      }
    }
  }
  const waiting=job && ['PENDING','QUEUED','RUNNING','RETRY_WAIT'].includes(job.state)
  const onPoll=useEffectEvent((id:string)=>{void run(()=>status(id))})
  useEffect(()=>{
    if(!waiting || busy || !job) return
    const timer=setTimeout(()=>onPoll(job.jobId),1200)
    return ()=>clearTimeout(timer)
  },[job,busy,waiting])
  async function patch(b:Block,fields:object){
    reset()
    const r=await api<{operation:string}>('/memory-blocks/'+b.id,{requestId:uuid(),expectedVersion:b.version,...fields},'PATCH')
    if(detail) { clear(); await open(detail.id, '', null); await refresh() }
    N(r.operation==='EDIT_RESTRICTED'?'EDIT_RESTRICTED · Chỉ xác nhận hạn chế, chưa xác nhận nội dung thay thế.':'Đã cập nhật.')
  }
  function action(op:string,target:Block|Source){
    const scope='sourceRef' in target?{sourceRef:target.sourceRef,expectedVersion:target.revision}:{blockId:target.id,expectedVersion:target.version}
    return <button key={op} data-memory={op==='DELETE_HISTORY'?'delete':op.toLowerCase()} onClick={()=>run(async()=>V(await api<Preview>('/privacy/preview',{operation:op,scope})))}>{labels[op]}</button>
  }
  async function settle(requestId:string, result?:Receipt){
    const current = result ?? await api<Receipt>('/privacy/operations/'+requestId)
    if(current.requestId !== requestId) throw new Error('409')
    R(current)
    if(current.status !== 'EFFECTIVE') return
    try { await refresh() } catch { E('Lịch sử bị khóa hoặc chưa tải được.') }
  }
  async function apply(){
    if(!preview || !(preview.expiresAt > Date.now())) return expirePreview()
    const requestId=uuid()
    reset(); clear(); F(undefined)
    let result:Receipt | undefined
    let sent = false
    try {
      result = await api<Receipt>('/privacy/apply',{requestId,previewId:preview.previewId},'POST',()=>{
        if(!(preview.expiresAt > Date.now())) throw new Error('409')
        sent = true
        R({requestId, status:'UNKNOWN', purgeStatus:'NONE'})
      })
    }
    catch (e) {
      if(session.signal.aborted) return
      if(!sent || e instanceof Error && ['400','401','403','409','404'].includes(e.message)){
        R(undefined)
        throw e
      }
    }
    await settle(requestId, result)
  }
  const heading = useRef<HTMLHeadingElement>(null)
  const selected = page?.items.findIndex(item => item.id === detail?.id) ?? -1
  function turn(direction: number) {
    const target = page?.items[selected + direction]
    if (target) void run(() => open(target.id))
  }
  const focusDocument = useEffectEvent(() => {
    if (atlasPreview && detail && !trace) heading.current?.focus()
  })
  useEffect(() => { focusDocument() }, [detail])
  const excerpts = overview(opened)
  const matches = page?.items.map(row => {
    const title = localMatch(row.title, search)
    const hits = search.trim() ? opened.get(row.id)?.blocks.flatMap(block => {
      const match = localMatch(block.text, search)
      return match === null ? [] : [{ id: block.id, match }]
    }) ?? [] : []
    return { row, title, hits }
  }).filter(hit => hit.title !== null || hit.hits.length) ?? []
  function move(direction: number) {
    const hits = results.current?.querySelectorAll<HTMLElement>('[data-memory=hit], button:has(mark)')
    if(!hits?.length) return
    const current = position.current < 0 && direction < 0 ? 0 : position.current
    position.current = (current + direction + hits.length) % hits.length
    hits[position.current].focus()
  }
  const leaves = page?.items.flatMap(row=>opened.get(row.id)?.blocks.map(block=>({
    id:block.id, title:row.title, text:block.text,
  })) ?? []) ?? []
  if (leaves.length && excerpts.length) leaves.unshift({
    id:'overview', title:'Vài nét về bạn',
    text:excerpts.map(({doc,block})=>block.text+'\n— '+doc.title+' · '+(block.allowed && flags?.recallEnabled?'Được gợi nhớ':'Không dùng để gợi nhớ')).join('\n\n'),
  })
  function enterBook(id:string, button:HTMLButtonElement) {
    origin.current=button
    read(id)
  }
  return <aside className="memory" aria-label="Bộ nhớ">
    {reading && <ReadingPages pages={leaves} initial={reading} query={search} exit={()=>{
      read('')

    }}/>}
    <header hidden={!!reading}><strong>Bộ nhớ</strong><button data-memory="library" disabled={busy || !!unsettled} onClick={()=>run(()=>library())}>Thư viện</button></header>
    {error && <p role="alert">{error}</p>}
    <fieldset hidden={!!reading} disabled={busy}>
      {atlasPreview && leaves.length>0 && <button data-memory="read" onClick={e=>enterBook(leaves[0].id,e.currentTarget)}>Đọc sổ</button>}
      {flags && <><p>Lịch sử và bộ nhớ được quản lý riêng. Ghi nhớ không tự cấp quyền gợi nhớ.</p>
        <button data-memory="recall" aria-pressed={flags.recallEnabled} onClick={()=>run(()=>flag('recallEnabled'))}>Gợi nhớ · {flags.recallEnabled?'Bật':'Tắt'}</button>
        <button aria-pressed={flags.autoEnabled} onClick={()=>run(()=>flag('autoEnabled'))}>Tự lưu · {flags.autoEnabled?'Bật':'Tắt'}</button></>}
      {source && <article data-memory="selected">
        <strong>{source.label}</strong>
        <p data-memory={source.consent==='GRANTED'?'granted':undefined}>Đồng ý lưu lâu dài · {source.consent}</p>
        {source.allowedActions.includes('GRANT') && <button data-memory="grant" onClick={()=>run(async()=>{
          await api('/privacy/consents',{requestId:uuid(),sourceRef:source.sourceRef,purpose:'DURABLE_MEMORY',decision:'GRANT',expectedVersion:source.consentVersion})
          await loadSource()
        })}>Đồng ý lưu lâu dài</button>}
        {source.allowedActions.includes('REMEMBER') && <button data-memory="remember" onClick={()=>run(()=>remember({kind:'RECENT_SOURCE',sourceRef:source.sourceRef,expectedRevision:source.revision}))}>Ghi nhớ tin này</button>}
        {source.allowedActions.filter(x=>labels[x]).map(x=>action(x,source))}
      </article>}
      {job && (waiting?<p data-memory="pending">Đang xử lý, chưa xác nhận lưu. <button onClick={()=>run(async()=>{await api('/memory-jobs/'+job.jobId+'/cancel',{}); await status(job.jobId)})}>Hủy</button></p>:
        job.reason==='STALE_AUTHORITY' && !job.blockIds.length?
          <p data-memory="reshare">Không lưu. Quyền hoặc điều kiện đã thay đổi. Yêu cầu này đã kết thúc. Nếu vẫn muốn lưu, hãy gửi lại nội dung trong tin nhắn mới rồi chọn Ghi nhớ.</p>:
        job.blockIds.length?<p data-memory="saved">Đã lưu vào bộ nhớ.</p>:<p>Không lưu · {job.reason||job.outcome||job.state}</p>)}
      {page && <div className="book-spread">
        <section aria-label="Vài nét về bạn">
          <h3>Vài nét về bạn</h3>
          <p>Trích từ các tài liệu đã mở. Mở thêm tài liệu trong mục lục để xem thêm.</p>
          {!excerpts.length && <p>Chưa có trích đoạn phù hợp</p>}
          {excerpts.map(({ doc, block }) => <div key={doc.id}>
            <button data-memory="excerpt" onClick={event => {
              const origin = event.currentTarget
              void run(()=>followSource(doc, block, origin))
            }}>{block.text}</button>
            <small>{doc.title} · {block.allowed && flags?.recallEnabled ? 'Được gợi nhớ' : 'Không dùng để gợi nhớ'}</small>
          </div>)}
        </section>
        <section aria-label="Mục lục">
        <h3>Mục lục</h3>
        <form role="search" onSubmit={event => { event.preventDefault(); position.current = -1; setSearch(query) }}>
          <label>Chỉ tìm trong nội dung đã tải
            <input aria-label="Tìm bộ nhớ" autoComplete="off" value={query} onChange={e=>Q(e.target.value)}/>
          </label>
          <button>Tìm</button>
        </form>
        <label><input type="checkbox" checked={core} onChange={e=>{
          const checked = e.target.checked
          C(checked)
          void run(()=>library('', checked))
        }}/> Chỉ Core</label>
        {search.trim() && matches.length > 0 && <>
          <button data-memory="previous" onClick={()=>move(-1)}>Kết quả trước</button>
          <button data-memory="next" onClick={()=>move(1)}>Kết quả sau</button>
        </>}
        <div ref={results}>{matches.map(({row, title, hits})=><div key={row.id}>
          <button data-memory="document" onClick={()=>run(()=>open(row.id))}>{title ?? row.title}</button>
          {hits.map(hit => <button data-memory="hit" key={hit.id} onClick={e=>enterBook(hit.id,e.currentTarget)}>{hit.match}</button>)}
        </div>)}
        {!matches.length && <p role="status">Không tìm thấy trong nội dung đã tải.</p>}
        {page.nextCursor && <button onClick={()=>run(()=>library(page.nextCursor))}>Trang sau</button>}</div>
        <details><summary>Trạng thái yêu cầu</summary>
          {jobs.map((j,i)=><button key={j.jobId} onClick={()=>run(async()=>{reset();await status(j.jobId)})}>#{i+1} · {j.reason||j.outcome||j.state}</button>)}
        </details>
        <input aria-label="Nội dung mới" placeholder="Nội dung mới" value={draft} onChange={e=>T(e.target.value)}/>
        <button disabled={!draft.trim()} onClick={()=>run(()=>remember({kind:'NEW_TEXT',text:draft}))}>Ghi nhớ mới</button>
        </section>
      </div>}
      {detail && <><h3 ref={heading} tabIndex={-1}>{detail.title}</h3>
        {atlasPreview && page && selected >= 0 && <div role="group" aria-label="Tài liệu đã tải">
          <button data-memory="backward" disabled={!selected || !!edit} onClick={() => turn(-1)}>Tài liệu trước</button>
          <span>{selected + 1} / {page.items.length}</span>
          <button data-memory="forward" disabled={selected + 1 >= page.items.length || !!edit} onClick={() => turn(1)}>Tài liệu sau</button>
        </div>}
        <form key={detail.id+detail.version} onSubmit={event=>{
          event.preventDefault()
          const form=new FormData(event.currentTarget)
          void run(async()=>{
            reset()
            await api('/memories/'+detail.id,{requestId:uuid(),expectedVersion:detail.version,title:form.get('title'),aliases:form.getAll('alias')},'PATCH')
            await open(detail.id, '', null)
          })
        }}>
          <label>Tên <select name="title" defaultValue={detail.title}>{['Memory','Learning','Examples','Guides'].map(x=><option key={x}>{x}</option>)}</select></label>
          <div>Tên khác {['Memory','Learning','Examples','Guides'].map(x=><label key={x}><input name="alias" value={x} defaultChecked={detail.aliases.includes(x)} type="checkbox"/>{x}</label>)}</div>
          <button>Lưu tên</button>
        </form>{detail.blocks.map(b=><article key={b.id}>
        {trace?.blockId === b.id && <>
          <section ref={traceTarget} data-memory="trace" tabIndex={-1}>
            {detail.title} v{detail.version} · Khối v{b.version} · {b.sourceRefs[0].label} r{b.sourceRefs[0].revision}
          </section>
          <button data-memory="back" onClick={()=>{
            setTrace(undefined)
            trace.origin.focus({preventScroll:true})
            window.scrollTo({top:trace.top, behavior:'instant'})
          }}>Về trang tổng quan</button>
        </>}
        <small>{b.epistemic} · {b.priority} · {b.sourceRefs.map(x=>x.label).join(', ')}</small>
        <p>{b.text}</p>
        <button onClick={()=>run(()=>patch(b,{pinned:!b.pinned,priority:b.priority}))}>{b.pinned?'Bỏ ghim':'Ghim'}</button>
        <button onClick={()=>run(()=>patch(b,{pinned:b.pinned,priority:b.priority==='CORE'?'NORMAL':'CORE'}))}>{b.priority==='CORE'?'Bỏ Core':'Đặt Core'}</button>
        <button onClick={()=>{V(undefined);A(b.id);U(b.text)}}>Sửa</button>
        {edit===b.id && <><input aria-label="Sửa bộ nhớ" value={value} onChange={e=>U(e.target.value)}/><button onClick={()=>run(()=>patch(b,{text:value}))}>Lưu sửa đổi</button></>}
        {b.eligible && action(b.allowed?'WITHDRAW':'ALLOW',b)}
        {action('REMOVE',b)}
      </article>)}{detail.nextCursor && <button onClick={()=>run(()=>open(detail.id,detail.nextCursor))}>Xem tiếp</button>}</>}
      {preview && <article><strong>{labels[preview.operation]}</strong>
        <p>Ảnh hưởng đến {preview.affectedCounts.sources} nguồn, {preview.affectedCounts.blocks} khối và {preview.affectedCounts.attempts} lượt. Hết hạn lúc {new Date(preview.expiresAt).toLocaleTimeString()}.</p>
        <button data-memory="confirm" disabled={!(preview.expiresAt > Date.now())} onClick={()=>run(apply)}>Xác nhận</button><button onClick={()=>V(undefined)}>Quay lại</button>
      </article>}
      <div role="status">{notice}{receipt && <p data-memory={receipt.status==='EFFECTIVE'?'effective':'blocked'}>
        {receipt.status==='EFFECTIVE'?'Đã có hiệu lực.':receipt.status==='UNKNOWN'?'Chưa xác nhận được kết quả.':'Chờ đối soát.'}
        {receipt.purgeStatus==='VERIFIED'?<span data-memory="verified"> Đã xác minh xóa.</span>:receipt.purgeStatus==='PENDING'?' Đang chờ xóa.':''}
      </p>}</div>
      {unsettled && <button onClick={()=>run(()=>settle(receipt.requestId))}>Kiểm tra trạng thái</button>}
    </fieldset>
  </aside>
}
