import assert from 'node:assert/strict'
import {resolve,dirname} from 'node:path'
import {fileURLToPath} from 'node:url'
import {writeFileSync} from 'node:fs'
import {layout,modes} from '../model/arena.mjs'
import {catalog} from '../model/draw.mjs'
import {cap,Rewards,coreSlot,localSlot} from '../model/inventory.mjs'

assert.equal(dirname(process.cwd()),resolve(dirname(fileURLToPath(import.meta.url)),'../.local'))
const slots=[...Array(35).keys(),'offhand','helmet','chestplate','leggings','boots','cursor']
assert.deepEqual(slots.map(coreSlot),Array.from({length:42},(_,i)=>i).filter(i=>i!==8))
for(const v of slots)assert.equal(localSlot(coreSlot(v)),v)
for(const v of [-1,8,42,0.5,'9',null])assert.throws(()=>localSlot(v),RangeError)
for(const v of [-1,35,36,0.5,'menu',null])assert.throws(()=>coreSlot(v),RangeError)

const centers=[],cells=[],items=[],traces=[]
for(let n=1;n<=16;n++){
  const {radius,width,posts,blocks}=layout(n)
  centers.push([radius,width,...posts.flat()].join(' '))
  cells.push([...blocks].sort().join(' '))
}
for(const mode of modes){
  for(const {key,max} of catalog(mode)){
    const armor=slots.slice(36,40).find(k=>key.endsWith('_'+k))
    items.push([mode,key,cap(key),armor?coreSlot(armor):0,max].join(' '))
  }
  const bag=new Rewards('r',0,mode)
  function snapshot(action){
    const values=slots.map(v=>bag.at(v)).map(i=>i?i.key+':'+i.amount:'-')
    traces.push([mode,action,...values].join(' '))
  }
  let serial=0
  for(const [key,amount] of [['stone',63],['stone',2],['egg',16]]){
    assert(bag.issue('r',++serial,[{key,amount}]))
    snapshot('grant '+key+' '+amount)
  }
  const moves=[[2,8],[8,'cursor'],['cursor','offhand'],[1,34]]
  if(mode!=='build'){
    assert(bag.issue('r',++serial,[{key:'leather_helmet',amount:1}]))
    snapshot('grant leather_helmet 1')
    moves.push([3,'helmet'])
  }
  for(const [a,b] of moves){
    assert(bag.move('r',bag.revision,a,b,bag.at(a).amount))
    snapshot('swap '+coreSlot(a)+' '+coreSlot(b))
  }
}
for(const [file,rows] of Object.entries({centers,cells,items,traces}))
  writeFileSync(file+'.txt',rows.join('\n')+'\n','utf8')
console.log('PASS slot mapping, vectors',cells.length,items.length,traces.length)
