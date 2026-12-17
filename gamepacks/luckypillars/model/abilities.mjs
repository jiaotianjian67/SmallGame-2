import {pool,pick,Deck,weights} from './draw.mjs'

export const definitions=new Map(pool.map(x=>[x.key,x]))
const chain=new Set(['coin','dice','kit','box','hourglass','star'])
export function extra(s,{tier,building=false,exclude}={}){
  const items=s.allowed.filter(i=>(tier===undefined||i.tier===tier)&&(!building||i.category==='建筑')&&
    i.key!==exclude&&!chain.has(i.key)&&!(s.tick<400&&['swap','iron_sword','crossbow','rewind','wind_charge','water_bucket'].includes(i.key))&&
    !(s.tick>=s.state.soloEnd&&i.key==='rescue'))
  if(!items.length)return null
  const table=weights(s.mode,s.tick)
  const levels=[...new Set(items.map(v=>v.tier))].filter(n=>table[n]>0)
  if(tier===undefined&&!levels.length)return null
  const level=tier??pick(levels,n=>table[n],s.draw)
  const i=pick(items.filter(v=>v.tier===level),v=>v.weight,s.draw)
  const max=s.mode==='speed'&&i.category==='建筑'?Math.max(i.min,i.max-4):i.max
  return {key:i.key,amount:i.min+s.draw(max-i.min+1),tier:i.tier}
}

export function loadout(mode,seed){
  return {deck:new Deck(mode,seed),due:0,preview:null,lucky:0,stats:{
    base:0,tiers:[0,0,0,0,0],placed:0,broken:0,used:0,gifts:0,loot:0,rescues:0},
    effects:new Map(),lastUse:-1,lastBuild:-1,health:20,food:20}
}
export function prepare(s,p){
  if(p.preview||p.due-s.tick>40||p.due>=(s.players.length===1?s.state.soloEnd:s.state.end))return
  const {key,tier,amount}=p.deck.draw(p.due,p.lucky>0)
  if(p.lucky)p.lucky--
  p.preview={key,tier,amount}
}
export function award(s,p,items,serial,queue=true){
  if(!items.every(v=>s.keys.has(v?.key))||!p.pack.issue(s.room,serial,items,queue))return false
  for(const item of items){
    const def=definitions.get(item.key)
    p.stats.tiers[def.tier]++
    if(def.tier===4)s.announce(p,def.name)
  }
  const last=items.at(-1)
  p.notice={key:last.key,amount:last.amount,tier:definitions.get(last.key).tier,until:s.tick+40}
  return true
}
export function supply(s,p){
  prepare(s,p)
  if(p.due!==s.tick||!p.preview)return
  if(award(s,p,[p.preview],'base-'+s.tick))p.stats.base++
  p.preview=null
  p.due+=s.state.interval
  prepare(s,p)
}

function construct(s,p,key,dir,blocked){
  const [x,y,z]=p.position.map(Math.floor)
  const points=[]
  if(key==='wand'){
    if(!['1,0','-1,0','0,1','0,-1'].includes(dir?.join()))return false
    if(!s.terrain.cells.has([x,y,z].join()))return false
    for(let i=1;i<=5;i++)points.push([x+i*dir[0],y,z+i*dir[1]])
  }else{
    const r=key==='cloud'?1:2
    for(let i=-r;i<=r;i++)for(let j=-r;j<=r;j++)points.push([x+i,y-1,z+j])
  }
  if(s.writes+points.length>128||!s.terrain.batch(p.id,points,s.state,blocked,
       s.tick+(key==='cloud'?100:200)))return false
  s.writes+=points.length
  p.stats.placed+=points.length
  return true
}

// Observer supplies server geometry predicates. Missing collision/landing checks fail closed.
export function use(s,id,slot,{target,dir,safe=()=>false,blocked=()=>true,automatic=false}={}){
  const p=s.players[id]
  if(!p||!s.valid(p)||p.lastUse===s.tick||slot==='cursor')return false
  const key=p.pack.at(slot)?.key
  if(!s.keys.has(key)||definitions.get(key).category!=='幸运'||automatic!==(key==='rescue'))return false
  let groups=[]
  switch(key){
    case 'coin':groups=[extra(s,{tier:s.draw(2)})];break
    case 'kit':groups=[extra(s,{building:true})];break
    case 'box':groups=Array.from({length:3},()=>extra(s));break
    case 'dice':{
      const current=p.pack.at(target)
      if(!Number.isInteger(target)||target===slot||!current||chain.has(current.key))return false
      groups=[extra(s,{exclude:current.key})]
      if(!groups[0])return false
      p.pack.take(target,current.amount)
      break
    }
    case 'hourglass':
      if(p.due<=s.tick+1||p.due>=(s.players.length===1?s.state.soloEnd:s.state.end))return false
      p.due=s.tick+Math.ceil((p.due-s.tick)/2)
      prepare(s,p)
      break
    case 'star':
      if(p.lucky)return false
      p.lucky=3
      break
    case 'feather':
      if(p.effects.has(key))return false
      p.effects.set(key,s.state.end)
      break
    case 'guard':
      if(p.effects.has(key))return false
      p.effects.set(key,s.tick+60)
      break
    case 'magnet':{
      let taken=0
      for(const [k,d] of s.drops){
        if(d.type==='item'&&s.claim(s.room,id,k,true)&&++taken===8)break
      }
      if(!taken)return false
      break
    }
    case 'cloud':case 'miracle':case 'wand':
      if(!construct(s,p,key,dir,blocked))return false
      break
    case 'rescue':case 'rewind':
      if(!s.returnTo(id,automatic,safe))return false
      if(automatic)p.stats.rescues++
      break
    case 'swap':{
      const others=s.players.filter(v=>v!==p&&s.valid(v)&&safe(p.position,v.id)&&safe(v.position,id))
      if(!others.length||!s.swap(id,others[s.draw(others.length)].id,safe))return false
      break
    }
    default:return false
  }
  if(!p.pack.take(slot))throw Error('道具事务状态漂移')
  p.lastUse=s.tick
  p.stats.used++
  p.pack.flush()
  if(groups.length&&!award(s,p,groups,'bonus-'+s.tick))throw Error('奖励事务状态漂移')
  return true
}
