import assert from 'node:assert/strict'
import {Rewards,coreSlot} from '../model/inventory.mjs'
import {writeFileSync} from 'node:fs'
import {resolve,dirname} from 'node:path'
import {fileURLToPath} from 'node:url'

const bag=new Rewards('r',1)
const rows=[]
const item=(key,amount)=>({key,amount})
const stone=item('stone',64),egg=item('egg',16),wool=item('white_wool',8)
function record(op,status){
  const values=Array.from({length:35},(_,i)=>bag.at(i)).concat(bag.at('offhand'),bag.at('cursor'))
  rows.push([op,status,bag.oldest(),...values.map(i=>i?i.key+':'+i.amount:'-')].join(' '))
}
function issue(id,items,status,notice=-1){
  const actual=bag.issueBatch('r',id,items,notice)
  assert.equal(actual,status,'serial '+id)
  record('issue '+id+' '+notice+' '+items.map(i=>i.key+':'+i.amount).join(','),actual)
}
function move(from,to,n,ok=true,stale=false){
  const actual=bag.move('r',bag.revision-(stale?1:0),from,to,n)
  assert.equal(actual,ok)
  record('move '+coreSlot(from)+' '+coreSlot(to)+' '+n+(stale?'s':''),actual)
}

issue(0,[stone],'APPLIED')
move(0,34,32)
move(34,0,16)
move(34,0,16)
for(let i=1;i<34;i++)issue(i,[stone],'APPLIED')
issue(34,[egg,wool],'QUEUED')
assert(!bag.at(34))
issue(34,[stone],'REJECTED')
issue(35,[egg,wool,stone],'QUEUED')
issue(36,[stone],'QUEUED')
issue(37,[stone,egg,stone,egg],'REJECTED')
issue(37,[stone],'NOTICE_REQUIRED')
issue(37,[stone],'NOTICE_REQUIRED',35)
issue(37,[stone],'QUEUED',34)
assert.deepEqual(bag.expired,[34])
issue(37,[egg],'REJECTED',34)
move(0,'offhand',64)
assert(!bag.at(34))
move(1,'cursor',64)
assert.equal(bag.oldest(),36)
move(0,1,8,false,true)
move(0,1,8,false)
move(0,1,16)
move(1,0,16)
assert.equal(bag.oldest(),36)
assert.equal(bag.at(0).amount,16)
assert.equal(bag.at(1).amount,8)
const test=new Rewards('s',1)
assert.equal(test.issueBatch('s',9,[stone]),'APPLIED')
assert.equal(test.issueBatch('s',7,[stone]),'REJECTED')
assert.equal(test.issueBatch('s',-1,[stone]),'REJECTED')
assert.equal(test.issueBatch('s',10,[egg,item('command_block',1)]),'REJECTED')
assert.equal(test.issueBatch('s',10,[egg]),'APPLIED')
const full=new Rewards('t',1)
for(let id=0;id<38;id++)assert(full.issue('t',id,[stone]))
full.notify=()=>false
assert(!full.issue('t',38,[stone]))
assert.equal(full.oldest(),35)
assert.deepEqual(full.expired,[])
let before
full.notify=id=>{before=[id,full.oldest(),full.expired.length];return true}
assert(full.issue('t',38,[stone]))
assert.deepEqual(before,[35,35,0])
assert.equal(full.oldest(),36)
if(process.argv.includes('--export')){
  assert.equal(dirname(process.cwd()),resolve(dirname(fileURLToPath(import.meta.url)),'../.local'))
  writeFileSync('batch.txt',rows.join('\n')+'\n','utf8')
}
console.log('PASS batch model',rows.length)
