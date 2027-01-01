// Adapted from Owner-pinned Atlas Calm, sea.js, coral.js, fauna.js, sun.js and tide.js.
const Sea=(()=>{
const sin=Math.sin,cos=Math.cos,tau=Math.PI*2,wrap=x=>x-Math.floor(x),fract=x=>wrap(sin(x*174.73+3)*7349.91),clamp=x=>Math.min(1,Math.max(0,x))
const cache=new Map()
function shape(c,d,col,stroke=0){
 let p=cache.get(d);if(!p){p=new globalThis.Path2D(d);if(!/[.][0-9]{3}/.test(d)&&cache.size<60)cache.set(d,p)}
 if(stroke){c.strokeStyle=col;c.lineWidth=stroke;c.stroke(p)}else{c.fillStyle=col;c.fill(p)}
}
function oval(c,x,y,w,h,col,r=0){c.fillStyle=col;c.beginPath();c.ellipse(x,y,w,h,r,0,tau);c.fill()}
function medusa(c,x,y,size,t,id,light,alpha,wake=0,lantern=true){
 let f=fract(id),phase=t*(1.66+f*.7)+id*7,pulse=Math.pow(.5+.5*sin(phase),2),a=1-.18*pulse,b=1+.22*pulse
 c.save();c.translate(x,y-3*sin(phase-.9)*size/100);c.scale(size/100,size/100);c.rotate(.33*sin(t*.33+id)+.17*sin(id*34)+wake*.26);c.globalAlpha*=alpha
 const pearl=light?'#185868':'#e2fff9',rim=light?'#468f94':f>.55?'#82e5da':'#94cde9'
 const lit=!light&&lantern,breath=.5+.5*sin(phase-.62)
 let thread,lace
 if(!light&&!lantern){
 let haze=c.createRadialGradient(0,-18,8,0,-18,94)
 haze.addColorStop(0,'#66dbdf31');haze.addColorStop(1,'#428bc000');c.fillStyle=haze;c.fillRect(-95,-114,190,192)}
 if(lit){
 // Scattered blue light, a soft outer penumbra and a denser inner veil.
 c.globalAlpha=Math.min(1,alpha*(1.13+.44*alpha))
 let r=108+15*breath
 let haze=c.createRadialGradient(0,-14,5,0,-14,r)
 haze.addColorStop(0,'#89fbffec');haze.addColorStop(.24,'#16bbffbd');haze.addColorStop(.46,'#107aff69');haze.addColorStop(.73,'#1360ff23');haze.addColorStop(1,'#0045ee00')
 c.fillStyle=haze;c.fillRect(-r,-14-r,2*r,2*r)
 thread=c.createLinearGradient(0,-4,0,115)
 thread.addColorStop(0,'#f6ffff');thread.addColorStop(.22,'#bcf9ffed');thread.addColorStop(.61,'#61c8ff9a');thread.addColorStop(1,'#5486ff08')
 lace=c.createLinearGradient(0,0,0,72)
 lace.addColorStop(0,'#eaffffff');lace.addColorStop(.37,'#36cbffe2');lace.addColorStop(.81,'#428af590');lace.addColorStop(1,'#4073ff16')
 }
 for(let j=-6;j<=6;j++){
 let root=7*j*a,L=(j%2?77:121)*( .68+.49*fract(id+j*3)),width=j%2?.75:1.1
 c.beginPath();c.moveTo(root,-5)
 for(let k=1;k<=16;k++){
 let u=k/16,sway=sin(t*1.5-u*5+j*.28+id)
 c.lineTo(root*(1-.32*u)+u*((9+10*f)*sway+11*sin(t*.86-u*3+id)+wake*25)+3*sin(phase-u*10+j),L*u+u*6*sin(phase-u*3))
 }
 c.strokeStyle=lit?thread:rim+(j%2?'81':'b0');c.lineWidth=lit?width*1.34:width;c.stroke()
 }
 for(let j=-2;j<=2;j++){
 c.beginPath()
 for(let side of [1,-1])for(let k=0;k<=28;k++){
 let u=side===1?k/28:1-k/28
 c.lineTo(j*8+u*12*sin(id+t*1.28-u*5+j*.41)+sin(u*24-phase+j)*3+side*(1-u)*4, u*(68+13*sin(j*6.8+id))-12)
 }
 c.fillStyle=lit?lace:rim+'58';c.fill();c.strokeStyle=lit?thread:pearl+'64';c.lineWidth=lit?1.2:.8;c.stroke()
 }
 c.scale(a,b*(.74+.54*fract(id+19)))
 let g=c.createLinearGradient(0,-49,0,10)
 g.addColorStop(0,pearl+'dd');g.addColorStop(.28,rim+'87');g.addColorStop(.82,rim+'28');g.addColorStop(1,pearl+'af')
 const bell='M-50 0C-50 -59 47 -65 50 0Q42 16 30 9Q21 17 9 12Q-3 19 -14 12Q-27 17 -34 9Q-46 13 -50 0'
 if(lit){
 const core=c.createRadialGradient(0,-13,6,0,-13,49+breath*5)
 ;['#ffffff','#e4ffff','#58edff','#03bafa','#087aea98','#4bddff5c'].forEach((v,i)=>core.addColorStop([0,.14,.33,.57,.82,1][i],v))
 shape(c,bell,core);shape(c,bell,'#a5fbff',1.7)
 for(let j=-4;j<=4;j++){
 const x=11.9*j
 shape(c,'M'+(x*.29)+' -42Q'+(x*.94)+' -31 '+x+' 4','#e2ffffc4',1.13)
 }
 const brim='M-49 0Q-13 -17 49 0'
 shape(c,brim,'#65ffff88',7);shape(c,brim,'#faffff',2.6)
 for(let j=-11;j<=11;j++)oval(c,j*4.2,-8+8*(j/11)**2,.95,1.7,'#ffffff')
 oval(c,0,-12,11+4*breath,8+2*breath,'#faffff')
 c.restore();return
 }
 shape(c,bell,g);shape(c,bell,pearl+'da',1.35)
 for(let j=-4;j<=4;j++)shape(c,'M0 -43Q'+j*10+' -40 '+j*11.9+' 4',pearl+'6a',.87)
 for(let j=0;j<4;j++){let r=j*tau/4+.6;oval(c,13*cos(r),-18+8*sin(r),9,5,pearl+'a1',r*.7)}
 for(let j=-12;j<=12;j++)oval(c,j*4,6-6*(j/12)**2,.84,1.38,pearl)
 shape(c,'M-48 -6Q0 -22 48 -6',rim+'ce',1.6);c.restore()
}
function animal(c,name,x,y,w,t,id,light,alpha,dir){
 c.save();c.translate(x,y);c.scale(w/120*dir,w/120);c.rotate(.11*sin(t*.49+id));c.globalAlpha*=alpha
 const ink=light?'#124959':name==='whale'?'#31556d':'#356579',lit=light?'#38827e':'#6097a8',edge=light?'#b7eee1':'#82aebc'
 const draw=(d,color=ink,line=0)=>shape(c,d,color,line)
 let u=t*(name==='whale'?.92:name==='ray'?1.7:2.23)+id,s=sin(u),lag=sin(u-.76)
 if(name==='whale'){
 let k=12*lag
 draw('M60 0Q59 -13 33 -14Q6 -14 -9 -10L-14 -14L-14 -9Q-30 -7 -48 '+(k-2)+'Q-53 '+(k-2)+' -63 '+(k-12)+'L-58 '+k+'L-65 '+(k+8)+'Q-53 '+(k+4)+' -48 '+(k+2)+'Q-28 2 -7 8Q48 22 60 0')
 draw('M59 -3Q50 -21 -10 -10',edge,.65)
 draw('M30 6Q12 '+(19+s*4)+' -9 '+(26+lag*4)+'Q1 13 10 6')
 draw('M54 5Q39 12 23 10',lit,.9);oval(c,37,0,1,.7,lit)
 }else if(name==='ray'){
 for(let d of [-1,1]){
 let h=d*(39+20*lag)+s*21
 draw('M35 0Q17 '+(h*.59)+' -32 '+h+'Q-16 '+(h*.42)+' -25 0Z',d<0?lit:ink)
 draw('M35 0Q17 '+(h*.59)+' -32 '+h,edge,1)
 }
 draw('M-19 0Q-49 '+(8*lag)+' -78 '+(13*s),ink,1.5)
 draw('M-33 1Q-3 -15 28 -10L47 -14Q42 -7 34 -5L34 5Q43 7 47 14L28 10Q0 15 -33 1')
 draw('M-16 -3Q18 -18 35 -7',lit,2)
 }else{
 for(let d of [-1,1]){
 let k=d*(35+11*s),j=6+25*lag
 draw('M17 0Q45 '+k*.65+' '+j+' '+k+'Q'+(j-8)+' '+k+' 6 0',d<0?lit:ink)
 draw('M-19 0L-44 '+d*19+'Q-50 '+d*11+' -31 0')
 }
 oval(c,34,0,14,7,ink);oval(c,41,-2,1.3,1,edge)
 draw('M-39 0C-17 -37 31 -22 29 0C26 24 -15 31 -39 0',ink)
 draw('M-37 -1C-17 -36 31 -22 29 0',edge,1.4)
 draw('M-34 0L-17 -8L-6 -3L-5 7L-15 12M-6 -3L6 -10L16 -3L14 6L-5 7M6 -10L4 -18M16 -3L27 -6',lit,1.4)
 }
 c.restore()
}
function schedule(seed=1){
 let next=10,n=0,event=null,cool={},previous=''
 return (t,light)=>{
 if(event&&event.end<=t)event=null
 if(!event&&t>=next){
 const r=fract(seed+n*3),pool=(light?['ray','turtle','ray','drift','whale','turtle']:['ray','bloom','drift','whale','turtle','drift']).filter(k=>k!==previous&&!(cool[k]>t))
 const kind=pool[Math.floor(r*pool.length)]||'drift',span=kind==='bloom'?50:kind==='whale'?39:29+10*r
 previous=kind;event={kind,start:t,end:t+span,id:seed+ ++n,calf:fract(seed+n)<.39}
 cool[kind]=t+({whale:183,bloom:320,turtle:86,ray:74}[kind]||48);next=t+span+14+fract(n+seed*2)*28
 }
 return event
 }
}
function ambient(c,w,h,t,light,low,book){
 c.save()
 for(let i=0;i<(low?34:86);i++){
 let z=fract(i+33),x=w*wrap(fract(i)+.026*sin(t*.23+i)),y=h*wrap(fract(i-6)-t*(.004+.009*z))
 if(!book&&x>w*.22&&x<w*.78)continue
 c.globalAlpha=.14+.47*z*(.6+.4*sin(t*1.48+i));oval(c,x,y,.5+z,1.4,light?'#fffefa':'#a8f4ee')
 }
 if(!book)for(let i=0;i<16;i++){
 let z=wrap(fract(i)*.2+Math.floor(i/4)*.25+t*.042),x=(i%2?.939:.05)*w+sin(t+i)*7+13*sin(4*z+i*.2),y=h*(1-z)
 c.globalAlpha=.5*sin(z*Math.PI);c.beginPath();c.arc(x,y,1+3*fract(i),0,tau);c.strokeStyle=light?'#fff':'#8ac8d5';c.lineWidth=.8;c.stroke()
 }
 if(light&&!book)for(let i=0;i<13;i++){
 c.globalAlpha=.42;shape(c,'M'+(w*i/13-120)+' 0q60 '+(9+sin(t*.5+i)*13)+' 114 4t97 5','#fffde6',1.5)}
 if(!book)for(let i=0;i<25;i++){
 let x=(i%2?w:0)+sin(i*17)*w*.064,l=h*(.04+.15*fract(i)),d=14*sin(t*.47+i*.25)
 c.globalAlpha=.36;shape(c,'M'+x+' '+h+'q'+(-d)+' '+(-l*.46)+' '+d+' '+(-l)+'q'+(8-2*d)+' '+(l*.57)+' '+(-d)+' '+l,light?'#27766b':'#184259')
 }
 c.restore()
}
return {medusa,animal,ambient,schedule,fract,clamp,wrap}
})()

