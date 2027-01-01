import { memo, useState, type ReactNode } from 'react'
import './answer.css'

function Code({text}:{text:string}) {
  const [notice,setNotice]=useState('')
  return <div>
    <pre tabIndex={0}><code>{text}</code></pre>
    <button data-answer="copy" onClick={async event=>{
      if(!event.isTrusted)return
      try {
        await navigator.clipboard.writeText(text)
        setNotice('Đã sao chép')
      } catch {setNotice('Không thể sao chép. Hãy chọn mã thủ công.')}
    }}>Sao chép mã</button>
    <span role="status">{notice}</span>
  </div>
}

function inline(text:string) {
  const nodes:ReactNode[]=[]
  const parts=/(\x60[^\x60\n]+\x60|\*\*[^*\n]+\*\*|\*[^*\n]+\*)/g
  let pos=0
  for(const match of text.matchAll(parts)){
    const value=match[0], i=match.index!
    const Tag=value.startsWith('\x60')?'code':value.startsWith('**')?'strong':'em'
    const size=Tag==='strong'?2:1
    nodes.push(text.slice(pos,i),<Tag key={i}>{value.slice(size,-size)}</Tag>)
    pos=i+value.length
  }
  nodes.push(text.slice(pos))
  return nodes
}

const cells=(s:string)=>s.slice(1,-1).split('|').map(c=>c.trim())
const row=(line:string)=>line?.startsWith('|') && line.endsWith('|')
function blocks(text:string) {
  if(text.length>24000 || (text.match(/[\x60*|]/g)?.length??0)>1024) return
  const lines=text.replace(/\r\n?/g,'\n').split('\n')
  if(lines.length>400 || lines.some(line=>line.length>4096)) return
  if (!/^(?:#{1,6}\s|[-+*]\s|\d{1,6}\.\s|> |\|)|[\x60*]/m.test(text)) return
  const result:ReactNode[]=[]
  for(let i=0;i<lines.length;) {
    const line=lines[i], key=i++
    if(!line.trim()) continue
    if(line.startsWith('\x60\x60\x60')){
      if(!/^\x60{3}[\w+-]{0,32}\s*$/.test(line))return
      const end=lines.indexOf('\x60\x60\x60',i)
      if(end<0)return
      result.push(<Code key={key} text={lines.slice(i,end).join('\n')}/>)
      i=end+1
      continue
    }
    if(/<\/?[a-z!]|\]\(/i.test(line))return
    const heading=/^(#{1,6})\s+(.+)/.exec(line)
    if(heading) {
      const Heading=heading[1].length<=2?'h3':heading[1].length===3?'h4':'h5'
      result.push(<Heading key={key}>{inline(heading[2])}</Heading>)
    } else if(/^([-+*]|\d{1,6}\.)\s+/.test(line)){
      const ordered=/^\d/.test(line)
      const prefix=ordered?/^\d{1,6}\.\s+/:/^[-+*]\s+/
      const List=ordered?'ol':'ul'
      while(i<lines.length&&prefix.test(lines[i]))i++
      result.push(<List key={key}>{lines.slice(key,i).map((s,j)=><li key={j}>{inline(s.replace(prefix,''))}</li>)}</List>)
    } else if(line.startsWith('> ')) {
      result.push(<blockquote key={key}>{inline(line.slice(2))}</blockquote>)
    } else if(row(line)&&row(lines[i])) {
      const headers=cells(line), divider=cells(lines[i++])
      if(headers.length<2||headers.length>12||divider.length!==headers.length||!divider.every(c=>/^:?-{3,}:?$/.test(c)))return
      const body:string[][]=[]
      while(i<lines.length&&row(lines[i])){
        const values=cells(lines[i++])
        if(values.length!==headers.length||body.length>=80)return
        body.push(values)
      }
      result.push(<div role="region" aria-label="Bảng trả lời" tabIndex={0} key={key}>
        <table><thead><tr>{headers.map((s,k)=><th scope="col" key={k}>{inline(s)}</th>)}</tr></thead>
        <tbody>{body.map((values,j)=><tr key={j}>{values.map((s,k)=><td key={k}>{inline(s)}</td>)}</tr>)}</tbody></table>
      </div>)
    } else result.push(<p key={key}>{inline(line)}</p>)
  }
  return result.length?result:undefined
}

export const AnswerView=memo(function AnswerView({text}:{text:string}) {
  return <div className="answer-view">{blocks(text)??<p>{text}</p>}</div>
})
