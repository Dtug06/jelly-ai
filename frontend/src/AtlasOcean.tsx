import ReefWorker from './reef.worker.js?worker&inline'
import { useLayoutEffect, useRef } from 'react'
import { acceptReef, createOcean, prepareIdle, releaseReefs } from './calmRenderer'

export function AtlasOcean({ paused }: { paused: boolean }) {
  const stopped = useRef(paused)
  const refresh = useRef<() => void>(() => {})
  useLayoutEffect(() => {
    stopped.current = paused
    refresh.current()
  }, [paused])
  const surface = useRef<HTMLCanvasElement>(null)
  useLayoutEffect(() => {
    const canvas = surface.current!
    const context = canvas.getContext('2d', { desynchronized: true })
    if (!context) return
    const paint = createOcean(context)
    const jelly = document.getElementById('float')
    const eyes = document.getElementById('eyes')
    let phase = 0
    const face = document.getElementById('look')
    const mascot = jelly?.closest('button')
    let greeted = -10
    const greet = () => { greeted = phase }
    mascot?.addEventListener('click', greet)
    const reduced = matchMedia('(prefers-reduced-motion: reduce)')
    const root = document.documentElement
    const book = document.querySelector<HTMLDialogElement>('dialog[data-atlas=book]')
    let frame = 0
    let elapsed = 0
    let previous = 0
    let lost = false
    let pressure = 0
    let limited = false
    let skip = false
    let preparation: Worker | undefined
    let cancelIdle: (() => void) | undefined
    let timer = 0
    function cancelPreparation() {
      clearTimeout(timer)
      cancelIdle?.()
      cancelIdle = undefined
      preparation?.terminate()
      preparation = undefined
    }
    function prepare() {
      cancelPreparation()
      if (document.hidden || lost) return
      timer = window.setTimeout(() => {
        const views: [number, number, boolean][] = [[innerWidth, innerHeight, true]]
        if (!book?.open && root.dataset.depth !== 'light') views.push([canvas.clientWidth, canvas.clientHeight, false])
        if (views.some(([w,h]) => !w || !h || w > 8192 || h > 8192 || w * h > 4000000)) return
        const fallback = () => {
          cancelPreparation()
          if (typeof requestIdleCallback === 'function') cancelIdle = prepareIdle(context!, views)
        }
        if (typeof OffscreenCanvas === 'undefined' || typeof Worker === 'undefined') return fallback()
        try {
          const worker = new ReefWorker()
          preparation = worker
          worker.onmessage = ({data}) => {
            if (worker !== preparation) data.bitmap.close()
            else acceptReef(context!, data.book, data.bitmap)
          }
          worker.onerror = () => { if (worker === preparation) fallback() }
          worker.postMessage(views)
        } catch { fallback() }
      }, 250)
    }

    function draw(now: number) {
      if (document.hidden || lost) return
      const width = canvas.clientWidth
      const height = canvas.clientHeight
      if (!width || !height) return
      // Bound the reference renderer's CSS-pixel reef caches as well as the output surface.
      if (width * height > 4000000 || width > 8192 || height > 8192) {
        canvas.width = canvas.height = 0
        return
      }
      const gap = previous ? Math.max(0, now - previous) : 0
      if (gap > 0) pressure = Math.max(0, pressure + (gap > 18 ? 3 : -1))
      if (pressure >= 12) limited = true
      const pixels = limited ? 520000 : 3200000
      const ratio = Math.min(devicePixelRatio, limited ? 1 : 1.5, Math.sqrt(pixels / (width * height)))
      const w = Math.round(width * ratio)
      const h = Math.round(height * ratio)
      if (canvas.width !== w || canvas.height !== h) {
        canvas.width = w
        canvas.height = h
        context!.setTransform(ratio, 0, 0, ratio, 0, 0)
      }
      const dt = Math.min(.08, gap / 1000)
      elapsed += dt
      const update = !limited || !skip || !dt
      if (!book?.open) phase += dt
      if (!book?.open && update) {
        const t = 1.43 * phase + .14 * Math.sin(.76 * phase)
        const wave = Math.sin(t)
        const age=phase-greeted
        const nod = dt ? Math.exp(-3*age)*Math.sin(9*age) : 0
        if (nod && age<2) face?.setAttribute('transform','translate(0 '+(nod*8)+')')
        else face?.removeAttribute('transform')
        const blink = Math.max(.095, Math.min(1, Math.abs(phase % 6 - 2.6) * 9))
        jelly?.setAttribute('transform', 'translate(' + 3 * Math.sin(t - .9) + ' ' + (6 * wave + 12 * nod) +
          ') rotate(' + (2 + 1.8 * wave) + ' 160 149)')
        eyes?.setAttribute('transform', 'translate(0 134) scale(1 ' + (dt ? blink : 1) + ') translate(0 -134)')
      }
      previous = now
      if (update) {
        const light = root.dataset.depth === 'light'
        // Only dark fauna use the page margins. The light reef spans the viewport.
        const bookWidth = !book?.open ? 0 : light ? width :
          book.querySelector<HTMLElement>('.leaves')?.offsetWidth ?? book.offsetWidth
        paint(width, height, elapsed, light, limited && !stopped.current && !reduced.matches, bookWidth)
      }
      skip = limited && !skip
      if (!stopped.current && !reduced.matches) frame = requestAnimationFrame(draw)
    }
    function sync() {
      cancelAnimationFrame(frame)
      previous = 0
      if (!document.hidden && !lost) frame = requestAnimationFrame(draw)
    }
    function suspend() { lost = true; cancelPreparation(); releaseReefs(context!); sync() }
    function restore() { lost = false; prepare(); sync() }
    refresh.current = sync
    const theme = new MutationObserver(sync)
    if (book) theme.observe(book, { attributes: true, attributeFilter: ['open'] })
    theme.observe(root, { attributes: true, attributeFilter: ['data-depth'] })
    document.addEventListener('visibilitychange', sync)
    window.addEventListener('resize', sync)
    window.addEventListener('resize', prepare)
    document.addEventListener('visibilitychange', prepare)
    prepare()
    reduced.addEventListener('change', sync)
    canvas.addEventListener('contextlost', suspend)
    canvas.addEventListener('contextrestored', restore)
    sync()
    return () => {
      cancelPreparation()
      releaseReefs(context)
      window.removeEventListener('resize', prepare)
      document.removeEventListener('visibilitychange', prepare)
      cancelAnimationFrame(frame)
      mascot?.removeEventListener('click', greet)
      theme.disconnect()
      document.removeEventListener('visibilitychange', sync)
      window.removeEventListener('resize', sync)
      reduced.removeEventListener('change', sync)
      canvas.removeEventListener('contextlost', suspend)
      canvas.removeEventListener('contextrestored', restore)
      canvas.width = canvas.height = 0
    }
  }, [])
  return <div className="atlas-water" aria-hidden="true">
    <canvas data-atlas="ocean" aria-hidden="true" ref={surface}/>
  </div>
}
