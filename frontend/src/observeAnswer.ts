// Ephemeral text only. The authorized history endpoint owns committed content and sources.
export async function observeAnswer(id:string, signal:AbortSignal, show:(text:string)=>void) {
  let cursor=0
  const encoder=new TextEncoder()
  for(let round=0;round<2&&!signal.aborted;round++){
    const connection=new AbortController()
    const timeout=()=>connection.abort()
    let timer=setTimeout(timeout,35000)
    let text=''
    try{
      const headers=new Headers({Accept:'text/event-stream'})
      if(cursor)headers.set('Last-Event-ID',String(cursor))
      const response=await fetch('/api/v1/chat/attempts/'+encodeURIComponent(id)+'/events',{
        headers,cache:'no-store',redirect:'error',mode:'same-origin',signal:AbortSignal.any([signal,connection.signal])
      })
      if(response.status===401)return 'expired'
      if(response.status===404||response.status===503)return 'masked'
      if(!response.ok||!response.body||!response.headers.get('content-type')?.startsWith('text/event-stream'))return 'poll'
      const reader=response.body.getReader()
      const decoder=new TextDecoder('utf-8',{fatal:true})
      let buffer=''
      while(!signal.aborted){
        const chunk=await reader.read()
        if(chunk.done)break
        clearTimeout(timer);timer=setTimeout(timeout,35000)
        if(chunk.value.byteLength>16384)return 'refresh'
        buffer+=decoder.decode(chunk.value,{stream:true})
        if(encoder.encode(buffer).length>16384)return 'refresh'
        let end
        while((end=buffer.indexOf('\n\n'))>=0){
          const frame=buffer.slice(0,end)
          buffer=buffer.slice(end+2)
          if(frame.startsWith(':'))continue
          const match=/^id: ([1-9]\d*)\nevent: (\w+)\ndata: (.+)$/.exec(frame)
          if(!match)return 'refresh'
          const seq=Number(match[1]),type=match[2]
          let data
          try{data=JSON.parse(match[3])}catch{return 'refresh'}
          if(data?.attemptId!==id||data.eventSeq!==seq||!Number.isSafeInteger(seq))return 'refresh'
          if(seq<=cursor)continue
          if(seq!==cursor+1)return 'refresh'
          if(seq===1){
            if(type!=='start'||data.capability!=='BUFFERED_VALIDATED')return 'refresh'
          }else if(type==='delta'){
            if(typeof data.text!=='string'||encoder.encode(data.text).length>1024)return 'refresh'
            text+=data.text
            if(encoder.encode(text).length>65536)return 'refresh'
            if(!signal.aborted)show(text)
          }else return 'refresh'
          cursor=seq
        }
      }
    }catch{
      if(connection.signal.aborted)return 'poll'
    }finally{
      clearTimeout(timer);connection.abort()
      if(!signal.aborted)show('')
    }
    if(!round&&!signal.aborted)await new Promise(resolve=>setTimeout(resolve,1000))
  }
  return 'poll'
}
