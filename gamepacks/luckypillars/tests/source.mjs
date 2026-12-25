import {readFileSync,writeFileSync} from 'node:fs'
import assert from 'node:assert/strict'
import {currentRevision} from '../model/revision.mjs'
const draft=currentRevision()
for(const [name,body] of Object.entries(draft)){
  const file=new URL('../src/'+name+'.json',import.meta.url)
  if(process.argv.includes('--generate')){
    const text=JSON.stringify(body,null,2)
      .replace(/\{\n +"id": "[a-z_]+",\n +"category": [^{}]+?\}/g,s=>JSON.stringify(JSON.parse(s)))
      .replace(/\{\s+"x": (-?\d+),\s+"z": (-?\d+)\s+\}/g,'{"x": $1, "z": $2}')
    writeFileSync(file,text+'\n')
  }
  const data=readFileSync(file)
  assert(data.length<=32768)
  assert.deepEqual(JSON.parse(data),body)
}
console.log('PASS 1.0.1 source matches current revision')
