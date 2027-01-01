export function prepareIdle(context: CanvasRenderingContext2D, views: [number, number, boolean][]): () => void
export function releaseReefs(context: CanvasRenderingContext2D): void
export function createOcean(context: CanvasRenderingContext2D):
  (width: number, height: number, seconds: number, light: boolean, economy: boolean, bookWidth: number) => void
export function acceptReef(context: CanvasRenderingContext2D, book: boolean, bitmap: ImageBitmap): void
