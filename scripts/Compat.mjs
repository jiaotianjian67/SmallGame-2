// Build output first on the classpath, no world writes. Cache only explicit offline reuse.
import {copyFileSync,existsSync,mkdirSync,readFileSync,readdirSync,statSync} from 'node:fs';
import {delimiter,resolve,join} from 'node:path';
import {git,hash,read,save} from './Shared.mjs';
import assert from 'node:assert/strict';

export function compatibility({version,args,step,dir}){
    const reuse=args.includes('--reuse');
    const jar=resolve('build/libs/smallgame-'+version+'.jar');
    const deps=read('.local/server.cp').trim().split(delimiter).filter(p=>p.endsWith('.jar'));
    assert.ok(deps.length&&deps.every(p=>statSync(p).isFile()),'请先运行 T3 生成依赖路径');
    const files=['scripts/ReadyMatrix.java','scripts/VerifyPreviousPacks.java',jar,...deps,
        'scripts/Workflow.mjs','scripts/Compat.mjs',join(process.env.JAVA_HOME,'release')];
    const digest=p=>hash(readFileSync(p));
    const env=Object.fromEntries(['JAVA_TOOL_OPTIONS','JDK_JAVA_OPTIONS','_JAVA_OPTIONS','LANG','TZ'].map(k=>[k,process.env[k]]));
    const base=hash(JSON.stringify([files.map(digest),process.platform,process.arch,process.version,env]));
    const cp=[jar,...deps].join(delimiter);
    const root=resolve(dir);
    step('matrix-compile','javac',['-encoding','UTF-8','-proc:none','-cp',cp,'-d',root,...files.slice(0,2)]);
    const override=args.filter(a=>a.startsWith('--previous='));
    assert.ok(!override.length||override.length===1&&version.includes('-dev.')&&(/^--previous=0\.1\.0-rc\.[1-9]\d*$/.test(override[0])||
        version.startsWith('0.3.0-dev.')&&/^--previous=0\.2\.0-rc\.[1-9]\d*$/.test(override[0])),
        '开发版仅可指定之前版本线的单一候选');
    args=args.filter(a=>!override.includes(a));
    const previous=override.length?override[0].slice('--previous='.length):version==='0.3.0-rc.1'?'0.2.0-rc.18':version==='0.2.0-rc.1'?'0.1.0-rc.54':version.replace(/\d+$/,n=>String(+n-1));
    // Development worktrees use read-only originals from the registered primary worktree.
    const originals=override.length?resolve(git('rev-parse','--path-format=absolute','--git-common-dir'),'..'):resolve('.');
    const sources=[join(originals,'dist',previous),join(originals,'.local/server/world/smallgame/packs'),...args.filter(a=>a!=='--reuse')];
    const results=[];
    for(const [index,path] of sources.entries()){
        const names=readdirSync(path).filter(n=>/\.zip$/i.test(n)).sort();
        assert.ok(names.length,'缺少待测 ZIP '+path);
        const inputs=names.map(n=>[n,digest(join(path,n))]);
        if(!index){
            const sums=read(join(path,'SHA256SUMS.txt')).trim().split('\n').map(s=>s.split(/\s+\*?/))
                .filter(([,n])=>/\.zip$/i.test(n)).map(([h,n])=>[n,h.toLowerCase()]);
            assert.deepEqual(inputs,sums.sort(([a],[b])=>a<b?-1:a>b?1:0),'上版原始包不完整');
        }
        const key=hash(JSON.stringify([base,inputs])),cache='.local/workflow/'+key+'.json';
        if(reuse&&existsSync(cache)){
            const hit=JSON.parse(read(cache));
            if(hit.key===key&&hit.logs.every(([p,h])=>existsSync(p)&&digest(p)===h)){
                console.log('OFFLINE 复用 '+index+' '+hit.summary+' '+hit.dir);
                results.push(hit.summary);continue;
            }
        }
        const cwd=join(root,'set'+index),packs=join(cwd,'fixture/packs');
        mkdirSync(packs,{recursive:true});
        for(const [file,h] of inputs){
            copyFileSync(join(path,file),join(packs,file));assert.equal(digest(join(packs,file)),h);
        }
        const prefix='set'+index;
        const logs=[
            step(prefix+'-load','java',['-ea','-cp',cp+delimiter+root,'VerifyPreviousPacks',packs],cwd),
            step(prefix+'-matrix','java',['-ea','-cp',cp+delimiter+root,'io.github.jiaotianjian67.smallgame.ReadyMatrix',String(inputs.length),...(version.startsWith("0.3.0-")?["formats"]:[])],cwd)
        ];
        const count=read(logs[1]).match(/ready matrix PASS (\d+)/)?.[1];
        assert.ok(+count>0&&read(logs[0]).split('\n').filter(s=>s.startsWith('PASS ')).length===inputs.length);
        for(const [name,h] of inputs)assert.equal(digest(join(path,name)),h,'运行期间输入发生变化');
        const summary=inputs.length+'包/'+count+'组';
        results.push(summary);mkdirSync('.local/workflow',{recursive:true});
        save(cache,{key,dir,summary,logs:logs.map(p=>[p,digest(p)])});
    }
    console.log('OFFLINE 上版、原服磁盘、附加目录依次为 '+results.join(' | ')+'。未执行实机');
}
