// #184 / #185 仅作离线预期，对照旧规则，不进入 ZIP。
import {Round,release} from './round.mjs'
export class Capture extends Round {
  constructor(...args){
    super(...args)
    for(const p of this.players)p.captureScore=0
  }
  seek(p,a,taken){
    if(a.op==='direction'&&!p.detected&&this.hiding.length){
      const dist=q=>(q.x-p.x)**2+(q.z-p.z)**2
      const q=this.hiding.sort((a,b)=>dist(a)-dist(b)||a.id-b.id)[0]
      const index=Math.round(Math.atan2(q.z-p.z,q.x-p.x)*4/Math.PI)
      const labels=['东','东南','南','西南','西','西北','北','东北']
      this.events.push([this.t,'direction',p.id,dist(q)===0?'脚下':labels[(index+8)%8]])
      p.detected=true
    }
    if(a.op==='dash'&&!p.dashed){
      p.dashed=true
      this.events.push([this.t,'dash',p.id,60])
    }
    if(a.op!=='check')return super.seek(p,a,taken)
    if(a.tool!=='golden_sword'||(a.target==null&&a.fake==null&&!a.block))return
    // 旧模型的 empty 只表示通过手持条件，复用其判定后独立设置冷却。
    const before=p.found, wrong=p.wrong
    super.seek(p,{...a,empty:true},taken)
    if(p.found>before){
      p.next=this.t+20
      p.captureScore+=5
      this.events.push([this.t,'capture',p.id,p.captureScore])
      delete this.players[a.target].muteNext
    }else if(p.wrong>wrong){
      p.next=this.t+60
      p.captureScore-=2
    }
  }
  hide(p,a){
    if(this.t>=release){
      if(a.op==='mute'&&!p.muted&&this.t<4300)p.muted=p.muteNext=true
      if(a.op==='smoke'&&!p.smoked){
        p.smoked=true
        this.events.push([this.t,'smoke',p.id,p.x,p.z,40])
      }
    }
    super.hide(p,a)
  }
  tick(actions=[]){
    if(this.winner)return
    // 自动铃在行动后按席位追加，每人最多一个。保留同刻主动铃。
    super.tick(actions)
    if([1900,3100,4300].includes(this.t)){
      for(const p of this.hiding)if(p.muteNext){
        const i=this.events.findLastIndex(([t,e,id])=>t===this.t&&e==='sound'&&id===p.id)
        if(i>=0)this.events.splice(i,1)
        delete p.muteNext
      }
    }
    if(this.winner&&this.mode==='classic'){
      for(const p of this.players)if(p.role==='spectator')p.won=false
    }
  }
}
