import {readFileSync} from 'node:fs'
import {clock,modes} from './arena.mjs'

export const pool=readFileSync(new URL('./pool.csv',import.meta.url),'utf8').trim()
  .split(/\r?\n/).slice(1).map(line=>{
    const [key,name,category,tier,min,max,weight,allowed,kind]=line.split(',')
    return {key,name,category,tier:+tier,min:+min,max:+max,weight:+weight,allowed,kind}
  })

export function seedRandom(seed){
  let s=seed>>>0
  return n=>{
    if(!Number.isSafeInteger(n)||n<1)throw RangeError('抽取范围')
    s=(Math.imul(s,1664525)+1013904223)>>>0
    return Math.floor(s/4294967296*n)
  }
}
function pick(options,weight,rng){
  let ticket=rng(options.reduce((n,v)=>n+weight(v),0))
  for(const item of options)if((ticket-=weight(item))<0)return item
  throw Error('无可用候选')
}
export function weights(mode,t){
  const stage=clock(mode,t).stage
  if(!stage)return [60,25,12,3,0]
  if(stage===1)return mode==='speed'?[38,30,20,10,2]:[50,25,15,8,2]
  return [35,28,22,12,3]
}
const guarded=new Set(['swap','wind_charge','iron_sword','crossbow','rewind','water_bucket'])
export function catalog(mode){
  if(!modes.includes(mode))throw RangeError('模式')
  return pool.filter(x=>x.allowed.includes('csrb'[modes.indexOf(mode)]))
}

// Independent base histories. Extra grants do not advance the stream.
export class Deck {
  constructor(mode,seed){
    this.mode=mode
    this.items=catalog(mode)
    this.rng=seedRandom(seed)
    this.history=[]
  }
  draw(t){
    const history=this.history, last=history.at(-1), prev=history.at(-2)
    const force=!!prev&&last.category!=='建筑'&&prev.category!=='建筑'
    const weightsAt=weights(this.mode,t)
    const stage=clock(this.mode,t).stage
    const allowed=this.items.filter(x=>{
      if(force&&x.category!=='建筑')return false
      if(last?.key===x.key||last?.category===x.category&&prev?.category===x.category)return false
      if(x.category==='娱乐'&&history.slice(-3).some(h=>h.category==='娱乐'))return false
      if(x.tier>=3&&history.slice(x.tier===3?-2:-6).some(h=>h.tier===x.tier))return false
      if(t<400&&guarded.has(x.key))return false
      if(stage>=4&&x.key==='rescue')return false
      return !force||x.max>=12
    })
    const tiers=[...new Set(allowed.map(x=>x.tier))]
    const tier=pick(tiers,k=>weightsAt[k],this.rng)
    const item=pick(allowed.filter(x=>x.tier===tier),x=>x.weight,this.rng)
    const lo=force?12:item.min
    const hi=this.mode==='speed'&&item.category==='建筑'?Math.max(lo,item.max-4):item.max
    const award={...item,amount:lo+this.rng(hi-lo+1),force,t}
    history.push(award)
    if(history.length>6)history.shift()
    return award
  }
}
export function schedule(mode,seed,solo=false){
  const deck=new Deck(mode,seed), out=[]
  let last=0
  for(let t=0;;t++){
    const state=clock(mode,t)
    if(t>=(solo?state.soloEnd:state.end))break
    if(t===0||t-last>=clock(mode,last).interval){
      const {key,amount,tier,category,force}=deck.draw(t)
      out.push({t,key,amount,tier,category,force,preview:Math.max(last,t-40)})
      last=t
    }
  }
  return out
}

export class Rewards {
  constructor(room,player){
    this.room=room
    this.player=player
    this.seen=new Set()
    this.slots=[]
    this.pending=[]
    this.expired=[]
    this.online=true
    this.alive=true
  }
  issue(room,serial,groups){
    if(!this.alive||this.room!==room||this.seen.has(serial))return false
    if(groups.length<1||groups.length>3)throw RangeError('奖次组数')
    this.seen.add(serial)
    if(!this.online)return false
    this.pending.push({serial,groups:structuredClone(groups)})
    this.flush()
    if(this.pending.length>3)this.expired.push(this.pending.shift().serial)
    return true
  }
  flush(){
    if(!this.online||!this.alive)return
    while(this.pending.length&&this.slots.length+this.pending[0].groups.length<=35)
      this.slots.push(...this.pending.shift().groups)
  }
  clear(){
    this.alive=false
    this.slots.length=this.pending.length=0
  }
}
