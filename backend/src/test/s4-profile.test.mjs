import test from 'node:test'
import assert from 'node:assert/strict'
import http from 'node:http'
import fs from 'node:fs'
import path from 'node:path'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'
import { takeEdgeEnvironment, withEdge } from './s4-edge.mjs'

function componentFixture() {
  const allowedEnvironment = new Set(['SYSTEMROOT', 'WINDIR', 'PATH', 'TEMP', 'TMP', 'COMSPEC', 'PATHEXT', 'USERPROFILE', 'HOME', 'NPM_CONFIG_USERCONFIG', 'NPM_CONFIG_GLOBALCONFIG', 'JELLY_S4_OFFLINE_FIXTURE'])
  assert.equal(process.env.JELLY_S4_OFFLINE_FIXTURE, '1', 'SETUP: use the isolated fixture launcher')
  allowedEnvironment.add('NODE_TEST_CONTEXT')
  const edgeEnv = takeEdgeEnvironment()
  assert.ok(Object.keys(process.env).every(key => allowedEnvironment.has(key.toUpperCase())), 'SETUP: refuse inherited environment')
  const dist = path.resolve('frontend/dist')
  assert.ok(fs.existsSync(path.join(dist, 'index.html')), 'SETUP: build the frontend first')
  const uuid = n => `00000000-0000-4000-8000-${String(n).padStart(12, '0')}`
  return { edgeEnv, dist, uuid }
}

