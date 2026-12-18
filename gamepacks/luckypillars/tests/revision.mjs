// Only in the check script's private directory. Never output a deployable ZIP.
import {readFileSync,mkdirSync,writeFileSync} from 'node:fs'
import {dirname,resolve} from 'node:path'
import {fileURLToPath} from 'node:url'
import assert from 'node:assert/strict'
import {revision} from '../model/revision.mjs'

assert.equal(dirname(process.cwd()),resolve(dirname(fileURLToPath(import.meta.url)),'../.local'))
const draft=revision()
draft.arena=JSON.parse(readFileSync(new URL('../src/arena.json',import.meta.url),'utf8'))
for(const name of ['single','mixed','control']){
  mkdirSync(name)
  // Change only the permanent fallback to isolate the loader's minimum.
  draft.rules.supply.pool.find(x=>x.id==='white_wool').max={single:1,mixed:2,control:12}[name]
  for(const [file,body] of Object.entries(draft))
    writeFileSync(name+'/'+file+'.json',JSON.stringify(body),{flag:'wx'})
}
