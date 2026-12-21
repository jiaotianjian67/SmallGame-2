import assert from 'node:assert/strict'
import {readFileSync,writeFileSync} from 'node:fs'
import {layout,modes} from '../model/arena.mjs'
import {catalog} from '../model/draw.mjs'

const src=new URL('../model/legacy/',import.meta.url)
const read=name=>JSON.parse(readFileSync(new URL(name+'.json',src),'utf8'))
const concrete=mode=>catalog(mode).filter(v=>v.key.endsWith('_concrete'))
const colors=concrete('classic')
assert.equal(colors.length,16)
for(const mode of modes)assert.deepEqual(concrete(mode),colors)
const tops=colors.map(v=>v.key.replace('_concrete','_wool'))
const palette={gold_block:'中央平台',smooth_stone:'柱身'}
tops.forEach((key,i)=>palette[key]=colors[i].name.replace('混凝土','羊毛'))
const islands=Array.from({length:16},(_,i)=>{
  const {radius,width,posts}=layout(i+1)
  return {radius,width,seats:posts.map(([x,z])=>({x,z}))}
})
const arena={layers:1,spacing:4,center:'gold_block',body:'smooth_stone',palette,tops,islands}
if(process.argv.includes('--generate')){
  const body=JSON.stringify(arena,null,2).replace(/\{\s+"x": (-?\d+),\s+"z": (-?\d+)\s+\}/g,'{"x": $1, "z": $2}')
  writeFileSync(new URL('arena.json',src),body+'\n','utf8')
}
assert.deepEqual(read('arena'),arena)
assert(read('manifest').requires.includes('arena:islands'))
assert.deepEqual(read('rules').modes.map(m=>m.id),modes)
console.log('PASS island layouts, colors and modes')
