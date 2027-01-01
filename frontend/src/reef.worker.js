import { paintReef } from './calmRenderer.js'

// Only dimensions and view selection cross this boundary.
globalThis.onmessage = ({data: views}) => {
  for (const [width,height,book] of views) {
    const bed = new globalThis.OffscreenCanvas(width,height)
    paintReef(bed,new globalThis.OffscreenCanvas(width,height))
    const bitmap = bed.transferToImageBitmap()
    globalThis.postMessage({book,bitmap},[bitmap])
  }
  globalThis.close()
}
