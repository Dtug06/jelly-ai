import test from 'node:test'
import assert from 'node:assert/strict'
import { sendOperation, retryOperation, submitOperation, pollingDelay, isActive, latestRetryable, SessionExpired } from '../../../frontend/src/conversation.ts'
const id='40000000-0000-4000-8000-000000000001'
const receipt={turnId:id,userMessageId:id,attemptId:id,status:'QUEUED',statusUrl:'/api/v1/chat/attempts/'+id}
test('deliberate send/retry operations preserve exact text and supplied stable IDs',()=>{
 assert.deepEqual(sendOperation('  a\n',id),{path:'/api/v1/chat/turns',body:{clientMessageId:id,text:'  a\n'}})
 assert.deepEqual(retryOperation(id,id),{path:'/api/v1/chat/turns/'+id+'/retry',body:{retryRequestId:id}})
})
test('uncertain submit can repeat same operation, renewing CSRF but never creating new IDs',async()=>{
 const op=sendOperation('synthetic',id),posts=[];let csrf=0
 const transport=async(path,options)=>{
  if(path==='/api/v1/csrf')return Response.json({headerName:'X-CSRF-TOKEN',token:'synthetic-csrf-'+(++csrf)})
  posts.push({path,options});if(posts.length===1)throw new TypeError('Synthetic disconnect')
  return Response.json(receipt,{status:200})
 }
 await assert.rejects(()=>submitOperation(op,transport),TypeError)
 assert.deepEqual(await submitOperation(op,transport),receipt)
 assert.equal(posts.length,2);assert.equal(csrf,2)
 for(const post of posts){assert.equal(post.path,'/api/v1/chat/turns');assert.equal(post.options.method,'POST');assert.deepEqual(JSON.parse(post.options.body),{clientMessageId:id,text:'synthetic'})}
 assert.equal(posts[0].options.headers['X-CSRF-TOKEN'],'synthetic-csrf-1');assert.equal(posts[1].options.headers['X-CSRF-TOKEN'],'synthetic-csrf-2')
})
test('expired session is surfaced and non-success cannot become a successful receipt',async()=>{
 const op=sendOperation('synthetic',id)
 const csrf=Response.json({headerName:'X-CSRF-TOKEN',token:'fixture'})
 await assert.rejects(()=>submitOperation(op,async path=>path==='/api/v1/csrf'?csrf.clone():Response.json({code:'UNAUTHENTICATED'},{status:401})),SessionExpired)
 await assert.rejects(()=>submitOperation(op,async()=>Response.json({code:'INTERNAL_ERROR'},{status:500})))
})
test('active observation cadence is 1s, transient read backoff caps at5s and terminal stops',()=>{
 assert.deepEqual([0,1,2,3,20].map(pollingDelay),[1000,2000,4000,5000,5000])
 for(const state of ['QUEUED','RUNNING'])assert.equal(isActive(state),true)
 for(const state of ['COMPLETED','FAILED','CANCELLED'])assert.equal(isActive(state),false)
})
test('manual retry targets only latest unsuccessful USER turn and is disabled while any attempt active',()=>{
 const item=(seq,status,role='USER')=>({id:String(seq),turnId:'turn-'+seq,seq,role,text:'fixture',createdAt:'2026-12-16T12:00:00Z',attemptId:'attempt-'+seq,attemptStatus:status,citations:[]})
 assert.equal(latestRetryable([item(1,'FAILED'),item(2,'COMPLETED','ASSISTANT'),item(3,'CANCELLED')]),'turn-3')
 assert.equal(latestRetryable([item(1,'FAILED'),item(3,'COMPLETED')]),null)
 assert.equal(latestRetryable([item(1,'RUNNING'),item(3,'FAILED')]),null)
 assert.equal(latestRetryable([]),null)
})
test('canonical validation denial is distinct from uncertain delivery',async()=>{
 const op=sendOperation('   ',id)
 const reply=async path=>path.endsWith('/csrf')?Response.json({headerName:'X-CSRF-TOKEN',token:'fixture'}):
  Response.json({code:'INVALID_INPUT',message:'Invalid input',requestId:id,retryable:false},{status:422})
 await assert.rejects(()=>submitOperation(op,reply),error=>error.name==='OperationRejected'&&error.code==='INVALID_INPUT')
})
