import assert from 'node:assert/strict'
import {Session} from '../model/session.mjs'
import {use,definitions,extra} from '../model/abilities.mjs'
import {Rewards,Escrow} from '../model/inventory.mjs'

const ok=()=>true,no=()=>false
const advance=(s,t)=>{while(s.tick<t){assert(!s.finished);s.advance(new Map(),ok)}}
const item=(key,amount=1)=>({key,amount})
const early=new Session('early','classic',2,24)
early.advance()
for(let i=0;i<512;i++)assert(extra(early).tier<4)
const pack=new Rewards('A',0)
assert(pack.issue('A',1,[item('egg',16),item('wooden_sword'),item('leather_helmet')]))
assert(!pack.issue('A',2,[item('egg',17)]))
assert(!pack.move('B',pack.revision,0,'cursor',1))
assert(!pack.move('A',pack.revision,0,'menu',1))
const before=pack.revision
assert(pack.move('A',before,0,'cursor',8))
assert(!pack.move('A',before,0,'cursor',8))
assert(pack.move('A',pack.revision,'cursor','offhand',8))
assert(pack.move('A',pack.revision,2,'helmet',1))
assert(!pack.move('A',pack.revision,1,'helmet',1))
assert.equal(pack.at('helmet').key,'leather_helmet')
assert(pack.issue('A',3,[item('egg',10)]))
assert.equal(pack.groups().filter(g=>g.key==='egg').reduce((a,b)=>a+b.amount,0),26)
pack.clear()
assert.equal(pack.groups().length,0)
const original={items:Array(36).fill(null),armor:Array(4).fill(null),cursor:item('clock'),
  offhand:item('shield'),effects:['effect'],health:13,food:5,selected:2,position:[1,2,3],mode:'survival'}
const escrow=new Escrow()
assert(!escrow.enter('A',1,{...original,items:[]}))
assert(escrow.enter('A',1,original))
assert(!escrow.enter('B',1,original))
const restarted=new Escrow(escrow.snapshot())
assert(!restarted.restore('B',1,ok))
assert(!restarted.restore('A',1,state=>{state.food=20;return false}))
assert(restarted.restore('A',1,state=>{assert.deepEqual(state,original);return true}))
assert(!restarted.restore('A',1,ok))

const lucky=[...definitions.values()].filter(d=>d.category==='幸运')
assert.equal(lucky.length,15)
for(const {key} of lucky){
  const s=new Session('a','classic',3,128)
  advance(s,260)
  const [p,q]=s.players
  const preview=structuredClone(p.preview)
  const options={target:0,dir:[1,0],safe:ok,blocked:no}
  if(key==='cloud'||key==='miracle')p.position=[0,4,0]
  if(key==='rewind')p.position=[2,1,0]
  if(key==='wand')p.position=[s.board.radius+1,0,0]
  if(key==='magnet'){q.position=[p.position[0]+3,0,0];s.drop(1,0)}
  p.pack.put(6,item(key))
  if(['rewind','swap','wand','cloud','miracle'].includes(key)){
    assert(!use(s,0,6,{target:0,dir:[1,0]}))
    assert.equal(p.pack.at(6).key,key)
  }
  if(key==='dice'){
    assert(!use(s,0,6,options))
    assert(p.pack.move('a',p.pack.revision,0,'offhand',p.pack.at(0).amount))
  }
  if(key==='rescue'){
    assert(!use(s,0,6,options))
    p.position=[0,-30,0]
    advance(s,261)
  }else assert(use(s,0,6,options),key)
  assert.equal(p.stats.used,1)
  assert(!use(s,0,6,options))
  assert.deepEqual(p.preview,preview)
  switch(key){
    case 'rewind':assert.deepEqual(p.position,p.history.get(160));break
    case 'rescue':assert(p.rescued&&p.stats.rescues===1);break
    case 'swap':assert.notEqual(p.position[0],7);break
    case 'hourglass':assert.equal(p.due,280);break
    case 'dice':assert(!p.pack.at('offhand'));assert(!p.pack.groups().some(x=>x.key==='white_concrete'));break
    case 'guard':assert(!s.damage(0,5,1));advance(s,320);assert(s.damage(0,5,1));break
    case 'magnet':assert.equal(s.drops.size,0);break
    case 'feather':assert(p.effects.has('feather'));break
    case 'star':assert.equal(p.lucky,3);advance(s,560);assert.equal(p.lucky,0);break
    case 'cloud':case 'miracle':case 'wand':
      assert.equal(s.terrain.total(),{cloud:9,miracle:25,wand:5}[key])
      advance(s,460)
      assert.equal(s.terrain.total(),0)
      break
    case 'kit':assert.equal(definitions.get(p.notice.key).category,'建筑');break
    case 'coin':assert(p.notice.tier<2);break
    case 'box':assert.equal(p.stats.tiers.reduce((a,b)=>a+b),6);break
  }
  s.cancel()
  assert(!use(s,0,6,options))
}
const s=new Session('a','classic',3,8)
advance(s,0)
assert(!s.damage(0,5,1))
assert(!s.place(0,0,[0,1,0],no))
assert(s.place(0,0,[0,1,0],ok))
assert(!s.place(0,0,[0,2,0],ok))
assert.equal(s.players[0].pack.at(0).amount,15)
for(let t=1;t<=18;t++){
  advance(s,t)
  assert.equal(s.mine(1,[0,1,0],()=>t!==8),t===18)
}
assert.equal(s.players[1].stats.broken,1)
assert(s.terrain.batch(1,[[0,1,0]],s.state,no,30))
assert(s.terrain.break('0,1,0',10))
assert(s.place(0,0,[0,1,0],ok))
advance(s,31)
assert(s.terrain.cells.has('0,1,0'))
advance(s,60)
assert.equal(s.hud(0).next,40)
const tier=s.hud(0).preview
advance(s,100)
assert.equal(s.hud(0).notice.tier,tier)
advance(s,200)
assert(s.damage(0,20,1))
assert(s.damage(1,20,2))
advance(s,201)
assert.equal(s.finished,'P2')
assert.equal(s.reports.size,3)
assert.equal(s.reports.get(0).rank,2)
assert.equal(s.reports.get(1).rank,2)
assert.equal(s.reports.get(2).rank,1)
assert.equal(s.terrain.total(),0)
assert.equal(s.hud(0),null)
const b=new Session('b','build',2,3)
advance(b,201)
assert(!b.damage(0,99,1))
assert(!b.players[0].pack.move('b',0,0,'helmet',1))
console.log('actions PASS 15 lucky items, escrow retry, slot conservation, held mining, expiry, reports')
