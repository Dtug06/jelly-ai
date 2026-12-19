// Ordinary HTTP/UI entry, actual backend and inspected disposable PostgreSQL; no Memory write endpoint.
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
const sql=statement=>execFileSync('docker',['exec',container,'psql','-h','127.0.0.1','-U','postgres','-d',db[1],'-v','ON_ERROR_STOP=1','-Atc',statement],{encoding:'utf8',windowsHide:true}).trim()
const base='http://127.0.0.1:18091',password='synthetic-'+crypto.randomUUID(),sensitive=new Set([password]),children=[]
const directory=fs.mkdtempSync(path.join(os.tmpdir(),'jelly-s104-registry-')),registry=path.join(directory,'bindings.txt');fs.writeFileSync(registry,'')
const environment={...applicationEnvironment(process.env),DB_URL:process.env.JELLY_TEST_DB_URL+'?socketTimeout=3&connectTimeout=3',DB_USER:process.env.JELLY_TEST_DB_USER,DB_PASSWORD:process.env.JELLY_TEST_DB_PASSWORD,SERVER_PORT:'18091',JELLY_MOCK_SCENARIO:'error',JELLY_MOCK_DELAY_MS:'0',JELLY_MEMORY_FIXTURE_BINDINGS:'@'+registry,JELLY_MEMORY_MOCK_SCENARIO:'success',JELLY_OWNER_USERNAME:'synthetic-owner',JELLY_OWNER_DISPLAY_NAME:'Synthetic owner',JELLY_OWNER_PASSWORD:password}
const java=process.env.JAVA_HOME?path.join(process.env.JAVA_HOME,'bin/java'):'java'
function launch(args=[],memory=false,chatScenario='error'){const child=spawn(java,['-jar','target/jelly-ai-backend-0.0.1-SNAPSHOT.jar',...args],{env:{...environment,JELLY_MOCK_SCENARIO:chatScenario,SPRING_PROFILES_ACTIVE:memory?'local,synthetic-memory':'local'},stdio:['ignore','pipe','pipe'],windowsHide:true});child.diagnostics='';children.push(child);for(const stream of [child.stdout,child.stderr])stream.on('data',data=>{child.diagnostics+=data});return child}
async function ready(child){for(let i=0;i<240;i++){if(child.exitCode!==null||child.signalCode!==null)throw Error('Fixture backend exited before ready');try{if((await fetch(base+'/actuator/health')).ok)return}catch{}await delay(150)}throw Error('Fixture backend health timeout')}
async function stop(child){if(!child||child.exitCode!==null||child.signalCode!==null)return;const exit=once(child,'exit');child.kill();await exit}
async function wait(predicate,label,millis=45000){const deadline=Date.now()+millis;while(Date.now()<deadline){if(await predicate())return;await delay(200)}throw Error('S1-04 normal-entry timeout: '+label)}
function client(){let cookie,token;return {
 async request(route,{method='GET',body}={}){const response=await fetch(base+'/api/v1'+route,{method,headers:{...(cookie?{Cookie:cookie}:{}),...(token?{'X-CSRF-TOKEN':token}:{}),...(body?{'Content-Type':'application/json'}:{})},body:body&&JSON.stringify(body)});const set=response.headers.get('set-cookie');if(set){cookie=set.split(';')[0];sensitive.add(cookie)}return response},
 async csrf(){const response=await this.request('/csrf');assert.equal(response.status,200);token=(await response.json()).token;sensitive.add(token)},
 async login(username='synthetic-owner'){await this.csrf();assert.equal((await this.request('/auth/login',{method:'POST',body:{username,password}})).status,204);await this.csrf()}
}}
async function job(client,id){const response=await client.request('/memory-jobs/'+id);assert.equal(response.status,200);assert.match(response.headers.get('cache-control'),/no-store/);const value=await response.json();assert.deepEqual(Object.keys(value).sort(),['blockIds','jobId','outcome','reason','state']);return value}