function* coralSteps(c,w,h){
 const {sin:S,cos:C,min}=Math
 let seed=177
 const R=()=>((seed=seed*16807%2147483647)/2147483647)
 function tint(hue,l){return 'hsl('+hue+',53%,'+l+'%)'}
 function dot(x,y,r,col){c.fillStyle=col;c.beginPath();c.arc(x,y,r,0,6.284);c.fill()}
 function blade(x,y,l,a,r,hue,L){
  let u=x+l*S(a),v=y-l*C(a),m=(u+x)/2+(R()-.5)*l*.44,n=(v+y)/2
  c.beginPath();c.moveTo(x-r,y);c.quadraticCurveTo(m-r,n,u,v);c.quadraticCurveTo(m+r,n,x+r,y)
  let g=c.createLinearGradient(x,y,u,v);g.addColorStop(0,'#041928');g.addColorStop(1,tint(hue,L));c.fillStyle=g;c.fill()
 }
 function arm(x,y,len,a,r,N,hue,L){
  const b=a+.43*(R()-.5),X=x+len*S(b),Y=y-len*C(b),m=x+len*.5*S(a),n=y-len*.5*C(a)
  c.lineCap='round'
  for(let j=0;j<2;j++){
   c.beginPath();c.moveTo(x,y-j*r*.23);c.quadraticCurveTo(m,n-j*r*.23,X,Y-j*r*.23)
   c.strokeStyle=tint(hue+j*6,L*(j?.98:.46));c.lineWidth=r*(j?.41:1);c.stroke()
  }
  if(!N){
   dot(X,Y,r*.83,tint(hue+9,L+12))
   if(R()<.33)dot(X-.35,Y-.8,r*.46,tint(hue+24,L+32))
   return
  }
  let turn=.19+.39*R()
  arm(X,Y,len*(.68+.23*R()),b*.89+turn,r*.74,N-1,hue,L+3)
  arm(X,Y,len*(.64+.28*R()),b*.87-turn,r*.78,N-1,hue-1,L+3)
  if(N>=3&&R()>.44)arm(m,n,len*.8,b+.95*(R()-.5),r*.55,N-2,hue,L+1)
 }
 function plate(x,y,r,hue){
  c.save();c.translate(x,y);c.rotate(.37*(R()-.5));c.scale(1,.33)
  let g=c.createRadialGradient(0,6,0,0,0,r*1.09)
  for(let [p,L] of [[0,6],[.6,15],[.93,34],[1,59]])g.addColorStop(p,tint(hue,L))
  c.beginPath()
  for(let i=0;i<=100;i++){
   let a=i*.06283185,k=r*(1+.06*S(9*a)+.036*S(a*17))
   c.lineTo(k*C(a),k*S(a))
  }
  c.fillStyle=g;c.fill();c.strokeStyle=tint(hue,48);c.lineWidth=1.1;c.stroke()
  for(let j=0;j<60;j++){
   let a=R()*6.28,k=r*(.45+.49*R())
   dot(k*C(a),k*S(a),.64,tint(hue,44*R()))
  }
  c.restore()
 }
 const scale=min(h/790,w/760,1.65)
 c.save()
 for(let side=0;side<2;side++){
  c.save();c.translate(side?w:0,h);c.scale(side?-scale:scale,scale)
  let W=w/scale/2
  c.globalAlpha=.36
  for(let i=0;i<95;i++){
   let x=R()*W
   blade(x,0,(24+R()*204)*Math.exp(-x/157)+16,(R()-.32)*.87,3+R()*13,182+R()*25,15+R()*20)
  }
  c.globalAlpha=.73
  yield
  arm(4,-45,side?54:43,.19,6,6,side?185:346,13)
  yield
  arm(99,-13,32,.55,4,6,side?354:165,15)
  yield
  c.globalAlpha=.95
  for(let i=0;i<170;i++){
   let x=R()*W,y=-R()*(78*Math.exp(-x/99)+22*S(x*.016+2)**4),r=6+24*R()
   let g=c.createLinearGradient(x,y-r,x,y+r*.25)
   g.addColorStop(0,tint(184+R()*16,10+11*R()));g.addColorStop(.28,'#092534');g.addColorStop(1,'#031420')
   dot(x,y,r,g)
  }
  for(let j=0;j<4;j++){
   let x=j===3?W*.65:14+j*61,y=-54*Math.exp(-x/139)
   for(let k=0;k<14;k++)blade(x,y,20+R()*68,(R()-.53)*1.63,1+R()*5,165+R()*26,21+R()*19)
   arm(x,y,11+14*R(),R()-.35,6,3,(j+side)%2?168:358,24)
   for(let k=5;k>=0;k--)plate(x+R()*45,y-k*4,9+R()*19,176+18*S(k))
   yield
  }
  c.restore()
 }
 c.restore()
}

