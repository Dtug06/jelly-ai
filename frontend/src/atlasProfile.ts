// The local fixture sets this marker only after checking the synthetic settings row.
export const atlasPreview = location.hostname === '127.0.0.1' &&
  document.querySelector<HTMLMetaElement>('meta[name="jelly-u3-profile"]')?.content === 'Asia/Ho_Chi_Minh vi-VN'
