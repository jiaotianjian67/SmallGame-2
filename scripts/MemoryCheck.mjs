import assert from 'node:assert/strict';
import {read,git,home} from './Shared.mjs';
import {pathToFileURL} from 'node:url';

export function preserve(before,after){
    const groups=text=>{
        const sections=new Map();
        let section;
        for(const line of text.split(/\r?\n/)){
            if(/^# \d+\.\d+\.\d+-(?:dev|beta|rc)\.\d+\b/.test(line)){
                section=line.trim();
                if(!sections.has(section))sections.set(section,[]);
            }
            if(section&&line.trim()&&!line.startsWith('[按版本查阅历史交接]'))sections.get(section).push(line.trimEnd());
        }
        return sections;
    };
    const target=groups(after);
    for(const [key,lines] of groups(before)){
        const available=target.get(key);
        assert(available,'交接版本缺失 '+key);
        let pos=0;
        for(const line of lines){
            const i=available.indexOf(line,pos);
            assert(i>=0,'交接原文、顺序或待验事项变化，请追加后续记录并保留原文 '+key+' '+line.slice(0,50));
            pos=i+1;
        }
    }
    return target.size;
}
function main(){
    process.chdir(home);
    const current=read('HANDOFF.md'),history=read('HANDOFF_HISTORY.md');
    const version=read('build.gradle').match(/^version\s*=\s*'([^']+)'/m)[1];
    assert(current.startsWith('# '+version+' '),'当前交接版本不符');
    const documents=current+'\n'+history;
    const list=git('ls-tree','--name-only','HEAD');
    const get=f=>list.split('\n').includes(f)?git('show','HEAD:'+f):'';
    const count=preserve(get('HANDOFF.md')+'\n'+get('HANDOFF_HISTORY.md'),documents);
    const tracks=new Map();
    for(const [,prefix,number] of documents.matchAll(/^# (\d+\.\d+\.\d+-(?:dev|beta|rc)\.)(\d+) /gm)){
        if(!tracks.has(prefix))tracks.set(prefix,new Set());
        tracks.get(prefix).add(Number(number));
    }
    for(const [prefix,numbers] of tracks){
        // Older side-branch experiments are preserved verbatim, not a release sequence.
        if(!prefix.endsWith('-rc.')&&!version.startsWith(prefix))continue;
        assert.equal(numbers.size,Math.max(...numbers),prefix+' 版本断档');
        assert(!numbers.has(0),prefix+' 不能从 0 开始');
    }
    for(const f of ['project/DECISIONS.md','AGENTS.md','API_REGISTRY.md','CONTRIBUTING.md','HANDOFF.md']){
        const changes=git('diff','-U0','HEAD','--',f).split('\n')
            .filter(l=>/^-[^-]/.test(l)&&/用户|决定|确认|禁止|授权|待验|未测|阻塞/.test(l));
        if(changes.length&&f!=='HANDOFF.md')console.log('人工复核 '+f+' '+changes.length+' 行');
    }
    console.log('历史 '+count+' 个版本原文有序。决策语义及未登记事项须人工复核');
}
if(import.meta.url===pathToFileURL(process.argv[1]).href)main();