function fauna(c,kind,x,y,width,t,id=0,alpha=1,dir=1){
 const S=Math.sin,C=Math.cos,pi=Math.PI,p=id*2.39,u=t*(1+.074*S(p))+p
 c.save();c.globalAlpha*=Math.min(1,Math.max(0,alpha));c.translate(x,y);c.scale(width*dir/100,width/100);c.rotate(.09*S(u*.86))
 c.lineJoin=c.lineCap='round'
 const line=(col,w)=>{c.strokeStyle=col;c.lineWidth=w;c.stroke()}
 const paint=(a,b,w)=>{if(a){c.fillStyle=a;c.fill()}if(b)line(b,w)}
 const path=(a,b,w)=>{c.beginPath();c.moveTo(0,0);return (d)=>{for(let v of d){if(v.length===2)c.moveTo(...v);else if(v.length===4)c.quadraticCurveTo(...v);else c.bezierCurveTo(...v)}paint(a,b,w)}}
 const o=(x,y,r,h,col,rot=0)=>{c.beginPath();c.ellipse(x,y,r,h,rot,0,pi*2);paint(col)}
 const grad=(n,...cols)=>{let g=c.createLinearGradient(0,-n,0,n);cols.forEach((a,i)=>g.addColorStop(i/(cols.length-1),a));return g}
 const dark='#0b2439',ice='#abe6ee',sea='#487e97'
 if(kind==='whale'){
 let a=10*S(.86*u),b=9*S(.86*u-.53)
 path(dark)([[19,-3],[4,-10,-10,-12,-15,-15],[1,-15,14,-12,24,-5]])
 path(grad(12,'#6ea0b2','#294760','#0f2a44','#658999'))([[49,0],[46,-7,36,-13,10,-12],[-20,-10,-20,a-7,-38,a-2],[-46,b-8,-51,b-10],[-50,b-3,-45,a],[-49,b+6,-54,b+8],[-46,b+9,-37,a+1],[-11,3,-8,11,21,11],[37,11,50,4,49,0]])
 path('#2e526a')([[-5,-9],[-12,-9,-15,-13],[-15,-10,-14,-8]])
 path(null,'#aecdd466',.65)([[3,-11],[18,-14,41,-10,48,-2]])
 for(let j=0;j<5;j++)path(null,'#99c2cf90',.38)([[46-j,1+j*.66],[36,7+j,25,7+j*.7]])
 o(31,1,1,.65,dark)
 path(grad(26,sea,dark,'#7e9daf'))([[23,4],[10,10,-5,23+4*S(u),-17,24+5*S(u-.34)],[-5,17,4,6,16,2]])
 }else if(kind==='ray'){
 for(let i of [-1,1]){
 const a=33*i+18*S(u*1.47),b=55*i+30*S(u*1.47-.89)
 path(grad(66,'#437898','#19384e','#315774','#729ca6'),sea,.63)([[37,i*4],[30,a*.75,3,a,-21,b],[-14,a,-19,i*12,-30,0]])
 path(null,'#9cdad766',1.2)([[31,i*12],[16,a*.81,6,a,-20,b]])
 for(let j=0;j<7;j++)o(11-j*3,i*9+a*(.19+.07*j),.85,.56,ice)
 }
 path(null,sea,1.4)([[-12,0],[-31,0,-48,7*S(u),-61,10*S(u-.6)]])
 path(grad(12,sea,dark,'#4b7892'))([[-26,0],[19,-18,34,-12],[44,-15,49,-19],[46,-10,38,-6],[39,0,38,6],[45,9,49,17],[37,11,32,12],[8,15,-26,0]])
 for(let i of [-1,1])o(35,i*9,1.6,.87,ice)
 }else if(kind==='turtle'){
 for(let i of [-1,1]){
 let a=1.58*u,b=i*(37+14*S(a)),v=-6+24*C(a-.48)
 path(grad(46,sea,'#103a4b','#67a297'),sea,.93)([[8,i*6],[28,i*14,31,b*.67,v,b],[v-5,b,8,i*21,4,i*14]])
 path('#44737b')([[-29,i*4],[-43,i*8,-48,i*23],[-38,i*22,-20,i*13]])
 }
 o(31,0,17,8,'#588f86');o(42,0,9,7,'#7ea997')
 for(let i of [-1,1])o(45,i*4,2,1.5,dark)
 path(grad(23,'#8fc6ae','#376f71','#122f42'),'#89a797',1.5)([[-42,0],[-31,-22,12,-34,24,-7],[29,3,22,12,8,18],[-15,26,-35,13,-42,0]])
 for(let j=0;j<4;j++){
 let x=-31+j*14
 path(null,'#aec79d91',.96)([[x,-6],[x+8,-10,x+14,-5],[x+14,0,x+14,5],[x+7,10,x,6],[x,0,x,-6]])
 for(let i of [-1,1])path(null,'#90b8a794',.8)([[x+7,8*i],[x+6,11*i,x+4,i*(19-j*j*.8)]])
 }
 }else if(kind==='fish'){
 let a=11*S(6*u),gold=S(p)>.47,lit=gold?'#ffc690':'#96fcf1'
 path(gold?'#bd8461':sea)([[-21,0],[-38,a-8,-49,a-15],[-41,a,-49,a+15],[-38,a+11,-21,0]])
 path(sea)([[19,-7],[5,-12,-14,-19],[-10,-14,-9,-7]])
 path(grad(13,dark,gold?'#d89566':'#549db8',ice,sea))([[-34,a*.44],[-2,-17,29,-18,49,0],[27,18,-5,11,-34,a*.44]])
 path(null,lit,2)([[-31,a*.4],[2,-3,17,-6,39,-4]])
 o(33,-2,3.5,3.5,dark);o(34,-3,1,1,'white')
 path('#16425b99')([[20,2],[6,6,0,14+4*S(u*5)],[7,4,10,0]])
 }else if(kind==='comb'){
 o(0,0,45,26,'#388dbc44')
 for(let i=-2;i<=2;i++){
 path(null,'#9ad6ed94',1.3)([[-44,0],[0,i*26,44,0]])
 for(let j=0;j<17;j++){let r=(j+t*5%1)/17;o(88*r-44,i*52*r*(1-r),1,2,['#97ffe8','#8bc5ff','#ffd5a9'][j%3])}
 }
 }else{
 for(let i of [-1,1]){
 path('#7bb5dc94')([[14,0],[19,i*(24+6*S(u*3)),41,5*i],[23,0,14,0]])
 }
 path(grad(12,'#a0ddff','#619cd990','#9897be'))([[-3,-8],[18,-15,41,-8,48,0],[30,14,12,12,-3,8]])
 o(-8,0,10,8,sea);o(-10,-2,4,4,ice);o(-11,-2,3,3,dark)
 for(let i=-3;i<=3;i++)path(null,'#a2d9efbf',1.75)([[-14,i],[-22,i*3,-33,i+6*S(u*3+i),i%2?-40:-54,i*3+6*S(3*u-.7+i*.5)]])
 for(let i=0;i<7;i++)o(i*5,3,1.2,1.2,ice)
 }
 c.restore()
}

