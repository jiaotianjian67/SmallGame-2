import assert from 'node:assert/strict'
import {Capture} from '../design/capture.mjs'
import {release,end} from '../design/round.mjs'
function game(mode){
  const r=new Capture(6,mode,()=>0.999)
  r.t=release-1
  return r
}
const hit=(id,target)=>({id,target,op:'check',tool:'golden_sword',clear:true,range:3})
for(const mode of ['classic','infection']){
  const r=game(mode), [a,b,c]=r.players
  r.tick([{...hit(0,2),tool:null},{...hit(1,2),clear:false}])
  r.tick([{...hit(0,2),range:3.01}])
  assert.equal(a.found+b.found,0)
  r.tick([hit(0,2),hit(1,2)])
  assert.deepEqual([a.found,b.found,c.role],[1,0,mode==='classic'?'spectator':'seek'])
  const caught=r.t
  assert.equal(a.captureScore,5)
  r.t=caught+18
  r.tick([hit(0,3)])
  assert.equal(a.found,1)
  r.tick([hit(0,3)])
  assert.equal(a.captureScore,10)
  r.t=caught+158
  r.tick([hit(2,4)])
  assert.equal(c.found,0)
  r.tick([hit(2,4)])
  assert.equal(c.found,mode==='infection'?1:0)
  r.t=end-1
  r.tick()
  assert.equal(c.won,mode==='infection')
  assert(r.players[5].won)
}
const r=game('classic'), a=r.players[0]
r.tick([{...hit(0,null),block:true},{id:2,op:'mute'},{id:3,op:'smoke'},{id:1,op:'dash'}])
assert.deepEqual([a.energy,a.captureScore],[4,-2])
r.tick([{id:1,op:'dash'},{id:3,op:'smoke'}])
assert.equal(r.events.filter(e=>e[1]==='smoke'||e[1]==='dash').length,2)
r.t=release+58
r.tick([hit(0,2)])
assert.equal(a.captureScore,-2)
r.tick([hit(0,2)])
assert.equal(a.captureScore,3)
const b=r.players[1]
for(const p of r.hiding){p.x=b.x+4;p.z=b.z}
r.tick([{id:1,op:'direction'}])
r.tick([{id:1,op:'direction'},{id:4,op:'mute'}])
assert.deepEqual(r.events.filter(e=>e[1]==='direction'),[[release+61,'direction',1,'东']])
r.t=1899
r.tick([{id:4,op:'bell'}])
assert.equal(r.events.filter(([t,e,id])=>t===1900&&e==='sound'&&id===4).length,1)
r.tick([{id:4,op:'mute'}])
r.t=3099
r.tick()
assert(r.events.some(([t,e,id])=>t===3100&&e==='sound'&&id===4))
const d=game('classic')
const fake=[Math.floor(d.players[2].x)+1,Math.floor(d.players[2].z)].join()
d.tick([{id:2,op:'fake',safe:true,key:fake}])
assert(d.fakes.has(fake))
d.tick([{...hit(0,null),fake}])
assert.equal(d.players[0].captureScore,-2)
for(let n=2;n<=16;n++)for(const mode of ['classic','infection']){
  const g=new Capture(n,mode,()=>0.999)
  const targets=g.hiding.slice()
  g.t=end-1-20*(targets.length-1)
  for(const q of targets){
    g.tick([hit(0,q.id)])
    if(!g.winner)for(let i=1;i<20;i++)g.tick()
  }
  assert.equal(g.t,end)
  assert.equal(g.players[0].captureScore,5*targets.length)
  assert.equal(g.winner,'seek')
  assert(targets.every(p=>!p.won))
}
console.log('PASS capture offline: tool, 20/60 ticks, +5/-2, unique hit, personal loss, conversion, four items')
