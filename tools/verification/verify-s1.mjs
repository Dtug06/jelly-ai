import fs from 'node:fs'
import path from 'node:path'
import os from 'node:os'
import crypto from 'node:crypto'
import {execFileSync, spawnSync} from 'node:child_process'
const root=process.cwd()
const manifestPath='docs/verification/S1-01_SOURCE_MANIFEST.json'
const resultPath='docs/verification/S1-01_FINAL_VERIFICATION.json'
const excluded=[manifestPath,resultPath]
const hash=b=>crypto.createHash('sha256').update(b).digest('hex')
const git=args=>execFileSync('git',args,{cwd:root,env:{...process.env,GIT_OPTIONAL_LOCKS:'0'},maxBuffer:8e6}).toString('utf8').trim()
const candidates=()=>git(['ls-files','--cached','--others','--exclude-standard','-z']).split('\0').filter(f=>f&&!excluded.includes(f)).sort()
const files=candidates().map(file=>({path:file,sha256:hash(fs.readFileSync(file))}))
const fingerprint=()=>hash(Buffer.from(files.map(f=>f.path+'\0'+f.sha256+'\n').join('')))
const manifest={schema:1,phase:process.env.JELLY_VERIFY_PHASE ?? 'F5_FINAL',createdUtc:new Date().toISOString(),branch:git(['branch','--show-current']),head:git(['rev-parse','HEAD']),main:git(['rev-parse','main']),originMain:git(['rev-parse','origin/main']),divergence:git(['rev-list','--left-right','--count','main...origin/main']),scope:'Raw byte SHA-256 for all tracked/nonignored candidate files; generated verification metadata excluded to avoid recursive hashes.',excludedGeneratedMetadata:excluded,sourceFingerprint:fingerprint(),fileCount:files.length,files}
fs.writeFileSync(manifestPath,JSON.stringify(manifest,null,2)+'\n')
const manifestHash=hash(fs.readFileSync(manifestPath))
const results={schema:1,phase:manifest.phase,status:'RUNNING',startedUtc:new Date().toISOString(),branch:manifest.branch,head:manifest.head,main:manifest.main,originMain:manifest.originMain,divergence:manifest.divergence,sourceFingerprint:manifest.sourceFingerprint,sourceManifestSha256:manifestHash,commands:[],note:'Source hashes checked before/after each command. Manifest and this results file are generated metadata, not application inputs. No source edits after freeze. Product tests use synthetic data only.'}
const save=()=>fs.writeFileSync(resultPath,JSON.stringify(results,null,2)+'\n')
function check(){
 if(JSON.stringify(candidates())!==JSON.stringify(files.map(f=>f.path))) throw Error('Source inventory changed')
 for(const f of files) if(hash(fs.readFileSync(f.path))!==f.sha256) throw Error('Source content changed: '+f.path)
 if(git(['rev-parse','HEAD'])!==manifest.head||git(['diff','--cached','--name-only'])) throw Error('Git identity/index changed')
 if(hash(fs.readFileSync(manifestPath))!==manifestHash) throw Error('Manifest changed')
}
function run(command,cwd=root){
 check()
 const startedUtc=new Date().toISOString()
 const invocation=spawnSync(process.env.JELLY_VERIFY_PWSH,['-NoProfile','-Command',command],{cwd,env:process.env,encoding:'utf8',maxBuffer:8e6,windowsHide:true})
 const output=((invocation.stdout??'')+(invocation.stderr??'')).replace(/\x1b\[[0-9;]*m/g,'')
 const record={command,cwd:path.relative(root,cwd)||'.',startedUtc,finishedUtc:new Date().toISOString(),exitCode:invocation.status,output}
 check();record.sourceSnapshotUnchanged=true
 results.commands.push(record);save()
 record.classification=command.includes('provider-probe')?'EXECUTED PASS with SIMULATED reliability fixtures':invocation.status===0?'EXECUTED PASS':'EXECUTED FAIL';save();console.log(`${invocation.status===0?'PASS':'FAIL'} ${command}`)
 if(invocation.status!==0) throw Error('Verification failed; inspect result JSON: '+command)
}
try{
 save()
 run('.\\mvnw.cmd -o -q verify',path.join(root,'backend'))
 results.backendJarSha256=hash(fs.readFileSync('backend/target/jelly-ai-backend-0.0.1-SNAPSHOT.jar'));save()
 run('node --test backend/src/test/fixture-safety.test.mjs')
 run('npm run typecheck',path.join(root,'frontend'))
 run('npm run lint',path.join(root,'frontend'))
 run('npm run build',path.join(root,'frontend'))
 run('node --test tools/provider-probe/*.test.mjs')
 run(".\\src\\test\\run-s1-01-acceptance.ps1 -BackendPort 8080 -Frontend http://127.0.0.1:5178 -Browser 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe'",path.join(root,'backend'))
 run('node tools/verification/check-s1-docs.mjs')
 run('git -c core.safecrlf=false diff --check')
 run('git rev-parse HEAD main origin/main; git rev-list --left-right --count main...origin/main; git diff --cached --name-only')
 if(git(['rev-list','--left-right','--count','main...origin/main'])!=='0\t0') throw Error('Main divergence; no rebase or overwrite allowed')
 // Scan complete source candidate set, generated metadata so far, and built frontend.
 const scanRoot=fs.mkdtempSync(path.join(os.tmpdir(),'jelly-correction-scan-'))
 for(const file of [...files.map(f=>f.path),...excluded]){
  const dest=path.join(scanRoot,file);fs.mkdirSync(path.dirname(dest),{recursive:true});fs.copyFileSync(file,dest)
 }
 fs.cpSync('frontend/dist',path.join(scanRoot,'frontend-bundle'),{recursive:true})
 const count=dir=>fs.readdirSync(dir,{withFileTypes:true}).reduce((n,e)=>n+(e.isDirectory()?count(path.join(dir,e.name)):1),0)
 results.secretScanFileCount=count(scanRoot);save()
 run(`docker run --rm --network none --mount 'type=bind,source=${scanRoot},target=/scan,readonly' zricethezav/gitleaks:v8.30.0 dir /scan --redact=100 --no-banner`)
 check()
 if(hash(fs.readFileSync('backend/target/jelly-ai-backend-0.0.1-SNAPSHOT.jar'))!==results.backendJarSha256) throw Error('Tested jar changed')
 results.frontendArtifacts=fs.readdirSync('frontend/dist/assets').map(name=>({path:'frontend/dist/assets/'+name,sha256:hash(fs.readFileSync('frontend/dist/assets/'+name))}))
 results.changedFileCounts={tracked:git(['diff','--name-only','main']).split('\n').filter(Boolean).length,untracked:git(['ls-files','--others','--exclude-standard']).split('\n').filter(Boolean).length};results.changedFiles={committed:git(['diff','--name-status','main','HEAD']),staged:git(['diff','--cached','--name-status']),tracked:git(['diff','--name-status','main']),untracked:git(['ls-files','--others','--exclude-standard']).split('\n').filter(Boolean)}
 results.inheritedEvidence=[{path:'docs/verification/history/S1-01_F1-F4_FINAL_VERIFICATION.json',status:'HISTORICAL ONLY, not counted as current PASS'},{path:'docs/verification/history/S1-01_F5_GATE_FINAL_VERIFICATION.json',status:'Earlier F5 gate before readiness document; NOT counted as final snapshot PASS'}]
 results.testCoverage={backend:'Actual Maven execution',fixtureSafety:'Actual deterministic tests',postgresHttpBrowser:'Actual execution using dedicated inspected tmpfs fixture',offlineProvider:'Actual parser tests and SIMULATED reliability fixtures; no live provider',realProvider:'NOT RUN: prohibited',realPersonalData:'BLOCKED: owner data gate',productionDeployment:'NOT RUN: outside synthetic S1-01 scope'}
 results.status='PASS';results.finishedUtc=new Date().toISOString();results.exactFrozenSourceVerified=true;results.stagedFiles=git(['diff','--cached','--name-only']);save()
 console.log('FINAL SOURCE FINGERPRINT '+results.sourceFingerprint)
 console.log('MANIFEST SHA256 '+manifestHash)
 console.log('ALL FINAL CHECKS PASS')
}catch(error){results.status='FAILED';results.finishedUtc=new Date().toISOString();results.failure=error.message;save();console.error(error.message);process.exitCode=1}
