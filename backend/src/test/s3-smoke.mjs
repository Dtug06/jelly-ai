// Ordinary HTTP/UI entry, actual backend and inspected disposable PostgreSQL; all action IDs from product responses.
import assert from 'node:assert/strict'
import {execFileSync,spawn} from 'node:child_process'
import {once} from 'node:events'
import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'
import {setTimeout as delay} from 'node:timers/promises'
import {applicationEnvironment} from './s1-03-fixture-safety.mjs'
import {memoryBrowser} from './s1-03-browser.mjs'

execFileSync('node',['src/test/s1-03-fixture-check.mjs'],{stdio:'inherit',windowsHide:true})
const db=/^jdbc:postgresql:\/\/127\.0\.0\.1:\d+\/(jelly_fixture[a-z0-9_]*)$/.exec(process.env.JELLY_TEST_DB_URL??'')
assert.ok(db);assert.equal(process.env.JELLY_TEST_CONTAINER,'jelly-s1-03-verify')
const inspected=JSON.parse(execFileSync('docker',['inspect',process.env.JELLY_TEST_CONTAINER],{encoding:'utf8',windowsHide:true}))[0],container=inspected.Id
assert.equal(inspected.Config.Labels['com.jellyai.fixture-id'],process.env.JELLY_TEST_FIXTURE_ID)
const base='http://127.0.0.1:18091',password='synthetic-'+crypto.randomUUID(),sensitive=new Set([password]),children=[]
const directory=fs.mkdtempSync(path.join(os.tmpdir(),'jelly-s3-')),registry=path.join(directory,'bindings.txt');fs.writeFileSync(registry,'')
const environment={...applicationEnvironment(process.env),DB_URL:process.env.JELLY_TEST_DB_URL+'?socketTimeout=3&connectTimeout=3',DB_USER:process.env.JELLY_TEST_DB_USER,DB_PASSWORD:process.env.JELLY_TEST_DB_PASSWORD,SERVER_PORT:'18091',SERVER_ADDRESS:'127.0.0.1',JELLY_S3_OFFLINE:'true',JELLY_MOCK_SCENARIO:'error',JELLY_MOCK_DELAY_MS:'0',JELLY_PRIVACY_JOURNAL:path.join(directory,'journal'),JELLY_PRIVACY_WATERMARK:path.join(directory,'head'),JELLY_MEMORY_MOCK_SCENARIO:'success',JELLY_OWNER_USERNAME:'synthetic-owner',JELLY_OWNER_DISPLAY_NAME:'Synthetic owner',JELLY_OWNER_PASSWORD:password}
const java=process.env.JAVA_HOME?path.join(process.env.JAVA_HOME,'bin/java'):'java'
function launch(args=[],memory=false,chatScenario='error'){const child=spawn(java,['-jar','target/jelly-ai-backend-0.0.1-SNAPSHOT.jar',...args],{env:{...environment,JELLY_MOCK_SCENARIO:chatScenario,SPRING_PROFILES_ACTIVE:memory?'local,synthetic-memory':'local'},stdio:['ignore','pipe','pipe'],windowsHide:true});child.diagnostics='';children.push(child);for(const stream of [child.stdout,child.stderr])stream.on('data',data=>{child.diagnostics+=data});return child}
async function ready(child){for(let i=0;i<240;i++){if(child.exitCode!==null||child.signalCode!==null)throw Error('Fixture backend exited before ready');try{if((await fetch(base+'/actuator/health')).ok)return}catch{}await delay(150)}throw Error('Fixture backend health timeout')}
async function stop(child){if(!child||child.exitCode!==null||child.signalCode!==null)return;const exit=once(child,'exit');child.kill();await exit}
let app,preview,browser
async function serveUI(){
 const {preview:serve}=await import('../../../frontend/node_modules/vite/dist/node/index.js');preview=await serve({root:'../frontend',configFile:false,envFile:false,preview:{host:'127.0.0.1',port:18123,strictPort:true,proxy:{'/api':base,'/actuator':base}}});browser=await memoryBrowser(process.env.JELLY_SMOKE_BROWSER,'http://127.0.0.1:18123',password)
}

