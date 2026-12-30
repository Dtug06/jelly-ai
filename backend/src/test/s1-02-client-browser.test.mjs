import test from 'node:test'
import assert from 'node:assert/strict'
import http from 'node:http'
import net from 'node:net'
import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { setTimeout as delay } from 'node:timers/promises'

// Component boundary fixture only: no real session, backend or PostgreSQL proof.
test('synthetic HTTP-backed browser renders send, committed polling, reload, cancel and manual retry', { timeout: 40000 }, async()=>{
 const dist=path.resolve('frontend/dist'),items=[];let active=null,mode='complete',turn=0,seq=22,polls=0,posts=0,readFailures=2;const pollTimes=[],accepted=new Map();let uncertainFirst=true,expired=false,cancellations=0
 const uuid=n=>'00000000-0000-4000-8000-'+String(n).padStart(12,'0')
 for(let n=1;n<=22;n++)items.push({id:uuid(5000+n),turnId:uuid(1000+Math.ceil(n/2)),seq:n,role:n%2?'USER':'ASSISTANT',text:'Older fixture '+n,createdAt:'2026-12-16T11:00:00Z',attemptId:uuid(2000+Math.ceil(n/2)),attemptStatus:'COMPLETED',citations:[]})
 let olderReads=0,releaseRead,failHistory=false,rejectedId
 const server=http.createServer(async(req,res)=>{
  const reply=(value,status=200)=>{res.writeHead(status,{'content-type':'application/json','cache-control':'no-store'});res.end(JSON.stringify(value))}
  const url=new URL(req.url,'http://fixture')
  if(url.pathname==='/actuator/health')return reply({status:'UP'})
  if(expired&&url.pathname.startsWith('/api/v1/')&&url.pathname!=='/api/v1/csrf')return reply({code:'UNAUTHENTICATED',message:'Authentication required',requestId:'synthetic-request',retryable:false},401)
  if(url.pathname==='/api/v1/me')return reply({displayName:'Synthetic owner',settingsVersion:1})
  if(url.pathname==='/api/v1/csrf')return reply({headerName:'X-CSRF-TOKEN',token:'synthetic-component-token'})
  if(url.pathname==='/api/v1/chat/messages'){
   if(failHistory){failHistory=false;return reply({code:'SERVICE_UNAVAILABLE'},503)}
   if(url.searchParams.has('before')){assert.equal(url.searchParams.get('before'),'synthetic+cursor/older=');olderReads++;return reply({items:items.slice(0,-20),nextCursor:null})}
   return reply({items:items.slice(-20),nextCursor:items.length>20?'synthetic+cursor/older=':null})
  }
  const snapshot=()=>({attemptId:active.attemptId,turnId:active.turnId,status:active.status,message:active.message??null,error:null,sources:[]})
  if(req.method==='POST'){
   assert.equal(req.headers['x-csrf-token'],'synthetic-component-token')
   let raw='';for await(const data of req)raw+=data
   const body=raw?JSON.parse(raw):{}
   if(url.pathname==='/api/v1/chat/turns'){
    if(body.text==='   '){
     rejectedId=body.clientMessageId
     return reply({code:'INVALID_INPUT',message:'Invalid input',requestId:uuid(998),retryable:false},422)
    }
    assert.notEqual(body.clientMessageId,rejectedId)
    posts++
    const previous=accepted.get(body.clientMessageId)
    if(posts===2){
     assert.ok(previous,"Truncated success must replay the accepted clientMessageId")
     assert.equal(body.text,items.find(i=>i.id===previous.userMessageId).text)
    }
    const receipt=a=>({turnId:a.turnId,userMessageId:a.userMessageId,attemptId:a.attemptId,status:a.status,statusUrl:'/api/v1/chat/attempts/'+a.attemptId})
    if(previous)return reply(receipt(previous),200)
    turn++;polls=0;active={attemptId:uuid(100+turn),turnId:uuid(turn),status:'QUEUED',userMessageId:uuid(200+turn)}
    items.push({id:active.userMessageId,turnId:active.turnId,seq:++seq,role:'USER',text:body.text,createdAt:'2026-12-16T12:00:00Z',attemptId:active.attemptId,attemptStatus:'QUEUED',citations:[]})
    accepted.set(body.clientMessageId,active)
    if(uncertainFirst){
     uncertainFirst=false
     // Flush headers before truncation: a bare socket reset can trigger Chromium's transport retry.
     res.writeHead(201,{'content-type':'application/json','content-length':'999'});res.flushHeaders();res.write('{"');setTimeout(()=>res.destroy(),25);return
    }
    return reply(receipt(active),201)
   }
   if(url.pathname.endsWith('/cancel')){cancellations++;active.status='CANCELLED';items.find(i=>i.turnId===active.turnId&&i.role==='USER').attemptStatus='CANCELLED';return reply(snapshot())}
   if(url.pathname.endsWith('/retry')){
    mode='complete';polls=0;active={...active,attemptId:uuid(300+turn),status:'QUEUED'}
    Object.assign(items.find(i=>i.turnId===active.turnId&&i.role==='USER'),{attemptId:active.attemptId,attemptStatus:'QUEUED'})
    return reply({...active,statusUrl:'/api/v1/chat/attempts/'+active.attemptId},201)
   }
  }
  if(url.pathname.startsWith('/api/v1/chat/attempts/')){
   polls++;pollTimes.push(Date.now())
   if(mode==='hold'&&turn===2&&polls===1){
    const stale=snapshot()
    await new Promise(resolve=>{releaseRead=resolve})
    return reply(stale)
   }
   if(readFailures>0){readFailures--;return reply({code:'SERVICE_UNAVAILABLE'},503)}
   if(mode==='complete'&&polls>=2&&active.status==='QUEUED'){
    active.status='COMPLETED';active.message={id:uuid(400+turn),text:'Phản hồi mock '+turn,createdAt:'2026-12-16T12:00:01Z'}
    items.find(i=>i.turnId===active.turnId&&i.role==='USER').attemptStatus='COMPLETED'
    items.push({...active.message,turnId:active.turnId,seq:++seq,role:'ASSISTANT',attemptId:active.attemptId,attemptStatus:'COMPLETED',citations:[]})
   }
   return reply(snapshot())
  }
  if(url.pathname.startsWith('/api/'))return reply({code:'NOT_FOUND'},404)
  const file=path.resolve(dist,'.'+(url.pathname==='/'?'/index.html':url.pathname))
  if(!file.startsWith(dist+path.sep)||!fs.existsSync(file)){res.writeHead(404);return res.end()}
  res.setHeader('content-type',file.endsWith('.js')?'text/javascript':file.endsWith('.html')?'text/html':'text/css');res.end(fs.readFileSync(file))
 })
 server.listen(0,'127.0.0.1');await once(server,'listening')
 const portProbe=net.createServer();portProbe.listen(0,'127.0.0.1');await once(portProbe,'listening');const debugPort=portProbe.address().port;await new Promise(resolve=>portProbe.close(resolve))
 const profile=fs.mkdtempSync(path.join(os.tmpdir(),'jelly-s102-component-'))
 const browser=spawn('C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',['--headless=new','--disable-gpu','--no-first-run','--disable-background-networking','--disable-component-update','--disable-sync','--no-default-browser-check','--host-resolver-rules=MAP * ~NOTFOUND, EXCLUDE 127.0.0.1, EXCLUDE localhost','--remote-debugging-port='+debugPort,'--user-data-dir='+profile,'about:blank'],{stdio:'ignore',windowsHide:true});let socket
 try{
  let target;for(let i=0;i<60&&!target;i++){try{target=(await(await fetch('http://127.0.0.1:'+debugPort+'/json/list')).json()).find(p=>p.type==='page'&&p.url==='about:blank')}catch{/* browser starting */}if(!target)await delay(100)}
  assert.ok(target,'Dedicated browser started');socket=new WebSocket(target.webSocketDebuggerUrl);await once(socket,'open');let id=0
  const call=(method,params={})=>{const request=++id;return new Promise((resolve,reject)=>{const timer=setTimeout(()=>reject(Error('CDP timeout '+method)),method==='Page.navigate'?10000:5000);function receive(event){const r=JSON.parse(event.data);if(r.id!==request)return;clearTimeout(timer);socket.removeEventListener('message',receive);if(r.error)reject(Error(method));else resolve(r.result)}socket.addEventListener('message',receive);socket.send(JSON.stringify({id:request,method,params}))})}
  const evaluate=async expression=>(await call('Runtime.evaluate',{expression,returnByValue:true})).result?.value
  const wait=async expression=>{for(let i=0;i<100;i++){if(await evaluate(expression))return;await delay(100)}assert.fail('Expected browser state: '+expression)}
  await call('Page.navigate',{url:'http://127.0.0.1:'+server.address().port})
  await wait('document.querySelector("h2")?.textContent === "Dòng thời gian"')
  assert.equal(await evaluate('Boolean(document.querySelector("textarea[name=text]"))'),true,'Conversation composer must be rendered after authenticated owner load')
  const send=async text=>{await evaluate(`document.querySelector('textarea[name=text]').value=${JSON.stringify(text)};document.querySelector('form[aria-label="Gửi tin nhắn"]').requestSubmit()`)}
  await send('  synthetic first\n')
  await wait('[...document.querySelectorAll("button")].some(b=>b.textContent==="Xác nhận lại thao tác"&&!b.disabled)')
  assert.equal(posts,1,'Uncertain send is not automatically repeated')
  await evaluate('[...document.querySelectorAll("button")].find(b=>b.textContent==="Xác nhận lại thao tác").click()')
  await wait('document.body.textContent.includes("Phản hồi mock 1")')
  assert.equal(items.find(i=>i.id===uuid(201)).text,'  synthetic first\n');assert.equal(posts,2)
  assert.ok(pollTimes[1]-pollTimes[0]>=1700,'First transient GET retry backs off2s');assert.ok(pollTimes[2]-pollTimes[1]>=3700,'Second transient GET retry backs off4s')
  await call('Page.reload');await wait('document.body.textContent.includes("Phản hồi mock 1")');assert.equal(posts,2,'Reload observes only')
  mode='hold';await send('synthetic cancelled');await wait('[...document.querySelectorAll("button")].some(b=>b.textContent==="Hủy phản hồi")')
  assert.equal(await evaluate('document.body.textContent.includes("Phản hồi mock 2")'),false,'No partial assistant text')
  const background=await call('Target.createTarget',{url:'about:blank'})
  await call('Target.activateTarget',{targetId:background.targetId})
  await wait('document.hidden === true')
  await delay(150);const hiddenPolls=polls;await delay(1200);assert.equal(polls,hiddenPolls,'Hidden tab does not observe attempts')
  await call('Target.activateTarget',{targetId:target.id});await wait('document.hidden === false')
  for(let i=0;i<20&&polls===hiddenPolls;i++)await delay(100)
  assert.ok(polls>hiddenPolls,'Visible tab immediately resumes GET observation')
  const beforeToggle=polls
  assert.equal(typeof releaseRead,'function')
  await call('Target.activateTarget',{targetId:background.targetId})
  await wait('document.hidden === true')
  await call('Target.activateTarget',{targetId:target.id})
  await wait('document.hidden === false')
  await delay(250)
  assert.equal(polls,beforeToggle,'Visibility change must not overlap outstanding GET')
  await call('Target.closeTarget',{targetId:background.targetId})
  await evaluate('[...document.querySelectorAll("button")].find(b=>b.textContent==="Hủy phản hồi").click()')
  await wait('[...document.querySelectorAll("button")].some(b=>b.textContent==="Thử lại lượt")')
  releaseRead()
  await delay(1100)
  assert.equal(polls,beforeToggle,'Stale response must not restart polling after terminal cancel')
  await evaluate('[...document.querySelectorAll("button")].find(b=>b.textContent==="Thử lại lượt").click()')
  await wait('document.body.textContent.includes("Phản hồi mock 2")');assert.equal(items.filter(i=>i.role==='USER').length,13,'Retry does not create another user input');assert.equal(posts,3)
  await evaluate('[...document.querySelectorAll("button")].find(b=>b.textContent==="Tin nhắn trước").click()')
  await wait('document.querySelector("ol li")?.textContent.includes("Older fixture 1")')
  assert.equal(olderReads,1,'Opaque before cursor is sent once and decoded exactly by the fixture')
  assert.equal(await evaluate('document.querySelectorAll("ol li").length'),items.length,'Older page merges without duplicate IDs')
  await send('   ')
  await wait('Boolean(document.querySelector("[role=alert]"))')
  assert.equal(await evaluate('document.querySelector("textarea").disabled'),false,'422 keeps composer editable')
  assert.equal(await evaluate('document.querySelector("textarea").value.length'),3)
  failHistory=true
  mode='hold';await send('synthetic session expiry');
  await wait('document.querySelector("[role=alert]")?.textContent.includes("lịch sử")')
  assert.equal(await evaluate('document.body.textContent.includes("Xác nhận lại thao tác")'),false);await wait('[...document.querySelectorAll("button")].some(b=>b.textContent==="Hủy phản hồi")')
  expired=true;await wait('Boolean(document.querySelector("input[name=username]"))')
  assert.equal(cancellations,1,'Session expiry/unmount does not implicitly cancel generation')
 }finally{socket?.close();if(browser.exitCode===null)browser.kill();server.closeAllConnections();await new Promise(resolve=>server.close(resolve))}
})
