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
const directory=fs.mkdtempSync(path.join(os.tmpdir(),'jelly-s206-')),registry=path.join(directory,'bindings.txt');fs.writeFileSync(registry,'')
const environment={...applicationEnvironment(process.env),DB_URL:process.env.JELLY_TEST_DB_URL+'?socketTimeout=3&connectTimeout=3',DB_USER:process.env.JELLY_TEST_DB_USER,DB_PASSWORD:process.env.JELLY_TEST_DB_PASSWORD,SERVER_PORT:'18091',JELLY_MOCK_SCENARIO:'error',JELLY_MOCK_DELAY_MS:'0',JELLY_PRIVACY_JOURNAL:path.join(directory,'journal'),JELLY_PRIVACY_WATERMARK:path.join(directory,'head'),JELLY_MEMORY_MOCK_SCENARIO:'success',JELLY_OWNER_USERNAME:'synthetic-owner',JELLY_OWNER_DISPLAY_NAME:'Synthetic owner',JELLY_OWNER_PASSWORD:password}
const java=process.env.JAVA_HOME?path.join(process.env.JAVA_HOME,'bin/java'):'java'
function launch(args=[],memory=false,chatScenario='error'){const child=spawn(java,['-jar','target/jelly-ai-backend-0.0.1-SNAPSHOT.jar',...args],{env:{...environment,JELLY_MOCK_SCENARIO:chatScenario,SPRING_PROFILES_ACTIVE:memory?'local,synthetic-memory':'local'},stdio:['ignore','pipe','pipe'],windowsHide:true});child.diagnostics='';children.push(child);for(const stream of [child.stdout,child.stderr])stream.on('data',data=>{child.diagnostics+=data});return child}
async function ready(child){for(let i=0;i<240;i++){if(child.exitCode!==null||child.signalCode!==null)throw Error('Fixture backend exited before ready');try{if((await fetch(base+'/actuator/health')).ok)return}catch{}await delay(150)}throw Error('Fixture backend health timeout')}
async function stop(child){if(!child||child.exitCode!==null||child.signalCode!==null)return;const exit=once(child,'exit');child.kill();await exit}
let app,preview,browser
async function serveUI(){
 const {preview:serve}=await import('../../../frontend/node_modules/vite/dist/node/index.js');preview=await serve({root:'../frontend',configFile:false,envFile:false,preview:{host:'127.0.0.1',port:18123,strictPort:true,proxy:{'/api':base,'/actuator':base}}});browser=await memoryBrowser(process.env.JELLY_SMOKE_BROWSER,'http://127.0.0.1:18123',password)
}

