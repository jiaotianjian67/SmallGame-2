// 新场地离线参照，只供核心接入前的差异测试，不打入 L1 包。
import {layout,clock} from './arena.mjs'
import {catalog,seedRandom,pick,weights} from './draw.mjs'

export const floor=135,top=319,radius=30
export function arena(n,prepHalfDepth,margin=0){
  if(![prepHalfDepth,margin].every(v=>Number.isInteger(v)&&v>=0&&v<=24))
    throw RangeError('准备区或外围尺寸')
  // 准备区在 Z=-40，连同外饰至少留一格空气。
  const z0=Math.max(0,-40+prepHalfDepth+radius+margin+2)
  const blocks=new Map()
  const posts=layout(n).posts.map(([x,z])=>[x,z+z0])
  for(let x=-radius;x<=radius;x++)for(let z=-radius;z<=radius;z++){
    if(x*x+z*z<=radius*radius)blocks.set([x,floor,z+z0].join(),'glass')
  }
  for(const [x,z] of posts)for(let y=141;y<=160;y++)
    blocks.set([x,y,z].join(),'bedrock')
  return {posts,blocks,z0}
}

export function frontier(mode,tick){
  const state=clock(mode,tick)
  const start=state.soloEnd/2
  const progress=Math.max(0,Math.min(1,(tick-start)/(state.end-start)))
  return {radius:radius-(radius-2)*progress,lava:160+state.bottom,protected:state.protected,done:tick>=state.end}
}

export function canPlace(board,state,x,y,z){
  return !state.done && [x,y,z].every(Number.isInteger) && y<=top && y>floor &&
    y>=state.lava && Math.hypot(x,z-board.z0)<=state.radius &&
    !board.blocks.has([x,y,z].join())
}

// 仅排时间，不额外发奖。预警早于品质锁定，补给事件占用下一轮。
export function events(mode,seed){
  const options=mode==='sync'?['build','gravity']:['build','shared','gravity']
  const rng=seedRandom(seed),out=[]
  const interval=mode==='speed'?300:600
  const {soloEnd}=clock(mode,0)
  let previous
  for(let tick=interval;tick<soloEnd;tick+=interval){
    const choices=options.filter(e=>e!==previous)
    const kind=choices[rng(choices.length)]
    out.push({kind,warn:tick-60,tick,end:tick+(kind==='gravity'?100:1)})
    previous=kind
  }
  return out
}

// 保护结束后按比赛时钟每秒检查一次，跌出底板另判淘汰。
export function exposure(state,feet,z0,tick,nextHit=0){
  const [x,y,z]=feet
  if(state.done||state.protected||tick%20!==0||y<floor+1||tick<nextHit)return {damage:0,nextHit}
  const damage=y<state.lava?4:Math.hypot(x,z-z0)>state.radius+1e-6?2:0
  return {damage,nextHit:damage?tick+20:nextHit}
}

// 模拟活动期的一次抽取。只有所有人的保底、冷却都兼容，才会临时同步。
export function supplies(mode,n,seed){
  if(!Number.isInteger(n)||n<1||n>16)throw RangeError('人数')
  const history=Array.from({length:n},()=>[])
  const rng=seedRandom(seed),result=[]
  const plan=events(mode,seed)
  let previousEvent
  const pool=catalog(mode).filter(x=>x.key!=='hourglass')
  const delayed=new Set(['swap','wind_charge','iron_sword','crossbow','rewind','water_bucket'])
  const end=clock(mode,0)
  for(let tick=0;tick<(n===1?end.soloEnd:end.end);tick+=100){
    let event=plan.find(e=>e.tick===tick)?.kind
    const odds=weights(mode,tick)
    const allowed=history.map(h=>pool.filter(x=>{
      if(!odds[x.tier]||tick<400&&delayed.has(x.key)||tick>=end.soloEnd&&x.key==='rescue')return false
      if(x.key===h.at(-1)?.key)return false
      if(h.length>=2){
        const prev=h.slice(-2)
        if(prev.every(p=>p.category!=='建筑')&&x.category!=='建筑')return false
        if(prev.every(p=>p.category===x.category))return false
      }
      if(x.category==='娱乐'&&h.slice(-3).some(p=>p.category==='娱乐'))return false
      return x.tier<3||!h.slice(x.tier===3?-2:-6).some(p=>p.tier===x.tier)
    }))
    function draw(items){
      const tier=pick([...new Set(items.map(x=>x.tier))],t=>odds[t],rng)
      return pick(items.filter(x=>x.tier===tier),x=>x.weight,rng)
    }
    const build=allowed.map(items=>items.filter(x=>x.category==='建筑'))

    const common=event==='shared'?allowed[0].filter(x=>allowed.every(items=>items.includes(x))):[]
    if(event){
      if(event==='build'&&build.some(items=>!items.length)||event==='shared'&&!common.length||event===previousEvent)
        event=previousEvent==='gravity'?(build.every(items=>items.length)?'build':null):'gravity'
      if(event)previousEvent=event
    }
    const choices=event==='build'?build:allowed
    const shared=mode==='sync'?draw(choices[0]):event==='shared'?draw(common):null
    const awards=choices.map((items,i)=>{
      const item=shared??draw(items)
      history[i].push(item)
      if(history[i].length>6)history[i].shift()
      return {key:item.key,count:1,category:item.category}
    })
    const until=event?tick+(event==='gravity'?100:1):null
    result.push({tick,event,until,awards})
  }
  return result
}
