import assert from 'node:assert/strict'
import {Match,crossing,hit,marks} from '../model.mjs'
const jump=(id,attempt=1)=>({id,attempt,kind:'jump'})
const land=(id,x,z,attempt=1)=>({id,x,z,attempt,kind:'land'})
const pair=(m,...a)=>{m.step(a.map(e=>jump(e.id,e.attempt)));return m.step(a)}
assert.deepEqual(crossing({x:1,y:2,z:1},{x:4,y:-1,z:4}),{x:3,z:3})
assert.equal(crossing({x:1,y:0,z:1},{x:1,y:-1,z:1}),null)
assert.throws(()=>new Match('classic',17))
const walls=new Set([0])
assert.equal(hit(1.3,.5,walls).cell,1)
assert.equal(hit(1.299,.5,walls).cell,1)
assert.equal(hit(1,1,walls).cell,12)
assert.equal(hit(1,1,new Set()).cell,12)
assert.equal(hit(-.1,.5,walls).error,'池外')
for(const mode of ['classic','one','race']) for(let n=1;n<=16;n++){
  const m=new Match(mode,n)
  m.step([land(0,2,2)])
  assert.equal(m.closed.size,0)
  for(let i=0;i<121;i++){
    const all=m.players.map(p=>land(p.id,i%11+.5,Math.floor(i/11)+.5,p.attempt))
    pair(m,...all)
    assert.equal(m.closed.size,i+1)
    assert.ok(m.players.every(p=>p.points===i+1 && p.best===i+1))
  }
  assert.equal(m.result.winners.length,n===1?0:n)
  assert.deepEqual(m.step(),[])
}
for(const reverse of [false,true]){
  const m=new Match('classic',3)
  const events=[land(0,.4,.5),land(1,.6,.5),land(2,.8,.5)]
  pair(m,...(reverse?events.reverse():events))
  assert.deepEqual(m.players.map(p=>p.points),[1,1,0])
  assert.equal(m.players[2].retry,1)
  m.step(events)
  assert.equal(m.players[0].fail,0)
  pair(m,land(0,.5,.5,2),land(0,.5,.5,2))
  assert.equal(m.players[0].health,Infinity)
  assert.equal(m.players[0].points,0)
}
for(const mode of ['classic','one','race']){
  const m=new Match(mode,1)
  const p=m.players[0]
  let health=mode==='one'?20:Infinity
  for(let i=0;i<3;i++) pair(m,land(0,i+.5,.5,p.attempt))
  for(const [x,points] of [[.5,2],[-1,1],[11,1],[11.3,0],[1.5,0]]){
    pair(m,land(0,x,.5,p.attempt),land(0,x,.5,p.attempt))
    if(x!==11) health-=2
    assert.deepEqual([p.points,p.health,m.result,m.closed.size],[points,health,null,3])
  }
  pair(m,land(0,4.5,.5,p.attempt))
  assert.equal(p.points,1)
  for(let t=0;t<100;t++) m.step()
  assert.deepEqual([p.health,p.points,m.result],[health,0,null])

  const c=new Match(mode,3)
  while(c.tick<1796)c.step()
  pair(c,land(1,-1,.5,c.players[1].attempt))
  pair(c,land(0,.5,.5,c.players[0].attempt),land(1,1.5,.5,c.players[1].attempt))
  assert.deepEqual(c.result,{tick:1800,winners:[0,1]})
  if(mode==='one') assert.deepEqual(c.players.map(p=>p.health),[20,18,20])
}
const b=new Match('classic',2)
for(let i=1;i<=1800;i++) {
  const p=b.players[1], events=[{kind:'side',id:0,attempt:b.players[0].attempt,side:'W'}]
  if(i%60===1) events.push(jump(1,p.attempt))
  if(i%60===40) events.push(land(1,(p.attempt-1)%11+.5,Math.floor((p.attempt-1)/11)+.5,p.attempt))
  b.step(events)
}
assert.deepEqual(b.result,{tick:1800,winners:[1]})
const wipe=new Match('one',2)
for(let i=1;i<=10;i++)pair(wipe,land(0,-1,.5,i),land(1,-1,.5,i))
assert.deepEqual(wipe.result,{tick:20,winners:[]})
const last=new Match('one',2)
while(last.tick<1740)last.step()
for(let i=0;i<12;i++) pair(last,land(0,i%11+.5,Math.floor(i/11)+.5,last.players[0].attempt))
for(let i=0;i<10;i++) pair(last,land(0,.5,.5,last.players[0].attempt))
assert.equal(last.result,null)
assert.deepEqual(last.players.map(p=>[p.health,p.points]),[[0,2],[20,0]])
while(last.tick<1800)last.step()
assert.deepEqual(last.result.winners,[1])
const colors=new Match('classic',16)
pair(colors,...colors.players.map(p=>land(p.id,p.id%4+.5,Math.floor(p.id/4)+.5)).reverse())
assert.equal(new Set(colors.closed.values()).size,16)
assert.ok(!marks.includes('blue_wool'))
for(let id=0;id<16;id++)assert.equal(colors.closed.get(id%4+11*Math.floor(id/4)),marks[id])
for(const reverse of [false,true]){
  const m=new Match('classic',3)
  const shared=[land(2,.4,.5),land(1,.6,.5),land(0,.3,.5)]
  pair(m,...(reverse?shared.reverse():shared))
  assert.equal(m.closed.get(0),marks[1])
  assert.deepEqual(m.players.map(p=>p.points),[0,1,1])
  pair(m,land(1,.5,.5,2),land(2,.5,.5,2))
  assert.equal(m.closed.get(0),marks[1])
  assert.equal(m.closed.size,1)
}
console.log('PASS 48 full pools, boundaries, retries, timeout, wipe, deadline, 16 owner markers')
