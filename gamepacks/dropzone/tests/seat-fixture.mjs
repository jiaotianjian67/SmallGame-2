// Generate a test input only. Kept outside src and releases until scoring is confirmed.
import {marks} from '../model.mjs'
import {readFileSync,mkdirSync,writeFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const path=process.argv[2]
assert.match(path,/^tests\/build\/seat-[a-z0-9-]+$/)
const parts=['manifest','arena','rules','views']
const [manifest,arena,rules,views]=parts.map(k=>JSON.parse(readFileSync('src/'+k+'.json','utf8')))
manifest.version='1.0.1'
manifest.requires.push('arena:seat_seals','rules:landing_penalty')
manifest.description='右键第 1–4 格切换北、东、南、西跳台，5 秒内起跳。落蓝得 1 分，以个人颜色封格；踩封格或出界扣 1 分，最低 0 分。同格最近者得分，等距共享，其他人免费重跳。'
arena.landing.seatSeals=marks
for(const [i,key] of marks.entries()) arena.palette[key]='席位'+(i+1)
for(const m of rules.modes){
  m.landing.penalty=1
  if(m.id!=='race') m.description+='踩封格或出界另扣 1 分。'
}
views.goal='双脚落蓝，避开封格'
mkdirSync(path+'/src',{recursive:true})
for(const [i,v] of [manifest,arena,rules,views].entries())
  writeFileSync(path+'/src/'+parts[i]+'.json',JSON.stringify(v,null,2)+'\n',{flag:'wx'})
