import {useLayoutEffect, useRef, useState} from 'react'
import {localMatch} from './memorySearch'
import './reading.css'

type Leaf = { id:string, title:string, text:string }
type Props = { pages:Leaf[], initial:string, exit:()=>void, query:string }

export function ReadingPages({pages,initial,exit,query}:Props) {
  const [id,select] = useState(initial)
  const index = pages.findIndex(p=>p.id===id)
  const current = pages[index]
  const [find,search] = useState(query)
  const sheet = useRef<HTMLDivElement>(null)
  const curl = useRef<HTMLDivElement>(null)
  const drag = useRef<{x:number,id:number}|undefined>(undefined)
  const frame = useRef(0)
  const progress = useRef(0)
  const moving = useRef(false)
  const reduce = () => matchMedia('(prefers-reduced-motion: reduce)').matches ||
    document.querySelector('[data-atlas=pause]')?.getAttribute('aria-pressed')==='true'
  useLayoutEffect(()=>{
    const node = sheet.current
    node?.focus({preventScroll:true})
    if(node) node.scrollTop=0
    const dialog = node?.closest('dialog')
    function cancel() {
      cancelAnimationFrame(frame.current)
      moving.current=false
      drag.current=undefined
      if (curl.current) curl.current.hidden=true
      progress.current=0
      document.dispatchEvent(new Event('leafsettled'))
    }
    dialog?.addEventListener('close',cancel)
    return () => { dialog?.removeEventListener('close',cancel); cancel() }
  },[id])

  // Integrate the tangent along an untextured paper surface. Private text stays in the DOM.
  function bend(position:number) {
    progress.current=position
    const surface = curl.current!
    surface.hidden = !position || reduce()
    if(surface.hidden) {
      document.dispatchEvent(new Event('leafsettled'))
      return
    }
    const p=Math.abs(position), sign=Math.sign(position)
    const w=surface.clientWidth/surface.children.length
    let x=0,z=0
    for(let k=0;k<surface.children.length;k++) {
      const strip=surface.children[k] as HTMLElement
      const u=(k+.5)/surface.children.length
      const angle=Math.PI*p + Math.sin(Math.PI*p)*(.92-1.84*u)
      const yaw=-angle
      strip.style.transform='translate3d('+x+'px,0,'+z+'px) rotateY('+yaw+'rad)'
      strip.style.backgroundColor='color-mix(in srgb,var(--paper) '+(83+15*Math.cos(angle))+'%,#554431)'
      x+=w*Math.cos(angle)
      z+=w*Math.sin(angle)
    }
    surface.style.transform=sign>0?'none':'scaleX(-1)'
  }

  function turn(target:number, event:Event) {
    if(moving.current) return
    const destination=pages[target]
    const direction=destination?Math.sign(target-index):0
    const from=progress.current
    if(direction) sheet.current?.dispatchEvent(new CustomEvent('paperturn',{bubbles:true,detail:event}))
    const finish=()=>{
      moving.current=false
      bend(0)
      if(direction) select(destination.id)
    }
    if(reduce() || (!direction&&!from)) return finish()
    moving.current=true
    const start=performance.now()
    function tick(now:number) {
      const p=Math.min(1,(now-start)/(direction?480:220))
      if(p>=1 || reduce()) return finish()
      bend(from+(direction-from)*(.5-.5*Math.cos(Math.PI*p)))
      frame.current=requestAnimationFrame(tick)
    }
    frame.current=requestAnimationFrame(tick)
  }
  if(!current) return null
  return <div className="reading-pages" onKeyDown={e=>{
    if(e.target instanceof HTMLInputElement) return
    if(e.key==='ArrowRight'||e.key==='ArrowLeft') {
      e.preventDefault()
      turn(index+(e.key==='ArrowRight'?1:-1),e.nativeEvent)
    }
  }}>
    <form onSubmit={e=>{
      e.preventDefault()
      if(!find.trim())return
      for(let k=1;k<=pages.length;k++){
        const n=(index+k)%pages.length
        if(localMatch(pages[n].text,find)!==null) return turn(n,e.nativeEvent)
      }
    }}>
      <input aria-label="Tìm trong trang đã tải" placeholder="Tìm trong sổ…" value={find} onChange={e=>search(e.target.value)} autoComplete="off"/>
      <button>Tìm tiếp</button>
      <button type="button" data-leaf="index" onClick={exit}>Mục lục</button>
    </form>
    <div className="leaves">
      <svg className="bookmark" aria-hidden="true" viewBox="0 0 320 320"><use href="#float"/></svg>
      <section data-leaf="current" ref={sheet} tabIndex={-1} aria-live="polite">
        <small>Sổ ký ức · {index+1}</small>
        <h3>{current.title}</h3>
        <p>{find.trim()?localMatch(current.text,find)??current.text:current.text}</p>
        <svg className="etch" aria-hidden="true" viewBox="0 0 300 124" fill="none" stroke="currentColor" strokeLinecap="round">
          <path strokeWidth="2" d="M32 81Q47 51 99 44C141 33 182 53 225 39Q248 31 254 18Q249 11 228 8Q252 3 263 10Q273 1 294 3Q279 14 268 17Q257 59 194 66Q154 69 114 92Q53 111 32 81Z"/>
          <path strokeWidth="1.8" d="M35 81Q63 92 97 71M95 74Q135 68 171 108Q146 107 106 89M93 47Q107 23 118 20L115 42M171 46l12 -9 2 8"/>
          {Array.from({length:14},(_,i)=><path key={i} strokeWidth=".72" opacity=".55" d={'M'+(59+i*2)+' '+(62+i*.9)+'Q99 '+(35+i*2)+' 157 '+(46+i*1.4)+'T251 '+(32+i*.45)}/>)}
          <path strokeWidth="4" d="M82 72h1"/>
        </svg>
      </section>
      <section className="facing">
        <small>{pages[index+1]?'Trang kế':'Đã đọc hết các trang đã tải'}</small>
        <h3>{pages[index+1]?.title}</h3>
        <p>{pages[index+1]?.text}</p>
      </section>
      <div data-leaf="curve" ref={curl} hidden aria-hidden="true">
        {Array.from({length:24},(_,i)=><i key={i}/>)}
      </div>
      <div data-leaf="drag" aria-hidden="true"
        onPointerDown={e=>{
          if(moving.current || !e.isPrimary) return
          e.currentTarget.setPointerCapture(e.pointerId)
          drag.current={id:e.pointerId,x:e.clientX}
        }}
        onPointerMove={e=>{
          if(drag.current?.id!==e.pointerId)return
          const p=(drag.current.x-e.clientX)/e.currentTarget.clientWidth
          if(pages[index+Math.sign(p)]) bend(Math.max(-.96,Math.min(.96,p)))
          else bend(0)
        }}
        onPointerUp={e=>{
          if(drag.current?.id!==e.pointerId)return
          drag.current=undefined
          turn(index+(Math.abs(progress.current)>.16?Math.sign(progress.current):0),e.nativeEvent)
        }}
        onLostPointerCapture={()=>{if(drag.current){drag.current=undefined;bend(0)}}}
      >↔ Kéo để lật trang</div>
    </div>
    <div className="page-controls">
      <button disabled={!index} onClick={e=>turn(index-1,e.nativeEvent)}>← Trước</button>
      <span>{index+1} / {pages.length}</span>
      <button data-leaf="next" disabled={!pages[index+1]} onClick={e=>turn(index+1,e.nativeEvent)}>Sau →</button>
    </div>
  </div>
}
