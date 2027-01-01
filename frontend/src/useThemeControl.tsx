import { useLayoutEffect, useRef, useState } from 'react'

const night = window.matchMedia('(prefers-color-scheme: dark)')
export function useThemeControl(enabled: boolean) {
  const [dark, setDark] = useState(night.matches)
  const queued = useRef(false)
  function toggle() {
    if (document.querySelector('[data-leaf=curve]:not([hidden])')) queued.current = !queued.current
    else setDark(value=>!value)
  }
  useLayoutEffect(()=>{
    function settled() {
      if (queued.current) setDark(value=>!value)
      queued.current=false
    }
    document.addEventListener('leafsettled',settled)
    return ()=>document.removeEventListener('leafsettled',settled)
  },[])
  useLayoutEffect(() => {
    if (!enabled) return
    const root = document.documentElement
    root.dataset.depth = dark ? 'dark' : 'light'
    return () => { delete root.dataset.depth }
  }, [dark, enabled])
  return <button data-atlas="theme" aria-label="Chế độ tối" aria-pressed={dark}
    onClick={toggle}>
    <span aria-hidden="true">{dark ? '☀' : '☾'}</span> {dark ? 'Sáng' : 'Tối'}
  </button>
}
