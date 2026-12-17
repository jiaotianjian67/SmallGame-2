// 供核心契约对照。坐标为相对柱顶中心格，单位为格或服务端 tick。
const radii = [0,8,8,7,8,9,10,11,13,14,16,17,19,21,22,24,25]
// 每个正多边形试 360 个起始角，最小化半径偏差与相邻距离极差。
const offsets=[0,0,0,13,0,16,21,0,163,0,0,0,91,44,63,0,177]
export const modes = ['classic','speed','sync','build']

export function layout(n) {
  if (!Number.isInteger(n) || n < 1 || n > 16) throw RangeError('人数须为 1–16')
  const radius = radii[n]
  const width = n <= 4 ? 5 : n <= 8 ? 7 : 9
  const posts = Array.from({length:n}, (_,i) => {
    const a = 2*Math.PI*(i+offsets[n]/360)/n
    return [Math.round(radius*Math.cos(a)) || 0, Math.round(radius*Math.sin(a)) || 0]
  })
  const blocks = new Set()
  function put(x,y,z) {
    const id = [x,y,z].join()
    if (blocks.has(id)) throw Error('重复格 '+id)
    blocks.add(id)
  }
  for (const [x,z] of posts) {
    for (let y=-19;y<=0;y++)
      for(let i=-1;i<=1;i++) for(let j=-1;j<=1;j++) put(x+i,y,z+j)
  }
  const h = (width-1)/2
  for(let x=-h;x<=h;x++) for(let z=-h;z<=h;z++) put(x,0,z)
  return {radius,width,posts,blocks,gifts:n<=4?1:n<=8?2:3}
}

export function clock(mode,t) {
  if (!modes.includes(mode)||!Number.isSafeInteger(t)||t<0) throw RangeError('模式或时刻无效')
  const fast=mode==='speed', scale=fast?2:1, u=t*scale
  const nodes=[[0,-24],[2400,-24],[3000,-12],[3600,-4],[4200,0],[4800,10],[5400,16]]
  let bottom=16
  for (let i=1;i<nodes.length;i++) {
    const [end,b]=nodes[i], [start,a]=nodes[i-1]
    if (u<=end) { bottom=a+(b-a)*(u-start)/(end-start); break }
  }
  const stage=[600,2400,3600,4800,5400].filter(k=>u>=k).length
  return {stage,bottom,protected:u<200,soloEnd:4800/scale,end:5400/scale,
    interval:(fast?[50,50,40,30,30,0]:[100,100,60,40,40,0])[stage],
    center:u>=600&&u<4200, shrink:Math.max(0,Math.min(1,(u-4800)/600))}
}

export function limits(board,state){
  const outer=board.radius+12
  const move=outer-(outer-2)*state.shrink
  return {move,build:Math.min(move,board.radius+8)}
}

export function result(initial,alive,state){
  if(!alive.length) return initial===1?'失败':'无人获胜'
  if(initial===1) return state.stage>=4?'通关':null
  if(alive.length===1) return alive[0]
  return state.stage>=5?'平局':null
}

export class Terrain {
  constructor(board){
    this.board=board
    this.cells=new Map()
    this.count=new Map()
    this.levels=new Map()
    this.tokens=new Map()
    this.serial=0
    this.timers=new Map()
    this.queue=[]
    this.cut=-24
    for(const key of board.blocks)this.record(key,null)
  }
  record(key,id){
    const y=Number(key.split(',')[1])
    if(!this.levels.has(y))this.levels.set(y,new Set())
    this.levels.get(y).add(key)
    this.cells.set(key,id)
    if(id!==null)this.tokens.set(key,++this.serial)
    if(id!==null)this.count.set(id,(this.count.get(id)||0)+1)
  }
  place(id,x,y,z,state){
    const key=[x,y,z].join()
    if(id==null||![x,y,z].every(Number.isInteger)||this.cells.has(key)
      ||y< -8||y>16||(y<=this.cut||y<state.bottom)||Math.hypot(x,z)>limits(this.board,state).build
      ||(this.count.get(id)||0)>=512||this.total()>=4096)return false
    const support=[[1,0,0],[-1,0,0],[0,1,0],[0,-1,0],[0,0,1],[0,0,-1]]
      .some(([a,b,c])=>y+b>=state.bottom&&this.cells.has([x+a,y+b,z+c].join()))
    if(!support)return false
    this.record(key,id)
    return true
  }
  total(){return [...this.count.values()].reduce((s,n)=>s+n,0)}
  remove(key){
    if(!this.cells.has(key))return
    const id=this.cells.get(key)
    if(id!==null)this.count.set(id,this.count.get(id)-1)
    this.levels.get(+key.split(',')[1]).delete(key)
    this.cells.delete(key)
    this.tokens.delete(key)
  }
  break(key,heldTicks){
    if(this.cells.get(key)==null||heldTicks<10||+key.split(',')[1]<=this.cut)return false
    this.remove(key)
    return true
  }
  batch(id,points,state,blocked,expiry){
    if(!points.length||points.length>25||new Set(points.map(q=>q.join())).size!==points.length||
      this.total()+points.length>4096||(this.count.get(id)??0)+points.length>512)return false
    for(const [x,y,z] of points){
      if(![x,y,z].every(Number.isInteger)||y< -8||y>16||y<state.bottom||
         Math.hypot(x,z)>limits(this.board,state).build||this.cells.has([x,y,z].join())||
         blocked([x,y,z]))return false
    }
    const changes=[]
    for(const p of points){
      const key=p.join()
      this.record(key,id)
      changes.push([key,this.tokens.get(key)])
    }
    if(expiry!=null)this.timers.set(expiry,[...(this.timers.get(expiry)??[]),...changes])
    return true
  }
  tick(t,state,budget=128){
    for(const [key,token] of this.timers.get(t)??[])this.queue.push([key,token])
    this.timers.delete(t)
    return this.advance(state.bottom,budget)
  }
  advance(bottom,budget=128){
    for(let y=this.cut+1;y<bottom;y++)
      if(this.levels.has(y))this.queue.push(...this.levels.get(y))
    this.cut=Math.max(this.cut,Math.ceil(bottom)-1)
    const slice=this.queue.splice(0,Math.min(128,budget))
    for(const entry of slice){
      if(!Array.isArray(entry))this.remove(entry)
      else if(this.tokens.get(entry[0])===entry[1])this.remove(entry[0])
    }
    return slice.length
  }
}
