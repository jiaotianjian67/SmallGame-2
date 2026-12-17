import assert from 'node:assert/strict'
import {Session} from '../model/session.mjs'
const safe=()=>true
function until(s,t){
  while(s.tick<t){assert(!s.finished);s.advance(new Map(),safe)}
}
const a=new Session('A','sync',10,37)
until(a,0)
const [p,q]=a.players
assert.equal(p.pack.slots[0].amount,16)
assert.equal(p.pack.slots[1].key,q.pack.slots[1].key)
assert(a.disconnect(0))
assert(!a.disconnect(0))
until(a,130)
assert.equal(p.pack.slots.length,2)
assert(a.reconnect(0))
assert(!a.reconnect(0))
until(a,200)
assert.deepEqual(p.pack.slots.at(-1),q.pack.slots.at(-1))
assert.equal(p.pack.slots.length,3)
const drop=a.drop(0,2)
assert(!a.claim('B',0,drop))
assert(!a.claim('A',1,drop))
q.position=[...p.position]
assert(a.claim('A',1,drop))
assert(!a.claim('A',0,drop))
const old=a.drop(1,0)
until(a,600)
assert(!a.drops.has(old))
const gifts=[...a.drops.keys()]
assert.equal(gifts.length,3)
assert.equal(new Set([...a.drops.values()].map(d=>d.at.join())).size,3)
for(const [i,k] of gifts.entries()){
  p.position=a.drops.get(k).at
  assert.equal(a.claim('A',0,k),i===0)
}
until(a,1000)
assert(gifts.every(k=>!a.drops.has(k)))
assert.equal(a.drops.size,3)
a.advance(new Map([[0,'生命'],[1,'退出']]),safe)
const loot=[...a.drops.values()].filter(d=>d.type==='loot')
assert.equal(loot.length,1)
assert.equal(loot[0].groups.length,3)
assert(!p.pack.alive&&!q.pack.alive)
assert(!a.drop(0,0))
assert(a.disconnect(2))
until(a,1201)
assert.equal(a.players[2].reason,'超时')
assert(!a.reconnect(2))
a.cancel();a.advance()
assert.equal(a.drops.size,0)
assert(a.players.every(p=>!p.pack.slots.length))
const b=new Session('B','classic',2,333)
until(b,230)
const [x,y]=b.players,initial=[...x.position]
assert(!b.swap(0,1,()=>false))
assert(b.swap(0,1,safe))
assert(!b.returnTo(0,false,()=>false))
assert(b.returnTo(0,false,safe))
assert.deepEqual(x.position,initial)
x.position=[2,-25,1]
assert(b.returnTo(0,true,safe))
x.position=[2,-25,1]
assert(!b.returnTo(0,true,safe))
y.position=[1,-25,2]
b.advance()
assert.equal(b.finished,'无人获胜')
const outside=new Session('edge','classic',2,13)
outside.players[1].position=[21,0,0]
outside.advance()
assert.equal(outside.players[1].reason,'越界')
const c=new Session('C','classic',2,77)
until(c,4199)
c.players[0].position[1]=12
c.disconnect(1)
until(c,4201)
assert.equal(c.finished,'P0')
assert.equal(c.players[1].reason,'虚空')
for(const mode of ['classic','speed','build','sync']){
  const s=new Session('solo',mode,1,45)
  until(s,1)
  s.players[0].position=[0,16,0]
  until(s,mode==='speed'?2400:4800)
  assert.equal(s.finished,'通关')
  const m=new Session('duel',mode,2,45)
  for(const [i,v] of m.players.entries())v.position=[i,16,0]
  until(m,mode==='speed'?2400:4800)
  assert(!m.returnTo(0,true,safe))
  until(m,mode==='speed'?2700:5400)
  assert.equal(m.finished,'平局')
}
console.log('session PASS sync, missed awards, drops, center, death, grace, safe return, simultaneous and overtime')
