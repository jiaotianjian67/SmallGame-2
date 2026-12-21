// #251 仅离线样稿。保留旧摊位下层与雪顶，新外观陈列在两侧开放柜台上。
import {market} from './market.mjs'
const groups={
  "形状": [
    "spruce_slab",
    "spruce_stairs",
    "stone_slab",
    "stone_brick_stairs",
    "spruce_fence",
    "cobblestone_wall",
    "glass_pane",
    "lantern"
  ],
  "交互": [
    "trapped_chest",
    "ender_chest",
    "shulker_box",
    "hopper",
    "smoker",
    "blast_furnace",
    "crafting_table",
    "anvil"
  ],
  "植被": [
    "spruce_leaves",
    "oak_leaves",
    "spruce_sapling",
    "short_grass",
    "fern",
    "poppy",
    "dandelion",
    "red_mushroom"
  ]
}
export function winter(n){
  const m=market(n)
  const extra=Object.values(groups).flat()
  const first=m.states.length
  const oriented=new Set(['spruce_stairs','stone_brick_stairs','trapped_chest','ender_chest','smoker','blast_furnace','anvil'])
  for(const block of extra)m.states.push(oriented.has(block)?{block,facing:'south'}:{block})
  // 每个摊位六个装饰，第二、第四个在柜台顶面。交错分配三类展品。
  let k=0
  for(let i=0;i<m.decor.length;i+=6)for(const j of [1,3]){
    const d=m.decor[i+j]
    if(d.y!==2||![4,5].includes(d.index))throw Error('柜台布局已变化')
    d.index=first+(k++*7)%extra.length
  }
  return m
}

// 仅定义期望的键沿和时序。自由飞行的房间边界、实体及碰撞由核心处理。
export class Lock{
  constructor(enhanced){
    this.enhanced=enhanced
    this.clear()
  }
  clear(){
    this.free=this.fixed=this.waitRelease=false
    this.held=0
  }
  tick({caps=false,shift=false,inside=true,legal=true,reset=false}){
    const edge=this.enhanced?caps&&!this.caps:shift&&!this.shift
    this.caps=caps
    this.shift=shift
    if(reset)return this.clear()
    if(!this.fixed){
      if(edge&&legal){
        this.fixed=this.free=true
        this.waitRelease=shift
      }
      return
    }
    if(!inside)this.free=false
    if(!shift){
      this.waitRelease=false
      this.held=0
    }else if(!this.waitRelease){
      this.free=false
      if(++this.held===100)this.clear()
    }
  }
}
