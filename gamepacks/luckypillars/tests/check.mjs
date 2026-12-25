import {Rewards} from '../model/inventory.mjs'
import assert from 'node:assert/strict'
import {layout,modes,clock,result,Terrain,limits} from '../model/arena.mjs'
import {pool,catalog,schedule,weights} from '../model/draw.mjs'
import {readFileSync} from 'node:fs'

const rules=JSON.parse(readFileSync(new URL('../model/legacy/rules.json',import.meta.url)))
assert.deepEqual(rules.modes.map(m=>m.id),modes)
assert.equal(pool.length,new Set(pool.map(x=>x.key)).size)
assert.equal(pool.filter(x=>x.kind==='能力').length,13)
for(const x of pool){
  assert(x.min>0&&x.min<=x.max&&x.max<=64&&x.weight>0)
  assert(x.tier>=0&&x.tier<=4&&/^[csrb]+$/.test(x.allowed))
}
for(const n of [0,-1,1.5,17,128])assert.throws(()=>layout(n))
let error=0,gap=0
for(let n=1;n<=16;n++){
  const b=layout(n),p=b.posts
  assert.equal(b.blocks.size,180*n+b.width**2)
  const distances=[]
  for(let i=0;i<n;i++){
    const [x,z]=p[i]
    error=Math.max(error,Math.abs(Math.hypot(x,z)-b.radius))
    assert(Math.max(Math.abs(x),Math.abs(z))>1+(b.width-1)/2+1)
    for(let j=0;j<n;j++)if(i!==j)assert(Math.hypot(x-p[j][0],z-p[j][1])>=8)
    distances.push(Math.hypot(x-p[(i+1)%n][0],z-p[(i+1)%n][1]))
    for(let u=-1;u<=1;u++)for(let v=-1;v<=1;v++){
      assert(b.blocks.has([x+u,0,z+v].join()))
      assert(!b.blocks.has([x+u,1,z+v].join()))
    }
  }
  gap=Math.max(gap,Math.max(...distances)-Math.min(...distances))
  const terrain=new Terrain(b),start=clock('classic',0)
  assert(!terrain.break('0,0,0',10))
  assert(!terrain.place(1,0,17,0,start))
  assert(!terrain.place(1,0,-9,0,start))
  assert(!terrain.place(1,b.radius+9,0,0,start))
  assert(terrain.place(1,0,1,0,start))
  assert(!terrain.place(2,0,1,0,start))
  assert(!terrain.break('0,1,0',9))
  assert(terrain.break('0,1,0',10))
  for(let k=0;k<3;k++){
    const round=new Terrain(b)
    for(let t=0;t<=5400;t+=10)assert(round.advance(clock('classic',t).bottom)<=128)
    assert.equal(round.cells.size,0)
  }
}
assert(error<=.51&&gap<=1.1)
console.log('layout PASS 1..16 x3, radial error',error.toFixed(3),'adjacent spread',gap.toFixed(3))
const world=new Terrain(layout(16)),opening=clock('classic',0)
const grid=Array.from({length:256},(_,k)=>[k%16-7,Math.floor(k/16)-7])
  .sort(([a,b],[x,z])=>Math.hypot(a,b)-Math.hypot(x,z))
assert(!world.place(0,-7,1,-7,opening))
for(let j=0;j<4096;j++){
  const y=1+Math.floor(j/256),[x,z]=grid[j%256]
  assert(world.place(Math.floor(j/512),x,y,z,opening))
  if(j===511)assert(!world.place(0,0,3,0,opening))
}
assert(!world.place(9,9,16,0,opening))
assert.equal(world.total(),4096)
while(world.advance(16)>0){}
assert.equal(world.total(),256)
assert(!world.place(7,0,15,0,clock('classic',5400)))
assert.equal(limits(layout(16),clock('classic',5400)).move,2)
for(const mode of modes){
  const items=catalog(mode)
  assert(!items.some(x=>['dice','magnet'].includes(x.key)))
  if(mode==='sync')assert(!items.some(x=>['coin','star','dice','hourglass','box','kit'].includes(x.key)))
  if(mode==='build')assert(!items.some(x=>['防御','恢复'].includes(x.category)||x.key.endsWith('sword')))
  const {soloEnd,end}=clock(mode,0)
  assert.equal(result(1,['A'],clock(mode,soloEnd-1)),null)
  assert.equal(result(1,[],clock(mode,soloEnd)),'失败')
  assert.equal(result(1,['A'],clock(mode,soloEnd)),'通关')
  assert.equal(result(2,[],clock(mode,end)),'无人获胜')
  assert.equal(result(2,['A','B'],clock(mode,soloEnd)),null)
  assert.equal(result(2,['A','B'],clock(mode,end)),'平局')
  assert.equal(result(2,['B'],clock(mode,1)),'B')
  let draws=0,guarantees=0
  const tiers=[0,0,0,0,0]
  const keys=new Set(items.map(x=>x.key))
  for(let seed=0;seed<256;seed++){
    const list=schedule(mode,seed)
    if(seed===0)assert.deepEqual(list,schedule(mode,seed))
    assert.equal(list[0].t,0)
    for(const [i,x] of list.entries()){
      const previous=list[i-1],prior=list.slice(Math.max(0,i-6),i)
      assert(keys.has(x.key))
      assert.equal(weights(mode,x.t).reduce((a,b)=>a+b),100)
      assert(x.t<end&&x.t-x.preview<=40)
      if(i)assert.equal(x.t-previous.t,clock(mode,previous.t).interval)
      assert.notEqual(x.key,previous?.key)
      if(i>=2){
        assert([x,...prior.slice(-2)].some(v=>v.category==='建筑'))
        assert([x,...prior.slice(-2)].some(v=>v.category!==x.category))
      }
      if(x.force){guarantees++;assert(x.amount>=12)}
      if(x.category==='娱乐')assert(!prior.slice(-3).some(v=>v.category==='娱乐'))
      if(x.tier>=3)assert(!prior.slice(x.tier===3?-2:-6).some(v=>v.tier===x.tier))
      if(x.t<soloEnd/8)assert(x.tier<4)
      if(x.t>=soloEnd)assert.notEqual(x.key,'rescue')
      draws++;tiers[x.tier]++
    }
  }
  assert(tiers.every(n=>n>0))
  console.log(mode,items.length,'entries',draws,'draws',guarantees,'guarantees',tiers)
}
const r=new Rewards('R','P')
for(let i=0;i<39;i++)assert(r.issue('R',i,[{key:'stone',amount:64}]))
assert.deepEqual(r.expired,[35])
const validGrant=[{key:'stone',amount:1}]
assert(!r.issue('R',40,[{key:'command_block',amount:1}]))
assert(!new Rewards('R','P','build').issue('R',1,[{key:'wooden_sword',amount:1}]))
assert(!r.issue('S',40,validGrant))
r.online=false
assert(!r.issue('R',40,validGrant))
r.online=true
assert(!r.issue('R',40,validGrant))
r.slots.pop();r.flush()
assert.equal(r.slots.at(-1).amount,64)
assert(!r.issue('R',36,validGrant))
r.clear()
assert(!r.issue('R',41,validGrant))
assert.equal(r.pending.length+r.slots.length,0)
console.log('boundaries, results, queue and replay PASS')
