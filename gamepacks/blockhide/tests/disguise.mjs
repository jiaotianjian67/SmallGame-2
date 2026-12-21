import assert from 'node:assert/strict'
import {writeFileSync} from 'node:fs'
import {join} from 'node:path'
import {market} from '../design/market.mjs'
import {winter,Lock} from '../design/disguise.mjs'

for(const n of [2,5,6,16]){
  const m=winter(n), old=market(n)
  assert.deepEqual(m.enclosure,old.enclosure)
  assert.deepEqual(m.pockets,old.pockets)
  assert.equal(m.states.length,36)
  assert.equal(new Set(m.states.map(s=>s.block)).size,36)
  assert.deepEqual(m.states.slice(0,12),old.states)
  assert.equal(m.decor.length,old.decor.length)
  const solid=(x,y,z)=>m.enclosure.obstacles.some(r=>x>=r.x0&&x<=r.x1&&z>=r.z0&&z<=r.z1&&y<=r.height)
  const visible=new Set()
  for(const {x,y,z,index} of m.decor){
    assert(solid(x,y,z))
    if(index>=12)assert(!solid(x,y+1,z))
    if([[1,0],[-1,0],[0,1],[0,-1]].some(([a,b])=>!solid(x+a,1,z+b)))visible.add(index)
  }
  assert.equal(visible.size,36)
  if(process.argv[2]&&n===2)writeFileSync(join(process.argv[2],'shapes.json'),JSON.stringify(m.states))
}
for(const enhanced of [true,false]){
  const l=new Lock(enhanced)
  const fix=enhanced?{caps:true}:{shift:true}
  l.tick({...fix,legal:false})
  assert(!l.fixed)
  l.tick({})
  for(let i=0;i<130;i++)l.tick(fix)
  assert(l.free&&l.fixed)
  l.tick({inside:false})
  assert(l.fixed&&!l.free)
  l.tick({reset:true})
  l.tick(fix)
  l.tick({})
  l.tick({shift:true})
  assert(l.fixed&&!l.free)
  for(let i=1;i<99;i++)l.tick({shift:true})
  assert(l.fixed)
  l.tick({})
  for(let i=0;i<99;i++)l.tick({shift:true})
  assert(l.fixed)
  l.tick({shift:true})
  assert(!l.fixed&&!l.free)
  l.tick({shift:true})
  assert(!l.fixed)
  l.tick({})
  l.tick(fix)
  l.tick({reset:true})
  assert(!l.free&&!l.fixed)
}
console.log('PASS 36 materials, two layouts, both input paths, hold 99/100, reset')