const shoalCache=new WeakMap()
// Chat and the modal have different widths. Keep one generated reef per view and context.
const readingCache=new WeakMap()
function* reefSteps(bed,front){
  const {width:w,height:h}=bed
  const g=bed.getContext('2d')

  yield* coralSteps(front.getContext('2d'),w,h)
  g.globalAlpha=.32;g.filter='blur(4px) saturate(.5)'
  g.drawImage(front,-w*.13,-h*.033,w*1.32,h)
  yield
  g.globalAlpha=.94;g.filter='brightness(1.95) saturate(1.38)'
  g.drawImage(front,0,0);g.filter='none'
  yield
  g.globalCompositeOperation='source-atop'
  const wash=g.createLinearGradient(0,h*.67,0,h)
  wash.addColorStop(0,'#ffdfa888');wash.addColorStop(.5,'#47cabc54');wash.addColorStop(1,'#11847d6d')
  g.fillStyle=wash;g.fillRect(0,0,w,h)
}
function complete(steps){
 while(!steps.next().done){ /* Same drawing order for synchronous and worker rendering. */ }
}
export function paintReef(bed,front){
 complete(reefSteps(bed,front))
}
export function prepareIdle(context,views){
 let id,bed,front
 function* build(){
  for(const [w,h,book] of views){
   const old=(book?readingCache:shoalCache).get(context)
   if(old?.width===w && old.height===h)continue
   bed=globalThis.document.createElement('canvas')
   bed.width=w;bed.height=h
   front=bed.cloneNode()
   yield* reefSteps(bed,front)
   dispose(front)
   front=undefined
   acceptReef(context,book,bed)
   bed=undefined
  }
 }
 const steps=build()
 function advance(deadline){
  if((deadline.didTimeout||deadline.timeRemaining()>3) && steps.next().done)return
  id=globalThis.requestIdleCallback(advance,{timeout:100})
 }
 id=globalThis.requestIdleCallback(advance,{timeout:100})
 return ()=>{globalThis.cancelIdleCallback(id);dispose(front);dispose(bed)}
}
function dispose(surface){
 if(!surface)return
 if(surface.close)surface.close()
 else surface.width=surface.height=0
}
export function releaseReefs(context){
 for(const cache of [shoalCache,readingCache,nightBeds]){
  dispose(cache.get(context))
  cache.delete(context)
 }
}
export function acceptReef(context,book,bitmap){
 const cache=book?readingCache:shoalCache
 const old=cache.get(context)
 if(old && old.width===bitmap.width && old.height===bitmap.height)dispose(bitmap)
 else {dispose(old);cache.set(context,bitmap)}
}
function sun(c,w,h,t,eco,cache=shoalCache){
 if(!w||!h||!c)return
 const S=Math.sin,F=Sea.fract,wrap=Sea.wrap,scale=Math.min(1.34,w/1190+.27)
 let bed=cache.get(c)
 if(!bed||bed.width!==w||bed.height!==h){
  dispose(bed)
  bed=globalThis.document.createElement('canvas');bed.width=w;bed.height=h
  paintReef(bed,bed.cloneNode());cache.set(c,bed)
 }
 c.save()
 const beam=c.createLinearGradient(0,0,0,h*.74)
 beam.addColorStop(0,'#fffbd8');beam.addColorStop(.55,'#fffdea73');beam.addColorStop(1,'#f8fffd00')
 c.fillStyle=beam
 for(let i=0;i<15;i++){
  const x=w*(.13+.85*F(i)+.012*S(t*.35+i)),d=(x-w*.78)*.46-h*.19,b=w*(.004+.04*F(i+61))
  c.globalAlpha=.085+.055*S(t*.4+i)
  c.beginPath();c.moveTo(x,0);c.lineTo(x+b,0);c.lineTo(x+d+b*3,h*.75);c.lineTo(x+d-b,h*.75);c.fill()
 }
 c.globalAlpha=1
 for(let i=0;i<3;i++){
  const r=wrap([.71,.105,.38][i]+t*(.017+.006*i)),dir=i===1?-1:1
  fauna(c,['ray','turtle','whale'][i],w*((dir<0?1-r:r)*1.66-.33),h*([.34,.64,.15][i]+.064*S(t*.33+i)),[151,123,410][i]*scale,t,16+i,[.41,.49,.16][i],dir)
 }
 for(let i=0;i<4;i++){
  const dir=i%2?-1:1,p=wrap([.47,.22,.8,.44][i]+t*(.024+.003*i)),x=(dir>0?p:1-p)*(w+520*scale)-260*scale
  for(let j=0;j<(eco?6:12);j++){
   const u=x-dir*scale*(j*16+15*S(j*3+t*.22)),z=F(j*3.8+i)
   if(u< -75||u>w+75)continue
   const y=h*(.18+.2*i+.069*S(t*.34+i*2.5-j*.04))+scale*((j%2?1:-1)*j*3.6+12*S(t*.67+j))
   fauna(c,'fish',u,y,scale*(18+31*z),t,j+i*7,.42+.34*z,dir)
  }
 }
 for(let i=0;i<6;i+=2){
  let r=wrap(.15+i*.368-t*(.012+.005*F(i))),x=w*(.5+.424*S(i*3.89+.113*t))
  Sea.medusa(c,x,h*r,(34+45*F(i+3))*scale,t,i+17,true,.5*Math.min(1,r*11,(1-r)*11))
 }
 compositeReef(c,bed,w,h)
 c.strokeStyle='#fffde5'
 for(let j=0;j<45;j++){
  const x=w*F(j+43)+11*S(t*.4+j),y=h*(j%4?.095*F(j):.98-.085*F(j))+4*S(j+t),r=(33+58*F(j+6))*scale
  c.globalAlpha=.19+.13*S(t*.71+j);c.lineWidth=.55+1.34*F(j+7)
  c.beginPath();c.moveTo(x-r,y);c.bezierCurveTo(x-r*.35,y+11*S(j+t*.54),x,y-11,x+r,y+4*S(j+t*.51));c.stroke()
 }
 for(let i=0;i<(eco?40:110);i++){
  c.fillStyle=i%4?'#ffffef':'#15616a';c.globalAlpha=.35+.25*S(t+i)
  c.fillRect(w*wrap(F(i)+.025*S(t*.23+i)),h*wrap(F(i+29)-t*.006),1+F(i),1.7)
 }
 c.restore()
}

