// Local checks only. Never start/stop the server, update Git or publish artifacts.
import {readFileSync, readdirSync, mkdirSync, openSync, closeSync, statSync, realpathSync} from 'node:fs';
import {resolve, sep, delimiter} from 'node:path';
import {fileURLToPath} from 'node:url';
import {spawnSync} from 'node:child_process';
import {createHash} from 'node:crypto';
import assert from 'node:assert/strict';
import {git,save} from './Shared.mjs';
import {compatibility} from './Compat.mjs';

process.chdir(fileURLToPath(new URL('../', import.meta.url)));
const [mode='T0', ...args]=process.argv.slice(2);
const read=p=>readFileSync(p,'utf8');
const sha=p=>createHash('sha256').update(readFileSync(p)).digest('hex');
const version=read('build.gradle').match(/^version\s*=\s*'([^']+)'/m)?.[1];
const logDir='.local/checks/'+Date.now()+'-'+process.pid;
function java25() {
    const homes=[process.env.JAVA_HOME,process.env.APPDATA && resolve(process.env.APPDATA,'.minecraft/runtime/java-runtime-epsilon')];
    for(const home of homes.filter(Boolean)) {
        try {
            if(!/^JAVA_VERSION="25[."]/m.test(read(resolve(home,'release')))) continue;
            statSync(resolve(home,'bin',process.platform==='win32'?'javac.exe':'javac'));
            process.env.JAVA_HOME=home;
            process.env.PATH=resolve(home,'bin')+delimiter+process.env.PATH;
            return;
        } catch (e) { if(e.code!=='ENOENT') throw e; }
    }
    throw Error('请将当前进程 JAVA_HOME 指向 JDK 25');
}
function doctor(){
    java25();
    assert.ok(Number(process.versions.node.split('.')[0])>=22,'Node 22+');
    for(const p of ['gradlew.bat','gradle/wrapper/gradle-wrapper.jar','settings.gradle','scripts/LoopbackCheck.java'])statSync(p);
    step('javac25','javac',['-version']);
    const check=()=>step('selector','java',['scripts/LoopbackCheck.java']);
    try{check()}catch(error){
        if(process.platform!=='win32'||!read(logDir+'/selector.log').includes('Unable to establish loopback connection'))throw error;
        process.env.JAVA_TOOL_OPTIONS=((process.env.JAVA_TOOL_OPTIONS||'')+' -Djdk.net.unixdomain.tmpdir=./no-uds-on-windows').trim();
        step('tcp-selector','java',['scripts/LoopbackCheck.java']);
        console.log('已复测 Java TCP 回环，仅本进程生效');
    }
}
function step(name, exe, argv,cwd=process.cwd()) {
    mkdirSync(logDir,{recursive:true});
    const path=logDir+'/'+name+'.log', fd=openSync(path,'wx');
    let p;
    try { p=spawnSync(exe,argv,{cwd,stdio:['ignore',fd,fd],windowsHide:true}); }
    finally { closeSync(fd); }
    if(p.error) throw p.error;
    if(p.status!==0) {
        const lines=read(path).split(/\r?\n/);
        const i=lines.findIndex(line=>/error:|FAILED|AssertionError|Exception|What went wrong/i.test(line));
        if(!(name==='selector'&&lines.some(l=>l.includes('Unable to establish loopback connection'))))console.error((i<0?lines.slice(-12):lines.slice(Math.max(0,i-2),i+10)).map(l=>l.slice(0,240)).join('\n'));
        throw Error(name+' 退出 '+p.status+'，详见 '+path);
    }
    return path;
}
function t0() {
    assert.match(version,/^\d+\.\d+\.\d+(?:-(?:rc|dev|beta)\.\d+)?$/);
    assert.ok(read('HANDOFF.md').startsWith('# '+version+' '),'交接与构建版本不一致');
    for(const file of ['AGENTS.md','AI_CONTEXT.md','HANDOFF.md','project/START_HERE.md','CONTRIBUTING.md','project/GAMEPACK_GUIDE.md','project/PR_POLICY.md','README.md','docs/testing/acceptance.md']) {
        for(const [,link] of read(file).matchAll(/\]\(([^)#\s]+)(?:#[^)]*)?\)/g)) {
            if(!/^https?:/.test(link)) statSync(resolve(file,'..',decodeURIComponent(link)));
        }
    }
    const files=readdirSync('docs',{recursive:true}).filter(p=>p.endsWith('.md') && p!=='INDEX.md');
    assert.equal(files.filter(p=>p.endsWith(sep+'INDEX.md')).length,7);
    assert.equal(files.length,28);
    step('diff','git',['--no-optional-locks','diff','--check']);
    step('staged','git',['--no-optional-locks','diff','--cached','--check']);
    step('memory',process.execPath,['scripts/MemoryCheck.mjs']);
}
function audit() {
    const dir=realpathSync('dist/'+version);
    const files=new Set();
    for(const line of read(dir+'/SHA256SUMS.txt').trim().split(/\r?\n/)) {
        const [,expected,file]=line.match(/^([a-f0-9]{64})\s+\*?(.+)$/i)??[];
        assert.ok(file && !files.has(file),'无效或重复摘要行');
        const path=realpathSync(resolve(dir,file));
        assert.ok(path.startsWith(dir+sep),'清单路径越界');
        assert.equal(sha(path),expected.toLowerCase(),file+' 摘要不符');
        files.add(file);
    }
    const binaries=readdirSync(dir).filter(f=>/\.(jar|zip)$/i.test(f));
    assert.equal(binaries.filter(f=>/\.jar$/i.test(f)).length,1);
    assert.ok(binaries.some(f=>/\.zip$/i.test(f)) && binaries.every(f=>files.has(f)),'缺包或二进制未登记');
    console.log(version+' 已核对 '+files.size+' 项摘要，含 '+(binaries.length-1)+' 个 ZIP。未执行部署或 Git 交付');
}
function server() {
    const root='.local/server/', packs=root+'world/smallgame/packs/';
    const conf=read(root+'server.properties');
    assert.ok(/^server-port=25585$/m.test(conf) && /^level-name=world$/m.test(conf),'固定服配置不匹配');
    for (const p of [root+'mods/smallgame.jar',...readdirSync(packs).filter(f=>/\.zip$/i.test(f)).sort().map(f=>packs+f)])
        console.log(p.split('/').pop(),sha(p));
    console.log('仅磁盘快照。在线玩家、服内编辑、备份、实际开局修订及双端表现均需另验');
}
function run() {
    if(mode==='doctor')return doctor();
    if(mode==='compat'){java25();return compatibility({version,args,dir:logDir,step})}
    if(mode==='jdk') { java25(); return step('javac25','javac',['-version']); }
    if(mode==='server') return server();
    if(mode==='audit') return audit();
    assert.ok(['T0','T1','T2','T3'].includes(mode),'使用 T0 | T1/T2 检查名… | T3 | audit | server');
    const checks=args.map(a=>'verify'+a.replace(/^verify/,''));
    if(mode==='T1'||mode==='T2') {
        const gradle=read('build.gradle');
        assert.ok(checks.length && checks.every(c=>/^verify[A-Za-z0-9]+Check$/.test(c) && gradle.includes("'"+c.slice(6)+"'")),'指定已注册检查名，例如 OwnershipCheck');
    } else assert.equal(args.length,0);
    t0();
    if(mode==='T0') return;
    doctor();
    const tasks=mode==='T3'?['clean','build','paths']:mode==='T2'?[...checks,'assemble','paths']:checks;
    const flags=['--offline','--console=plain',...tasks];
    if(process.platform==='win32') step('gradle','cmd.exe',['/d','/c','gradlew.bat',...flags]);
    else step('gradle','./gradlew',flags);
    if(mode==='T1') return;
    step('catalog','java',['-cp',read('.local/server.cp').trim(),'scripts/VerifyGamepacks.java']);
    step('replacement',process.execPath,['scripts/CheckGamepackCI.mjs']);
    console.log('OFFLINE 构建、目录、替换通过；兼容和实机另验');
}
try {run();} catch(e) {console.error(e.message); process.exitCode=1;}
if(['T0','T1','T2','T3','compat','doctor'].includes(mode)){
    const record={head:git('rev-parse','--short','HEAD'),version,mode,result:process.exitCode?'FAIL':'PASS',dir:logDir};
    mkdirSync('.local/workflow',{recursive:true});
    save('.local/workflow/latest.json',record);
    console.log(mode,record.result,logDir);
}
