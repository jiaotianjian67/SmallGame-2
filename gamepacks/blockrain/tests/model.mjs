// Independent design oracle. No server classes and no runtime rules.
import assert from 'node:assert/strict'
import {readFileSync} from 'node:fs'
const arena=JSON.parse(readFileSync(new URL('../src/arena.json',import.meta.url)))
// first tick, spacing, total lead, descending ticks, fraction
const phases=[[0,32,40,18,.05],[400,25,34,16,.08],[900,20,29,14,.11],
              [1500,16,24,12,.15],[2400,12,20,10,.20]]
const phase=t=>phases.findLastIndex(([start])=>t>=start)
phases.slice(1).forEach(([start],i)=>{
  assert.equal(phase(start-1),i)
  assert.equal(phase(start),i+1)
})
const key=(x,z)=>x*100+z
// Compare absolute coordinates. Subtracting 63 from 63.8 rounds below .8.
const hit=(cells,{x,z,y,top})=>y<top+.8&&cells.has(key(Math.floor(x),Math.floor(z)))
const cells=new Set([key(-1,0)])
for(const [x,height,expected] of [[-1,0,true],[-1.01,0,false],[-.001,.799,true],[0,0,false],[-.5,.8,false]])
  assert.equal(hit(cells,{x,z:.5,y:63+height,top:63}),expected)
function settle(initial,feet,batches,t){
  const danger=new Set(batches.filter(b=>b.warned&&b.due===t).flatMap(b=>b.points))
  const alive=feet.filter(p=>!hit(danger,p))
  if(!alive.length)return 'none'
  if(initial===1)return t>=2400?'clear':'continue'
  return alive.length===1?'win':'continue'
}
const batch={points:[...cells],due:2400,warned:true}, inside={x:-.5,z:.5,y:63,top:63}, outside={...inside,x:.1}
const hidden={...batch,warned:false}
assert.equal(settle(1,[inside],[hidden],2400),'clear')
assert.equal(settle(2,[inside,outside],[hidden,batch],2400),'win')
assert.equal(settle(2,[inside,outside],[batch,{...batch,points:[0]}],2400),'none')
assert.equal(settle(1,[inside],[batch],2399),'continue')
assert.equal(settle(1,[inside],[batch],2400),'none')
assert.equal(settle(1,[outside],[batch],2400),'clear')
assert.equal(settle(2,[inside,inside],[batch,batch],2400),'none')
assert.equal(settle(2,[outside,inside],[batch,batch],2400),'win')

// Reverse reachability. An edge sliver may be a start, never a destination.
// Allow waiting or one orthogonal step, with 8 ticks to react to the warning.
// At 0.20 blocks/tick, even the far corner to the next centre needs <=8 ticks.
const travel=Math.ceil(Math.hypot(1.5,.5)/.20)
function routes(tiles,batches){
  let viable=new Set(tiles.map(p=>p.k))
  for(let i=batches.length-1;i>=0;i--){
    const {start,due,points}=batches[i]
    const previous=i?batches[i-1].due:0
    const canMove=due-Math.max(previous,start+8)>=travel
    for(const k of points)viable.delete(k)
    const next=new Set(viable)
    if(canMove)for(const p of tiles){
      if(!viable.has(p.k)&&p.exits.some(q=>viable.has(q.k)))next.add(p.k)
    }
    // Every cell safe at the preceding impact must have a path to the end.
    const blocked=new Set(i?batches[i-1].points:[])
    if(tiles.some(p=>!blocked.has(p.k)&&!next.has(p.k)))return false
    viable=next
  }
  return true
}
const pair=[{k:0,exits:[{k:1}]},{k:1,exits:[{k:0}]}]
const first={start:0,due:20,points:[0]}
assert(routes(pair,[first,{start:12,due:28,points:[1]}]))
assert(!routes(pair,[first,{start:10,due:27,points:[1]}]))
assert(!routes(pair,[{...first,points:[0,1]}]))
assert(!routes(pair,[{...first,due:15}]))
let peak=0,worst=0,count=0,minSeparation=Infinity
function simulate(n,seed){
  const r=arena.radiusSteps.findLast(s=>s.from<=n).radius-arena.innerMargin
  const tiles=[]
  // Include partially reachable edge cells. Escape destinations must have a reachable centre.
  for(let x=-r;x<=r;x++)for(let z=-r;z<=r;z++){
    if(Math.hypot(Math.max(0,Math.abs(x)-.5),Math.max(0,Math.abs(z)-.5))<=r)
      tiles.push({x,z,k:key(x,z),last:-1})
  }
  for(const p of tiles)p.exits=tiles.filter(q=>Math.hypot(q.x,q.z)<=r&&
    Math.abs(q.x-p.x)+Math.abs(q.z-p.z)===1)
  const random=()=>((seed=Math.imul(1664525,seed)+1013904223>>>0)/2**32)
  let active=[],sweep=-r
  const timeline=[]
  for(let t=0,i=0;t<3600;i++){
    const stage=phase(t),[,gap,lead,drop,ratio]=phases[stage]
    active=active.filter(b=>b.due>t)
    const forbidden=new Set(active.flatMap(b=>b.points))
    const budget=Math.min(32,Math.ceil(tiles.length*ratio))
    const points=[]
    const anchor=tiles[Math.floor(random()*tiles.length)]
    function pattern(p){
      const dx=Math.abs(p.x-anchor.x),dz=Math.abs(p.z-anchor.z)
      switch(i%(stage+1)){
        case 1:return dz===0
        case 2:return p.x===sweep
        case 3:return dx+dz<=2&&(dx===0||dz===0)
        case 4:return dx<=1&&dz<=1
        default:return false
      }
    }
    // Reserve half for oldest cells. Route checks take priority over shape.
    const order=tiles.map(p=>({p,rank:random()+(pattern(p)?2:0)}))
    const oldest=[...order].sort((a,b)=>a.p.last-b.p.last||b.rank-a.rank)
    const candidates=[...oldest.slice(0,Math.ceil(budget/2)),...order.sort((a,b)=>b.rank-a.rank)]
    for(const {p} of candidates){
      if(points.length>=budget)break
      if(forbidden.has(p.k))continue
      forbidden.add(p.k)
      if(tiles.some(q=>forbidden.has(q.k)&&!q.exits.some(e=>!forbidden.has(e.k)))){
        forbidden.delete(p.k)
        continue
      }
      points.push(p.k)
      worst=Math.max(worst,t-p.last)
      p.last=t
    }
    if(i%(stage+1)===2)sweep=sweep===r?-r:sweep+1
    assert(points.length>0&&forbidden.size<=64)
    const wave={start:t,points,due:t+lead}
    if(i)minSeparation=Math.min(minSeparation,wave.due-timeline[i-1].due)
    timeline.push(wave)
    active.push(wave)
    assert(active.length<=2&&lead>drop&&drop>=10)
    peak=Math.max(peak,forbidden.size)
    count++
    t+=gap
  }
  assert(routes(tiles,timeline), "no walking route")
  assert(tiles.every(p=>p.last>=0))
  worst=Math.max(worst,...tiles.map(p=>3600-p.last))
}
for(let n=1;n<=16;n++)for(let seed=1;seed<=4;seed++)simulate(n,seed)
assert(worst<=840)
console.log({simulations:64,batches:count,peak,minSeparation,worstGapTicks:worst})