function compositeReef(c,bed,w,h){
 // coralSteps starts at the bottom. Its tallest arm rises at most
 // 45 + 54 * sum(.91^k, k=0..6) + stroke, under 350 local units.
 // Retain the displaced background reef and six blur radii as well.
 const reefScale=Math.min(h/790,w/760,1.65)
 const top=Math.max(0,Math.floor(h*(1-.033)-350*reefScale-24))
 c.drawImage(bed,0,top,w,h-top,0,top,w,h-top)
}

const nightBeds = new WeakMap()
function night(g,w,h,t,eco){
 const F=Sea.fract,S=Math.sin,wrap=Sea.wrap
 let bed=nightBeds.get(g)
 if(!bed || bed.width!==w || bed.height!==h){
   dispose(bed)
   bed=globalThis.document.createElement('canvas')
   bed.width=w
   bed.height=h
   complete(coralSteps(bed.getContext('2d'),w,h))
   nightBeds.set(g,bed)
 }
 g.save()
 const scale=Math.min(1.25,w/1150+.26),speed=Math.min(65,w*.054)
 for(let i=0;i<5;i++){
 let dir=i%2?-1:1,r=wrap([.49,.16,.76,.52,.96][i]+(speed*t*(.46+.09*i)+9*S(t+i))/(w+460))
 let cx=(dir>0?r:1-r)*(w+460)-230,cy=h*([.49,.24,.76,.13,.65][i]+.053*S(t*.23+i*3)+.023*S(t*.6+i))
 for(let j=0;j<(eco?6:11);j++){
 let z=F(j+17*i),x=cx-dir*scale*(j*21+19*S(j*17+i+t*.32)),y=cy+scale*((j%2?1:-1)*(j*3+16*z)+9*S(i+t*.9-j*.61))
 if(x> -70&&x<w+70)fauna(g,'fish',x,y,(24+21*z)*scale,t,j+11*i,.38+.4*z,dir)
 }}
 for(let i=0;i<(eco?4:7);i++){
 let dir=i%2?1:-1,x=(wrap(.11+i*.397+dir*t*(.014+.004*S(i)))*1.3-.15)*w
 fauna(g,i%2?'squid':'comb',x,h*(.18+.095*i+.065*S(t*.37+i)),(46+36*F(i))*scale,t,i,.53+.24*S(i),dir)
 }
 for(let i=0;i<(eco?5:9);i+=2){
 let z=F(i*3+8),r=wrap(.62+i*.381-t*(.009+.006*z)),x=w*(.5+.435*S(i*2.91+t*(.078+.05*z))+.036*S(t*.58+i))
 let edge=Math.min(1,Math.abs(x/w-.5)*2.3)
 Sea.medusa(g,x,r*h,(28+52*z)*scale,t,8+i,false,(.36+.61*edge)*(.72+.28*z)*Math.min(1,r*9,(1-r)*8))
 }
 compositeReef(g,bed,w,h)
 for(let i=0;i<110;i++){
 let z=F(i+32)
 g.fillStyle=i%5?'#8ff5e7':'#fbb998';g.globalAlpha=z*(.39+.32*S(t+i))
 g.fillRect(w*wrap(F(i)+.03*S(i+t*.3)),h*wrap(F(i+42)-t*.007),1.9*z,1.9*z)
 }
 g.restore()
}

