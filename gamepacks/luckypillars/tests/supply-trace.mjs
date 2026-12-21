// Expected outcomes come from the offline schedule. Only storage runs in Java.
import {layout,modes} from '../model/arena.mjs'
import {schedule,catalog} from '../model/draw.mjs'
import {Rewards} from '../model/inventory.mjs'
import {writeFileSync} from 'node:fs'
import {dirname,resolve} from 'node:path'
import {fileURLToPath} from 'node:url'
import assert from 'node:assert/strict'

assert.equal(dirname(process.cwd()),resolve(dirname(fileURLToPath(import.meta.url)),'../.local'))
const rows=[]
for(const mode of modes){
  const colors=catalog(mode).filter(i=>i.key.endsWith('_concrete'))
  for(const seat of layout(16).posts.keys()){
    const bag=new Rewards(mode,seat,mode)
    const plan=schedule(mode,mode==='sync'?77:77+seat)
    const items=[{t:0,key:colors[seat].key,amount:16},...plan]
    for(const [id,{t,key,amount}] of items.entries()){
      const notice=bag.pending.length===3?bag.oldest():-1
      const status=bag.issueBatch(mode,id,[{key,amount}],notice)
      assert(['APPLIED','QUEUED'].includes(status))
      const snapshot=bag.slots.map(v=>v.key+':'+v.amount).join(',')
      rows.push({t,line:[mode,seat,id,key,amount,notice,status,bag.oldest(),snapshot].join(' ')})
    }
  }
}
rows.sort((a,b)=>a.t-b.t)
writeFileSync('supply.txt',rows.map(r=>r.line).join('\n')+'\n','utf8')
assert.equal(rows.length,5440)
