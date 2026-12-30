import test from 'node:test'
import assert from 'node:assert/strict'
import * as conversation from '../../../frontend/src/conversation.ts'
const url='https://news.example.test/'
const source={sourceId:'S1',url,title:'Bulletin',fetchedAt:'2026-12-20T00:05:00Z',publishedAt:'2026-12-20'}
const item={role:'ASSISTANT',attemptStatus:'COMPLETED',citations:[source]}
test('only committed catalog citations render links',()=>{
  assert.equal(typeof conversation.citation,'function')
  assert.deepEqual(conversation.citation(item),{href:url,label:'Bulletin · 2026-12-20T00:05:00Z'})
  for(const delta of [{role:'USER'},{attemptStatus:'CANCELLED'},{citations:[]},{citations:[source,source]},
    {citations:[{...source,url:'unapproved'}]},{citations:[{...source,sourceId:'X'}]},{citations:[{...source,title:'<note>'}]}])
    assert.equal(conversation.citation({...item,...delta}),null)
})
test('weather source is text only with unit and validity',()=>{
  const weather={sourceId:'WX1',url:null,title:'Weather Hanoi',fetchedAt:'2026-12-20T00:00:00Z',validUntil:'2026-12-20T01:00:00Z',unit:'°C'}
  assert.equal(typeof conversation.citation,'function')
  assert.deepEqual(conversation.citation({...item,citations:[weather]}),{href:null,label:'Weather Hanoi · °C · 2026-12-20T00:00:00Z – 2026-12-20T01:00:00Z'})
})
