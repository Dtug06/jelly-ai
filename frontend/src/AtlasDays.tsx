import { useRef, useSyncExternalStore } from 'react'
import './atlas-days.css'

const compact = window.matchMedia('(max-width: 1100px)')
function subscribe(update: () => void) {
  compact.addEventListener('change', update)
  return () => compact.removeEventListener('change', update)
}

export function AtlasDays({ days, children, zone, locale }: { days: ReadonlyMap<string, string>; children: React.ReactNode; zone:string; locale:string }) {
  const drawer = useRef<HTMLDialogElement>(null)
  const small = useSyncExternalStore(subscribe, () => compact.matches)
  const navigation = <nav className="atlas-days" aria-label="Ngày đã tải">
    <span className="atlas-brand"><span aria-hidden="true">∞</span> Jelly</span>
    <button className="atlas-route" aria-current="page" onClick={()=>{
      drawer.current?.close()
      document.querySelector<HTMLTextAreaElement>('.atlas-reading textarea')?.focus()
    }}>◉ Hội thoại</button>
    {children}
    <strong>Ngày đã tải</strong>
    <small>{zone} · {locale}</small>
    {[...days].map(([day, id]) => <button data-day={day} key={day} type="button" onClick={() => {
      drawer.current?.close()
      document.getElementById('message-' + id)?.focus()
    }}>{day}</button>)}
  </nav>
  if (!small) return navigation
  return <>
    <button className="atlas-open" aria-label="Mở Atlas" aria-haspopup="dialog"
      onClick={() => drawer.current?.showModal()}>Atlas</button>
    <dialog className="atlas-drawer" aria-label="Atlas" ref={drawer}>
      <button onClick={() => drawer.current?.close()}>Đóng Atlas</button>
      {navigation}
    </dialog>
  </>
}
