// Local Java navigation. No file contents or conversation identifiers in the cache.
import { readFileSync, writeFileSync, mkdirSync, readdirSync, statSync, renameSync } from 'node:fs';
import {execFileSync} from 'node:child_process';
import {join} from 'node:path';
import {existsSync} from 'node:fs';
import {selectRepo,hash,git,brief,refs,show,home} from './Shared.mjs';
const root=selectRepo();
const [action='brief',query='',range='',scope='',flag='']=process.argv.slice(2);
function load(file) {
    try { return JSON.parse(readFileSync(root+file, 'utf8')); }
    catch (e) { if (e.code === 'ENOENT' || e instanceof SyntaxError) return {}; throw e; }
}
function save(file, data) {
    mkdirSync(root, {recursive:true});
    const path = root+file;
    writeFileSync(path+'.'+process.pid, JSON.stringify(data));
    renameSync(path+'.'+process.pid, path);
}
function bounded(lines) {
    console.log(lines.slice(0,24).join('\n') || '无匹配');
    if (lines.length>24) console.log('另有 '+(lines.length-24)+' 项，请缩小范围');
}
function run() {
    if(action==='brief')return brief(process.argv.includes('--history'));
    if(action==='changed')return console.log(git('diff','--stat','HEAD'),git('ls-files','--others','--exclude-standard'));
    if (action==='status') {
        console.log(git('log','-1','--format=%h %s'));
        bounded(git('status','-sb').split('\n'));
        return;
    }
    const paths = readdirSync('src',{recursive:true,withFileTypes:true})
        .filter(e=>e.isFile() && e.name.endsWith('.java'))
        .map(e=>e.parentPath.replaceAll('\\','/')+'/'+e.name).sort();
    if(['refs','callers','symbol','impact'].includes(action)){
        const hits=refs(paths,action,query);
        if(action!=='refs')console.log('文本候选，含声明；重载、动态调用和 Mixin 需复核');
        return process.argv.includes('--full')?console.log(hits.join('\n')||'无匹配'):bounded(hits);
    }
    if (action==='find') {
        const index=load('index.json'), next={}, hits=[];
        const key=query.toLowerCase();
        let count=0;
        for (const path of paths) {
            const s=statSync(path,{bigint:true});
            const stamp=[s.ino,s.size,s.mtimeNs,s.ctimeNs].join('/');
            let entry=index[path];
            if (entry?.stamp!==stamp || range==='--force') {
                count++;
                const symbols=[];
                // Approximate declaration locations only. Use rg for callers and multiline signatures.
                readFileSync(path,'utf8').split(/\r?\n/).forEach((line,i)=>{
                    const name=line.match(/^\s*(?:(?:public|private|protected|static|final|abstract|synchronized|default|sealed)\s+)*(?:(?:class|record|interface|enum)\s+(\w+)|(?:[\w$<>\[\].?,]+)\s+(\w+)\s*\()/);
                    if (name && !/^\s*(return|throw|new|else|case)\b/.test(line)) symbols.push([i+1,name[1]||name[2]]);
                });
                entry={stamp,symbols};
            }
            next[path]=entry;
            const file=path.split('/').pop();
            if (file.toLowerCase().includes(key)) hits.push(path);
            if (key) for (const [n,id] of entry.symbols)
                if (id.toLowerCase().includes(key)) hits.push(file+':'+n+' '+id);
        }
        if (count || paths.length!==Object.keys(index).length) save('index.json',next);
        bounded(hits);
        console.log('索引更新 '+count+'/'+paths.length);
        return;
    }
    if(action==='method'){
        const [file,method]=query.split('.');
        const found=paths.filter(p=>p.endsWith('/'+file+'.java'));
        if(!method||found.length!==1)throw Error('使用 method 唯一类名.方法名 [任务代号] [--force]');
        const roots=[process.env.JAVA_HOME,join(process.env.APPDATA||'', '.minecraft/runtime/java-runtime-epsilon')];
        const java=roots.filter(Boolean).map(h=>join(h,'bin/java.exe')).find(p=>existsSync(p)&&/^JAVA_VERSION="25[."]/m.test(readFileSync(join(p,'../../release'),'utf8')))||'java';
        const ranges=execFileSync(java,[join(home,'scripts/SourceRange.java'),found[0],method],{encoding:'utf8'}).trim().split(/\s+/).filter(Boolean);
        if(ranges.length!==1)return console.log('无唯一方法，请用 read 选择',ranges.join(' '));
        const [a,b]=ranges[0].split('-').map(Number);
        if(b-a>=80)return console.log('方法过长，用 read 分段',ranges[0]);
        return show(found[0],a,b,range==='--force'?'':range,process.argv.includes('--force'),root);
    }
    const matches=paths.filter(p=>p===query || p.endsWith('/'+query) || p.endsWith('/'+query+'.java'));
    if (action!=='read' || matches.length!==1 || !/^\d+-\d+$/.test(range))
        throw Error('使用 status | find 关键词 [--force] | read 唯一类名 起行-止行 [本次任务代号] [--force]');
    const path=matches[0], [a,b]=range.split('-').map(Number);
    show(path,a,b,scope==='--force'?'':scope,scope==='--force'||flag==='--force',root);
}
try { run(); } catch(e) { console.error(e.message); process.exitCode=1; }
