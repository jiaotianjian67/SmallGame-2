import assert from 'node:assert/strict'
import {Session} from '../model/session.mjs'
import {clock,modes} from '../model/arena.mjs'
import {pool,schedule} from '../model/draw.mjs'
import {cap} from '../model/inventory.mjs'
import {readFileSync} from 'node:fs'

const yes=()=>true, no=()=>false
if(process.argv[2]){
  const real=JSON.parse(readFileSync(process.argv[2],'utf8'))
  for(const x of pool.filter(v=>v.kind==='原版'))assert.equal(cap(x.key),real[x.key],x.key)
  console.log('stack parity PASS',Object.keys(real).length)
}
const s=new Session('A','classic',3,57)
while(s.tick<200)s.advance()
const [a,b]=s.players
for(const {key} of pool.filter(x=>x.kind==='效果')){
  a.pack.put(3,{key,amount:1})
  const target=['slow','repel'].includes(key)?1:0
  if(target)assert(!s.effect(0,3,target,no))
  assert(s.effect(0,3,target,yes))
  assert(s.players[target].effects.has(key))
  assert(!s.effect(0,3,target,yes))
  s.advance()
}
assert(s.damage(0,8,1))
a.pack.put(3,{key:'golden_apple',amount:1})
assert(s.effect(0,3))
assert.equal(a.health,20)
assert.equal(a.food,20)
s.advance()
a.pack.put(3,{key:'water_bucket',amount:1})
const path=Array.from({length:16},(_,x)=>[x-8,2,0])
assert(!s.water(0,3,path,yes))
assert(!s.water(0,3,[path[0],path[3]],no))
assert(!s.water(0,3,[...path,[8,2,0]],no))
assert(s.water(0,3,path,no))
assert.equal(s.terrain.total(),16)
for(let i=0;i<100;i++)s.advance()
assert.equal(s.terrain.total(),0)
assert.equal(a.effects.size+b.effects.size,0)
for(let i=0;i<64;i++){
  a.pack.put(1,{key:'stone',amount:1})
  assert(s.drop(0,1))
}
a.pack.put(1,{key:'stone',amount:1})
assert(!s.drop(0,1))
assert.equal(a.pack.at(1).amount,1)
for(let i=0;i<300;i++)s.advance()
assert.equal(s.drops.size,0)
s.cancel()

// Simultaneous room clocks, synthetic high platforms, inventory pressure, no network.
let rounds=0,steps=0,grants=0
for(let seed=1;seed<=3;seed++){
  const games=modes.map(mode=>new Session(mode,mode,16,seed))
  const plan=modes.map(mode=>schedule(mode,seed))
  for(let t=0;t<=5400;t++){
    for(const [i,r] of games.entries()){
      if(r.finished)continue
      const state=clock(r.mode,t)
      for(const p of r.players){
        // Synthetic positions test the end clock independently of actual mobility.
        if(state.bottom>=0)p.position=[p.id%2,16,0]
      }
      r.advance(new Map(),yes)
      steps++
      assert(r.writes<=128)
      if(r.finished)continue
      assert(r.drops.size<=3)
      const first=r.players[0]
      if(first.notice?.until===t+40){
        const grant=plan[i][first.stats.base-1]
        assert.equal(t,grant.t)
        assert.equal(first.notice.key,grant.key)
        assert.equal(first.notice.amount,grant.amount)
      }
      for(const p of r.players){
        assert(p.pack.slots.length<=35&&p.pack.pending.length<=3&&p.history.size<=101)
        if(r.mode==='sync')assert.deepEqual(first.notice,p.notice)
        if(r.mode==='sync')assert.deepEqual(first.preview,p.preview)
      }
    }
  }
  for(const [i,r] of games.entries()){
    assert.equal(r.finished,'平局')
    assert.equal(r.reports.size,16)
    for(const v of r.reports.values()){
      assert.equal(v.base,plan[i].length)
      assert.equal(v.base,v.tiers.reduce((a,b)=>a+b))
      grants+=v.base
    }
    for(const p of r.players){
      assert(!p.pack.groups().length&&!p.pack.pending.length&&!p.effects.size&&!p.history.size)
    }
    assert.equal(r.terrain.total()+r.terrain.timers.size+r.drops.size,0)
    rounds++
  }
}
console.log('parallel PASS',rounds,'rounds',steps,'room ticks',grants,'grants')
