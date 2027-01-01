import assert from 'node:assert/strict'
import {spawn} from 'node:child_process'
import {once} from 'node:events'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {setTimeout as delay} from 'node:timers/promises'
import {takeEdgeEnvironment,withEdge} from './s4-edge.mjs'
const guardedEnvironment=process.env.JELLY_SMOKE_BROWSER==='S4Guarded'?takeEdgeEnvironment():null

export async function memoryBrowser(executable,frontend,password){
 if(guardedEnvironment){
  assert.equal(frontend,'http://127.0.0.1:18123')
  const ready=Promise.withResolvers(),closed=Promise.withResolvers()
  const lifetime=withEdge({address:()=>({port:18123})},guardedEnvironment,async tools=>{
   ready.resolve(tools)
   await closed.promise
  })
  lifetime.catch(ready.reject)
  const {call,evaluate,wait}=await ready.promise
  return controls(call,evaluate,wait,frontend,password,async()=>{closed.resolve();await lifetime})
 }
 const temporary=path.resolve(os.tmpdir()),profile=fs.mkdtempSync(path.join(temporary,'jelly-s103-edge-'))
 const browser=spawn(executable,['--headless=new','--disable-gpu','--no-first-run','--disable-background-networking','--disable-component-update','--disable-sync','--no-default-browser-check','--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1, EXCLUDE localhost','--remote-debugging-port=19224','--user-data-dir='+profile,'about:blank'],{stdio:'ignore',windowsHide:true})
 let socket,sequence=0
 try{
  let target
  for(let i=0;i<100&&!target;i++){try{target=(await(await fetch('http://127.0.0.1:19224/json/list')).json()).find(p=>p.type==='page')}catch{}if(!target)await delay(100)}
  assert.ok(target,'Dedicated Edge fixture did not start');socket=new WebSocket(target.webSocketDebuggerUrl);await once(socket,'open')
  const call=(method,params={})=>new Promise((resolve,reject)=>{
   const id=++sequence,timer=setTimeout(()=>{socket.removeEventListener('message',receive);reject(Error('Edge fixture command timeout'))},10000)
   function receive(event){const result=JSON.parse(event.data);if(result.id!==id)return;clearTimeout(timer);socket.removeEventListener('message',receive);if(result.error)reject(Error('Edge fixture command failed'));else resolve(result.result)}
   socket.addEventListener('message',receive);socket.send(JSON.stringify({id,method,params}))
  })
  const evaluate=async expression=>{const result=await call('Runtime.evaluate',{expression,returnByValue:true,awaitPromise:true});if(result.exceptionDetails)throw Error('Edge fixture evaluation failed');return result.result?.value}
  const wait=async expression=>{for(let i=0;i<100;i++){if(await evaluate(expression))return;await delay(100)}throw Error('Edge fixture did not reach expected view')}
  return controls(call,evaluate,wait,frontend,password,async()=>{socket?.close();if(browser.exitCode===null&&browser.signalCode===null){const exit=once(browser,'exit');browser.kill();await exit}const resolved=path.resolve(profile);if(!resolved.startsWith(temporary+path.sep)||!path.basename(resolved).startsWith('jelly-s103-edge-'))throw Error('Unsafe browser fixture path');try{fs.rmSync(resolved,{recursive:true,force:true})}catch{/* Edge may retain a transient profile handle; never touch other profiles. */}})
 }catch(error){socket?.close();if(browser.exitCode===null&&browser.signalCode===null)browser.kill();throw error}
}
function controls(call,evaluate,wait,frontend,password,close){
  return {
   evaluate,
   async narrow(){await call('Emulation.setDeviceMetricsOverride',{width:390,height:844,deviceScaleFactor:1,mobile:true})},
   async memoryFlags(){
    return evaluate(`fetch('/api/v1/settings/memory').then(async r=>({status:r.status,cache:r.headers.get('cache-control'),body:await r.json()}))`)
   },
   async send(text){
    await call('Page.navigate',{url:frontend});await wait('Boolean(document.querySelector("[name=username]")) || document.querySelector("h2")?.textContent === "Dòng thời gian"')
    if(await evaluate('Boolean(document.querySelector("[name=username]"))')){
     await evaluate(`document.querySelector('[name=username]').value='synthetic-owner';document.querySelector('[name=password]').value=${JSON.stringify(password)};document.querySelector('form').requestSubmit()`)
    }
    await wait('document.querySelector("h2")?.textContent === "Dòng thời gian"');await wait('document.querySelector("textarea")?.form.querySelector("button").disabled === false')
    await evaluate('window.previousLastRow=document.querySelector("ol li:last-child");true')
    await evaluate(`document.querySelector('textarea').value=${JSON.stringify(text)};document.querySelector('textarea').form.requestSubmit()`)
    await wait('Boolean(document.querySelector("ol li:last-child")) && document.querySelector("ol li:last-child")!==window.previousLastRow')
   },
   async job(id){return evaluate(`fetch('/api/v1/memory-jobs/'+${JSON.stringify(id)}).then(async r=>({status:r.status,cache:r.headers.get('cache-control'),body:await r.json()}))`)},
   close
  }
}
