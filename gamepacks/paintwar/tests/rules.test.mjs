// Reference model for assertions only. Inputs are already validated right-click hits.
// Equal-distance draws and expiration before hits match dev.3 by default.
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
  adjacent(cell,owner) {
    const x=cell%this.width
    for(let dx=-1;dx<=1;dx++)for(let dz=-1;dz<=1;dz++){
      if ((!dx&&!dz)||x+dx<0||x+dx>=this.width) continue
      if (this.owners.get(cell+dx+dz*this.width)===owner) return true
    }
    return false
  }
  tick(t,hits=[],{seats,tie=()=>null,expireFirst=true}={}) {
    if (this.frozen || t>this.deadline) {
      this.frozen=true
      return {changes:[],delta:new Map(),occupied:this.owners.size,total:this.area}
    }
    // Batch on a single snapshot. Resolve seats before grouping by owner.
    const candidates=new Map(), due=new Set(), delta=new Map(), changes=[]
    for (const [cell,owner,until] of this.expiry.get(t)??[]) {
      if (this.owners.get(cell)===owner && this.until.get(cell)===until) due.add(cell)
    }
    this.expiry.delete(t)
    for (const [cell,seat,d2] of hits) {
      const owner=seats ? seats.get(seat) : seat
      if (!owner || !Number.isFinite(d2) || d2<0) continue
      if (!Number.isInteger(cell)||cell<0||cell>=this.area) continue
      const old=this.owners.get(cell)
      if (this.mode==='classic' && this.width && (old || !this.adjacent(cell,owner))) continue
      if (old && old!==owner && this.mode!=='steal' && !(expireFirst && due.has(cell))) continue
      if (!candidates.has(cell)) candidates.set(cell,new Map())
      const group=candidates.get(cell)
      group.set(owner,Math.min(group.get(owner)??Infinity,d2))
    }
    for (const cell of new Set([...due,...candidates.keys()])) {
      const before=this.owners.get(cell)??null
      const group=candidates.get(cell)??new Map()
      const best=Math.min(...group.values())
      const leaders=[...group.keys()].filter(id=>group.get(id)===best)
      const winner=leaders.length>1 ? tie(leaders,before) : leaders[0]
      const after=winner || (due.has(cell) ? null : before)
      if (before!==after) {
        if (before) delta.set(before,(delta.get(before)??0)-1)
        if (after) delta.set(after,(delta.get(after)??0)+1)
        this.change(cell,after)
      }
      if (!after) this.until.delete(cell)
      if (winner && this.mode==='fade') {
        const until=t+300
        this.until.set(cell,until)
        if (!this.expiry.has(until)) this.expiry.set(until,[])
        this.expiry.get(until).push([cell,winner,until])
      }
      if (before!==after || (winner && this.mode==='fade'))
        changes.push({cell,before,after,until:this.until.get(cell)??null})
    }
    if (t===this.deadline || (this.mode==='classic' && this.owners.size===this.area)) this.frozen=true
    return {changes,delta,occupied:this.owners.size,total:this.area}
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
    b.tick(4,[[0,'a',1],[0,'b',1]],{tie:ids=>ids.find(id=>id==='a')})
    assert.equal(b.owners.get(0),'a')
    b.tick(2399,[[1,'a',0]])
    assert.equal(b.tick(2400,[[1,'c',0]]).changes.length,1)
    assert.deepEqual(b.tick(2401,[[1,'a',0]]).changes,[])
    assert.equal(b.owners.get(1),'c')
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

function* permutations(xs) {
  if (!xs.length) yield []
  for (const [i,x] of xs.entries())
    for (const rest of permutations(xs.filter((_,j)=>i!==j))) yield [x,...rest]
}

test('snapshot filters invalid seats and distances before arbitration, in all orders',()=>{
  const seats=new Map([[1,'red'],[2,'red'],[3,'blue'],[4,'green']])
  for (const batch of permutations([[0,1,4],[0,2,1],[0,3,2],[0,4,2],[0,9,0]])) {
    const b=new Board('steal',2)
    b.tick(0,[[0,'blue',1]])
    const result=b.tick(1,[...batch,[0,3,-1],[0,4,NaN],[1,4,Infinity]],{seats})
    assert.deepEqual(result.changes,[{cell:0,before:'blue',after:'red',until:null}])
    assert.deepEqual(result.delta,new Map([['blue',-1],['red',1]]))
    assert.equal(result.occupied,1)
    assert.equal(result.total,2)
    b.audit()
  }
})

test('ties are configurable, two rooms resolve independently and freeze after full batch',()=>{
  for (const batch of permutations([[0,'a',1],[0,'b',1],[0,'a',1],[1,'b',2]])) {
    const a=new Board('classic',2), b=new Board('classic',2)
    const result=a.tick(0,batch,{tie:()=>null})
    assert.equal(result.occupied,1)
    assert.equal(a.frozen,false)
    b.tick(0,[[0,'c',1],[1,'d',1]])
    assert.equal(b.frozen,true)
    assert.equal(a.tick(1,[[0,'a',1]]).occupied,2)
    assert.equal(a.frozen,true)
    assert.equal(b.owners.get(0),'c')
    a.audit()
    b.audit()
  }
})

test('expiry and hit share a single net change; proposed ordering is isolated',()=>{
  for (const expireFirst of [true,false]) {
    const b=new Board('fade',1)
    b.tick(0,[[0,'a',1]])
    const r=b.tick(300,[[0,'b',1]],{expireFirst})
    assert.deepEqual(r.changes,[{cell:0,before:'a',after:expireFirst?'b':null,until:expireFirst?600:null}])
    assert.equal(r.delta.get('a'),-1)
    b.audit()
  }
  const b=new Board('fade',1)
  b.tick(0,[[0,'a',1]])
  const renewal=b.tick(300,[[0,'a',1]])
  assert.equal(renewal.delta.size,0)
  assert.equal(renewal.changes[0].until,600)
})

test('classic frontier uses eight neighbours from the previous committed board',()=>{
  const board=()=>{const b=new Board('classic',49); b.width=7; b.change(24,'a'); return b}
  for(const i of [16,17,18,23,25,30,31,32]){
    const b=board()
    b.tick(1,[[i,'a',1]])
    assert.equal(b.owners.get(i),'a')
  }
  for(const i of [8,22,26,40]){
    const b=board()
    b.tick(1,[[i,'a',1]])
    assert.equal(b.owners.has(i),false)
  }
  const b=board()
  b.tick(1,[[25,'a',1],[26,'a',1]])
  assert.equal(b.owners.has(26),false)
  b.tick(2,[[26,'a',1]])
  assert.equal(b.owners.get(26),'a')
  b.change(6,'b')
  b.tick(3,[[7,'b',1],[17,'b',0],[17,'a',2]])
  assert.equal(b.owners.has(7),false)
  assert.equal(b.owners.get(17),'a')
  b.audit()
})
