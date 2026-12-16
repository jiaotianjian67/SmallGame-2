// Reference model for assertions only. Inputs are already validated right-click hits.
// Equal-distance draws and expiration before hits are proposed tie-breaks.
import test from 'node:test'
import assert from 'node:assert/strict'

class Board {
  owners=new Map()
  scores=new Map()
  expiry=new Map()
  frozen=false
  constructor(mode,area,deadline=2400) {
    Object.assign(this,{mode,area,deadline})
  }
  change(cell,owner) {
    const before=this.owners.get(cell)
    if (before===owner) return
    if (before) this.scores.set(before,this.scores.get(before)-1)
    if (owner) {
      this.owners.set(cell,owner)
      this.scores.set(owner,(this.scores.get(owner)??0)+1)
    } else this.owners.delete(cell)
  }
  tick(t,hits=[]) {
    if (this.frozen || t>=this.deadline) {this.frozen=true;return}
    for (const [cell,owner,until] of this.expiry.get(t)??[]) {
      if (this.owners.get(cell)===owner && this.until.get(cell)===until) this.change(cell,null)
    }
    this.expiry.delete(t)
    const nearest=new Map()
    for (const [cell,owner,d2] of hits) {
      if (!Number.isInteger(cell)||cell<0||cell>=this.area) continue
      const best=nearest.get(cell)
      if (!best || d2<best.d2) nearest.set(cell,{owner,d2})
      else if (d2===best.d2 && owner!==best.owner) best.owner=null
    }
    for (const [cell,{owner}] of nearest) {
      const old=this.owners.get(cell)
      if (!owner || (old && old!==owner && this.mode!=='steal')) continue
      this.change(cell,owner)
      if (this.mode==='fade') {
        const until=t+300
        this.until.set(cell,until)
        if (!this.expiry.has(until)) this.expiry.set(until,[])
        this.expiry.get(until).push([cell,owner,until])
      }
    }
    if (this.mode==='classic' && this.owners.size===this.area) this.frozen=true
  }
  until=new Map()
  audit() {
    // Full recount is an independent test oracle only.
    const counts=new Map()
    for (const id of this.owners.values()) counts.set(id,(counts.get(id)??0)+1)
    assert.deepEqual(new Map([...this.scores].filter(([,v])=>v!==0)),counts)
    assert.ok(this.owners.size<=this.area)
  }
}

test('neutral only, repeat, rejected outside, full freeze, shared top score',()=>{
  const b=new Board('classic',2)
  b.tick(0,[[0,'a',4],[-1,'b',1],[2,'b',0]])
  b.tick(1,[[0,'b',1]])
  b.tick(2,[[0,'a',1]])
  assert.deepEqual([...b.scores],[['a',1]])
  b.tick(3,[[1,'b',1]])
  assert.equal(b.frozen,true)
  b.tick(4,[[0,'b',1]])
  assert.deepEqual([...b.scores.values()],[1,1])
  b.audit()
})

test('same-tick order independent, team repeats, deadline and room isolation',()=>{
  const hits=[[0,'a',2],[0,'b',1],[0,'c',3]]
  for(const batch of [hits,[...hits].reverse(),[hits[1],hits[2],hits[0]]]){
    const b=new Board('steal',2)
    b.tick(0,[[0,'a',0]])
    b.tick(1,batch)
    b.tick(2,[[0,'b',1],[0,'b',1]])
    b.tick(3,[[0,'a',1],[0,'c',1]])
    assert.equal(b.owners.get(0),'b')
    b.tick(2399,[[1,'a',0]])
    b.tick(2400,[[1,'c',0]])
    assert.equal(b.owners.get(1),'a')
    assert.equal(new Board('steal',2).owners.size,0)
    b.audit()
  }
})

test('renewal and stale expiry never debit the next owner',()=>{
  const b=new Board('fade',2)
  b.tick(0,[[0,'a',1]])
  b.tick(100,[[0,'a',1]])
  b.tick(300,[[0,'b',1]])
  assert.equal(b.owners.get(0),'a')
  b.change(0,null)
  b.tick(350,[[0,'b',1]])
  b.tick(400)
  assert.equal(b.owners.get(0),'b')
  b.tick(650)
  assert.equal(b.owners.size,0)
  b.audit()
})

test('16 participants, two rooms, 2400 ticks, incremental scores vs recount',()=>{
  const rooms=[new Board('steal',901),new Board('steal',1961)]
  let seed=82
  for(let t=0;t<2400;t++) for(const b of rooms) {
    const hits=Array.from({length:16},(_,i)=>{
      seed=(Math.imul(seed,1664525)+1013904223)>>>0
      return [seed%b.area,i+1,seed%16]
    })
    b.tick(t,hits)
    if(t%20===0 || t===2399) b.audit()
  }
})
