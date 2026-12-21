import {market} from './market.mjs'
import {mkdirSync,readFileSync,writeFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const {states,decor,pockets,...arena}=market(6), small=market(2)
const base=k=>JSON.parse(readFileSync(new URL('../src/'+k+'.json',import.meta.url)))
const manifest=base('manifest'),rules=base('rules'),views=base('views')
manifest.version='1.1.0'
manifest.description='圣诞集市里蹲下定格，躲到最后。捕捉者用金剑左键检查三格内方块，命中加5分，误判扣2分。'
manifest.requires.push('arena:expanded_enclosure','rules:scored_capture','items:role_tools')
rules.search={scoredCapture:true,roleTools:true,pool:states,decor,
  compact:{max:5,size:small.size,enclosure:small.enclosure,decor:small.decor}}
rules.modes[0].description='被抓即个人失败并旁观。藏到最后获胜，捕捉者须找出所有人。'
views.fields[views.fields.findIndex(f=>f.id==='found')]={id:'captureScore',label:'捕捉分'}
const out=new URL('../src-1.1.0/',import.meta.url)
const write=process.argv.includes('--write')
if(write)mkdirSync(out,{recursive:true})
for(const [name,data] of Object.entries({manifest,arena,rules,views})){
  const file=new URL(name+'.json',out)
  const json=JSON.stringify(data)+'\n'
  assert(Buffer.byteLength(json)<=32768)
  if(write)writeFileSync(file,json)
  else assert.equal(readFileSync(file,'utf8').replaceAll('\r\n','\n'),json)
  console.log(name,Buffer.byteLength(json))
}
