import {Terrain,clock,limits,result,layout} from './arena.mjs'
import {Rewards} from './inventory.mjs'
import {catalog,seedRandom} from './draw.mjs'
import {award,extra,loadout,supply,use,definitions} from './abilities.mjs'

// 无 Minecraft 写入。只模拟本房事件的逻辑次序，坐标用玩家脚底相对柱顶高度。
export class Session {
  constructor(room,mode,n,seed){
    this.room=room
    this.mode=mode
    this.board=layout(n)
    this.draw=seedRandom(seed^0x7711)
    this.allowed=catalog(mode)
    this.keys=new Set(this.allowed.map(i=>i.key))
    this.terrain=new Terrain(this.board)
    this.state=clock(mode,0)
    this.alerts=[]
    this.reports=new Map()
    this.players=this.board.posts.map(([x,z],id)=>({
      id,position:[x,0,z],pack:new Rewards(room,id,mode),
      ...loadout(mode,mode==='sync'?seed:seed+id),until:null,
      reason:null,rescued:false,history:new Map(),gifts:new Set()
    }))
    for(const p of this.players)p.pack.notify=serial=>{
      p.overflow={serial,until:this.tick+40}
      return true
    }
    this.tick=-1
    this.finished=null
    this.drops=new Map()
    this.serial=0
  }
  announce(p,name){
    if(this.alerts.length<16)this.alerts.push({player:p.id,name})
  }
  hud(id){
    const p=this.players[id],t=this.tick
    if(!p||!p.pack.online||this.finished)return null
    const first=this.mode==='speed'?300:600
    const center=first+Math.max(0,Math.ceil((t-first+1)/400))*400
    const remaining=this.state.soloEnd-t
    return {stage:this.state.stage,alive:this.players.filter(q=>!q.reason).length,
      time:t,reason:p.reason,bottom:this.state.bottom,
      warning:remaining>0&&remaining<=100&&this.players.length>1?'即将加时':this.state.stage>=4?'加时缩圈':
        t>=(this.mode==='speed'?1100:2300)?'虚空上涨':null,
      center:clock(this.mode,center).center?center-t:null,
      next:p.reason||p.due>=(this.players.length===1?this.state.soloEnd:this.state.end)?null:p.due-t,
      preview:p.reason?null:p.preview?.tier??null,
      overflow:p.overflow?.until>t?p.overflow.serial:null,
      notice:p.notice?.until>t?p.notice:null}
  }
  disconnect(id){
    const p=this.players[id]
    if(!p.pack.online||p.reason||this.finished)return false
    p.pack.online=false
    p.until=this.tick+200
    return true
  }
  reconnect(id){
    const p=this.players[id]
    if(p.until===null||this.tick>=p.until||p.reason||this.finished)return false
    p.until=null
    p.pack.online=true
    p.pack.flush()
    return true
  }
  inBounds([x,y,z]){
    const state=clock(this.mode,this.tick)
    return y>=state.bottom&&Math.hypot(x,z)<=limits(this.board,state).move+1e-6
  }
  valid(p){return !!p&&this.tick>=0&&!this.finished&&p.pack.online&&!p.reason}
  returnTo(id,rescue,safe){
    const p=this.players[id]
    if(!this.valid(p))return false
    if(rescue&&(p.rescued||this.tick>=clock(this.mode,this.tick).soloEnd||
       p.position[1]>=clock(this.mode,this.tick).bottom))return false
    const candidates=rescue?[...p.history.values()].reverse():[p.history.get(this.tick-100)]
    const at=candidates.find(q=>q&&this.inBounds(q)&&safe(q,id))
    if(!at)return false
    p.position=[...at]
    if(rescue)p.rescued=true
    return true
  }
  swap(a,b,safe){
    const p=this.players[a],q=this.players[b]
    if(a===b||!this.valid(p)||!this.valid(q)||clock(this.mode,this.tick).protected||
       !this.inBounds(p.position)||!this.inBounds(q.position)||
       !safe(p.position,b)||!safe(q.position,a))return false
    const temp=p.position
    p.position=q.position
    q.position=temp
    return true
  }
  drop(id,index){
    const p=this.players[id]
    if(!this.valid(p)||!Number.isInteger(index)||index<0||index>=p.pack.slots.length||
       [...this.drops.values()].filter(x=>x.type==='item').length>=64)return false
    const item=p.pack.at(index)
    if(!item)return false
    const key=this.spawn('item',p.position,[p.pack.take(index,item.amount)],this.tick+300)
    p.pack.flush()
    return key
  }
  spawn(type,at,groups,expires){
    const key=++this.serial
    this.drops.set(key,{type,at:[...at],groups,expires,round:this.tick})
    return key
  }
  claim(room,id,key,magnet=false){
    const p=this.players[id],d=this.drops.get(key)
    if(!d||room!==this.room||!this.valid(p)||d.expires<=this.tick||!this.inBounds(d.at))return false
    if(Math.hypot(...d.at.map((v,i)=>v-p.position[i]))>(magnet&&d.type==='item'?6:1.5))return false
    if(d.type==='gift'&&p.gifts.has(d.round))return false
    if(d.type==='gift'){
      if(!award(this,p,d.groups,'drop-'+key))return false
      p.stats.gifts++
    }else{
      if(!p.pack.issue(room,'drop-'+key,d.groups,d.type==='loot'))return false
      if(d.type==='loot')p.stats.loot++
    }
    this.drops.delete(key)
    if(d.type==='gift')p.gifts.add(d.round)
    return true
  }
  advance(deaths=new Map(),safe=()=>false){
    if(this.finished)return
    const t=++this.tick,state=clock(this.mode,t)
    this.state=state
    this.writes=this.terrain.tick(t,state)
    this.alerts.length=0
    const active=[]
    for(const p of this.players){
      if(p.reason)continue
      for(const [effect,end] of p.effects)if(t>=end)p.effects.delete(effect)
      let reason=deaths.get(p.id)??(p.until!==null&&t>=p.until?'超时':
        p.health<=0?'生命':p.position[1]<state.bottom?'虚空':!this.inBounds(p.position)?'越界':null)
      if(reason==='虚空'){
        const slot=p.pack.at('offhand')?.key==='rescue'?'offhand':p.pack.slots.findIndex(v=>v?.key==='rescue')
        if(slot!==-1&&use(this,p.id,slot,{safe,automatic:true}))reason=null
      }
      if(reason){
        p.reason=reason
        p.out=t
        p.effects.clear()
        if(['生命','虚空','对抗','跌落','远程命中'].includes(reason)){
          const at=[...p.history.values()].reverse().find(q=>this.inBounds(q)&&safe(q,p.id))
          const groups=[]
          const held=p.pack.groups()
          while(at&&groups.length<3&&held.length)
            groups.push(...held.splice(this.draw(held.length),1))
          if(groups.length)this.spawn('loot',at,groups,t+300)
        }
        p.pack.clear()
      } else {
        active.push(p)
        p.history.delete(t-101)
        if(p.pack.online&&safe(p.position,p.id))p.history.set(t,[...p.position])
      }
    }
    this.finished=result(this.players.length,active.map(p=>'P'+p.id),state)
    if(this.finished){
      for(const p of this.players){
        const rank=1+this.players.filter(q=>(q.out??Infinity)>(p.out??Infinity)).length
        this.reports.set(p.id,{result:this.finished,rank,time:p.out??t,reason:p.reason,...structuredClone(p.stats)})
      }
      this.cancel()
      return
    }
    for(const [k,d] of this.drops)if(t>=d.expires||!this.inBounds(d.at)||
      d.type==='gift'&&!state.center)this.drops.delete(k)
    if(state.center&&(t-(this.mode==='speed'?300:600))%400===0){
      const offset=this.draw(360)*Math.PI/180
      for(let i=0;i<this.board.gifts;i++){
        const roll=this.draw(100)
        const tier=roll<65?2:roll<95?3:4
        const a=offset+i*2*Math.PI/this.board.gifts
        const r=(this.board.width-1)/2
        const at=[Math.round(Math.cos(a)*r),0,Math.round(Math.sin(a)*r)]
        if(safe(at,null))this.spawn('gift',at,[extra(this,{tier}),extra(this,{building:tier===2})],t+400)
      }
    }
    for(const p of active){
      if(!t){
        const colors=this.allowed.filter(i=>i.key.endsWith('_concrete'))
        p.pack.issue(this.room,'start',[{key:colors[p.id].key,amount:16}])
      }
      supply(this,p)
    }
  }
  // Effect intents only. Physics and contact validation belong to the platform.
  effect(id,slot,target=id,contact=()=>false){
    const p=this.players[id],q=this.players[target]
    if(slot==='cursor'||!this.valid(p)||!this.valid(q)||p.lastUse===this.tick)return false
    const key=p.pack.at(slot)?.key,def=definitions.get(key)
    if(!this.keys.has(key))return false
    const hostile=key==='slow'||key==='repel'
    if(hostile?(id===target||this.state.protected||!contact(id,target)):id!==target)return false
    if(def.category==='恢复'){
      const hp={carrot:2,apple:4,baked_potato:4,bread:5,cooked_chicken:5,golden_apple:8}[key]
      if(!hp||p.health<=0||p.health===20||this.tick<(p.foodReady??0))return false
      p.health=Math.min(20,p.health+hp)
      p.foodReady=this.tick+20
    }else{
      const duration={sprint:60,spring:60,drift:80,glide:20,air_step:20,dash:10,slow:30,repel:5}[key]
      if(!duration||q.effects.has(key))return false
      q.effects.set(key,this.tick+duration)
    }
    p.pack.take(slot)
    p.pack.flush()
    p.stats.used++
    p.lastUse=this.tick
    return true
  }
  water(id,slot,points,blocked=()=>true){
    const p=this.players[id]
    if(slot==='cursor'||!this.valid(p)||p.lastUse===this.tick||!this.keys.has('water_bucket')||
      p.pack.at(slot)?.key!=='water_bucket'||!points.length||points.length>16||
      this.writes+points.length>128)return false
    for(let i=1;i<points.length;i++){
      const [x,y,z]=points[i]
      if(!points.slice(0,i).some(([a,b,c])=>b>=y&&Math.abs(a-x)+b-y+Math.abs(c-z)===1))return false
    }
    if(!this.terrain.batch(id,points,this.state,blocked,this.tick+100))return false
    p.pack.take(slot)
    p.pack.flush()
    p.stats.used++
    p.lastUse=this.tick
    this.writes+=points.length
    return true
  }
  damage(id,amount,source=null){
    const p=this.players[id]
    if(!this.valid(p)||this.mode==='build'||this.state.protected||p.effects.has('guard')||
      !Number.isFinite(amount)||amount<=0||
      (source!==null&&(id===source||!this.valid(this.players[source]))))return false
    p.health=Math.max(0,p.health-amount)
    return true
  }
  place(id,slot,at,canReach){
    const p=this.players[id]
    if(slot==='cursor'||!this.valid(p)||p.lastBuild===this.tick||this.writes>=128||!canReach?.(at,id))return false
    const item=p.pack.at(slot)
    if(!this.keys.has(item?.key)||item.key==='water_bucket'||
       !['建筑','特殊建筑'].includes(definitions.get(item.key).category))return false
    if(!this.terrain.place(id,...at,this.state))return false
    p.pack.take(slot)
    p.pack.flush()
    this.writes++
    p.lastBuild=this.tick
    p.stats.placed++
    return true
  }
  mine(id,at,canReach){
    const p=this.players[id],key=at.join()
    if(!this.valid(p)||p.lastBuild===this.tick||!canReach?.(at,id)||!this.terrain.tokens.has(key)){
      if(p)p.dig=null
      return false
    }
    const token=this.terrain.tokens.get(key)
    p.dig={token,t:this.tick,n:p.dig?.token===token&&p.dig.t===this.tick-1?p.dig.n+1:1}
    if(this.writes>=128||!this.terrain.break(key,p.dig.n))return false
    p.lastBuild=this.tick
    p.stats.broken++
    this.writes++
    return true
  }
  cancel(){
    this.finished??='取消'
    for(const p of this.players){
      p.pack.clear();p.history.clear();p.effects.clear();p.preview=p.notice=p.overflow=null
    }
    this.terrain=new Terrain(this.board)
    this.alerts.length=0
    this.drops.clear()
  }
}
