// Offline acceptance oracle only. Not a SmallGame runtime or a ZIP component.
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
const read = name => JSON.parse(readFileSync(new URL('../src/' + name + '.json', import.meta.url)))
const arena = read('arena')
const manifest = read('manifest')
assert.equal(manifest.min, 2)
assert.equal(manifest.max, 16)
assert.equal(manifest.grace, 0)
assert.equal(manifest.id, 'hotpotato')
assert.equal(manifest.alias, manifest.id)
assert.equal(manifest.version, '1.2.0')
const modes = ['classic', 'mystery', 'multiple', 'speed', 'buffered']
const rules=read('rules')
assert.deepEqual(rules.modes.map(m=>m.id),modes)
assert.deepEqual(rules.modes.map(m=>m.label),['经典','神秘','多重危机','极速','缓冲'])
assert.deepEqual(rules.variables,{})
assert.deepEqual(rules.events,[{on:'fall',actions:[{op:'eliminate'}]}])
assert.equal(rules.end,'lastAlive')
assert.equal(rules.tie,'none')
assert.equal(arena.innerMargin,1)
assert.equal(arena.outerMargin,0)
assert.deepEqual(arena.radiusSteps, Array.from({length:7},(_,i)=>({from:2+i*2,radius:6+i})))
assert.deepEqual(read('views').fields.map(f=>f.id),['target','alive','time'])
assert.deepEqual([...manifest.requires].sort(),[
 'core:1','room:large','arena:circle','arena:radius_steps','room:modes',
 'arena:inner_margin','rules:ownership','items:holder_speed','rules:holder_reach','rules:transfer_assist'
].sort())
const count = (mode, alive) => alive <= 1 ? 0 : mode !== 'multiple' ? 1 : alive >= 11 ? 3 : alive >= 6 ? 2 : 1
function limits(mode, r) {
  if (mode === 'speed') {
    const fixed = Math.max(100, 240 - (r - 1) * 20)
    return [fixed, fixed]
  }
  const normal = Math.max(120, 400 - (r - 1) * 40)
  return [mode === 'mystery' ? Math.max(120, Math.ceil(normal * .75)) : normal, normal]
}
function danger(left) {
  return left <= 0 ? 'expired' : left <= 40 ? 'critical' : left <= 100 ? 'warning' : 'normal'
}
assert.deepEqual([101,100,41,40,1,0].map(danger), ['normal','warning','warning','critical','critical','expired'])
assert.deepEqual([2,5,6,10,11,16].map(n => count('multiple',n)),[1,1,2,2,3,3])
assert.deepEqual(limits('mystery',1),[300,400])
assert.deepEqual(limits('mystery',8),[120,120])
assert.deepEqual(limits('speed',8),[100,100])
for (const mode of modes) {
  for (const d of [3,3.01,3.99,4,4.001]) assert.equal(scenario(3,mode).pass(1,0,1,d),d<=4)
  const spec=rules.modes.find(m=>m.id===mode).ownership
  assert.deepEqual(spec,{
    startTicks:mode==='speed'?240:400, decreaseTicks:mode==='speed'?20:40,
    minTicks:mode==='speed'?100:120, randomMinPercent:mode==='mystery'?75:100,
    hidden:mode==='mystery', counts:mode==='multiple'?[{from:2,count:1},{from:6,count:2},{from:11,count:3}]:[{from:2,count:1}],
    assist:{horizontal:25, vertical:15, rewind:3, angle:8, overlapLock:false, feedbackTicks:12},
    rangeTenths:40, cooldownTicks:mode==='classic'?0:10, immunityTicks:15, duelImmunityTicks:8,
    speedPercent:10, item:'minecraft:baked_potato', warningTicks:[100,40]
  })
  for (let n=2; n<=16; n++) {
    let r=1, alive=n, total=0
    while (alive > 1) {
      const [lo,hi]=limits(mode,r++)
      assert.ok(lo>0 && lo<=hi && Number.isInteger(lo))
      const duration=Math.max(spec.minTicks,spec.startTicks-(r-2)*spec.decreaseTicks)
      assert.equal(duration,hi)
      assert.equal(Math.max(spec.minTicks,Math.ceil(duration*spec.randomMinPercent/100)),lo)
      assert.equal(spec.counts.findLast(row=>row.from<=alive).count,count(mode,alive))
      total+=hi
      const k=count(mode,alive)
      assert.ok(k>0 && k<alive)
      alive-=k
    }
    assert.equal(alive,1)
    if(n===16 && mode==='classic') assert.equal(total,2920)
    if(n===16) console.log(mode,'rounds',r-1,'maximum countdown ticks',total)
  }
}

