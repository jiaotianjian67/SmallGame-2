// 仅离线对照。服务器按 tick 交给模型完整的一批动作，每次传送后更换尝试号。
const sides = ['N','E','S','W']
// 1.0.1 配色提案，只供离线对照，不引入未注册的包字段。
export const marks=Object.freeze([
  'orange_wool','lime_wool','magenta_wool','yellow_wool',
  'red_wool','white_wool','black_wool','purple_wool',
  'green_wool','pink_wool','brown_wool','cyan_wool',
  'light_gray_wool','gray_wool','light_blue_wool','gold_block'
])
const modes = new Map([['classic',3],['one',1],['race',Infinity]])
export function crossing(a,b) {
  if (![a.x,a.y,a.z,b.x,b.y,b.z].every(Number.isFinite)) throw RangeError('位置无效')
  if (!(a.y>0 && b.y<=0)) return null
  const t=a.y/(a.y-b.y)
  return {x:a.x+(b.x-a.x)*t,z:a.z+(b.z-a.z)*t}
}

// 池西北角为 (0,0)，水面 y=0。固定点精度百万分之一格，贴边不计覆盖。
const unit=1_000_000
export function hit(x,z,closed) {
  if (![x,z].every(Number.isFinite)) throw RangeError('位置无效')
  const [u,v]=[x,z].map(k=>Math.round(k*unit))
  if (Math.min(u,v)<300000 || Math.max(u,v)>10700000) return {error:'池外'}
  for(let i=Math.floor((u-300000)/unit);i<Math.ceil((u+300000)/unit);i++)
    for(let j=Math.floor((v-300000)/unit);j<Math.ceil((v+300000)/unit);j++)
      if(closed.has(i+11*j)) return {error:'压到封格'}
  const i=Math.floor(u/unit), j=Math.floor(v/unit)
  return {cell:i+11*j,d2:(u-i*unit-500000)**2+(v-j*unit-500000)**2}
}

export class Match {
  constructor(mode,n) {
    if(!modes.has(mode)||!Number.isInteger(n)||n<1||n>16) throw RangeError('模式或人数')
    this.mode=mode
    this.closed=new Map()
    this.tick=0
    this.result=null
    this.players=Array.from({length:n},(_,id)=>({
      id,side:sides[id%4],lives:modes.get(mode),points:0,success:0,fail:0,retry:0,
      streak:0,best:0,height:0,attempt:1,due:100,air:false
    }))
  }
  step(events=[]) {
    if(this.result) return []
    const now=this.tick+1
    const taken=new Map(), outcomes=new Map(), groups=new Map()
    for(const e of events) {
      const p=this.players[e.id]
      if(!p?.lives || e.attempt!==p.attempt) continue
      if(taken.has(p)) continue // 上游每人每刻唯一权威事件
      if(e.kind==='side' && !p.air && sides.includes(e.side) ||
         e.kind==='jump' && !p.air || e.kind==='out' && p.air) taken.set(p,e)
      if(e.kind==='land' && p.air) {
        const h=hit(e.x,e.z,this.closed)
        taken.set(p,e)
        if(h.error) outcomes.set(p,h.error)
        else {
          if(!groups.has(h.cell)) groups.set(h.cell,[])
          groups.get(h.cell).push({p,d:h.d2})
        }
      }
    }
    this.tick=now
    for(const [p,e] of taken) {
      if(e.kind==='side') p.side=e.side
      if(e.kind==='jump') p.air=true
      if(e.kind==='out') outcomes.set(p,'场外')
    }
    for(const p of this.players)
      if(p.lives && !p.air && now>=p.due) outcomes.set(p,'起跳超时')
    for(const [cell,list] of groups) {
      const min=Math.min(...list.map(x=>x.d))
      for(const {p,d} of list) outcomes.set(p,d===min?'成功':'重跳')
      const owner=Math.min(...list.filter(x=>x.d===min).map(x=>x.p.id))
      this.closed.set(cell,marks[owner])
    }
    for(const [p,result] of outcomes) {
      if(result==='成功') {
        p.success++; p.points++; p.best=Math.max(p.best,++p.streak); p.height=40
      } else if(result==='重跳') p.retry++
      else {
        p.fail++; p.streak=0
        if(this.mode==='race' || result==='压到封格' || result==='池外' || result==='场外') p.points=Math.max(0,p.points-1)
        else p.lives--
      }
      p.air=false; p.attempt++; p.due=now+100
    }
    const live=this.players.filter(p=>p.lives)
    const race=this.mode==='race'
    if(this.closed.size===121 || (race ? now>=1800 : !live.length || live.length===1 && this.players.length>1)) {
      const eligible=live.length?live:this.players
      const ordered=[...eligible].sort((a,b)=>b.points-a.points || (race?0:b.lives-a.lives))
      const first=ordered[0]
      this.result={tick:now,winners:this.players.length===1?[]:ordered.filter(
        p=>p.points===first.points && p.lives===first.lives).map(p=>p.id)}
    }
    return [...outcomes].map(([p,reason])=>({id:p.id,reason}))
  }
}