let owner,app,browser,preview
const root=seq=>sql('SELECT id FROM evidence WHERE owner=\''+owner+'\' AND source_seq='+seq)
const attempt=seq=>sql('SELECT a.id FROM attempt a JOIN message m ON m.owner=a.owner AND m.turn_id=a.turn_id AND m.role=\'USER\' JOIN evidence e ON e.owner=m.owner AND e.message_id=m.id WHERE a.owner=\''+owner+'\' AND e.source_seq='+seq+' ORDER BY a.ordinal DESC LIMIT 1')
async function terminal(seq,state='COMPLETED'){await wait(()=>sql('SELECT status FROM attempt WHERE id=\''+attempt(seq)+'\'')===state,'source '+seq+' terminal '+state,20000);return attempt(seq)}
async function bridge(action,extra={}){
 const child=spawn('cmd.exe',['/d','/c','mvnw.cmd','-o','-q','-Dtest=S104FixtureBridgeTest','test'],{env:{...process.env,JELLY_S104_BRIDGE:process.env.JELLY_TEST_FIXTURE_ID,JELLY_S104_OWNER:owner,JELLY_S104_ACTION:action,...extra},stdio:['ignore','pipe','pipe'],windowsHide:true});let output='';for(const stream of [child.stdout,child.stderr])stream.on('data',data=>output+=data);const [code]=await once(child,'exit');if(code!==0){for(const value of sensitive)output=output.replaceAll(value,'[redacted]');console.error(output.slice(-8000));throw Error('S104 fixture bridge failed')};console.log(output.split(/\r?\n/).filter(line=>line.startsWith('S104 fixture bridge PASS')).join('\n'))
}
async function authenticated(){const c=client();await c.login();return c}
async function checkReadOnlySettings(browser,session){
 const before=sql("SELECT auto_enabled||'|'||recall_enabled||'|'||version||'|'||epoch FROM settings")
 const [auto,recall,version]=before.split('|')
 assert.equal((await client().request('/settings/memory')).status,401)
 const flags=await browser.memoryFlags()
 assert.equal(flags.status,200)
 assert.match(flags.cache,/no-store/)
 assert.deepEqual(flags.body,{autoEnabled:auto==='true',recallEnabled:recall==='true',version:Number(version)})

 for(const route of ['/settings/memory','/privacy/consents','/privacy/preview','/privacy/apply','/memories/remember']){
  for(const method of ['POST','PUT','PATCH','DELETE']){
   const response=await session.request(route,{method,body:{requestId:crypto.randomUUID()}})
   assert.ok([403,404,405].includes(response.status),method+' '+route+' returned '+response.status)
  }
 }
 assert.equal(sql("SELECT auto_enabled||'|'||recall_enabled||'|'||version||'|'||epoch FROM settings"),before)
 assert.equal(sql('SELECT count(*) FROM policy_receipt'),'0')
 console.log('S201 Edge flags and authenticated disabled mutation routes PASS')
}
async function response(c,id){const r=await c.request('/chat/attempts/'+id);assert.equal(r.status,200);const value=await r.json();assert.equal(value.status,'COMPLETED');return value.message.text}
function proof(id,expectedKinds,application){
 const digest=sql('SELECT envelope_digest FROM attempt_context_binding WHERE owner=\''+owner+'\' AND attempt_id=\''+id+'\'');const count=expectedKinds.length
 assert.equal(sql('SELECT recall_count FROM attempt_context_binding WHERE attempt_id=\''+id+'\''),String(count));assert.equal(sql('SELECT lineage_count FROM attempt_context_binding WHERE attempt_id=\''+id+'\''),String(count+1));assert.ok(application.diagnostics.includes('S104_MOCK count='+count+' kinds='+expectedKinds.join(',')+' handles='+expectedKinds.map((_,i)=>'R'+(i+1)).join(',')+' digest='+digest),'Actual typed mock receipt must match this admitted digest/kinds/count')
}
const A='The user reports preferring diagrams before code.',B='I prefer a short summary after examples.',Q='How should you explain code to me?'
try{
 const provision=launch(['provision-owner']);assert.equal((await once(provision,'exit'))[0],0);owner=sql('SELECT id FROM account');assert.match(owner,/^[0-9a-f-]{36}$/);sensitive.add(sql('SELECT credential_hash FROM account WHERE id=\''+owner+'\''))
 sql('UPDATE settings SET auto_enabled=true,epoch=epoch+1 WHERE owner=\''+owner+'\'');app=launch();await ready(app)
 const {preview:serve}=await import('../../../frontend/node_modules/vite/dist/node/index.js');preview=await serve({root:'../frontend',configFile:false,envFile:false,preview:{host:'127.0.0.1',port:18123,strictPort:true,proxy:{'/api':base,'/actuator':base}}});browser=await memoryBrowser(process.env.JELLY_SMOKE_BROWSER,'http://127.0.0.1:18123',password)
 // Both source bodies enter only through ordinary authenticated UI sends.
 await browser.send('I prefer diagrams before code.');await terminal(1,'FAILED');const a=root(1);await stop(app);fs.writeFileSync(registry,owner+':'+a+':preference');app=launch([],true);await ready(app);await wait(()=>sql('SELECT processing_outcome FROM evidence WHERE id=\''+a+'\'')==='PROCESSED','S1-03 block A');assert.equal(sql('SELECT count(*) FROM memory_block WHERE owner=\''+owner+'\''),'1')
 await browser.send(B);await terminal(2,'FAILED');const b=root(2);await stop(app)
 // Explicit test-only transitions: backend stopped; no startup config or public policy API grants recall.
 await bridge('certify',{JELLY_S104_REGISTRATIONS:a+':preference:RECENT_RECALL+DERIVED_RECALL,'+b+':summary:RECENT_RECALL'});await bridge('enable')
 app=launch([],true,'recall-proof');await ready(app);let c=await authenticated();await browser.send(Q);const pair=await terminal(3);assert.equal(await response(c,pair),'Mock recall: DERIVED_RECALL[R1]='+A+' | RECENT_RECALL[R2]='+B);proof(pair,['DERIVED_RECALL','RECENT_RECALL'],app)
 assert.equal(sql('SELECT count(*) FROM attempt_memory_root WHERE attempt_id=\''+pair+'\' AND source_id=\''+a+'\''),'1');assert.equal(sql('SELECT count(*) FROM attempt_evidence WHERE attempt_id=\''+pair+'\' AND evidence_id=\''+b+'\' AND use_purpose=\'RECENT_RECALL\''),'1')
 await checkReadOnlySettings(browser,c)
 const history=await(await c.request('/chat/messages?limit=50')).json();assert.ok(JSON.stringify(history).includes(A));assert.ok(JSON.stringify(history).includes(B));const blocks=sql('SELECT count(*) FROM memory_block'),calls=sql('SELECT count(*) FROM memory_call');await stop(app)
 // Paired proof survives another real JVM restart without new blocks or Memory calls.
 app=launch([],true,'recall-proof');await ready(app);assert.equal((await c.request('/chat/attempts/'+pair)).status,401);c=await authenticated();await browser.send('Cách giải thích mã');const again=await terminal(4);assert.equal(await response(c,again),'Mock recall: DERIVED_RECALL[R1]='+A+' | RECENT_RECALL[R2]='+B);proof(again,['DERIVED_RECALL','RECENT_RECALL'],app);assert.equal(sql('SELECT count(*) FROM memory_block'),blocks);assert.equal(sql('SELECT count(*) FROM memory_call'),calls);console.log('S1-04 Edge/JVM restart PASS: ordinary A/B sends, real S1-03 block, authenticated follow-ups, actual typed mock units/digest, exact durable lineage and committed history')
 await stop(app);await bridge('revoke',{JELLY_S104_SOURCE:b,JELLY_S104_PURPOSE:'RECENT_RECALL'});fs.writeFileSync(registry,owner+':'+a+':preference');app=launch([],true,'recall-proof');await ready(app);c=await authenticated();await browser.send(Q);const derivedOnly=await terminal(5);assert.equal(await response(c,derivedOnly),'Mock recall: DERIVED_RECALL[R1]='+A);proof(derivedOnly,['DERIVED_RECALL'],app);await stop(app)
 await bridge('revoke',{JELLY_S104_SOURCE:a,JELLY_S104_PURPOSE:'DERIVED_RECALL'});app=launch([],true,'recall-proof');await ready(app);c=await authenticated();await browser.send(Q);const recentOnly=await terminal(6);assert.equal(await response(c,recentOnly),'Mock recall: RECENT_RECALL[R1]=I prefer diagrams before code.');proof(recentOnly,['RECENT_RECALL'],app);console.log('S1-04 independent grant/restart PASS: each revoked lane stays denied after reload; the independently permitted lane survives; mock receives the actual remaining units');await stop(app)
 await bridge('disable');app=launch([],true,'recall-proof');await ready(app);c=await authenticated();await browser.send(Q);const off=await terminal(7);assert.equal(await response(c,off),'Mock recall: NONE.');proof(off,[],app);assert.ok(JSON.stringify(await(await c.request('/chat/messages?limit=50')).json()).includes(A));await stop(app)
 // An ordinary failed newest turn followed by manual retry remains CURRENT_INPUT-only even after recall is enabled.
 app=launch([],true,'error');await ready(app);await browser.send(Q);await terminal(8,'FAILED');const turn=sql('SELECT turn_id FROM attempt WHERE id=\''+attempt(8)+'\'');await stop(app);await bridge('enable');app=launch([],true,'recall-proof');await ready(app);c=await authenticated();const evidenceBefore=sql('SELECT count(*) FROM evidence');const retryResponse=await c.request('/chat/turns/'+turn+'/retry',{method:'POST',body:{retryRequestId:crypto.randomUUID()}});assert.equal(retryResponse.status,201);const retry=await retryResponse.json();await wait(()=>sql('SELECT status FROM attempt WHERE id=\''+retry.attemptId+'\'')==='COMPLETED','CURRENT_INPUT-only manual retry',20000);assert.equal(await response(c,retry.attemptId),'Mock recall: NONE.');proof(retry.attemptId,[],app);assert.equal(sql('SELECT count(*) FROM evidence'),evidenceBefore);assert.equal(sql('SELECT count(*) FROM attempt_evidence WHERE attempt_id=\''+retry.attemptId+'\''),'1');assert.equal(sql('SELECT count(*) FROM memory_call'),calls);console.log('S1-04 recall-off/retry PASS: mandatory input only, owner history retained, no re-ingest or new Memory call, CURRENT_INPUT-only retry after restart')
 // A real second authenticated principal has no recall grants or cross-owner lineage.
 const foreign=crypto.randomUUID();sql('INSERT INTO account(id,username,display_name,credential_hash,status) SELECT \''+foreign+'\',\'synthetic-foreign\',\'Synthetic foreign\',credential_hash,\'ACTIVE\' FROM account WHERE id=\''+owner+'\';INSERT INTO settings(owner,recall_enabled) VALUES (\''+foreign+'\',true);INSERT INTO timeline(id,owner,next_seq) VALUES (\''+crypto.randomUUID()+'\',\''+foreign+'\',1)');const outsider=client();await outsider.login('synthetic-foreign');assert.equal((await outsider.request('/chat/attempts/'+pair)).status,404);const foreignResponse=await outsider.request('/chat/turns',{method:'POST',body:{clientMessageId:crypto.randomUUID(),text:Q}});assert.equal(foreignResponse.status,201);const foreignAttempt=(await foreignResponse.json()).attemptId;await wait(()=>sql('SELECT status FROM attempt WHERE id=\''+foreignAttempt+'\'')==='COMPLETED','foreign mandatory-only mock',20000);assert.equal(await response(outsider,foreignAttempt),'Mock recall: NONE.');assert.equal(sql('SELECT recall_count FROM attempt_context_binding WHERE owner=\''+foreign+'\''),'0');assert.equal(sql('SELECT count(*) FROM attempt_memory_root WHERE owner=\''+foreign+'\''),'0');console.log('S1-04 foreign-principal PASS: owner attempt 404, zero recalled lineage, actual mandatory-only mock response')
}catch(error){if(app){let diagnostic=app.diagnostics;for(const value of sensitive)diagnostic=diagnostic.replaceAll(value,'[redacted]');console.error(diagnostic.slice(-10000))}throw error}
finally{await browser?.close();await preview?.close();for(const child of children)await stop(child);for(const child of children)for(const value of sensitive)assert.ok(!child.diagnostics.includes(value),'Fixture secret appeared in backend logs');try{fs.unlinkSync(registry);fs.rmdirSync(directory)}catch{}}
