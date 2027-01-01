import { useEffect, useState, type FormEvent } from 'react'
import { loadSettings, type Settings } from './accountSettings'
import './profile.css'

export function ProfileEditor({signal,expired,refresh,close,invalidate}:{
  signal:AbortSignal
  expired:()=>void
  refresh:(s:Settings)=>Promise<void>
  close:()=>void
  invalidate:()=>void
}){
  const [model,setModel]=useState<Settings>()
  const [notice,setNotice]=useState('')
  const [saving,setSaving]=useState(false)
  const [revision,reload]=useState(0)
  useEffect(()=>{
    const controller=new AbortController()
    const request=AbortSignal.any([signal,controller.signal])
    loadSettings(request).then(value=>{if(!request.aborted)setModel(value)}).catch(error=>{
      if(request.aborted)return
      if(error.message==='401')expired()
      else setNotice('Chưa tải được cài đặt. Hãy thử lại.')
    })
    return ()=>controller.abort()
  },[signal,expired,revision])

  async function save(event:FormEvent<HTMLFormElement>){
    event.preventDefault()
    if(saving||!model)return
    const fields=new FormData(event.currentTarget)
    const values={
      timezone:String(fields.get('timezone')),locale:String(fields.get('locale')),
      defaultArea:fields.get('defaultArea')||null,autoMemoryEnabled:fields.has('autoMemoryEnabled'),recallEnabled:fields.has('recallEnabled')
    }
    const delta=Object.fromEntries(Object.entries(values).filter(([key,value])=>model[key as keyof Settings]!==value))
    if(!Object.keys(delta).length){close();return}
    setSaving(true);setNotice('')
    try{
      const csrf=await fetch('/api/v1/csrf',{cache:'no-store',signal})
      if(csrf.status===401)return expired()
      if(!csrf.ok)throw new Error()
      const {headerName,token}=await csrf.json()
      signal.throwIfAborted()
      invalidate()
      const response=await fetch('/api/v1/settings',{method:'PATCH',signal,
        headers:{'Content-Type':'application/json',[headerName]:token},
        body:JSON.stringify({requestId:crypto.randomUUID(),expectedVersion:model.version,...delta})})
      if(response.status===401)return expired()
      const result=await response.json()
      const fresh=await loadSettings(signal)
      signal.throwIfAborted()
      await refresh(fresh)
      if(response.ok){close();return}
      setModel(fresh)
      setNotice(result.code==='MIXED_RESTRICTIVE_PATCH'?'Hãy lưu riêng từng thay đổi giới hạn quyền. Kiểm tra và xác nhận lại.':
        result.code==='RECONFIRM_REQUIRED'?'Khu vực cũ đã được xóa. Hãy chọn lại khu vực và xác nhận.':
        response.status===409?'Cài đặt đã thay đổi. Hãy kiểm tra dữ liệu mới và xác nhận lại.':'Không thể lưu. Hãy kiểm tra giá trị và thử lại.')
    }catch(error){
      if(signal.aborted)return
      if(error instanceof Error&&error.message==='401')return expired()
      setModel(undefined)
      setNotice('Chưa xác nhận được thay đổi. Tải lại cài đặt trước khi tiếp tục.')
    }finally{setSaving(false)}
  }
  return <>
    <h2>Cài đặt tài khoản</h2>
    {notice&&<p data-profile="conflict" role="alert">{notice}</p>}
    {model?<form key={model.version+notice} onSubmit={save}>
      <fieldset disabled={saving}>
        <label>Múi giờ<input required name="timezone" list="zones" maxLength={64} defaultValue={model.timezone}/></label>
        <datalist id="zones">{['UTC','Asia/Ho_Chi_Minh',...Intl.supportedValuesOf('timeZone').filter(zone=>zone!=='Asia/Ho_Chi_Minh')].map(zone=><option key={zone}>{zone}</option>)}</datalist>
        <label>Định dạng ngày giờ<select name="locale" defaultValue={model.locale}><option value="vi-VN">Việt Nam</option><option value="en-US">Hoa Kỳ</option></select></label>
        <label>Khu vực thời tiết<select name="defaultArea" defaultValue={model.defaultArea??''}><option value="">Không đặt</option><option value="Hanoi">Hà Nội</option><option value="Da Nang">Đà Nẵng</option></select></label>
        <label><input type="checkbox" name="autoMemoryEnabled" defaultChecked={model.autoMemoryEnabled}/> Tự lưu</label>
        <label><input type="checkbox" name="recallEnabled" defaultChecked={model.recallEnabled}/> Gợi nhớ</label>
        <button data-profile="save">Lưu thay đổi</button>
      </fieldset>
    </form>:notice?<button onClick={()=>{setNotice('');reload(n=>n+1)}}>Tải lại cài đặt</button>:<p role="status">Đang tải…</p>}
    <button disabled={saving} onClick={close}>Đóng cài đặt</button>
  </>
}
