import { atlasPreview } from './atlasProfile'

export const serverSettings = atlasPreview && document.querySelector('meta[name="jelly-s4-account"]')?.getAttribute('content') === 'server'
export type Settings = {
  version:number
  timezone:string
  locale:string
  defaultArea:string|null
  autoMemoryEnabled:boolean
  recallEnabled:boolean
}

export async function loadSettings(signal:AbortSignal):Promise<Settings> {
  const response=await fetch('/api/v1/settings',{cache:'no-store',signal})
  if(!response.ok)throw new Error(String(response.status))
  const value=await response.json()
  if(!Number.isSafeInteger(value.version)||value.version<1||typeof value.timezone!=='string'||
     !['vi-VN','en-US'].includes(value.locale)||![null,'Da Nang','Hanoi'].includes(value.defaultArea)||
     typeof value.autoMemoryEnabled!=='boolean'||typeof value.recallEnabled!=='boolean')throw new Error('Invalid settings')
  new Intl.DateTimeFormat(value.locale,{timeZone:value.timezone})
  return value
}
