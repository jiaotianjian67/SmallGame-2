import {layout,enclosure,pool} from './town.mjs'
import {writeFileSync,readFileSync} from 'node:fs'
import assert from 'node:assert/strict'

const states=pool.map(block=>['barrel','chest','furnace'].includes(block)?{block,facing:'south'}:
  block==='spruce_log'?{block,facing:'y'}:{block})
function town(n){
  const m=layout(n),arena=enclosure(m)
  arena.palette={white_wool:'雪地',green_wool:'松绿墙'}
  Object.assign(arena.enclosure,{floor:'white_wool',barrier:'green_wool'})
  const decor=[]
  function add(x,y,z,block){
    const face=m.decor.find(p=>p.key===[x,y,z].join())
    let index=states.findIndex(s=>s.block===block&&(!face||s.facing===face.facing))
    if(index<0){
      assert(face && pool.includes(block))
      index=states.push({block,facing:face.facing})-1
    }
    decor.push({x,y,z,index})
  }
  for(const [x0,z0,x1,z1,height] of m.rects){
    const x=(x0+x1)/2,z=(z0+z1)/2
    if(height===2){
      for(const y of [1,2])add(x,y,z,m.cells.get([x,y,z].join()))
    }else if(height===4){
      const front=z>0?z0:z1
      add(x,1,front,m.cells.get([x,1,front].join()))
      add(x0,2,front,'spruce_log')
      add(x,3,front,'snow_block')
    }else{
      for(const [a,b] of [[x0,0],[x1,0],[0,z0],[0,z1]]){
        add(a,2,b,'red_wool')
        add(a,5,b,'snow_block')
      }
    }
  }
  assert.equal(decor.length,64)
  for(const type of pool)assert(decor.some(d=>states[d.index].block===type&&d.y<=2&&
    [[1,0],[-1,0],[0,1],[0,-1]].some(([a,b])=>m.roads.has([d.x+a,d.z+b].join()))),type)
  return {arena,decor}
}
const large=town(6),small=town(2)
const rules={variables:{},events:[{on:'fall',actions:[{op:'eliminate'}]}],end:'lastAlive',tie:'none',
  modes:[{id:'classic',label:'经典',description:'被找到后观战，最后一人藏到时间结束即可获胜。',caught:'watch'},
    {id:'infection',label:'感染',description:'被找到后等待 8 秒加入寻找，胜负仍按开局阵营。',caught:'convert'}],
  search:{pool:states,decor:large.decor,compact:{max:5,size:small.arena.size,enclosure:small.arena.enclosure,decor:small.decor}}}
const views={title:'方块躲猫猫',goal:'躲到最后或找出所有人',
  fields:Object.entries({role:'身份',status:'状态',clock:'剩余',hidden:'躲藏者',found:'发现',target:'目标',alive:'存活',time:'时间'}).map(([id,label])=>({id,label})),
  buttons:[{label:'离开房间',action:'leave',icon:'minecraft:barrier'}]}
for(const [name,data] of Object.entries({arena:large.arena,rules,views})){
  const file=new URL('../src/'+name+'.json',import.meta.url)
  const json=JSON.stringify(data,null,2)+'\n'
  assert(Buffer.byteLength(json)<=32768)
  if(process.argv.includes('--write'))writeFileSync(file,json)
  else assert.deepEqual(JSON.parse(readFileSync(file,'utf8')),data)
}
console.log('PASS 2 maps, 64 decorations per map, '+states.length+' states')