function serveAsset(res, url, dist, profileValue) {
  if (url.pathname.startsWith('/api/')) { res.writeHead(404); return res.end() }
  const file = path.resolve(dist, '.' + (url.pathname === '/' ? '/index.html' : url.pathname))
  if (!file.startsWith(dist + path.sep) || !fs.existsSync(file) || !fs.statSync(file).isFile()) { res.writeHead(404); return res.end() }
  res.setHeader('content-type', file.endsWith('.webp') ? 'image/webp' : file.endsWith('.js') ? 'text/javascript' : file.endsWith('.html') ? 'text/html' : 'text/css')
  if (file === path.join(dist, 'index.html')) {
    const marker = profileValue ? `<meta name="jelly-u3-profile" content="${profileValue}">` : ''
    return res.end(fs.readFileSync(file, 'utf8').replace('</head>', marker + '</head>'))
  }
  res.end(fs.readFileSync(file))
}
test('atlas_settings_conflict',{timeout:30000},async()=>{
 const {edgeEnv,dist,uuid}=componentFixture()
 const patches=[]
 let settings={version:1,timezone:'America/New_York',locale:'vi-VN',defaultArea:null,autoMemoryEnabled:false,recallEnabled:false}
 const server=http.createServer(async(req,res)=>{
   const url=new URL(req.url,'http://127.0.0.1')
   const reply=(obj,status=200)=>{res.writeHead(status,{'content-type':'application/json','cache-control':'no-store'});res.end(JSON.stringify(obj))}
   if(url.pathname==='/api/v1/me')return reply({displayName:'Synthetic owner',settingsVersion:settings.version})
   if(url.pathname==='/api/v1/csrf')return reply({token:'synthetic',headerName:'X-CSRF-TOKEN'})
   if(url.pathname==='/api/v1/settings'){
     if(req.method==='GET')return reply(settings)
     assert.equal(req.method,'PATCH')
     assert.equal(req.headers['x-csrf-token'],'synthetic')
     let raw=''
     for await(const chunk of req)raw+=chunk
     const body=JSON.parse(raw)
     patches.push(body)
     if(body.expectedVersion!==settings.version)return reply({code:'VERSION_CONFLICT'},409)
     settings={...settings,timezone:body.timezone,version:settings.version+1}
     return reply({requestId:body.requestId,changed:true,version:settings.version})
   }
   if(url.pathname==='/api/v1/chat/messages')return reply({items:['06:59','07:00'].map((t,i)=>({
     id:uuid(i+1),seq:i+1,turnId:uuid(i+3),role:'USER',text:'Synthetic '+i,createdAt:'2026-03-08T'+t+':00Z',
     attemptStatus:'COMPLETED',attemptId:uuid(i+5),citations:[]
   })),nextCursor:null})
   serveAsset(res,url,dist,'Asia/Ho_Chi_Minh vi-VN"><meta name="jelly-s4-account" content="server')
 })
 server.listen(0,'127.0.0.1');await once(server,'listening')
 try{await withEdge(server,edgeEnv,async({call,evaluate,wait,origin,viewport})=>{
   await viewport(1440);await call('Page.navigate',{url:origin+'/'})
   await wait('document.querySelectorAll("time").length===2')
   const times=()=>evaluate('[...document.querySelectorAll("time")].map(t=>t.textContent.slice(-5))')
   assert.deepEqual(await times(),['01:59','03:00'],'Use server timezone over browser and frozen preview across DST')
   const click=key=>evaluate('document.querySelector("[data-profile='+key+']").click()')
   await click('open')
   await wait('document.querySelector("[name=timezone]")?.value==="America/New_York"')
   settings={...settings,version:2,recallEnabled:true}
   const save=async()=>{await evaluate('document.querySelector("[name=timezone]").value="UTC"');await click('save')}
   await save()
   await wait('Boolean(document.querySelector("[data-profile=conflict]")) && document.querySelector("[name=recallEnabled]").checked')
   assert.equal(patches.length,1)
   await save()
   await wait('!document.querySelector("[data-profile=dialog][open]") && document.querySelector("nav small").textContent.includes("UTC")')
   assert.deepEqual(await times(),['06:59','07:00'])
   assert.deepEqual(patches.map(p=>p.expectedVersion),[1,2])
   assert.notEqual(patches[0].requestId,patches[1].requestId)
   assert.deepEqual(Object.keys(patches[1]).sort(),['expectedVersion','requestId','timezone'])
   await viewport(390)
   await wait('Boolean(document.querySelector(".atlas-open"))')
   await evaluate('document.querySelector(".atlas-open").click()')
   await click('open')
   await wait('Boolean(document.querySelector("[data-profile=dialog][open] [name=timezone]"))')
   assert.ok(await evaluate('document.querySelector("[data-profile=dialog]").scrollWidth<=document.querySelector("[data-profile=dialog]").clientWidth'))
   console.log('PASS DST, stale flags preserved, fresh confirmation only, desktop and compact')
 })}finally{server.closeAllConnections();server.close()}
})
test('atlas_stream_gap',{timeout:30000},async()=>{
 const {edgeEnv,dist,uuid}=componentFixture()
 const cursors=[],posts=[]
 const attemptId=uuid(4),turnId=uuid(3)
 let done=false
 const frame=(eventSeq,event,body)=>'id: '+eventSeq+'\nevent: '+event+'\ndata: '+JSON.stringify({attemptId,eventSeq,...body})+'\n\n'
 const server=http.createServer(async(req,res)=>{
   const url=new URL(req.url,'http://127.0.0.1')
   if(req.method!=='GET')posts.push(req.method)
   const reply=obj=>{res.writeHead(200,{'content-type':'application/json','cache-control':'no-store'});res.end(JSON.stringify(obj))}
   if(url.pathname==='/api/v1/me')return reply({displayName:'Synthetic owner',settingsVersion:1})
   if(url.pathname==='/api/v1/settings')return reply({version:1,timezone:'UTC',locale:'vi-VN',defaultArea:null,autoMemoryEnabled:false,recallEnabled:false})
   if(url.pathname==='/api/v1/chat/messages')return reply({items:(done?['USER','ASSISTANT']:['USER']).map((role,i)=>({
     id:uuid(i+1),seq:i+1,turnId,role,text:i?'Đã xác nhận':'Synthetic',createdAt:'2026-03-08T07:00:00Z',
     attemptStatus:done?'COMPLETED':'RUNNING',attemptId,citations:[]
   })),nextCursor:null})
   if(url.pathname.endsWith('/events')){
     cursors.push(req.headers['last-event-id'])
     res.writeHead(200,{'content-type':'text/event-stream','cache-control':'no-store'})
     const delta=frame(2,'delta',{text:'Đang đọc'})
     if(cursors.length===1){
       res.write(frame(1,'start',{status:'RUNNING',capability:'BUFFERED_VALIDATED'}))
       const bytes=Buffer.from(delta),cut=bytes.indexOf('Đ')+1
       res.write(bytes.subarray(0,cut));await delay(40);res.write(bytes.subarray(cut));await delay(1000);return res.end()
     }
     done=true
     return res.end(delta+frame(4,'delta',{text:'MISSING_GAP'}))
   }
   if(url.pathname.endsWith(attemptId))return reply({attemptId,turnId,status:done?'COMPLETED':'RUNNING'})
   serveAsset(res,url,dist,'Asia/Ho_Chi_Minh vi-VN"><meta name="jelly-s4-account" content="server')
 })
 server.listen(0,'127.0.0.1');await once(server,'listening')
 try{await withEdge(server,edgeEnv,async({call,evaluate,wait,origin})=>{
   await call('Page.navigate',{url:origin+'/'})
   await wait('document.body.innerText.includes("Synthetic")')
   await delay(350)
   assert.equal(cursors.length,1,'attach observer to active attempt')
   await wait('document.body.innerText.includes("Đang đọc")')
   await wait('document.body.innerText.includes("Đã xác nhận")')
   assert.equal(await evaluate('/Đang đọc|MISSING_GAP/.test(document.body.innerText)'),false)
   assert.deepEqual(cursors,[undefined,'2']);assert.deepEqual(posts,[])
   console.log('PASS split UTF-8, visible provisional output, Last-Event-ID, duplicate and gap, committed reload without POST')
 })}finally{server.closeAllConnections();server.close()}
})
test('atlas_final_boundary',{timeout:30000},async()=>{
 const {edgeEnv,dist,uuid}=componentFixture()
 const attemptId=uuid(4)
 let deny,posts=0,connections=0
 const server=http.createServer((req,res)=>{
   const url=new URL(req.url,'http://127.0.0.1')
   if(req.method!=='GET')posts++
   const reply=(obj,status=200)=>{res.writeHead(status,{'content-type':'application/json','cache-control':'no-store'});res.end(JSON.stringify(obj))}
   if(url.pathname==='/api/v1/me')return reply({displayName:'Synthetic boundary',settingsVersion:1})
   if(url.pathname==='/api/v1/settings')return reply({version:1,timezone:'UTC',locale:'vi-VN',defaultArea:null,autoMemoryEnabled:false,recallEnabled:false})
   if(url.pathname==='/api/v1/chat/messages')return reply({items:[{id:uuid(1),seq:1,turnId:uuid(2),role:'USER',text:'Synthetic private row',createdAt:'2026-03-08T07:00:00Z',attemptStatus:'RUNNING',attemptId,citations:[]}],nextCursor:null})
   if(url.pathname.endsWith('/events')){
     connections++
     if(connections===1){
       res.writeHead(200,{'content-type':'text/event-stream','cache-control':'no-store'})
       res.write('id: 1\nevent: start\ndata: '+JSON.stringify({attemptId,eventSeq:1,status:'RUNNING',capability:'BUFFERED_VALIDATED'})+'\n\n')
       res.write('id: 2\nevent: delta\ndata: '+JSON.stringify({attemptId,eventSeq:2,text:'Synthetic provisional'})+'\n\n')
       deny=()=>res.end()
       return
     }
     return reply({code:'UNAUTHENTICATED'},401)
   }
   serveAsset(res,url,dist,'Asia/Ho_Chi_Minh vi-VN"><meta name="jelly-s4-account" content="server')
 })
 server.listen(0,'127.0.0.1');await once(server,'listening')
 try{await withEdge(server,edgeEnv,async({call,evaluate,wait,origin})=>{
   await call('Page.navigate',{url:origin+'/'})
   await wait('document.body.innerText.includes("Synthetic provisional")')
   await evaluate('document.querySelector("textarea").value="Synthetic private draft"')
   deny()
   await wait('!document.body.innerText.includes("Synthetic provisional")')
   await wait('Boolean(document.querySelector("input[name=username]"))')
   assert.equal(await evaluate('/Synthetic private|Synthetic provisional|Synthetic boundary/.test(document.body.textContent)||!!document.querySelector("textarea")'),false)
   assert.equal(connections,2);assert.equal(posts,0)
   console.log('PASS expiry during active read, no provisional output, draft, history, owner controls or mutation')
 })}finally{server.closeAllConnections();server.close()}
})
