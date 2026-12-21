// No add/commit/push actions. A snapshot is deliberately never overwritten.
import {git,selectRepo,read,hash} from './Shared.mjs';
import {readFileSync,mkdirSync,writeFileSync,existsSync} from 'node:fs';
import assert from 'node:assert/strict';
const dir=selectRepo();
const [action='check',task,...allow]=process.argv.slice(2);
const head=git('rev-parse','HEAD'),branch=git('branch','--show-current');
const name=dir+'start-'+hash(task||'default')+'.json';
const names=(...args)=>git(...args,'-z').split('\0').filter(Boolean);
function status(){
    const paths=new Set([...names('diff','--name-only','--no-renames','HEAD'),...names('ls-files','--others','--exclude-standard')]);
    return Object.fromEntries([...paths].map(p=>[p,existsSync(p)?hash(readFileSync(p)):'deleted']));
}
if(action==='begin'){
    assert(task,'需要唯一任务代号');
    mkdirSync(dir,{recursive:true});
    writeFileSync(name,JSON.stringify({branch,head,files:status(),index:hash(git('diff','--cached','--binary'))}),{flag:'wx'});
    console.log(branch,head.slice(0,8),'已记录既有改动');
}else if(action==='check'){
    git('diff','--check');git('diff','--cached','--check');
    const staged=names('diff','--cached','--name-only','--no-renames');
    if(task){
        const old=JSON.parse(read(name)),now=status();
        assert(old.branch===branch&&old.head===head,'分支或基线移动，需复核');
        const changed=[...new Set([...Object.keys(old.files),...Object.keys(now)])].filter(p=>old.files[p]!==now[p]);
        console.log('增量',changed.join(' ')||'无','重叠',changed.filter(p=>p in old.files).join(' ')||'无');
        if(old.index!==hash(''))console.log('注意：任务前已有暂存项');
    }
    for(const p of staged){
        assert(!/(^|\/)(\.local|world|logs|\.env|credentials|node_modules)(\/|$)|\.(pem|key|log|jks)$/i.test(p),'高风险路径 '+p);
        if(allow.length)assert(allow.some(a=>p===a||(a.endsWith('/')&&p.startsWith(a))),'范围外 '+p);
    }
    console.log(branch,head.slice(0,8),'工作树',git('worktree','list','--porcelain').split(/^worktree /m).length-1,'暂存',staged.length);
    if(staged.length)console.log(git('diff','--cached','--stat'),'\n务必另读 git diff --cached');
}else if(action==='remote'){
    assert(branch&&git('ls-remote','--heads','origin','refs/heads/'+branch).split(/\s/)[0]===head,'远端 SHA 不符');
    console.log(branch,head,'远端一致，另查 Draft PR');
}else if(action==='pr'){
    assert(task&&/^[\w./-]+$/.test(task)&&!task.startsWith('-'),'pr <基线> [Issue 号]');
    console.log('Draft',branch,'→',task,head,'Refs #'+(allow[0]||'待填'));
    console.log(git('log','--format=%h %s',task+'..HEAD'));
    console.log(git('diff','--stat',task+'...HEAD'));
    console.log('填写实际验证、兼容、风险、回退和未测项；不自动发布。');
}else throw Error('begin | check | remote | pr');
