// Offline oracle. Input positions, sight and support are trusted server observations.
import {layout,pool} from './town.mjs'
export const release=700, end=5500
const dist=(a,b)=>Math.hypot(a.x-b.x,a.z-b.z)
const cell=p=>[Math.floor(p.x),Math.floor(p.z)].join()
export class Round {
  constructor(n,mode,random=Math.random){
    this.map=layout(n)
    if(!['classic','infection'].includes(mode))throw RangeError('模式')
    this.mode=mode
    const order=Array.from({length:n},(_,i)=>i)
    for(let i=n-1;i>0;i--){
      const j=Math.floor(random()*(i+1))
      ;[order[i],order[j]]=[order[j],order[i]]
    }
    this.players=this.map.starts.slice(0,n).map(([x,z],id)=>{
      const role=order.indexOf(id)<(n<=5?1:n<=10?2:3)?'seek':'hide'
      return {id,x:x+.5,z:z+.5,role,initial:role,ready:release,skin:pool[Math.floor(random()*pool.length)],
        energy:5,next:0,found:0,wrong:0,score:0,bell:0,compass:0}
    })
    this.t=-1
    this.events=[]
    this.locks=new Map()
    this.fakes=new Map()
  }
  get hiding(){return this.players.filter(p=>p.role==='hide')}
  visibleAllies(id){
    return !this.winner&&this.players[id]?.role==='hide'?this.hiding.map(p=>p.id):[]
  }
  unlock(p){
    if(!p.lock)return
    this.locks.delete(p.lock)
    this.events.push([this.t,'safeRelease',p.lock])
    delete p.lock
  }
  tick(actions=[]){
    if(this.winner)return
    const t=++this.t
    for(const [key,f] of this.fakes)if(t>=f.until)this.fakes.delete(key)
    for(const p of this.players)if(p.fastUntil===t)this.events.push([t,'speedEnd',p.id])
    if(t>release&&(t-release)%60===0)for(const p of this.players)
      if(p.role==='seek'&&p.ready<=t)p.energy=Math.min(5,p.energy+1)
    const seen=new Set(), taken=new Set()
    for(const a of [...actions].sort((a,b)=>a.id-b.id)){
      const p=this.players[a.id]
      if(!p||seen.has(a.id))continue
      seen.add(a.id)
      if(p.role==='hide')this.hide(p,a)
      else if(p.role==='seek'&&p.ready<=t)this.seek(p,a,taken)
    }
    for(const at of [1900,3100,4300]){
      if(t===at-60||t===at)for(const p of this.hiding)this.events.push([t,t===at?'sound':'warn',p.id])
    }
    if(!this.hiding.length||t>=end){
      this.winner=this.hiding.length?'hide':'seek'
      this.events.push([t,'reveal',this.hiding.map(p=>[p.x,p.z]),100])
      for(const p of this.players){
        p.won=p.initial===this.winner
        this.unlock(p)
        delete p.fastUntil
      }
      this.fakes.clear()
    }
  }
  hide(p,a){
    const t=this.t, key=cell(p)
    if(a.op==='move'&&this.map.roads.has(cell(a))&&(cell(a)===p.lock||!this.locks.has(cell(a)))&&(a.x!==p.x||a.z!==p.z)){
      this.unlock(p)
      p.x=a.x;p.z=a.z
    }
    if(a.op==='sneak'){
      if(p.lock)return this.unlock(p)
      if(!a.safe||!this.map.roads.has(key)||this.locks.has(key)||this.fakes.has(key))return
      p.lock=key
      this.locks.set(key,p.id)
      p.x=Math.floor(p.x)+.5;p.z=Math.floor(p.z)+.5
    }
    if(a.op==='copy'&&a.clear&&a.range>=0&&a.range<=3){
      const skin=this.map.cells.get(a.source)
      if(pool.includes(skin)&&skin!==p.skin&&(t<release||!p.changed)){
        p.skin=skin
        if(t>=release)p.changed=true
      }
    }
    if(t<release)return
    if(a.op==='bell'&&t>=p.bell){
      p.score++;p.bell=t+600
      this.events.push([t,'sound',p.id])
    }
    if(a.op==='speed'&&!p.fastUntil){p.fastUntil=t+80;this.events.push([t,'speed',p.id,1.3,80])}
    if(a.op==='fake'&&!p.usedFake&&a.safe&&this.map.roads.has(a.key)&&!this.locks.has(a.key)&&!this.fakes.has(a.key)){
      const [x,z]=a.key.split(',').map(Number)
      if(Math.abs(x-Math.floor(p.x))+Math.abs(z-Math.floor(p.z))!==1)return
      p.usedFake=true
      this.fakes.set(a.key,{owner:p.id,skin:p.skin,until:t+240})
    }
  }
  seek(p,a,taken){
    const t=this.t
    if(a.op==='compass'||a.op==='scan'){
      const d=Math.min(...this.hiding.map(q=>dist(p,q)))
      if(a.op==='scan'&&t>=end-600&&!p.scanned){
        p.scanned=true;this.events.push([t,'scan',p.id,d<=8])
      }else if(a.op==='compass'&&t>=p.compass){
        p.compass=t+400;this.events.push([t,'range',p.id,d<=8?'近':d<=16?'中':'远'])
      }
      return
    }
    if(a.op!=='check'||!a.empty||!a.clear||!(a.range>=0&&a.range<=3)||t<p.next||!p.energy)return
    const q=this.players[a.target]
    if(a.target!=null&&a.fake!=null)return
    if(a.target!=null&&(!q||q.role!=='hide'||taken.has(q.id)))return
    if(a.fake!=null&&!this.fakes.delete(a.fake))return
    p.next=t+10
    if(!q){p.energy--;p.wrong++;return}
    taken.add(q.id)
    p.energy=Math.min(5,p.energy+2);p.found++
    this.unlock(q)
    for(const [key,f] of this.fakes)if(f.owner===q.id)this.fakes.delete(key)
    delete q.fastUntil
    q.role=this.mode==='classic'?'spectator':'seek'
    q.ready=t+160
    if(q.role==='seek'&&this.hiding.length)this.events.push([t,'relocate',this.hiding.map(h=>h.id)])
  }
}