// Keep encounter state private to this mounted surface.
export function createOcean(context) {
  const schedule = Sea.schedule(31)
  return (w, h, time, light, eco, bookWidth) => {
    context.clearRect(0, 0, w, h)
    if (bookWidth) return reef(context, w, h, time, light, eco, bookWidth)
    if (light) return sun(context, w, h, time, eco)
    Sea.ambient(context, w, h, time, false, eco, false)
    night(context, w, h, time, eco)
    const event = schedule(time, false)
    if (!event) return
    const { kind, id, start, end, calf } = event
    const progress = (time - start) / (end - start)
    const fade = Sea.clamp(7 * Math.min(progress, 1 - progress))
    const small = w < 650
    const s = Math.sin
    if (kind === 'drift' || kind === 'bloom') {
      const count = kind === 'drift' ? 1 : 5 + Math.floor(4 * Sea.fract(id))
      for (let i = 0; i < count; i++) {
        const z = Sea.fract(id + i * 7)
        const x = w * (.046 + .15 * Sea.fract(i + id) + .035 * s(time * .37 + i))
        const y = h * (1.24 - progress * 1.62 + .54 * (z - .45) + .05 * s(i + time * .4))
        if (y > h + 100 || y < -180) continue
        Sea.medusa(context, i % 2 ? w - x : x, y, (18 + 68*z) * Math.min(1, w/760 + .23),
          time, i + id, false, fade * (.44 + .53*z) * (small ? .78 : 1), 0, kind === 'bloom')
      }
      return
    }
    const dir = id % 2 ? -1 : 1
    const x = w * (-.33 + 1.66 * (dir === 1 ? progress : 1 - progress))
    const y = h * ((small ? .13 : .17) + .039 * s(time * .31 + id))
    const size = Math.min(w, h * 1.48) * (kind === 'whale' ? .41 : kind === 'ray' ? .158 : .137) * (1 + .16 * s(id))
    if (x < -size || x > w + size) return
    fauna(context, kind, x, y, size, time, id, fade, dir)
    if (kind === 'whale' && calf) fauna(context, kind, x-dir*size*.42, y+size*.135, size*.41, time, id+1, fade*.85, dir)
  }
}

