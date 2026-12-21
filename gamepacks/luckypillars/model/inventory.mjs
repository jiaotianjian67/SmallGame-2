import {catalog,pool} from './draw.mjs'

// Slots 0..7 are hotbar, 8..34 are storage. No numeric address for the menu.
const extra=['offhand','helmet','chestplate','leggings','boots','cursor']
const storage=i=>Number.isInteger(i)&&i>=0&&i<35
const valid=i=>storage(i)||extra.includes(i)
// MatchStorage e884d03 reserves index 8 for the menu.
export function coreSlot(slot){
  if(!valid(slot))throw RangeError('invalid model slot')
  if(storage(slot))return slot<8?slot:slot+1
  return 36+extra.indexOf(slot)
}
export function localSlot(slot){
  if(!Number.isInteger(slot)||slot<0||slot===8||slot>41)throw RangeError('invalid core slot')
  if(slot>=36)return extra[slot-36]
  return slot<8?slot:slot-1
}
const virtualLimits=new Map(pool.filter(v=>v.kind!=='原版').map(v=>[v.key,v.kind==='效果'?2:1]))
export function cap(key){
  if(virtualLimits.has(key))return virtualLimits.get(key)
  if(['snowball','egg','ender_pearl'].includes(key))return 16
  if(/_(helmet|chestplate|leggings|boots|sword)$/.test(key)||
    ['water_bucket','cake','bow','crossbow','shield'].includes(key))return 1
  return 64
}
const same=(a,b)=>a.key===b.key&&a.color===b.color&&a.wear===b.wear
function insert(slots,groups){
  const out=structuredClone(slots)
  for(const g of groups){
    const item=structuredClone(g)
    const max=cap(item.key)
    for(const existing of out){
      if(!existing||!same(existing,item))continue
      const n=Math.min(max-existing.amount,item.amount)
      existing.amount+=n
      item.amount-=n
      if(!item.amount)break
    }
    if(!item.amount)continue
    const free=out.findIndex(v=>!v)
    if(free>=0)out[free]=item
    else if(out.length<35)out.push(item)
    else return null
  }
  return out
}

export class Rewards {
  constructor(room,player,mode='classic'){
    this.room=room
    this.player=player
    this.mode=mode
    this.allowed=new Set(catalog(mode).map(v=>v.key))
    this.seen=new Set()
    this.lastSerial=-1
    this.notify=()=>true // Standalone simulation accepts delivery synchronously.
    this.slots=[]
    this.gear=new Map()
    this.pending=[]
    this.expired=[]
    this.online=true
    this.alive=true
    this.revision=0
  }
  oldest(){return this.pending[0]?.serial??-1}
  issueBatch(room,serial,groups,notified=-1){
    if(!this.alive||!this.online||this.room!==room||
       !Number.isSafeInteger(serial)||serial<=this.lastSerial)return 'REJECTED'
    if(!Array.isArray(groups)||!groups.length||groups.length>3||
       groups.some(g=>!this.allowed.has(g?.key)||!Number.isInteger(g.amount)||g.amount<1||g.amount>cap(g.key)))return 'REJECTED'
    if(this.pending.length===3){
      if(notified!==this.oldest())return 'NOTICE_REQUIRED'
      this.expired.push(this.pending.shift().serial)
    }
    this.lastSerial=serial
    this.pending.push({serial,groups:structuredClone(groups)})
    this.flush()
    return this.pending.length?'QUEUED':'APPLIED'
  }
  // Source event keys remain distinct from the per-player numeric award sequence.
  issue(room,event,groups,queue=true){
    if(!this.alive||this.room!==room||this.seen.has(event))return false
    if(!this.online){this.seen.add(event);return false}
    if(!queue&&this.pending.length)return false
    const serial=typeof event==='number'?event:this.lastSerial+1
    if(!queue&&(!Array.isArray(groups)||!groups.length||groups.length>3||
      groups.some(g=>!this.allowed.has(g?.key))||!insert(this.slots,groups)))return false
    let status=this.issueBatch(room,serial,groups)
    if(status==='NOTICE_REQUIRED'){
      const oldest=this.oldest()
      if(!this.notify(oldest))return false
      status=this.issueBatch(room,serial,groups,oldest)
    }
    if(status!=='APPLIED'&&status!=='QUEUED')return false
    this.seen.add(event)
    return true
  }
  flush(){
    if(!this.online||!this.alive)return
    while(this.pending.length){
      const next=insert(this.slots,this.pending[0].groups)
      if(!next)return
      this.slots=next
      this.pending.shift()
      this.revision++
    }
  }
  at(slot){return storage(slot)?this.slots[slot]:this.gear.get(slot)}
  put(slot,item){
    if(storage(slot))this.slots[slot]=item??null
    else if(item)this.gear.set(slot,item)
    else this.gear.delete(slot)
    this.revision++
  }
  fits(slot,item){
    return !item||storage(slot)||['offhand','cursor'].includes(slot)||
      this.mode!=='build'&&item.key.endsWith('_'+slot)
  }
  move(room,revision,from,to,n){
    if(room!==this.room||revision!==this.revision||!this.alive||!this.online||
       !valid(from)||!valid(to)||from===to)return false
    const a=this.at(from),b=this.at(to)
    if(!a||!this.fits(to,a)||!Number.isInteger(n)||n<1||n>a.amount)return false
    if(b&&!same(a,b)){
      if(n!==a.amount||!this.fits(from,b))return false
      this.put(from,b)
      this.put(to,a)
    }else{
      if((b?.amount??0)+n>cap(a.key))return false
      this.put(to,{...a,amount:(b?.amount??0)+n})
      this.put(from,a.amount===n?null:{...a,amount:a.amount-n})
    }
    this.flush()
    return true
  }
  take(slot,n=1){
    const item=this.at(slot)
    if(!this.alive||!this.online||!item||!Number.isInteger(n)||n<1||n>item.amount)return null
    this.put(slot,n===item.amount?null:{...item,amount:item.amount-n})
    return {...item,amount:n}
  }
  groups(){return [...this.slots,...this.gear.values()].filter(Boolean)}
  clear(){
    this.alive=false
    this.slots.length=this.pending.length=0
    this.gear.clear()
    this.seen.clear()
    this.expired.length=0
    this.revision++
  }
}

// Offline lifecycle oracle. Persistence is represented by a snapshot, never by player files.
export class Escrow {
  constructor(records=[]){this.records=new Map(structuredClone(records))}
  enter(room,id,state){
    if(this.records.has(id)||!state||!Array.isArray(state.items)||state.items.length!==36||
        !Array.isArray(state.armor)||state.armor.length!==4||
        ['health','food','selected'].some(k=>!Number.isFinite(state[k]))||
        ['effects','offhand','cursor','position','mode'].some(k=>!(k in state)))return null
    this.records.set(id,structuredClone({room,state}))
    return new Rewards(room,id)
  }
  snapshot(){return structuredClone([...this.records])}
  restore(room,id,write){
    const saved=this.records.get(id)
    if(!saved||saved.room!==room||!write(structuredClone(saved.state)))return false
    this.records.delete(id)
    return true
  }
}