async function until(label,expression,ms=16000){
 for(let t=0;t<ms;t+=200){if(await browser.evaluate('Boolean('+expression+')'))return;await delay(200)}
 throw Error('Missing UI state '+label)
}
try{
 const provision=launch(['provision-owner'],true)
 assert.equal((await once(provision,'exit'))[0],0,'local enrollment')
 app=launch([],true,'success')
 await ready(app)
 await serveUI()
 await browser.send('Synthetic bulletin')
 const link='document.querySelector("ol li:last-child a")'
 await until('committed citation',link)
 const inspect=async()=>{
  assert.equal(await browser.evaluate(link+'.href'),'https://news.example.test/')
  assert.equal(await browser.evaluate(link+'.rel'),'noreferrer noopener')
  assert.equal(await browser.evaluate('document.querySelector("ol li:last-child p").textContent'),'The exhibit opens at 09:00.')
 }
 await inspect()
 const last=await browser.evaluate("fetch('/api/v1/chat/messages?limit=20').then(r=>r.json()).then(p=>p.items.at(-1))")
 assert.equal(last.citations.length,1)
 assert.match(last.attemptId,/^[a-f0-9-]{36}$/)
 const path='/api/v1/chat/attempts/'+last.attemptId
 const get=()=>browser.evaluate(`fetch('${path}').then(async r=>({status:r.status,cache:r.headers.get('cache-control'),body:await r.json()}))`)
 const first=await get()
 assert.equal(first.status,200)
 assert.match(first.cache,/no-store/)
 assert.deepEqual(first.body.sources,last.citations)
 const cancel=csrf=>browser.evaluate(`(async()=>{
  const c=await fetch('/api/v1/csrf').then(r=>r.json())
  const r=await fetch('${path}/cancel',{method:'POST',headers:{'Content-Type':'application/json',...(${csrf}?{[c.headerName]:c.token}:{})},body:'{}'})
  return {status:r.status,cache:r.headers.get('cache-control'),body:r.ok?await r.json():null}
 })()`)
 assert.equal((await cancel(false)).status,403)
 assert.deepEqual(await cancel(true),first)
 await browser.evaluate("setTimeout(()=>location.reload(),30);true")
 await until('reload','performance.getEntriesByType("navigation")[0].type==="reload" && '+link)
 await inspect()
 assert.deepEqual(await get(),first)
 const control=name=>'document.querySelector("[data-memory='+name+']")'
 const click=async name=>{
  await until(name,control(name)+"?.matches(':enabled')")
  await browser.evaluate(control(name)+'.click()')
 }
 await click('source')
 await click('delete')
 await click('confirm')
 await until('verified purge',control('verified'))
 assert.equal((await get()).status,404)
 assert.equal((await cancel(true)).status,404)
 const remaining=execFileSync('docker',['exec','-e','PGOPTIONS=-c default_transaction_read_only=on',container,
  'psql','-XAt','-v','ON_ERROR_STOP=1','-U','postgres','-d',db[1],'-c','SELECT count(*) FROM published_source'],
  {encoding:'utf8',windowsHide:true})
 assert.equal(remaining.trim(),'0')
 await browser.evaluate("window.prePurge=true;setTimeout(()=>location.reload(),30);true")
 await until('purged history','!window.prePurge && document.querySelector("h2")?.textContent==="Dòng thời gian" && document.body.textContent.includes("Chưa có tin nhắn.")')
 assert.equal(await browser.evaluate('document.querySelectorAll("ol li a").length'),0)
 console.log('S3 delete, verified source purge and reload PASS')
 console.log('S3 actual mock Edge history, polling, reload, cancel, CSRF and no-store PASS')
}finally{
 await browser?.close();await preview?.close();for(const child of children)await stop(child)
 for(const child of children)for(const value of sensitive)assert.ok(!child.diagnostics.includes(value),'Fixture secret appeared in logs')
 for(const name of ['bindings.txt','journal','head'])try{fs.unlinkSync(path.join(directory,name))}catch{}
 try{fs.rmdirSync(directory)}catch{}
}
