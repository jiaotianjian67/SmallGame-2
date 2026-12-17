import {clock,limits,result,layout} from './arena.mjs'
import {Rewards,schedule,seedRandom} from './draw.mjs'

// 无 Minecraft 写入。只模拟本房事件的逻辑次序，坐标用玩家脚底相对柱顶高度。
export class Session {
  constructor(room,mode,n,seed){
    this.room=room
    this.mode=mode
    this.board=layout(n)
    this.draw=seedRandom(seed^0x7711)
    const common=mode==='sync'?schedule(mode,seed,n===1):null
    this.players=this.board.posts.map(([x,z],id)=>({
      id,position:[x,0,z],pack:new Rewards(room,id),
      awards:common??schedule(mode,seed+id,n===1),next:0,until:null,
      reason:null,rescued:false,history:new Map(),gifts:new Set()
    }))
    this.tick=-1
    this.finished=null
    this.drops=new Map()
    this.serial=0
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
    return y>=state.bottom&&Math.hypot(x,z)<=limits(this.board,state).move
  }
  valid(p){return !this.finished&&p.pack.online&&!p.reason}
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
    return this.spawn('item',p.position,p.pack.slots.splice(index,1),this.tick+300)
  }
  spawn(type,at,groups,expires){
    const key=++this.serial
    this.drops.set(key,{type,at:[...at],groups,expires,round:this.tick})
    return key
  }
  claim(room,id,key){
    const p=this.players[id],d=this.drops.get(key)
    if(!d||room!==this.room||!this.valid(p)||d.expires<=this.tick||!this.inBounds(d.at))return false
    if(Math.hypot(...d.at.map((v,i)=>v-p.position[i]))>1.5)return false
    if(d.type==='gift'&&p.gifts.has(d.round))return false
    if(d.type==='item'&&p.pack.slots.length>=35)return false
    if(!p.pack.issue(room,'drop-'+key,d.groups))return false
    this.drops.delete(key)
    if(d.type==='gift')p.gifts.add(d.round)
    return true
  }
  advance(deaths=new Map(),safe=()=>false){
    if(this.finished)return
    const t=++this.tick,state=clock(this.mode,t)
    const active=[]
    for(const p of this.players){
      if(p.reason)continue
      const reason=deaths.get(p.id)??(p.until!==null&&t>=p.until?'超时':
        !this.inBounds(p.position)?'虚空':null)
      if(reason){
        p.reason=reason
        if(['生命','虚空'].includes(reason)){
          const at=[...p.history.values()].reverse().find(q=>this.inBounds(q)&&safe(q,p.id))
          const groups=[]
          while(at&&groups.length<3&&p.pack.slots.length)
            groups.push(...p.pack.slots.splice(this.draw(p.pack.slots.length),1))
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
    if(this.finished){this.cancel();return}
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
        if(safe(at,null))this.spawn('gift',at,[{tier},{bonus:tier===2?'建筑':'额外'}],t+400)
      }
    }
    for(const p of active){
      if(!t)p.pack.issue(this.room,'start',[{key:'concrete',color:p.id,amount:16}])
      const award=p.awards[p.next]
      if(award?.t===t)p.pack.issue(this.room,'base-'+p.next++,[award])
    }
  }
  cancel(){
    this.finished??='取消'
    for(const p of this.players){p.pack.clear();p.history.clear()}
    this.drops.clear()
  }
}
