import assert from 'node:assert/strict'
import {hit,Match,marks} from '../model.mjs'

const sealed=new Set([0])
for(const x of [1,1.000001,1.299999,1.3]) assert.equal(hit(x,.5,sealed).cell,1)
assert.equal(hit(1,1,sealed).cell,12)
assert.equal(hit(.7,.5,sealed).error,'压到封格')
assert.equal(hit(.700001,.5,sealed).error,'重跳')
assert.equal(hit(.999999,.5,sealed).error,'重跳')
assert.equal(hit(.9,.9,new Set([0,1,11])).error,'重跳')
assert.equal(hit(.9,.9,new Set([0,1,11,12])).error,'压到封格')
for(const [x,cell] of [[0,0],[10.999999,10]]) assert.equal(hit(x,.5,new Set()).cell,cell)
for(const x of [-.299999,11,11.299999]) assert.equal(hit(x,.5,new Set()).error,'重跳')
for(const x of [-.3,11.3]) assert.equal(hit(x,.5,new Set()).error,'池外')
assert.equal(hit(-.1,.5,sealed).error,'池外')
assert.equal(hit(-.1,1.5,new Set([10])).error,'重跳') // 负列不能折回上一行
assert.equal(hit(11.1,.5,new Set([11])).error,'重跳')

function dive(m,entries) {
  const events=entries.map(([id,x])=>({id,x,z:.5,attempt:m.players[id].attempt}))
  m.step(events.map(e=>({...e,kind:'jump'})))
  return m.step(events.map(e=>({...e,kind:'land'})))
}
for(const reverse of [false,true]){
  const m=new Match('classic',2)
  dive(m,[[0,.5]])
  const events=[[0,.9],[1,1.1]]
  dive(m,reverse?events.reverse():events)
  const p=m.players[0]
  assert.deepEqual([p.points,p.fail,p.retry,p.streak,p.due],[1,0,1,1,104])
  assert.equal(m.players[1].points,1)
  assert.deepEqual([...m.closed],[[0,marks[0]],[1,marks[1]]])
  dive(m,[[0,.9]])
  assert.equal(p.points,0)
}
console.log('PASS mixed, border, corners, simultaneous retry before seal')
