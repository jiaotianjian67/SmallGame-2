// Only in the check script's private directory. Never output a deployable ZIP.
import {readFileSync,mkdirSync,writeFileSync} from 'node:fs'
import {dirname,resolve} from 'node:path'
import {fileURLToPath} from 'node:url'
import assert from 'node:assert/strict'
import {revision,pillarRevision,lavaRevision,eventRevision} from '../model/revision.mjs'

assert.equal(dirname(process.cwd()),resolve(dirname(fileURLToPath(import.meta.url)),'../.local'))
const draft=revision()
draft.arena=JSON.parse(readFileSync(new URL('../model/legacy/arena.json',import.meta.url),'utf8'))
for(const name of ['single','mixed','control']){
  mkdirSync(name)
  // Change only the permanent fallback to isolate the loader's minimum.
  draft.rules.supply.pool.find(x=>x.id==='white_wool').max={single:1,mixed:2,control:12}[name]
  for(const [file,body] of Object.entries(draft))
    writeFileSync(name+'/'+file+'.json',JSON.stringify(body),{flag:'wx'})
}

for(const name of ['pillars','undeclared','with-center']){
  const next=pillarRevision()
  if(name==='undeclared')next.manifest.requires=next.manifest.requires.filter(k=>k!=='arena:pillars')
  if(name==='with-center')next.arena.islands[15].width=5
  mkdirSync(name)
  for(const [file,body] of Object.entries(next))
    writeFileSync(name+'/'+file+'.json',JSON.stringify(body),{flag:'wx'})
}

for(const name of ['lava','events','missing-lava','missing-events','hourglass']){
  const next=name==='lava'||name==='missing-lava'?lavaRevision():eventRevision()
  if(name.startsWith('missing-'))next.manifest.requires.pop()
  if(name==='hourglass')next.rules.supply.pool.push(revision().rules.supply.pool.find(x=>x.id==='hourglass'))
  mkdirSync(name)
  for(const [file,body] of Object.entries(next))
    writeFileSync(name+'/'+file+'.json',JSON.stringify(body),{flag:'wx'})
}
