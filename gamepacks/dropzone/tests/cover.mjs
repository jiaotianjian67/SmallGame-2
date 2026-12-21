import assert from 'node:assert/strict'
import {Match,marks} from '../model.mjs'

function dive(m,...inputs) {
  const events=inputs.map(([id,x,z=.5])=>({id,x,z,attempt:m.players[id].attempt}))
  m.step(events.map(e=>({...e,kind:'jump'})))
  m.step(events.map(e=>({...e,kind:'land'})))
  const counts=m.players.map(()=>0)
  for(const color of m.closed.values())counts[marks.indexOf(color)]++
  assert.deepEqual(m.players.map(p=>p.points),counts)
  assert.equal(counts.reduce((a,b)=>a+b),m.closed.size)
}
for(const reverse of [false,true]){
  const m=new Match('cover',3)
  dive(m,[0,.5],[1,1.5])
  dive(m,[1,.5])
  assert.equal(m.closed.get(0),marks[1])
  assert.deepEqual(m.players.map(p=>p.points),[0,2,0])
  dive(m,[1,.5],[1,.5])
  dive(m,[0,.5])
  assert.equal(m.closed.get(0),marks[0])
  const swap=[[1,.5],[0,1.5]]
  dive(m,...(reverse?swap.reverse():swap))
  assert.deepEqual([...m.closed.values()],[marks[1],marks[0]])
  dive(m,[0,11.5],[1,-1])
  for(let i=0;i<100;i++)m.step()
  assert.deepEqual(m.players.map(p=>p.points),[1,1,0])
  const race=[[0,.2],[2,.55]]
  dive(m,...(reverse?race.reverse():race))
  assert.equal(m.closed.get(0),marks[2])
  dive(m,[1,1,.5])
  assert.equal(m.closed.get(1),marks[1])
}
const tied=new Match('cover',3)
dive(tied,[1,.25],[2,.75])
assert.equal(tied.closed.size,0)
dive(tied,[0,.5])
dive(tied,[1,.25],[2,.75])
assert.equal(tied.closed.get(0),marks[0])
while(tied.tick<1798)tied.step()
dive(tied,[2,1.5])
assert.deepEqual(tied.result,{tick:1800,winners:[0,2]})

const full=new Match('cover',2)
for(let i=0;i<121;i++)dive(full,[i%2,i%11+.5,Math.floor(i/11)+.5])
assert.equal(full.result,null)
assert.deepEqual(full.players.map(p=>p.points),[61,60])
while(full.tick<1798)full.step()
dive(full,[1,.5])
assert.deepEqual(full.result,{tick:1800,winners:[1]})
assert.deepEqual(full.players.map(p=>p.points),[60,61])
dive(full,[0,.5])
assert.deepEqual(full.players.map(p=>p.points),[60,61])

for(let n=1;n<=16;n++){
  const m=new Match('cover',n)
  for(let t=0;t<900;t++){
    const turns=m.players.map(p=>{
      const k=(t*17+p.id*7)%121
      return [p.id,k%11+.5,Math.floor(k/11)+.5]
    })
    dive(m,...turns)
    assert.equal(m.tick,2*t+2)
  }
  assert.equal(m.closed.size,121)
}
console.log('PASS cover: 1–16 seats, 14400 batches, 122400 dives, ties and last-tick takeover')
