import assert from 'node:assert/strict'
import {market} from '../design/market.mjs'

for(const n of [2,5,6,16]){
  const {size,enclosure:{wall,obstacles,starts},decor,pockets}=market(n)
  const ratio=(size/(n<=5?31:39))**2
  assert(ratio>=2 && ratio<=4)
  const radius=(size-3)/2, open=new Set(), solids=new Set()
  for(let x=-radius;x<=radius;x++)for(let z=-radius;z<=radius;z++) open.add([x,z].join())
  for(const {x0,x1,z0,z1,height} of obstacles){
    assert(x0<=x1 && z0<=z1 && height>=2 && height<=6)
    for(let x=x0;x<=x1;x++)for(let z=z0;z<=z1;z++){
      assert(open.delete([x,z].join()))
      for(let y=1;y<=height;y++)solids.add([x,y,z].join())
    }
  }
  const occupied=size*size+4*(size-1)*wall+solids.size
  assert(occupied<=6144 && obstacles.length<=96 && decor.length<=192)
  const squares=new Map()
  for(const key of open){
    const [x,z]=key.split(',').map(Number), tiles=[]
    for(let i=-1;i<=1;i++)for(let j=-1;j<=1;j++)tiles.push([x+i,z+j].join())
    if(tiles.every(k=>open.has(k)))squares.set(key,tiles)
  }
  const pending=new Set([squares.keys().next().value]), covered=new Set()
  for(const key of pending){
    const [x,z]=key.split(',').map(Number)
    for(const k of squares.get(key))covered.add(k)
    for(const next of [[x-1,z],[x+1,z],[x,z-1],[x,z+1]]){
      if(squares.has(next.join()))pending.add(next.join())
    }
  }
  assert.equal(pending.size,squares.size)
  assert.equal(covered.size,open.size)
  assert.equal(new Set(starts.map(({x,z})=>[x,z].join())).size,16)
  for(const {x,z} of starts)assert(squares.has([x,z].join()))
  const slots=new Set()
  for(const [x,z] of pockets){
    assert(open.has([x,z].join()) && !slots.has([x,z].join()))
    slots.add([x,z].join())
    assert(starts.every(s=>Math.max(Math.abs(s.x-x),Math.abs(s.z-z))>=3))
    assert([[x-1,z],[x+1,z],[x,z-1],[x,z+1]].filter(p=>!open.has(p.join())).length>=2)
  }
  assert(slots.size>=24)
  const painted=new Set()
  for(const {x,y,z,index} of decor){
    const key=[x,y,z].join()
    assert(solids.has(key)&&!painted.has(key)&&index>=0&&index<12)
    painted.add(key)
  }
  assert.equal(new Set(decor.filter(d=>d.y===1).map(d=>d.index)).size,12)
  console.log({n,size,occupied,rects:obstacles.length,decor:decor.length,roads:open.size,slots:slots.size})
}


const {states,decor,enclosure,size}=market(2)
const big=market(6)
assert.deepEqual(states,big.states)
const rules={pool:states,decor:big.decor,compact:{max:5,size,enclosure,decor}}
assert(Buffer.byteLength(JSON.stringify(rules))<30000)
console.log('search layout bytes',Buffer.byteLength(JSON.stringify(rules)))
