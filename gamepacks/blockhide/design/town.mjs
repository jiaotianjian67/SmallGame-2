// Offline blueprint. All positions are room-local. No world writes.
import town from './town.json' with {type:'json'}
export const pool=town.pool
// #129 geometry only. Decorative states and per-population selection remain separate.
export function enclosure(m){
  return {size:m.r*2+3,layers:1,spacing:4,palette:{stone:'路',glass:'墙'},
    enclosure:{wall:4,floor:'stone',barrier:'glass',
      obstacles:m.rects.map(([x0,z0,x1,z1,height])=>({x0,z0,x1,z1,height})),
      starts:m.starts.map(([x,z])=>({x,z}))}}
}
export function layout(n){
  if(!Number.isInteger(n)||n<2||n>16) throw RangeError('人数')
  const {r,step,half}=town.sizes.find(s=>n<=s.max)
  const rects=[], cells=new Map(), roads=new Set(), starts=[]
  function put(x,y,z,type){
    const key=[x,y,z].join()
    if(cells.has(key))throw Error('格重叠 '+key)
    cells.set(key,type)
  }
  for(let x=-r-1;x<=r+1;x++)for(let z=-r-1;z<=r+1;z++){
    put(x,0,z,x%step && z%step?'snow_block':'spruce_planks')
    if(Math.max(Math.abs(x),Math.abs(z))>r){
      for(let y=1;y<=4;y++)put(x,y,z,y===4?'snow_block':'spruce_log')
    }else roads.add([x,z].join())
  }
  let shop=0, prop=0
  for(let i=-2;i<=2;i++)for(let j=-2;j<=2;j++){
    const x=i*step,z=j*step
    const house=i%2===0&&j%2===0, tree=!i&&!j
    const h=house?half:0, top=tree?6:house?4:2
    rects.push([x-h,z-h,x+h,z+h,top])
    for(let a=-h;a<=h;a++)for(let b=-h;b<=h;b++){
      roads.delete([x+a,z+b].join())
      for(let y=1;y<=top;y++){
        let type
        if(tree && ((y===1||y===6)&&(a||b) || y>=4&&Math.abs(a)+Math.abs(b)>6-y))continue
        if(tree) type=y===6?'gold_block':y===1?'spruce_log':(a+b+y)%4===0?'red_wool':'spruce_leaves'
        else if(house){
          const corner=Math.abs(a)===h&&Math.abs(b)===h
          type=y===4?'snow_block':corner?'spruce_log':y===3?pool[4+shop%3]:
            y===1&&(Math.abs(a)===h||Math.abs(b)===h)?pool[[9,4,11,1,5,8,7,3,10][shop]]:'spruce_planks'
          if(type==='chest' && a!==0)type='spruce_planks'
        }else type=y===1?pool[prop%12]:pool[4+prop%3]
        put(x+a,y,z+b,type)
      }
    }
    if(house)shop++
    else prop++
  }
  for(const x of [-step-half-1,-half-1,half+1,step+half+1])for(const z of [-step-half-1,-half-1,half+1,step+half+1])starts.push([x,z])
  const decor=[]
  for(const [key,type] of cells)if(['chest','barrel','furnace'].includes(type)){
    const [x,y,z]=key.split(',').map(Number)
    const face=[[0,1,'south'],[0,-1,'north'],[-1,0,'west'],[1,0,'east']].find(([a,b])=>roads.has([x+a,z+b].join()))
    if(!face)throw Error('容器无外露面 '+key)
    decor.push({key,type,facing:face[2]})
  }
  const hides=[...roads].filter(k=>!starts.some(p=>p.join()===k))
  return {r,cells,roads,rects,starts,hides,decor}
}
