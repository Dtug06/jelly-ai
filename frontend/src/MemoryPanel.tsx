import { useEffect, useEffectEvent, useState } from 'react'
import './memory.css'

type Flags = {autoEnabled:boolean, recallEnabled:boolean, version:number}
type Source = {sourceRef:string, revision:number, label:string, consent:string, consentVersion:number, allowedActions:string[]}
type Block = {id:string, version:number, text:string, pinned:boolean, priority:string, eligible:boolean, allowed:boolean, epistemic:string, sourceRefs:Source[]}
type Entry = {id:string, title:string}
type Page = {items:Entry[], nextCursor:string}
type Detail = Entry & {version:number,aliases:string[],blocks:Block[], nextCursor:string}
type Job = {jobId:string, state:string, reason:string, outcome:string, blockIds:string[]}
type Preview = {previewId:string, operation:string, expiresAt:number, affectedCounts:{sources:number,blocks:number,attempts:number}}
type Receipt = {status:string, purgeStatus:string,requestId:string}
const labels:Record<string,string> = {DENY:'Từ chối lưu',ALLOW:'Cho phép gợi nhớ',WITHDRAW:'Rút quyền gợi nhớ',REMOVE:'Gỡ khỏi bộ nhớ',REVOKE:'Thu hồi đồng ý',FORGET:'Quên nguồn',DELETE_HISTORY:'Xóa lịch sử'}
const uuid = () => crypto.randomUUID()