// Resting reef from the frozen reader03, with live book geometry.
function reef(c,W,H,t,light,eco,bookWidth) {
 const mobile = W < 700
 if (light) {
 sun(c,W,H,t,eco,readingCache)
for(let i of (mobile?[0,3]:[0,3,4,7])){
 let x=mobile?W*(.11+.24*i+.045*Math.sin(t*.54+i)):W*(i%2?.944:.056)+Math.sin(t*.4+i)*24
 let y=mobile?H*.05+Math.sin(i*7+t*.54)*10:H*(.13+i*.109+.031*Math.sin(t*.46+i))
 Sea.medusa(c,x,y,mobile?26+8*Math.sin(i):46+16*Math.cos(i),t,i+31,true,.65)
}
return}
 Sea.ambient(c,W,H,t,false,eco,true)
 let wake=0
 for(let i of (mobile?[0,1,4,7,8]:[0,1,4,7,8,11,12,15,16])){
 let z=Sea.fract(i*3.6+7),a=t*(.22+.12*z)+i*5,margin=(W-bookWidth)/2
 let x=(.15+.74*Sea.fract(7+i))*margin+Math.sin(a)*margin*.125
 let y=H*Sea.wrap(i*.391+.19-t*(.012+.012*z)),size=Math.min(margin*.74,29+z*103)
 if(i%2)x=W-x
 if(mobile||margin<76){
 x=W*((i+.5)/(mobile?9:17)+.022*Math.sin(a));y=H*(i%2?.94:.048)+Math.cos(a)*14+12*Math.sin(i*4);size=12+41*z
 }
 Sea.medusa(c,x,y,size,t,i+8,false,(.18+.73*z*z)*(mobile||margin<76?1:Math.min(1,y/92,(H-y)/96)),wake)
 }
}
