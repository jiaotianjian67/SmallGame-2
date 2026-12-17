import assert from 'node:assert/strict'
import {writeFileSync} from 'node:fs'
import {Round,end,release} from '../design/round.mjs'
import {layout,pool} from '../design/town.mjs'
const advance=(r,t)=>{while(r.t<t&&!r.winner)r.tick()}
const check=(id,target)=>({op:'check',id,target,range:3,clear:true,empty:true})
for(const n of [1,17])assert.throws(()=>layout(n))
for(const n of [2,6]){
  const m=layout(n)
  assert(m.cells.size<=3200 && m.starts.every(p=>m.roads.has(p.join())))
  for(const type of pool)assert([...m.cells.values()].includes(type))
  assert.equal(new Set(m.decor.map(d=>d.type)).size,3)
  assert.equal(new Set(m.starts.map(p=>p.join())).size,16)
  for(const {type,key} of m.decor)if(type==='chest'){
    const [x,y,z]=key.split(',').map(Number)
    for(const [dx,dz] of [[1,0],[0,1]]) assert.notEqual(m.cells.get([x+dx,y,z+dz].join()),type)
  }
  for(const k of m.hides){
    const [x,z]=k.split(',').map(Number)
    assert([[1,0],[-1,0],[0,1],[0,-1]].some(([a,b])=>m.roads.has([x+a,z+b].join())))
  }
  if(process.argv[2]){
    const arena={size:m.r*2+3,layers:1,spacing:4,palette:{stone:'路',glass:'墙'},
      enclosure:{wall:4,floor:'stone',barrier:'glass',
        obstacles:m.rects.map(([x0,z0,x1,z1,height])=>({x0,z0,x1,z1,height})),
        starts:m.starts.map(([x,z])=>({x,z}))}}
    writeFileSync(process.argv[2]+'/'+arena.size+'.json',JSON.stringify(arena))
    if(n===2){
      arena.size=25
      arena.enclosure.obstacles=arena.enclosure.obstacles.filter(o=>Math.abs(o.x0)<=6&&Math.abs(o.z0)<=6)
      writeFileSync(process.argv[2]+'/25.json',JSON.stringify(arena))
    }
  }
  if(process.argv[2])writeFileSync(process.argv[2]+'/'+n+'.txt',[m.r,m.rects.length,...m.rects.flat(),...m.starts.flat()].join(' '))
  console.log(n,m.cells.size,m.hides.length)
}
for(let n=2;n<=16;n++)for(const mode of ['classic','infection']){
  const r=new Round(n,mode,()=>.999)
  assert.equal(n-r.hiding.length,n<=5?1:n<=10?2:3)
  const h=r.hiding[0],id=h.id
  const sneak={id,op:'sneak',safe:true}
  r.tick([{...sneak,safe:false}]);assert(!h.lock)
  r.tick([sneak]);assert(h.lock)
  r.tick([sneak]);assert(!h.lock)
  r.tick([sneak]);r.tick([{op:'move',id,x:h.x+1,z:h.z}]);assert(!h.lock)
  advance(r,release-2)
  r.tick([check(0,id)]);assert.equal(h.role,'hide')
  r.tick([check(0,id),check(1,id)])
  assert.equal(r.players[0].found,1)
  assert.equal(r.players[1].wrong,0)
  assert.equal(h.role,mode==='classic'?'spectator':'seek')
  assert.deepEqual(r.visibleAllies(id),[])
  if(n===2){assert.equal(r.winner,'seek');assert(!h.won);continue}
  advance(r,release+158)
  r.tick([check(id,r.hiding[0].id)]);assert.equal(h.found,0)
  r.tick([check(id,r.hiding[0].id)]);assert.equal(h.found,Number(mode==='infection'))
  advance(r,end)
  assert.equal(r.winner,n===3&&mode==='infection'?'seek':'hide')
  assert(!r.locks.size&&!r.fakes.size)
}
const r=new Round(3,'classic',()=>.999)
const [,a,b]=r.players
r.tick([{id:2,op:'move',x:a.x,z:a.z}])
r.tick([2,1].map(id=>({id,op:'sneak',safe:true})))
assert(a.lock&&!b.lock)
advance(r,699)
r.tick([{...check(0,1),clear:false},{id:1,op:'bell'}])
r.tick([{...check(0,1),range:3.01},{id:1,op:'bell'}])
assert.equal(a.score,1)
assert.equal(r.hiding.length,2)
for(let i=0;i<5;i++){r.tick([check(0)]);advance(r,r.t+9)}
assert.equal(r.players[0].energy,0)
r.tick([check(0,1)]);assert(a.lock)
advance(r,759);r.tick([check(0,1)]);assert.equal(r.players[0].energy,3)
advance(r,5499)
assert.equal(r.events.filter(e=>e[1]==='sound'&&e[2]===2).length,3)
assert.equal(r.events.filter(e=>e[1]==='warn'&&e[2]===2).length,3)
r.tick([check(0,2)]);assert.equal(r.winner,'seek')
const s=new Round(2,'classic',()=>.999)
advance(s,699)
const h=s.players[1], fake=[Math.floor(h.x)+1,Math.floor(h.z)].join()
s.tick([{id:1,op:'fake',key:fake,safe:true}])
assert(s.fakes.has(fake))
s.tick([{...check(0),fake}]);assert(!s.fakes.size&&s.players[0].wrong===1)
const copy=type=>({id:1,op:'copy',range:2,clear:true,source:[...s.map.cells].find(e=>e[1]===type)[0]})
s.tick([copy('chest')]);s.tick([copy('barrel')]);assert.equal(h.skin,'chest')
s.tick([{id:0,op:'compass'},{id:1,op:'speed'}]);assert.equal(h.fastUntil,s.t+80)
advance(s,end-601);s.tick([{id:0,op:'scan'}]);s.tick([{id:0,op:'scan'}])
assert.equal(s.events.filter(e=>e[1]==='scan').length,1)
advance(s,end);assert.equal(s.winner,'hide')
for(const type of ['chest','barrel','furnace']){
  const u=new Round(2,'classic',()=>.5)
  const action=copy(type)
  u.tick([{...action,clear:false}]);assert.notEqual(u.players[1].skin,type)
  u.tick([action]);assert.equal(u.players[1].skin,type)
  u.tick([{id:1,op:'sneak',safe:true}])
  assert(u.players[1].lock)
  u.tick([{id:1,op:'move',x:u.players[1].x+.01,z:u.players[1].z}])
  assert(!u.players[1].lock)
  assert.equal(u.map.cells.get(action.source),type)
  advance(u,699)
  u.tick([{id:1,op:'fake',key:fake,safe:true}])
  advance(u,939);assert(u.fakes.has(fake))
  u.tick();assert(!u.fakes.has(fake))
}
console.log('PASS 30 mode/population rounds + 2 boundary rounds + 3 special appearance state checks')
