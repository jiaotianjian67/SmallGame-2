// Check the proposed source before building a temporary test ZIP.
import {marks} from '../model.mjs'
import {readFileSync,mkdirSync,writeFileSync} from 'node:fs'
import assert from 'node:assert/strict'
const path=process.argv[2]
assert.match(path,/^tests\/build\/seat-[a-z0-9-]+$/)
const parts=['manifest','arena','rules','views']
const [manifest,arena,rules,views]=parts.map(k=>JSON.parse(readFileSync('src/'+k+'.json','utf8')))
assert.equal(manifest.version,'1.0.1')
for(const id of ['arena:seat_seals','rules:landing_penalty','rules:landing_life']) assert.ok(manifest.requires.includes(id))
assert.deepEqual(arena.landing.seatSeals,marks)
assert.equal(marks.length,manifest.max)
assert.ok(marks.every(k=>k!==arena.landing.pool && Object.hasOwn(arena.palette,k)))
assert.deepEqual(rules.modes.map(m=>m.id),['classic','one','race'])
for(const m of rules.modes){
  assert.equal(m.landing.penalty,1)
  assert.equal(m.landing.keepLifeOnBadLanding,true)
}
mkdirSync(path+'/src',{recursive:true})
for(const [i,v] of [manifest,arena,rules,views].entries())
  writeFileSync(path+'/src/'+parts[i]+'.json',JSON.stringify(v,null,2)+'\n',{flag:'wx'})
