import {winter} from './disguise.mjs'
import {mkdirSync,readFileSync,writeFileSync} from 'node:fs'
import assert from 'node:assert/strict'

const base=k=>JSON.parse(readFileSync(new URL('../src-1.1.0/'+k+'.json',import.meta.url)))
const manifest=base('manifest'),rules=base('rules'),views=base('views')
const {states,decor,pockets,...arena}=winter(6), compact=winter(2)
assert.deepEqual(states,compact.states)
manifest.version='1.2.0'
manifest.description='36 种伪装。增强端 Caps Lock、原版 Shift 固定并自由观察。再按 Shift 回本体，按住 5 秒解锁。金剑左键检查。'
manifest.requires.push('views:extended_shapes','rules:free_look')
Object.assign(rules.search,{extendedShapes:true,freeLook:true,pool:states,decor})
rules.search.compact.decor=compact.decor
const out=new URL('../src-1.2.0/',import.meta.url)
const write=process.argv.includes('--write')
if(write)mkdirSync(out,{recursive:true})
for(const [name,data] of Object.entries({manifest,arena,rules,views})){
  const file=new URL(name+'.json',out)
  const json=JSON.stringify(data)+'\n'
  assert(Buffer.byteLength(json)<=32768)
  if(write)writeFileSync(file,json)
  else assert.equal(readFileSync(file,'utf8').replaceAll('\r\n','\n'),json)
}
