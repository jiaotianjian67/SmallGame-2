// 仅使用已知字段生成下一修订的物资与文案片段，禁止作为完整包发放。
import {readFileSync} from 'node:fs'
const load=name=>JSON.parse(readFileSync(new URL('../src/'+name+'.json',import.meta.url),'utf8'))
export function revision(){
  const manifest=load('manifest'), rules=load('rules'), views=load('views')
  manifest.version='1.0.1'
  manifest.description='每 5 秒随机获得 1 件物品。搭桥抢位，躲开岩浆和边境伤害，活到最后。'
  const text={
    classic:'独立抽取，搭桥对抗，留意随机事件。',
    speed:'每 5 秒一件，岩浆和边境加速，两分钟进入加时。',
    sync:'每轮同物同量，靠走位和搭建取胜。',
    build:'免直接伤害，允许击退和拆桥，边境与岩浆仍会扣血。'
  }
  rules.supply.initial=[]
  for(const entry of rules.supply.pool)entry.min=entry.max=1
  for(const phase of rules.supply.phases)phase.interval=100
  for(const mode of rules.modes){
    mode.description=text[mode.id]
    if(mode.supply){
      delete mode.supply.buildReduction
      for(const phase of mode.supply.phases??[])phase.interval=100
    }
  }
  views.goal='每 5 秒一件，躲开岩浆和边境'
  views.fields=views.fields.filter(x=>x.id!=='center')
  views.fields.find(x=>x.id==='void_line').label='岩浆高度'
  return {manifest,rules,views}
}

// #101 independent fixture. Keep the #103 fallback arena available for older loaders.
export function pillarRevision(){
  const draft=revision()
  draft.manifest.requires.push('arena:pillars')
  const {layers,spacing,palette,islands}=load('arena')
  draft.arena={layers,spacing,palette,pillars:true,islands:islands.map(row=>({...row,width:0}))}
  return draft
}
