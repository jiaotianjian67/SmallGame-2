// 仅离线对照。服务器按 tick 交给模型完整的一批动作，每次传送后更换尝试号。
const sides = ['N','E','S','W']
// 1.0.1 配色提案，只供离线对照，不引入未注册的包字段。
export const marks=Object.freeze([
  'orange_wool','lime_wool','magenta_wool','yellow_wool',
  'red_wool','white_wool','black_wool','purple_wool',
  'green_wool','pink_wool','brown_wool','cyan_wool',
  'light_gray_wool','gray_wool','light_blue_wool','gold_block'
])
const modes = new Map([['classic',Infinity],['one',20],['race',Infinity],['cover',Infinity]])
export function crossing(a,b) {
  if (![a.x,a.y,a.z,b.x,b.y,b.z].every(Number.isFinite)) throw RangeError('位置无效')
  if (!(a.y>0 && b.y<=0)) return null
  const t=a.y/(a.y-b.y)
  return {x:a.x+(b.x-a.x)*t,z:a.z+(b.z-a.z)*t}
}

// 池西北角为 (0,0)，水面 y=0。固定点精度百万分之一格，贴边不计覆盖。
const unit=1_000_000
export function hit(x,z,closed,cover=false) {
  if (![x,z].every(Number.isFinite)) throw RangeError('位置无效')
  const [u,v]=[x,z].map(k=>Math.round(k*unit))
  const i=Math.floor(u/unit), j=Math.floor(v/unit)
  const inside=(x,z)=>x>=0 && z>=0 && x<11 && z<11
  const open=(x,z)=>inside(x,z) && (cover || !closed.has(x+11*z))
  if(open(i,j)) return {cell:i+11*j,d2:(u-i*unit-500000)**2+(v-j*unit-500000)**2}
  // 中心非水时，正面积覆盖任一蓝格即可免费重跳。只读本刻封格前的快照。
  const half=300000
  for(let x=Math.max(0,Math.floor((u-half)/unit));x<Math.min(11,Math.ceil((u+half)/unit));x++)
    for(let z=Math.max(0,Math.floor((v-half)/unit));z<Math.min(11,Math.ceil((v+half)/unit));z++)
      if(open(x,z)) return {error:'重跳'}
  return {error:inside(i,j)?'压到封格':'池外'}
}

export class Match {
  constructor(mode,n) {
    if(!modes.has(mode)||!Number.isInteger(n)||n<1||n>16) throw RangeError('模式或人数')
    this.mode=mode
    this.closed=new Map()
    this.tick=0
    this.result=null
    this.players=Array.from({length:n},(_,id)=>({
      id,side:sides[id%4],health:modes.get(mode),points:0,success:0,fail:0,retry:0,
      streak:0,best:0,height:0,attempt:1,due:100,air:false
    }))
  }
  step(events=[]) {
    if(this.result) return []
    const cover=this.mode==='cover'
    const now=this.tick+1
    const taken=new Map(), outcomes=new Map(), groups=new Map()
    for(const e of events) {
      const p=this.players[e.id]
      if(!p?.health || e.attempt!==p.attempt) continue
      if(taken.has(p)) continue // 上游每人每刻唯一权威事件
      if(e.kind==='side' && !p.air && sides.includes(e.side) ||
         e.kind==='jump' && !p.air || e.kind==='out' && p.air) taken.set(p,e)
      if(e.kind==='land' && p.air) {
        const h=hit(e.x,e.z,this.closed,cover)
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
      if(p.health && !p.air && now>=p.due) outcomes.set(p,'起跳超时')
    for(const [cell,list] of groups) {
      const min=Math.min(...list.map(x=>x.d))
      if(cover){
        const contenders=list.filter(x=>x.d===min)
        const current=this.closed.get(cell)
        const winner=contenders.length===1?contenders[0].p:null
        for(const {p} of list) outcomes.set(p,'重跳')
        if(winner && current!==marks[winner.id]){
          outcomes.set(winner,'成功')
          this.closed.set(cell,marks[winner.id])
        }
        continue
      }
      for(const {p,d} of list) outcomes.set(p,d===min?'成功':'重跳')
      const owner=Math.min(...list.filter(x=>x.d===min).map(x=>x.p.id))
      this.closed.set(cell,marks[owner])
    }
    if(cover){
      // 参考模型直接按最终版面计分，独立核对核心的逐格增减。
      for(const p of this.players)p.points=0
      for(const color of this.closed.values())this.players[marks.indexOf(color)].points++
    }
    for(const [p,result] of outcomes) {
      if(result==='成功') {
        p.success++
        if(!cover)p.points++
        p.best=Math.max(p.best,++p.streak)
        p.height=40
      } else if(result==='重跳') p.retry++
      else {
        p.fail++; p.streak=0
        if(!cover) p.points=Math.max(0,p.points-1)
        if(this.mode==='one' && (result==='压到封格' || result==='池外' || result==='场外'))
          p.health=Math.max(0,p.health-2)
      }
      p.air=false; p.attempt++; p.due=now+100
    }
    const live=this.players.filter(p=>p.health)
    if((!cover && this.closed.size===121) || now>=1800 || !live.length) {
      const best=Math.max(...live.map(p=>p.points))
      this.result={tick:now,winners:this.players.length===1?[]:live.filter(
        p=>p.points===best).map(p=>p.id)}
    }
    return [...outcomes].map(([p,reason])=>({id:p.id,reason}))
  }
}
