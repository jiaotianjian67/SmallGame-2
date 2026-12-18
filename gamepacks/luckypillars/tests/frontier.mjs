import assert from 'node:assert/strict'
import {arena,frontier,events,canPlace} from '../model/frontier.mjs'
import {modes,clock} from '../model/arena.mjs'
for(const n of [0,17])assert.throws(()=>arena(n,6))
for(let n=1;n<=16;n++)for(const [depth,margin] of [[6,0],[10,0],[8,16]]){
  const b=arena(n,depth,margin)
  assert(b.z0-30-margin>=-40+depth+2)
  assert.equal(b.blocks.size,2821+20*n)
  assert.equal(b.blocks.get([0,135,b.z0].join()),'glass')
  assert(!b.blocks.has([0,160,b.z0].join()))
  for(const [x,z] of b.posts){
    assert.equal(b.blocks.get([x,160,z].join()),'bedrock')
    for(const [dx,dy,dz] of [[0,1,0],[0,2,0],[1,0,0],[-1,0,0],[0,0,1],[0,0,-1]])
      assert(!b.blocks.has([x+dx,160+dy,z+dz].join()))
    assert(!canPlace(b,frontier('classic',0),x,160,z))
  }
  const at=(x,y,z)=>canPlace(b,frontier('classic',0),x,y,z+b.z0)
  assert(at(30,319,0)&&!at(30,320,0)&&!at(30,319,1)&&!at(0,135,0))
}
for(const mode of modes){
  const {end}=clock(mode,0)
  let last=frontier(mode,0)
  for(let t=1;t<=end;t++){
    const f=frontier(mode,t)
    assert(f.radius<=last.radius&&f.lava>=last.lava)
    last=f
  }
  assert.deepEqual(last,{radius:2,lava:176,protected:false,done:true})
  for(let seed=0;seed<64;seed++){
    const plan=events(mode,seed)
    assert.deepEqual(plan,events(mode,seed))
    assert.equal(plan.length,7)
    for(const [i,e] of plan.entries()){
      assert(e.kind!==plan[i-1]?.kind && e.warn>=(plan[i-1]?.end??0))
      assert(e.tick-e.warn>40 && e.end<end)
    }
  }
}
console.log('model PASS 48 layouts, 4 curves, 256 event schedules')

import {supplies,exposure} from '../model/frontier.mjs'
for(const mode of modes){
  const t=mode==='speed'?1500:3000
  const f=frontier(mode,t)
  assert.equal(exposure(frontier(mode,0),[31,136,0],0,0).damage,0)
  assert.equal(exposure(f,[f.radius,f.lava,0],0,t).damage,0)
  const outside=exposure(f,[31,160,0],0,t)
  assert.deepEqual(outside,{damage:2,nextHit:t+20})
  assert.equal(exposure(f,[31,136,0],0,t+19).damage,0)
  assert.equal(exposure(f,[31,136,0],0,t+20,outside.nextHit).damage,4)
  assert.equal(exposure(f,[1,160,0],0,t).damage,0)
  assert.equal(exposure(frontier(mode,clock(mode,0).end),[31,135,0],0,5400).damage,0)
  for(const n of [1,2,16])for(let seed=0;seed<8;seed++){
    const rows=supplies(mode,n,seed)
    const horizon=clock(mode,0)
    assert.equal(rows.length,(n===1?horizon.soloEnd:horizon.end)/100)
    let previous
    for(const [i,{tick,event,until,awards}] of rows.entries()){
      if(event){
        assert(['build','shared','gravity'].includes(event))
        assert.notEqual(event,previous)
        assert(until>tick&&until<=tick+100)
        previous=event
      }
      assert.equal(tick,i*100)
      assert.equal(awards.length,n)
      if(mode==='sync'||event==='shared')assert(awards.every(a=>a.key===awards[0].key))
      for(const [seat,a] of awards.entries()){
        assert.equal(a.count,1)
        if(event==='build')assert.equal(a.category,'建筑')
        if(i)assert.notEqual(a.key,rows[i-1].awards[seat].key)
        if(i>=2)assert(rows.slice(i-2,i+1).some(r=>r.awards[seat].category==='建筑'))
      }
    }
  }
}
console.log('model PASS 96 single-item rounds and exposure in 4 modes')

import {revision} from '../model/revision.mjs'
const {rules,views,manifest}=revision()
assert.equal(manifest.version,'1.0.1')
assert(!JSON.stringify({rules,views,manifest}).includes('中央'))
assert(!views.fields.some(x=>x.id==='center'))
assert.deepEqual(rules.supply.initial,[])
assert.equal(rules.supply.pool.length,122)
assert(rules.supply.pool.every(x=>x.min===1&&x.max===1))
for(const mode of rules.modes){
  const supply={...rules.supply,...mode.supply}
  assert(!supply.buildReduction&&supply.initial.length===0)
  assert(supply.phases.every(p=>p.interval===100))
}
console.log('draft PASS 122 entries, four single-quantity modes, no central HUD')

import {pillarRevision} from '../model/revision.mjs'
import {readFileSync} from 'node:fs'
const original=JSON.parse(readFileSync(new URL('../model/legacy/arena.json',import.meta.url)))
const draft=pillarRevision()
assert.deepEqual(draft.manifest.requires,[...manifest.requires,'arena:pillars'])
assert(draft.manifest.requires.includes('arena:islands'))
assert.deepEqual(draft.arena.palette,original.palette)
assert(draft.arena.pillars===true)
for(const key of ['center','body','tops'])assert(!Object.hasOwn(draft.arena,key))
assert.equal(draft.arena.islands.length,16)
for(const [index,row] of draft.arena.islands.entries()){
  assert.deepEqual(row,{...original.islands[index],width:0})
  assert.deepEqual(row.seats.map(({x,z})=>[x,z]),arena(index+1,6).posts)
}
assert.deepEqual(draft.views,views)
assert.deepEqual(draft.rules,rules)
console.log('draft PASS #101 16 layouts, 136 unchanged seats, width zero')

import {lavaRevision,eventRevision} from '../model/revision.mjs'
for(const next of [lavaRevision(),eventRevision()]){
  assert(next.manifest.requires.includes('rules:rising_lava'))
  assert.equal(next.rules.supply.pool.length,121)
  assert(!next.rules.supply.pool.some(x=>x.id==='hourglass'))
  for(const m of next.rules.modes){
    const effective={...next.rules.supply,...m.supply}
    assert(effective.survival.risingLava)
    assert(effective.phases.every(p=>p.interval===100))
    if(next.manifest.requires.includes('items:supply_events'))
      assert.equal(effective.eventInterval,m.id==='speed'?300:600)
  }
}
console.log('draft PASS #106 and #98 overrides, 121 single items')
