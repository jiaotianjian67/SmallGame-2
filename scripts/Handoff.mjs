// Prints a local delta only. Mark sent explicitly after the authorized tool confirms delivery.
import {selectRepo,read,save,git,hash} from './Shared.mjs';
import {mkdirSync,existsSync,readFileSync} from 'node:fs';
import assert from 'node:assert/strict';
const root=selectRepo();
const [action,id,status,contract,entry,next]=process.argv.slice(2);
assert(['draft','sent'].includes(action)&&/^\d+$/.test(id)&&next&&contract&&entry,'draft|sent Issue号 状态 契约引用 验证入口 下一步');
const version=read('build.gradle').match(/^version\s*=\s*'([^']+)'/m)[1];
const jar='dist/'+version+'/smallgame-'+version+'.jar';
const data={任务:'#'+id,分支:git('branch','--show-current'),提交:git('rev-parse','HEAD'),版本:version,
    JAR:existsSync(jar)?jar+' '+hash(readFileSync(jar)):'本工作树无交付件',状态:status,契约:contract,验证:entry,下一步:next};
const file=root+'issue-'+id+'.json';
const before=existsSync(file)?JSON.parse(read(file)):{};
if(action==='sent'){mkdirSync(root,{recursive:true});save(file,data);console.log('仅记录已确认送达的摘要');}
else {
    const delta=Object.entries(data).filter(([key,v])=>before[key]!==v);
    console.log(delta.length?'#'+id+' '+delta.filter(([k])=>k!=='任务').map(([k,v])=>k+' '+v).join(' | '):'无变更，跳过');
}
