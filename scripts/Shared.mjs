import {readFileSync,existsSync,readdirSync,realpathSync,mkdirSync,writeFileSync,renameSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
import {fileURLToPath} from 'node:url';
import {join,resolve} from 'node:path';
import {createHash} from 'node:crypto';

export const home=realpathSync(fileURLToPath(new URL('../',import.meta.url)));
export const git=(...args)=>execFileSync('git',['--no-optional-locks',...args],{encoding:'utf8'}).trimEnd();
export const hash=data=>createHash('sha256').update(data).digest('hex');
export const read=p=>readFileSync(p,'utf8').replaceAll('\r\n','\n');
export function save(path,obj){
    const tmp=path+'.'+process.pid;
    writeFileSync(tmp,JSON.stringify(obj));renameSync(tmp,path);
}
export function selectRepo(){
    const at=process.argv.indexOf('--repo');
    const repo=at<2?home:realpathSync(resolve(process.argv[at+1]));
    process.chdir(home);
    if(at>=2){
        const roots=git('worktree','list','--porcelain','-z').split('\0')
            .filter(x=>x.startsWith('worktree ')).map(x=>x.slice(9));
        if(!roots.some(p=>existsSync(p)&&realpathSync(p)===repo))throw Error('非本仓库工作树');
        process.argv.splice(at,2);process.chdir(repo);
    }
    return join(home,'.local/context',hash(repo))+'/';
}
const compact=p=>p.replace(/^src\/(main|client|test)\/java\/io\/github\/jiaotianjian67\/smallgame\//,'$1/');
export function brief(history=false){
    const version=read('build.gradle').match(/^version\s*=\s*'([^']+)'/m)?.[1];
    console.log(git('branch','--show-current')||'detached',git('rev-parse','--short','HEAD'),version);
    const dirty=git('status','--porcelain=v1','-z').split('\0').filter(Boolean);
    console.log('工作区',dirty.slice(0,10).map(x=>x.slice(0,3)+compact(x.slice(3))).join(' | ')+(dirty.length>10?' …另 '+(dirty.length-10)+' 项，见 status':'')||'干净');
    if(process.cwd()!==home)return console.log('旁路只读，主工作树',git('-C',home,'rev-parse','--short','HEAD'));
    const base='dist/'+version+'/SHA256SUMS.txt',server='.local/server',packs=server+'/world/smallgame/packs';
    if(existsSync(base)){
        const entries=read(base).trim().split('\n').map(s=>s.split(/\s+\*?/));
        const check=(p,h)=>!existsSync(p)?'缺失':hash(readFileSync(p))===h?'一致':'差异';
        const jar=entries.find(x=>x[1]==='smallgame-'+version+'.jar');
        const games=entries.filter(x=>x[1].endsWith('.zip'));
        const extra=existsSync(packs)?readdirSync(packs).filter(f=>/\.zip$/i.test(f)&&!games.some(x=>x[1]===f)):[];
        const client=join(process.env.USERPROFILE||home,'Desktop/.minecraft/versions/26.1.2-Fabric_0.19.3/mods');
        const diff=games.filter(([h,f])=>check(packs+'/'+f,h)!=='一致').map(x=>x[1]).concat(extra);
        console.log('磁盘对照',version,'服'+check(server+'/mods/smallgame.jar',jar?.[0]),'客'+check(join(client,jar?.[1]||'missing'),jar?.[0]),'包'+games.length,(diff.length?'差异 '+diff.join(','):'一致'));
    }else console.log('未找到交付摘要');
    if(existsSync('HANDOFF.md')){
        const notes=read('HANDOFF.md');
        if(history)console.log(notes.split('\n').filter(s=>/未测|待验|阻塞|待办|待下次/.test(s)).join('\n'));
        else {
            const current=notes.split(/\n(?=# 0\.\d+\.\d+\b)/,1)[0].trim();
            console.log(current.length>650?current.slice(0,650)+'… 详见 HANDOFF.md 首节':current);
            console.log('历史待验项用 brief --history');
        }
    }
    const result='.local/workflow/latest.json';
    if(existsSync(result)){
        const r=JSON.parse(read(result));console.log('上次记录（非当前结论）',r.mode,r.head,r.result,r.dir);
    }
}
export function refs(paths,action,query){
    if(!query||query.length>160)throw Error('需要检索词');
    const rows=[];
    for(const path of paths){
        const lines=read(path).split('\n'),hits=[];
        lines.forEach((s,i)=>{
            if(!s.includes(query))return;
            const pos=s.indexOf(query);
            if(action==='callers'&&!s.slice(pos+query.length).trimStart().startsWith('('))return;
            if(action==='symbol'&&(!/^[\w<>,.?[\] ]*$/.test(s.slice(0,pos).trimStart())||
                !s.slice(pos+query.length).trimStart().startsWith('(')))return;
            hits.push(i+1);
        });
        if(!hits.length)continue;
        if(action==='impact')rows.push(compact(path)+':'+hits.join(','));
        else if(action==='refs')rows.push(compact(path),...hits.map(n=>n+':'+lines[n-1]));
        else for(const n of hits)rows.push(compact(path)+':'+n+':'+lines[n-1].trim());
    }
    return rows;
}
export function show(path,a,b,task,force,root){
    const data=read(path),lines=data.split('\n');
    if(a<1||b<a||b-a>=80||a>lines.length)throw Error('行号从 1 起，每次最多 80 行');
    const file=root+hash(task)+'.json',seen=task&&existsSync(file)?JSON.parse(read(file)):{};
    const digest=hash(data);
    const sent=new Set(seen[path]?.digest===digest?seen[path].lines:[]);
    const result=[],last=Math.min(b,lines.length);
    for(let n=a;n<=last;n++){
        if(force||!sent.has(n))result.push(n+' '+lines[n-1]);
        sent.add(n);
    }
    if(task){mkdirSync(root,{recursive:true});seen[path]={digest,lines:[...sent]};save(file,seen)}
    const skipped=last-a+1-result.length;
    if(skipped)result.unshift(compact(path)+' 已读 '+skipped+' 行，可用 --force');
    console.log(result.join('\n'));
}
