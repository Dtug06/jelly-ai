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
test('combined Atlas workload',{timeout:120000},async()=>{
 const {edgeEnv,dist,uuid}=componentFixture()
 const text=['## Bản tin dưới biển','Một **chuyến đi** qua rạn san hô. '.repeat(8),'~~~js','const biển = "Xanh";','~~~','> Nhìn về phía chân trời.'].join('\n').replaceAll('~~~',String.fromCharCode(96).repeat(3))
 let posts=0
 const items=Array.from({length:12},(_,i)=>({id:uuid(i+1),seq:i+1,turnId:uuid(40+i),attemptId:uuid(80+i),attemptStatus:'COMPLETED',role:'ASSISTANT',text,createdAt:'2026-06-01T17:00:00Z',citations:[]}))
 const server=http.createServer((req,res)=>{
  const url=new URL(req.url,'http://127.0.0.1')
  const json=v=>{res.writeHead(200,{'Content-Type':'application/json','Cache-Control':'no-store'});res.end(JSON.stringify(v))}
  switch(url.pathname){
   case '/api/v1/me':return json({displayName:'Synthetic owner',settingsVersion:1})
   case '/api/v1/csrf':return json({headerName:'X-CSRF-TOKEN',token:'synthetic'})
   case '/api/v1/chat/messages':return json({items,nextCursor:null})
   case '/api/v1/chat/turns':
    posts++
    items.push({...items[0],id:uuid(110+posts),seq:12+posts,turnId:uuid(130+posts),attemptId:uuid(150+posts),text:'Đã nhận '+posts})
    return json({...items.at(-1),status:'COMPLETED'})
   case '/api/v1/settings/memory':return json({version:1,recallEnabled:false,autoEnabled:false})
   case '/api/v1/memories':return json({items:[],nextCursor:null})
   case '/api/v1/memory-jobs':return json([])
  }
  serveAsset(res,url,dist,'Asia/Ho_Chi_Minh vi-VN')
 })
 server.listen(0,'127.0.0.1')
 await once(server,'listening')
 try{await withEdge(server,edgeEnv,async({call,evaluate,wait,origin,viewport})=>{
  await call('Page.enable')
  const fallback=process.argv.includes('--fallback')
  if(fallback)await call('Page.addScriptToEvaluateOnNewDocument',{source:'window.Worker=undefined'})
  await call('Emulation.setEmulatedMedia',{features:[{name:'prefers-reduced-motion',value:'no-preference'}]})
  await call('Page.addScriptToEvaluateOnNewDocument',{source:`
   window.bitmaps=[]
   window.prepGaps=[]
   if(typeof Worker!=='undefined'){
    const Native=Worker
    window.Worker=class extends Native {
     constructor(...args){
      super(...args)
      this.addEventListener('message',e=>{if(e.data.bitmap)bitmaps.push(e.data.bitmap)})
     }
    }
   }
   window.beds=0
   window.filters=[];window.frames=[];window.reefs=new Map();window.sourceRects=new WeakMap()
   const image=CanvasRenderingContext2D.prototype.drawImage
   CanvasRenderingContext2D.prototype.drawImage=function(src,...args){
     if(this.canvas.dataset.atlas==='ocean'){
       reefs.set(src.width+'x'+src.height,src)
       sourceRects.set(src,args)
     }
     if(this.filter==='none')return image.call(this,src,...args)
     const t=performance.now()
     image.call(this,src,...args)
     filters.push([this.filter,+(performance.now()-t).toFixed(2)])
   }
   if(PerformanceObserver.supportedEntryTypes.includes('long-animation-frame'))
    new PerformanceObserver(list=>list.getEntries().forEach(e=>frames.push([Math.round(e.duration),Math.round(e.scripts.reduce((a,s)=>a+s.duration,0))]))).observe({type:'long-animation-frame'})
   const create=document.createElement.bind(document)
   document.createElement=(name,...rest)=>{if(name==='canvas')beds++;return create(name,...rest)}
   window.paints=0;window.cost=[];window.gaps=[];window.raf=requestAnimationFrame.bind(window)
   const clear=CanvasRenderingContext2D.prototype.clearRect
   CanvasRenderingContext2D.prototype.clearRect=function(...a){if(this.canvas.dataset.atlas==='ocean')paints++;return clear.apply(this,a)}
   window.requestAnimationFrame=fn=>raf(t=>{const before=paints,start=performance.now();fn(t);if(before!==paints)cost.push(performance.now()-start)})
   let last=0;raf(function sample(){const now=performance.now();if(last){gaps.push(now-last);prepGaps.push(now-last)};last=now;raf(sample)})
  `})
  await viewport(1440)
  await call('Page.navigate',{url:origin+'/'})
  await wait('document.querySelectorAll(".answer-view pre").length===12')
  const dir='docs/verification/S4-01d/runs/lifecycle-01/'+path.basename(fs.readdirSync(dist+'/assets').find(x=>x.startsWith('index-')&&x.endsWith('.js')),'.js')+(fallback?'-fallback':'-matched')
  if(fallback)assert.equal(await evaluate('typeof Worker'),'undefined')
  if(process.argv.includes('--coverage')){
    for(const depth of ['dark','light']){
      await viewport(1440)
      if(depth==='light'){
        await evaluate('document.querySelector("nav [data-atlas=theme]").click()')
        await wait('document.documentElement.dataset.depth==="light"')
      }
      console.log(depth)
      for(const width of [1440,390,1024]){
        await viewport(width)
        await delay(1800)
        const row=await evaluate(`(()=>{
          const canvas=document.querySelector('canvas')
          const bed=reefs.get(canvas.clientWidth+'x'+canvas.clientHeight)
          const ctx=new OffscreenCanvas(bed.width,bed.height).getContext('2d')
          ctx.drawImage(bed,0,0)
          const bytes=ctx.getImageData(0,0,bed.width,bed.height).data
          const first=Math.floor(bytes.findIndex(x=>x!==0)/(4*bed.width))
          const rect=sourceRects.get(bed)
          return {first,rect,width:bed.width,height:bed.height}
        })()`)
        console.log(JSON.stringify(row))
        const [x,y,w,h]=row.rect
        assert.ok(y>=row.height*.4,'Avoid sampling the transparent upper 40% of the reef')
        assert.ok(y<row.first-2,'Keep all ink and a filtering margin')
        assert.deepEqual(row.rect,[0,y,row.width,row.height-y,x,y,w,h])
      }
    }
    await viewport(1440)
    await evaluate('document.querySelector("[data-atlas=open-book]").click()')
    await wait('!!document.querySelector("dialog[open]")')
    await delay(750)
    await evaluate(`(()=>{
      const el=document.querySelector("dialog[open]")
      const width=Object.getOwnPropertyDescriptor(HTMLElement.prototype,"offsetWidth").get
      window.reads=0
      Object.defineProperty(el,"offsetWidth",{get(){reads++;return width.call(this)}})
      paints=0
    })()`)
    await delay(1000)
    const proof=await evaluate('({reads,paints})')
    console.log(JSON.stringify(proof))
    assert.ok(proof.paints>0 && proof.reads===0,'Moving light book must not repeatedly request unused dialog geometry')
    return
  }
  if(process.argv.includes('--profile-light')){
    await evaluate('document.querySelector("nav [data-atlas=theme]").click()')
    await wait('document.documentElement.dataset.depth==="light"')
    await delay(2400)
    await evaluate(`(()=>{
      const canvas=document.querySelector("canvas")
      const ctx=canvas.getContext('2d'),draw=ctx.drawImage.bind(ctx)
      const src=[...reefs.values()].filter(b=>b.width).at(-1)
      const probe=new OffscreenCanvas(src.width,src.height).getContext('2d')
      probe.drawImage(src,0,0)
      const pixels=probe.getImageData(0,0,src.width,src.height).data
      let y=0
      for(;y<src.height;y++){
        let row=(y*src.width)*4
        if(pixels.subarray(row,row+src.width*4).some(v=>v))break
      }
      window.blank=y
      window.variant=mode=>{
        canvas.style.willChange=mode==='layer'?'transform':''
        ctx.drawImage=mode==='crop'?(img,...args)=>{
          const start=Math.max(0,y-4)
          if(img!==src)return draw(img,...args)
          draw(img,0,start,img.width,img.height-start,0,start,img.width,img.height-start)
        }:draw
      }
    })()`)
    for(const mode of ['normal','layer','crop','crop','layer','normal']){
      await evaluate('variant("'+mode+'")');await delay(350)
      await evaluate('gaps=[];cost=[]');await delay(3800)
      const [g,c,blank]=await evaluate('[gaps,cost,blank]')
      const stats=a=>{a.sort((x,y)=>x-y);return [a.length,...[.5,.95,1].map(p=>+a[Math.ceil(a.length*p)-1]?.toFixed(2))]}
      console.log(JSON.stringify({mode,blank,gaps:stats(g),draw:stats(c)}))
    }
    return
  }
  fs.mkdirSync(dir)
  assert.equal(typeof await evaluate('paints'),'number')
  const stats=a=>{a.sort((x,y)=>x-y);return [a.length,...[.5,.95,1].map(p=>+a[Math.ceil(a.length*p)-1]?.toFixed(2)),a.filter(x=>x>50).length]}
  const click=s=>evaluate('document.querySelector('+JSON.stringify(s)+').click()')
  const results=[]
  for(const width of [1440,390])for(const theme of ['dark','light']){
   await viewport(width)
   const latency={}
   async function act(name,fn,condition){
    const start=performance.now();await fn();await wait(condition)
    await evaluate('new Promise(r=>raf(()=>raf(()=>r(true))))')
    latency[name]=Math.round(performance.now()-start)
   }
   if(await evaluate('document.documentElement.dataset.depth')!==theme)
    await act('switch',()=>click('nav [data-atlas=theme]'),'document.documentElement.dataset.depth==="'+theme+'"')
   await delay(750)
   const colors=await evaluate(`['p','pre code'].map(s=>{
    const el=document.querySelector('.answer-view '+s),rgb=e=>e.match(/[.0-9]+/g).map(Number)
    const bg=rgb(getComputedStyle(el.closest('.answer-view')).backgroundColor),style=getComputedStyle(el),overlay=rgb(style.backgroundColor)
    const L=c=>c.slice(0,3).reduce((v,n,i)=>v+[.2126,.7152,.0722][i]*(n<=10.31475?n/3294.6:((n/255+.055)/1.055)**2.4),.05)
    const a=L(rgb(style.color)),b=L(bg.map((v,i)=>v+(overlay[i]-v)*(overlay[3]??1)))
    return +(Math.max(a,b)/Math.min(a,b)).toFixed(2)
   })`)
   assert.ok(colors.every(v=>v>=4.5),JSON.stringify(colors))
   await evaluate('document.querySelectorAll("pre")[5].scrollIntoView({block:"center"});gaps=[];cost=[];paints=0')
   for(let j=0;j<10;j++){await evaluate('scrollBy(0,72)');await delay(160)}
   await evaluate('document.querySelector("textarea").focus()')
   await act('type',async()=>{for(const x of 'Biển xanh'){await call('Input.insertText',{text:x});await delay(65)}},'document.querySelector("textarea").value==="Biển xanh"')
   await evaluate('document.querySelectorAll("pre")[7].scrollIntoView({block:"center"})')
   await delay(4800)
   const shot=async suffix=>fs.writeFileSync(dir+'/'+width+theme+suffix+'.png',Buffer.from((await call('Page.captureScreenshot',{format:'png'})).data,'base64'))
   const [gaps,draw,clears]=await evaluate('[gaps.slice(),cost.slice(),paints]').then(([g,c,p])=>[stats(g),stats(c),p])
   await shot('')
   const n=posts+1
   await evaluate('gaps=[];cost=[];filters=[];frames=[]')
   await act('send',()=>evaluate('document.querySelector("textarea").form.requestSubmit()'),'document.body.textContent.includes("Đã nhận '+n+'")')
   await act('book',()=>click('[data-atlas=open-book]'),'Boolean(document.querySelector("dialog[open]"))')
   await delay(3400)
   await click('[data-atlas=paper]');await click('[data-atlas=paper]')
   const book=stats(await evaluate('gaps.slice()'))
   const cold=await evaluate('({filters,frames,peakDraw:Math.max(...cost)})')
   await shot('book')
   await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
   await delay(350)
   const before=await evaluate('beds=0;gaps=[];beds')
   await act('reopen',()=>click('[data-atlas=open-book]'),'Boolean(document.querySelector("dialog[open]"))')
   await delay(650)
   await evaluate('[...document.querySelectorAll("dialog button")].find(b=>b.textContent==="Đóng sổ").click()')
   await delay(650)
   const rebuilt=await evaluate('beds')-before
   const warm=stats(await evaluate('gaps.slice()'))
   await click('[data-atlas=pause]');await delay(220)
   const p=await evaluate('paints');await delay(220);assert.equal(await evaluate('paints'),p)
   await click('[data-atlas=pause]');await delay(250);assert.ok(await evaluate('paints')>p)
   const resources=await evaluate('[document.querySelectorAll("canvas").length,document.querySelector("canvas").width*document.querySelector("canvas").height,document.querySelectorAll("*").length,performance.memory.usedJSHeapSize,scrollY]')
   assert.equal(resources[0],1);assert.ok(resources[1]<=3203000)
   const pixels=await evaluate(`(async()=>{
    const out={}
    for(const [key,src] of reefs){
      if(!src.width)continue
      const c=new OffscreenCanvas(src.width,src.height),ctx=c.getContext('2d')
      ctx.drawImage(src,0,0)
      const h=await crypto.subtle.digest('SHA-256',ctx.getImageData(0,0,c.width,c.height).data)
      out[key]=Array.from(new Uint8Array(h),v=>v.toString(16).padStart(2,'0')).join('')
    }
    reefs.clear()
    return out
   })()`)
   // Dark reader uses live ambient medusae, no second static reef.
   assert.ok(pixels && Object.keys(pixels).length >= (theme==='light'?2:1))
   const preparation=stats(await evaluate("prepGaps.splice(0)"))
   const live=await evaluate("bitmaps.filter(x=>x.width).length")
   const row={live,preparation,width,theme,colors,clears,gaps,draw,book,latency,resources,rebuilt,warm,cold,pixels}
   console.log(JSON.stringify(row));results.push(row)
  }
  const live=()=>evaluate('bitmaps.filter(b=>b.width>0).length')
  const countBefore=await live()
  const context=type=>evaluate('document.querySelector("canvas").dispatchEvent(new Event("'+type+'"))')
  await context('contextlost')
  await delay(80)
  const lost=await live()
  await context('contextrestored')
  await delay(1100)
  const restored=await live()
  await evaluate('Object.defineProperty(document,"hidden",{configurable:true,value:true});document.dispatchEvent(new Event("visibilitychange"))')
  await delay(120)
  const hidden=await live()
  console.log(JSON.stringify({countBefore,lost,restored,hidden}))
  await delay(200);const p=await evaluate('paints');await delay(350);assert.equal(await evaluate('paints'),p)
  await evaluate('Object.defineProperty(document,"hidden",{configurable:true,value:false});document.dispatchEvent(new Event("visibilitychange"))')
  await wait('paints>'+p+' && Boolean(document.querySelector("textarea"))')
  assert.equal(posts,4)
  console.log('PASS hidden stop, visible resume, four deliberate sends')
  if(fallback){
    assert.equal(await evaluate('typeof Worker'),'undefined')
    assert.ok(results.every(r=>r.theme!=='light'||r.cold.filters.length===0),'No synchronous cold reef filters during book entry without Worker')
    console.log('PASS fallback prepared before first book')
  }
  if(!fallback){
    assert.ok(countBefore>0 && restored>0,'Observe real prepared bitmaps')
    assert.deepEqual([lost,hidden],[0,0],'Release worker bitmaps at context loss and unmount')
    assert.ok(results.every(r=>r.live<=2),'Bound retained surfaces after viewport replacement')
  }
  assert.ok(results.every(r=>r.theme!=='light'||(r.cold.peakDraw<=22&&r.book[4]===0)),'Cold light book without long draw or >50 ms stall')
  assert.ok(results.every(r=>r.theme!=='light'||!r.rebuilt),'Warm light book round trip reuses both static reefs')
  assert.ok(results.every(r=>r.clears===r.draw[0]),'One full surface clear per ocean draw')
  assert.ok(results.every(r=>[r.gaps,r.book].every(a=>a[1]<=16.7&&a[2]<=22)),'Combined callback budget')
 })}finally{server.closeAllConnections();server.close()}
})