// Expected order: remove absent seats, settle D before input, then validate one directed intent.
// Seat IDs are local to each match. This models server-validated hits, not ray casting.
function scenario(n, mode='classic') {
  const live=new Set(Array.from({length:n},(_,i)=>i))
  const owners=new Set([...live].slice(0,count(mode,n)))
  const protect=new Map(), ready=new Map(), attempted=new Map()
  const deadline=limits(mode,1)[1]
  function pass(t,a,b,range=4,clear=true) {
    if(attempted.get(a)===t)return false
    attempted.set(a,t)
    if(t>=deadline || live.size<2 || !live.has(a) || !live.has(b) || !owners.has(a) || owners.has(b)
      || !(range>=0 && range<=4) || !clear || t<(ready.get(a)??0) || t<(protect.get(b)??0))return false
    owners.delete(a)
    owners.add(b)
    protect.set(a,t+(live.size===2?8:15))
    ready.set(b,t+Math.max(1,rules.modes.find(m=>m.id===mode).ownership.cooldownTicks))
    return true
  }
  function leave(t,id) {
    if(!live.delete(id))return
    const lost=owners.delete(id)
    while(owners.size>Math.max(0,live.size-1))owners.delete([...owners].at(-1))
    if(lost && t<deadline && owners.size<live.size-1) {
      // Deterministic stub for a legal draw. Actual RNG must be tested in the future core.
      const candidates=[...live].filter(k=>!owners.has(k))
      const receiver=candidates.find(k=>t>=(protect.get(k)??0))??candidates[0]
      owners.add(receiver)
      ready.set(receiver,ready.get(id)??0)
    }
  }
  function expire(t) {
    if(t<deadline)return []
    const out=[...owners]
    for(const k of out)live.delete(k)
    owners.clear()
    return out
  }
  return {owners,live,pass,leave,expire,deadline}
}
{
  const instant=scenario(3)
  assert.ok(instant.pass(2,0,1))
  assert.equal(instant.pass(2,1,2),false)
  assert.ok(instant.pass(3,1,2))
  assert.equal(instant.pass(16,2,0),false)
  assert.ok(instant.pass(17,2,0))
  const a=scenario(3,'buffered'), b=scenario(3)
  assert.equal(a.pass(0,0,1,4.001),false)
  assert.equal(a.pass(1,0,1,2,false),false)
  assert.equal(a.pass(1,0,2),false)
  assert.equal(a.pass(2,0,1),true)
  assert.equal(a.pass(2,1,2),false)
  assert.equal(a.pass(11,1,2),false)
  assert.equal(a.pass(12,1,2),true)
  assert.equal(a.pass(21,2,0),false)
  assert.equal(a.pass(22,2,0),true)
  assert.deepEqual([...b.owners],[0])
  assert.equal(a.pass(399,0,2),true)
  assert.equal(a.pass(400,2,1),false)
  assert.deepEqual(a.expire(400),[2])
  assert.deepEqual(a.expire(400),[])
  assert.deepEqual(b.expire(400),[0])
}
{
  const g=scenario(2)
  assert.ok(g.pass(1,0,1))
  assert.equal(g.pass(8,1,0),false)
  assert.ok(g.pass(9,1,0,0))
  const buffered=scenario(2,'buffered')
  assert.ok(buffered.pass(1,0,1))
  assert.equal(buffered.pass(10,1,0),false)
  assert.ok(buffered.pass(11,1,0))
  g.leave(18,0)
  assert.deepEqual([...g.live],[1])
  assert.equal(g.owners.size,0)
}
{
  const g=scenario(11,'multiple')
  assert.ok(g.pass(3,0,3))
  assert.equal(g.pass(3,1,3),false)
  assert.equal(g.pass(4,1,2),false)
  g.leave(399,3)
  assert.equal(g.owners.size,3)
  assert.ok(!g.owners.has(3))
  assert.equal(g.pass(399,3,5),false)
  assert.equal(g.expire(400).length,3)
  assert.equal(g.live.size,7)
  assert.equal(count('multiple',g.live.size),2)
}
{
  const g=scenario(3)
  g.leave(399,0)
  assert.equal(g.owners.size,1)
  assert.equal(g.expire(400).length,1)
  assert.equal(g.live.size,1)
}

// Probe block geometry with the default 0.6-wide footprint. Does not simulate Minecraft physics.
function supported(r,x,z) {
  for(let i=Math.floor(x-.8);i<=Math.ceil(x+.8);i++)
    for(let j=Math.floor(z-.8);j<=Math.ceil(z+.8);j++)
      if(i*i+j*j<=r*r && Math.abs(x-i)<.8 && Math.abs(z-j)<.8)return true
  return false
}
assert.ok(Math.hypot(5.9,1)<6 && !supported(6,5.9,1))
for(const {radius:r} of arena.radiusSteps)
  for(let i=0;i<3600;i++){
    const a=i*Math.PI/1800
    assert.ok(supported(r,(r-1)*Math.cos(a),(r-1)*Math.sin(a)))
  }
console.log('PASS expectations only, including 25,200 inset samples. No live runtime assertions.')