export function MemoryPanel({message, expired, clear, refresh}:{message?:string,expired:()=>void,clear:()=>void,refresh:()=>Promise<void>}) {
  const [flags,F] = useState<Flags>()
  const [source,S] = useState<Source>()
  const [page,P] = useState<Page>()
  const [detail,D] = useState<Detail>()
  const [job,J] = useState<Job>()
  const [preview,V] = useState<Preview>()
  const [receipt,R] = useState<Receipt>()
  const [busy,B] = useState(false)
  const [error,E] = useState('')
  const [notice,N] = useState('')
  const [query,Q] = useState('')
  const [core,C] = useState(false)
  const [jobs,L] = useState<Job[]>([])
  const [draft,T] = useState('')
  const [edit,A] = useState('')
  const [value,U] = useState('')

  async function api<T>(path:string, body?:object, method=body?'POST':'GET'):Promise<T> {
    const headers:Record<string,string> = {}
    if(body){
      const csrf = await api<{headerName:string,token:string}>('/csrf')
      headers[csrf.headerName]=csrf.token
      headers['Content-Type']='application/json'
    }
    const res=await fetch('/api/v1'+path,{method,headers,body:JSON.stringify(body),cache:'no-store'})
    if(res.status===401) expired()
    if(!res.ok) throw new Error(String(res.status))
    return res.json()
  }
  function reset(){ L([]); S(undefined); P(undefined); D(undefined); J(undefined); V(undefined); A(''); U(''); T('') }
  async function run(work:()=>Promise<void>){
    if(busy) return
    B(true); E(''); N(''); V(undefined); R(undefined)
    try { await work() }
    catch(e){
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
  async function library(cursor=''){
    reset()
    P(await api<Page>('/memories?'+new URLSearchParams({query,core:String(core),...(cursor?{cursor}:{})})))
    L(await api<Job[]>('/memory-jobs'))
    await settings()
  }
  async function open(id:string,cursor=''){
    A(''); U('')
    D(await api<Detail>('/memories/'+id+(cursor?'?cursor='+cursor:'')))
  }
  async function flag(key:'recallEnabled'|'autoEnabled'){
    if(!flags) return
    if(flags[key]) { reset(); clear() }
    await api('/settings/memory',{requestId:uuid(),expectedVersion:flags.version,autoEnabled:flags.autoEnabled,recallEnabled:flags.recallEnabled,[key]:!flags[key]},'PATCH')
    await settings()
    if(flags[key]) await refresh()
  }
  async function remember(input:object){
    const j=await api<Job>('/memories/remember',{requestId:uuid(),input})
    reset(); J(j)
  }
  async function status(id:string){
    const j=await api<Job>('/memory-jobs/'+id)
    J(j)
    if(j.blockIds.length){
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
    const r=await api<{operation:string}>('/memory-blocks/'+b.id,{requestId:uuid(),expectedVersion:b.version,...fields},'PATCH')
    if(detail) { clear(); await open(detail.id); await refresh() }
    N(r.operation==='EDIT_RESTRICTED'?'EDIT_RESTRICTED · Chỉ xác nhận hạn chế, chưa xác nhận nội dung thay thế.':'Đã cập nhật.')
  }
  function action(op:string,target:Block|Source){
    const scope='sourceRef' in target?{sourceRef:target.sourceRef,expectedVersion:target.revision}:{blockId:target.id,expectedVersion:target.version}
    return <button key={op} data-memory={op==='DELETE_HISTORY'?'delete':op.toLowerCase()} onClick={()=>run(async()=>V(await api<Preview>('/privacy/preview',{operation:op,scope})))}>{labels[op]}</button>
  }
  async function apply(){
    const requestId=uuid()
    reset(); clear(); F(undefined)
    try { R(await api<Receipt>('/privacy/apply',{requestId,previewId:preview!.previewId})) }
    catch (e) {
      if(e instanceof Error && ['400','409','404'].includes(e.message)) throw e
      R(await api<Receipt>('/privacy/operations/'+requestId)) }
    try { await refresh() } catch { E('Lịch sử bị khóa hoặc chưa tải được.') }
  }
  return <aside className="memory" aria-label="Bộ nhớ">
    <header><strong>Bộ nhớ</strong><button data-memory="library" disabled={busy} onClick={()=>run(()=>library())}>Thư viện</button></header>
    {error && <p role="alert">{error}</p>}
    <fieldset disabled={busy}>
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
      {page && <>
        <input aria-label="Tìm bộ nhớ" placeholder="Tìm bộ nhớ" value={query} onChange={e=>Q(e.target.value)}/>
        <label><input type="checkbox" checked={core} onChange={e=>C(e.target.checked)}/> Chỉ Core</label>
        <button onClick={()=>run(()=>library())}>Tìm</button>
        <div>{page.items.map(row=><button key={row.id} data-memory="document" onClick={()=>run(()=>open(row.id))}>{row.title}</button>)}
        {!page.items.length && <p>Không tìm thấy bộ nhớ.</p>}
        {page.nextCursor && <button onClick={()=>run(()=>library(page.nextCursor))}>Trang sau</button>}</div>
        <details><summary>Trạng thái yêu cầu</summary>
          {jobs.map((j,i)=><button key={j.jobId} onClick={()=>run(async()=>{reset();await status(j.jobId)})}>#{i+1} · {j.reason||j.outcome||j.state}</button>)}
        </details>
        <input aria-label="Nội dung mới" placeholder="Nội dung mới" value={draft} onChange={e=>T(e.target.value)}/>
        <button disabled={!draft.trim()} onClick={()=>run(()=>remember({kind:'NEW_TEXT',text:draft}))}>Ghi nhớ mới</button>
      </>}
      {detail && <><h3>{detail.title}</h3>
        <form key={detail.id+detail.version} onSubmit={event=>{
          event.preventDefault()
          const form=new FormData(event.currentTarget)
          void run(async()=>{
            await api('/memories/'+detail.id,{requestId:uuid(),expectedVersion:detail.version,title:form.get('title'),aliases:form.getAll('alias')},'PATCH')
            if(page) await library()
            await open(detail.id)
          })
        }}>
          <label>Tên <select name="title" defaultValue={detail.title}>{['Memory','Learning','Examples','Guides'].map(x=><option key={x}>{x}</option>)}</select></label>
          <div>Tên khác {['Memory','Learning','Examples','Guides'].map(x=><label key={x}><input name="alias" value={x} defaultChecked={detail.aliases.includes(x)} type="checkbox"/>{x}</label>)}</div>
          <button>Lưu tên</button>
        </form>{detail.blocks.map(b=><article key={b.id}>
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
        <button data-memory="confirm" onClick={()=>run(apply)}>Xác nhận</button><button onClick={()=>V(undefined)}>Quay lại</button>
      </article>}
      <div role="status">{notice}{receipt && <p data-memory={receipt.status==='EFFECTIVE'?'effective':'blocked'}>
        {receipt.status==='EFFECTIVE'?'Đã có hiệu lực.':'Chờ đối soát.'}
        {receipt.purgeStatus==='VERIFIED'?<span data-memory="verified"> Đã xác minh xóa.</span>:receipt.purgeStatus==='PENDING'?' Đang chờ xóa.':''}
      </p>}</div>
    </fieldset>
  </aside>
}
