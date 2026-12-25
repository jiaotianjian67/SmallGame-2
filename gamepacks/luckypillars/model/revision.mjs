// 以 1.0.0 归档源为对照，分步生成各阶段夹具。最终交付只打包 src 中四份 JSON。
import {readFileSync} from 'node:fs'
const load=name=>JSON.parse(readFileSync(new URL('./legacy/'+name+'.json',import.meta.url),'utf8'))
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

export function lavaRevision(){
  const draft=pillarRevision()
  draft.manifest.requires.push('rules:rising_lava')
  const {supply,modes}=draft.rules
  supply.survival.risingLava=true
  for(const mode of modes)if(mode.supply?.survival)mode.supply.survival.risingLava=true
  supply.pool=supply.pool.filter(entry=>entry.id!=='hourglass')
  return draft
}

export function eventRevision(){
  const draft=lavaRevision()
  draft.manifest.requires.push('items:supply_events')
  draft.rules.supply.eventInterval=600
  draft.rules.modes.find(mode=>mode.id==='speed').supply.eventInterval=300
  return draft
}

// Keep the historical lava fixtures intact for loader compatibility checks.
export function currentRevision(){
  const draft=eventRevision()
  draft.manifest.description='房主可调整补给间隔。搭桥抢位，边界逐渐收缩，跌入虚空即淘汰。'
  draft.manifest.requires=draft.manifest.requires.filter(k=>k!=='rules:rising_lava')
  draft.views.goal='随机补给，缩圈时向中心移动'
  Object.assign(draft.views.fields.find(x=>x.id==='void_line'),{id:'safe_radius',label:'安全半径'})
  const {supply,modes}=draft.rules
  modes.find(m=>m.id==='speed').description='按房间间隔补给，缩圈更快，两分钟进入加时。'
  modes.find(m=>m.id==='build').description='免直接伤害，允许击退和拆桥，注意缩圈。'
  for(const plan of [supply,...modes.map(m=>m.supply)]){
    if(!plan?.survival)continue
    const s=plan.survival
    delete s.risingLava
    s.curve=[{tick:0,height:-24},{tick:s.duration+s.overtime,height:-24}]
  }
  supply.pool.find(i=>i.id==='kit').label='建筑礼包（16 个方块）'
  return draft
}
