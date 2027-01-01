function fold(text: string) {
  return text.toLocaleLowerCase('vi-VN').normalize('NFD').replace(/\p{M}/gu, '').replaceAll('đ', 'd')
}

export function localMatch(text: string, query: string) {
  const needle = fold(query.trim())
  if (!needle) return text
  const start = fold(text).indexOf(needle)
  if (start < 0) return null

  // Map folded offsets back to whole characters, including decomposed tone marks.
  let offset = 0
  let from = 0
  for (const part of text.matchAll(/\P{M}\p{M}*/gu)) {
    if (offset === start) from = part.index!
    offset += fold(part[0]).length
    if (offset >= start + needle.length) {
      const end = part.index! + part[0].length
      return <>{text.slice(0, from)}<mark>{text.slice(from, end)}</mark>{text.slice(end)}</>
    }
  }
  return null
}
