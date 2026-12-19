// 只在独立临时目录生成 #183 夹具，沿用旧捕捉规则。
import {market} from '../design/market.mjs'
import {readFileSync,mkdirSync,writeFileSync} from 'node:fs'
import {join} from 'node:path'
const root=process.argv[2]
const {states,decor,pockets,...arena}=market(6), small=market(2)
const data=Object.fromEntries(['manifest','rules','views'].map(k=>[k,JSON.parse(readFileSync(new URL('../src/'+k+'.json',import.meta.url)))]))
data.manifest.requires.push('arena:expanded_enclosure')
data.arena=arena
data.rules.search={pool:states,decor,compact:{max:5,size:small.size,enclosure:small.enclosure,decor:small.decor}}
for(const [name,change] of Object.entries({
  valid:()=>{}, missing:d=>d.manifest.requires.pop(), oversize:d=>d.arena.size=65,
  budget:d=>d.arena.enclosure.wall=6,
  decor:d=>d.rules.search.decor.push({x:0,y:1,z:0,index:1}),
  compact:d=>d.rules.search.compact.decor[0].x=30,
  duplicate:d=>d.arena.enclosure.starts[0]=d.arena.enclosure.starts[1]
})){
  const copy=structuredClone(data)
  change(copy)
  const dir=join(root,name)
  mkdirSync(dir)
  for(const [key,value] of Object.entries(copy))writeFileSync(join(dir,key+'.json'),JSON.stringify(value))
}
for(const [key,list] of [[49,small.pockets],[63,pockets]])writeFileSync(join(root,key+'.txt'),list.map(p=>p.join(' ')).join('\n'))
