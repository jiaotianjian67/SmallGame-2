import assert from 'node:assert/strict'
import {readFileSync,writeFileSync} from 'node:fs'
import {modes,clock} from '../model/arena.mjs'
import {pool,catalog,weights} from '../model/draw.mjs'

const root=new URL('../model/legacy/',import.meta.url)
const file=new URL('rules.json',root)
const rules=JSON.parse(readFileSync(file,'utf8'))
const categories={建筑:'build',特殊建筑:'utility',移动:'move',互动:'combat',恢复:'heal',防御:'armor',娱乐:'fun',幸运:'lucky'}
const delayed=new Set(['wind_charge','iron_sword','crossbow','water_bucket','swap','rewind'])
const entries=pool.map(x=>{
  const row={id:x.key,category:categories[x.category],tier:x.tier,min:x.min,max:x.max,weight:x.weight}
  assert(row.category)
  if(x.kind!=='原版')row.label=x.name
  if(delayed.has(x.key))row.after=400
  const selected=modes.filter(m=>catalog(m).includes(x))
  if(selected.length<modes.length)row.modes=selected
  return row
})
function phases(mode){
  return [0,600,2400,3600].map(t=>{
    const from=mode==='speed'?t/2:t
    return {from,interval:clock(mode,from).interval,weights:weights(mode,from)}
  })
}
const bySeat=pool.filter(x=>x.key.endsWith('_concrete')).map(x=>x.key)
assert.equal(bySeat.length,16)
function survival(mode){
  const scale=mode==='speed'?2:1
  const {soloEnd,end}=clock(mode,0)
  const curve=[0,2400,3000,3600,4200,4800,5400].map(t=>{
    const tick=t/scale
    return {tick,height:clock(mode,tick).bottom}
  })
  return {damage:mode!=='build',push:mode==='build',protection:200/scale,duration:soloEnd,overtime:end-soloEnd,finalRadius:2,curve}
}
const supply={shared:false,building:true,rewards:true,survival:survival('classic'),initial:[{bySeat,count:16}],phases:phases('classic'),pool:entries}
const overrides={speed:{buildReduction:4,phases:phases('speed'),survival:survival('speed')},
  sync:{shared:true},build:{survival:survival('build')}}
if(process.argv.includes('--generate')){
  rules.supply=supply
  for(const m of rules.modes)m.supply=overrides[m.id]
  const body=JSON.stringify(rules,null,2).replace(/\{\n +"id": "[a-z_]+",\n +"category": [^{}]+?\}/g,
    s=>JSON.stringify(JSON.parse(s)))
  writeFileSync(file,body+'\n','utf8')
}
assert.deepEqual(rules.supply,supply)
for(const m of rules.modes)assert.deepEqual(m.supply,overrides[m.id])
assert.equal(entries.length,122)
const manifest=JSON.parse(readFileSync(new URL('manifest.json',root),'utf8'))
for(const cap of ['items:storage','items:supply','items:building','rules:survival_curve','items:rewards'])assert(manifest.requires.includes(cap))
console.log('PASS supply pool by mode',modes.map(m=>entries.filter(e=>!e.modes||e.modes.includes(m)).length))