const orchid='[S201] My fictional Orchid health marker is amber.'
const question='[S201] What are my fictional Orchid details?'
const ordinary='I prefer diagrams before code.'
const query='How should you explain code to me?'
const selector=key=>'[data-memory="'+key+'"]'
async function until(label,expression,ms=16000){
 for(let t=0;t<ms;t+=200){if(await browser.evaluate('Boolean('+expression+')'))return;await delay(200)}
 throw Error('Missing UI state '+label)
}
const node=key=>'document.querySelector('+JSON.stringify(selector(key))+')'
async function click(key){
 await until(key,node(key)+"?.matches(':enabled')")
 await browser.evaluate(node(key)+'.click()')
}
async function source(text){
 const row='[...document.querySelectorAll("ol li")].reverse().find(x=>x.querySelector("p")?.textContent==='+JSON.stringify(text)+')'
 const button=row+'?.querySelector('+JSON.stringify(selector('source'))+')'
 await until('History source',button+'?.disabled===false')
 await browser.evaluate(button+'.click()')
 await until('selected source',node('selected'))
}
const expected=new Map()
const product=path=>browser.evaluate("fetch('/api/v1/"+path+"',{cache:'no-store'}).then(r=>{if(!r.ok)throw Error();return r.json()})")
async function message(text){
 const items=(await product('chat/messages?limit=20')).items
 return items.reverse().find(m=>m.role==='USER'&&m.text===text).id
}
async function root(text){
 return (await product('chat/messages/'+await message(text)+'/memory-source')).sourceRef
}
async function rememberBinding(text,key){
 const ref=await root(text)
 const matches=[]
 for(const row of (await product('memories')).items){
   const doc=await product('memories/'+row.id)
   matches.push(...doc.blocks.filter(b=>b.sourceRefs.some(r=>r.sourceRef===ref)))
 }
 assert.equal(matches.length,1)
 const b=matches[0]
 assert.deepEqual(b.sourceRefs.map(r=>r.sourceRef),[ref])
 expected.set(key,{block:b.id,version:b.version,root:ref,roots:[ref]})
}
async function admission(text,count,digest){
 const id=await message(text)
 assert.match(id,/^[0-9a-f-]{36}$/)
 const sql=`SELECT jsonb_build_object('digest',c.envelope_digest,'count',c.recall_count,
 'direct',coalesce((SELECT jsonb_agg(jsonb_build_object('block',r.block_id,'root',r.source_id,
 'version',r.admitted_metadata->'blockVersion','roots',r.admitted_metadata->'roots'))
 FROM attempt_memory_root r WHERE r.owner=a.owner AND r.attempt_id=a.id),'[]'::jsonb))
 FROM message m JOIN attempt a ON a.owner=m.owner AND a.turn_id=m.turn_id
 JOIN attempt_context_binding c ON c.owner=a.owner AND c.attempt_id=a.id
 WHERE m.id='${id}' AND m.role='USER' AND a.status='COMPLETED'`
 const row=JSON.parse(execFileSync('docker',['exec','-e','PGOPTIONS=-c default_transaction_read_only=on',container,'psql','-XAt','-v','ON_ERROR_STOP=1','-U','postgres','-d',db[1],'-c',sql],{encoding:'utf8',windowsHide:true}))
 assert.equal(row.digest,digest)
 assert.equal(row.count,count)
 assert.deepEqual(row.direct,count?[expected.get(text)]:[])
 console.log('S206 admission '+JSON.stringify(row))
}
async function ask(text,count){
 const offset=app.diagnostics.length
 await browser.send(text)
 await until('mock answer','[...document.querySelectorAll("ol li p")].at(-1)?.textContent.startsWith("Mock recall:")')
 const last=await browser.evaluate('[...document.querySelectorAll("ol li p")].at(-1).textContent')
 if(count===0)assert.equal(last,'Mock recall: NONE.')
 else assert.equal(last,'Mock recall: DERIVED_RECALL[R1]='+ (text===question?'Fictional Orchid health marker: amber.':'The user reports preferring diagrams before code.'))
 const receipt=app.diagnostics.slice(offset).match(/S104_MOCK count=\d+ kinds=[A-Z_,]* handles=[A-Z0-9,]* digest=[a-f0-9]{64}/)
 assert.ok(receipt?.[0].startsWith('S104_MOCK count='+count+' kinds='+(count?'DERIVED_RECALL ': ' ')))
 await admission(text,count,receipt[0].split('digest=')[1])
 console.log('S206 '+receipt[0])
}
async function apply(key){
 await click(key);await click('confirm')
 await until('effective',node('effective'))
}
async function remember(){
 await click('remember')
 await until('pending',node('pending'))
 await until('saved',node('saved'),60000)
}
async function detail(){
 await click('library')
 await click('document')
}
try{
 const provision=launch(['provision-owner'],true);assert.equal((await once(provision,'exit'))[0],0,'local enrollment')
 app=launch([],true,'recall-proof');await ready(app);await serveUI()
 await ask(ordinary,0);const first=await root(ordinary);await source(ordinary);await click('remember')
 await until('pending',node('pending'));await click('recall')
 for(let n=0;n<48;n++){
   await click('library')
   await until('jobs loaded','document.querySelector("details")')
   if(await browser.evaluate('[...document.querySelectorAll("details button")].some(b=>b.textContent.includes("STALE_AUTHORITY"))'))break
   await delay(1000)
 }
 await until('stale job','[...document.querySelectorAll("details button")].some(b=>b.textContent.includes("STALE_AUTHORITY"))')
 await browser.evaluate('[...document.querySelectorAll("details button")].find(b=>b.textContent.includes("STALE_AUTHORITY")).click()')
 await until('terminal re-share guidance',node('reshare'))
 await source(ordinary)
 assert.equal(await browser.evaluate('Boolean('+node('remember')+')'),false)
 const staleRef=await product('chat/messages/'+await message(ordinary)+'/memory-source')
 assert.equal(staleRef.sourceRef,first)
 const staleInput={kind:'RECENT_SOURCE',sourceRef:first,expectedRevision:staleRef.revision}
 const rejected=await browser.evaluate(`fetch('/api/v1/csrf').then(r=>r.json()).then(csrf=>fetch('/api/v1/memories/remember',{method:'POST',headers:{[csrf.headerName]:csrf.token,'Content-Type':'application/json'},body:JSON.stringify({requestId:crypto.randomUUID(),input:${JSON.stringify(staleInput)}})})).then(r=>r.status)`)
 assert.equal(rejected,409)
 const terminal=(await product('memory-jobs')).filter(j=>j.reason==='STALE_AUTHORITY')
 assert.equal(terminal.length,1);assert.equal(terminal[0].outcome,'SKIP');assert.deepEqual(terminal[0].blockIds,[])
 await click('recall')
 await until('recall disabled',node('recall')+".matches(':enabled') && "+node('recall')+".getAttribute('aria-pressed')==='false'")
 console.log('S206 terminal stale skipped with guidance, original unavailable PASS')
 await ask(orchid,0)
 await source(orchid);await click('grant');await click('recall')
 await remember();await rememberBinding(orchid,question)
 await ask(question,0)
 await detail();await apply('allow')
 await ask(question,1)
 await detail();await apply('withdraw')
 await ask(question,0)
 await detail();await apply('allow')
 await ask(question,1)
 console.log('S206 desktop authenticated history / consent / pending / saved / Allow / Withdraw PASS')
 await browser.narrow()
 await ask(ordinary,0);await source(ordinary);assert.notEqual(first,await root(ordinary));await remember();await rememberBinding(ordinary,query)
 await click('allow');await click('confirm');await until('effective',node('effective'))
 await ask(query,1)
 await source(orchid);await apply('revoke')
 await ask(question,0)
 await source(orchid);await click('grant');await until('consent',node('granted'))
 await stop(app);app=launch([],true,'recall-proof');await ready(app)
 await ask(question,0);await ask(query,1)
 console.log('S206 narrow revoke / regrant / JVM restart / unaffected sibling PASS')
 await detail();await apply('remove')
 await ask(query,0)
 await source(ordinary);await apply('forget')
 await ask(query,0)
 await source(ordinary);await apply('delete')
 await until('verified purge',node('verified'))
 await ask(query,0)
 const remaining=(await product('chat/messages?limit=50')).items.filter(m=>m.role==='USER'&&m.text===ordinary)
 assert.equal(remaining.length,1)
 assert.equal((await product('chat/messages/'+remaining[0].id+'/memory-source')).sourceRef,first)
 assert.equal(await browser.evaluate('document.documentElement.scrollWidth<=window.innerWidth+1'),true)
 console.log('S206 narrow Remove / Forget / Delete / verified purge / reload PASS')
}finally{
 await browser?.close();await preview?.close();for(const child of children)await stop(child)
 for(const child of children)for(const value of sensitive)assert.ok(!child.diagnostics.includes(value),'Fixture secret appeared in logs')
 for(const name of ['bindings.txt','journal','head'])try{fs.unlinkSync(path.join(directory,name))}catch{}
 try{fs.rmdirSync(directory)}catch{}
}
