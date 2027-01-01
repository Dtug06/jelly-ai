import { useCallback, useEffect, useRef, useState } from 'react'
import sample from './paper.b64?raw'

export function PaperSound() {
  const [on, enable] = useState(false)
  const [volume, setVolume] = useState(55)
  const level = useRef(55)
  const control = useRef<HTMLInputElement>(null)
  const audio = useRef<{ context: AudioContext; gain: GainNode; buffer: AudioBuffer } | null>(null)
  const playing = useRef<AudioBufferSourceNode | null>(null)
  function stop() {
    playing.current?.stop()
    playing.current = null
  }
  const play = useCallback((event: Event) => {
    if (!event.isTrusted || !control.current?.checked || !window.AudioContext || document.hidden) return
    stop()
    try {
      if (!audio.current) {
        const context = new AudioContext()
        const gain = context.createGain()
        gain.gain.value = level.current / 100
        gain.connect(context.destination)
        const pcm = new Int16Array(Uint8Array.from(atob(sample), c => c.charCodeAt(0)).buffer)
        const buffer = context.createBuffer(1, pcm.length, 24000)
        buffer.getChannelData(0).set(Float32Array.from(pcm, value => value / 32768))
        audio.current = { context, gain, buffer }
      }
      const { context, gain, buffer } = audio.current
      if (!gain.gain.value) return
      if (context.state === 'suspended') void context.resume().catch(stop)
      const source = context.createBufferSource()
      source.buffer = buffer
      source.connect(gain)
      source.start()
      playing.current = source
    } catch { enable(false) }
  }, [])
  useEffect(() => {
    const dialog = control.current!.closest('dialog')!
    const click = (event: MouseEvent) => {
      if (event.target instanceof Element && event.target.closest('[data-memory=document], [data-memory=forward], [data-memory=backward]')) play(event)
    }
    const turn = (event: Event) => {
      const input = (event as CustomEvent).detail
      if (input instanceof Event) play(input)
    }
    dialog.addEventListener('paperturn',turn)
    dialog.addEventListener('click', click)
    dialog.addEventListener('close', stop)
    document.addEventListener('visibilitychange', stop)
    return () => {
      dialog.removeEventListener('paperturn',turn)
      dialog.removeEventListener('click', click)
      dialog.removeEventListener('close', stop)
      document.removeEventListener('visibilitychange', stop)
      stop()
      void audio.current?.context.close().catch(() => {})
      audio.current = null
    }
  }, [play])
  return <>
    <label><input ref={control} data-atlas="paper" type="checkbox" checked={on} onChange={event => {
      enable(event.target.checked)
      if (event.target.checked) play(event.nativeEvent)
      else stop()
    }}/> Tiếng giấy</label>
    <details className="paper-volume"><summary aria-label="Âm lượng">♫</summary>
    <label>Âm lượng {volume}%
      <input data-atlas="volume" type="range" value={volume} onInput={event => {
        const value = event.currentTarget.valueAsNumber
        level.current = value
        setVolume(value)
        if (audio.current) audio.current.gain.gain.value = value / 100
        if (!value) stop()
      }}/>
    </label></details>
  </>
}
