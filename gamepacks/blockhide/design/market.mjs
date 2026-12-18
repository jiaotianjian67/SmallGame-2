// #182 离线布局，坐标以场地中心为原点。未向旧版 ZIP 写入新契约。
import {pool} from './town.mjs'
export function market(n){
  if(!Number.isInteger(n)||n<2||n>16)throw RangeError('人数')
  const small=n<=5,size=small?49:63,r=(size-3)/2
  const axes=small?[-18,-9,0,9,18]:[-25,-15,-5,5,15,25]
  const wall=4,obstacles=[],starts=[],decor=[],pockets=[]
  const states=pool.map(block=>['chest','barrel','furnace'].includes(block)?{block,facing:'south'}:
    block==='spruce_log'?{block,facing:'y'}:{block})
  for(const t of [-12,-4,4,12]){
    for(const edge of [1-r,r-1])starts.push({x:t,z:edge},{x:edge,z:t})
  }
  let shop=0
  for(const [i,cx] of axes.entries())for(const [j,cz] of axes.entries()){
    // 留出中心广场和穿镇通道。
    if(Math.abs(cx)+Math.abs(cz)<=10 && Math.abs(cx)===Math.abs(cz)){
      if(!cx&&!cz)obstacles.push({x0:-1,x1:1,z0:-1,z1:1,height:6})
      continue
    }
    const turn=(i+2*j+(cx>0?1:0))%4
    function at(a,b){
      for(let k=0;k<turn;k++)[a,b]=[-b,a]
      return [cx+a,cz+b]
    }
    function rect(a,b,c,d,height){
      const [x,z]=at(a,b),[u,v]=at(c,d)
      obstacles.push({x0:Math.min(x,u),x1:Math.max(x,u),z0:Math.min(z,v),z1:Math.max(z,v),height})
    }
    function paint(a,y,b,index){
      const [x,z]=at(a,b)
      decor.push({x,y,z,index})
    }
    // 雪顶摊位或露天礼物架。两角留空，三格宽入口可走入。
    const height=[3,4,2][(i+j)%3], end=shop%3===1?1:2
    rect(-2,-2,2,-2,height)
    rect(-2,-1,-2,end,2)
    rect(2,-1,2,end,2)
    for(const side of [-1,1]){
      pockets.push(at(side,-1))
      paint(2*side,1,-1,shop%12)
      paint(2*side,2,end,side<0?4:5)
    }
    paint(0,1,-2,(shop+6)%12)
    paint(0,height,-2,0)
    shop++
  }
  return {size,layers:1,spacing:4,palette:{white_wool:'雪地',green_wool:'松绿墙'},
    enclosure:{wall,obstacles,starts,floor:'white_wool',barrier:'green_wool'},states,decor,pockets}
}
