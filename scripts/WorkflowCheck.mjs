// Local regression fixtures only. No server, client, network, Git mutation or deployment.
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {execFileSync} from 'node:child_process';
import {mkdtempSync,writeFileSync,readFileSync,mkdirSync,cpSync,appendFileSync} from 'node:fs';
import {join} from 'node:path';
import {randomUUID} from 'node:crypto';
import {git,read,home} from './Shared.mjs';
import {preserve} from './MemoryCheck.mjs';

process.chdir(home);
mkdirSync('.local',{recursive:true});
const root=mkdtempSync(join(home,'.local','workflow-test-'));
const call=(args,cwd=home)=>execFileSync(process.execPath,args,{cwd,encoding:'utf8',stdio:['ignore','pipe','pipe']});
const context=(...args)=>call(['scripts/Context.mjs',...args]);
const ps=(args,cwd=root)=>execFileSync('pwsh',['-NoProfile','-File',...args],{cwd,encoding:'utf8',stdio:['ignore','pipe','pipe']});
test('history preserves order and pending lines',()=>{
    const text='# 0.1.0-rc.1 · baseline\n原句\n待验';
    assert.equal(preserve(text,text+'\n复测通过'),1);
    const dev='# 0.2.0-dev.1 · 场地租用\n待验';
    assert.throws(()=>preserve(dev,dev.replace('待验','已验')));
    assert.equal(preserve(text,dev+'\n'+text),2);
    assert.throws(()=>preserve(text,text.replace('待验','已验')));
    assert.throws(()=>preserve(text,text.replace('原句\n待验','待验\n原句')));
});
test('read overlap, scopes, refresh and method selection',()=>{
    const task=randomUUID(),a=context('method','OpeningCamera.complete',task);
    assert.match(a,/boolean complete/);
    assert.match(context('method','OpeningCamera.complete',task),/已读/);
    assert.equal(context('method','OpeningCamera.complete',task,'--force'),a);
    assert.equal(context('method','OpeningCamera.complete',randomUUID()),a);
    assert.throws(()=>context('read','OpeningCamera','1-90'));
    assert.throws(()=>context('brief','--repo',root));
});
test('every registered worktree can be inspected without writing it',()=>{
    const paths=git('worktree','list','--porcelain','-z').split('\0').filter(l=>l.startsWith('worktree '));
    for(const p of paths){
        const repo=p.slice(9),before=git('-C',repo,'status','--porcelain');
        assert(context('brief','--repo',repo).includes(git('-C',repo,'rev-parse','--short','HEAD')));
        assert.equal(git('-C',repo,'status','--porcelain'),before);
    }
});
test('handoff preview never marks a message as sent',()=>{
    const args=['scripts/Handoff.mjs','draft','111','TEST','reference','entry','next'];
    assert.equal(call(args),call(args));
});
test('live and release are inert by default; synthetic timeline validates exact revision',()=>{
    for(const tool of ['LiveTest','ReleaseCandidate'])assert.match(ps(['scripts/'+tool+'.ps1'],home),/PLAN/);
    const packs=join(root,'.local/server/world/smallgame/packs');
    mkdirSync(packs,{recursive:true});
    mkdirSync(join(root,'scripts'),{recursive:true});
    for(const f of ['LiveTest.ps1','FixedServer.ps1'])cpSync('scripts/'+f,join(root,'scripts',f));
    const stub=join(root,'sample.log');
    const {id,hash}=JSON.parse(execFileSync('pwsh',['-NoProfile','-Command',
        "$z=[IO.Compression.ZipFile]::OpenRead((Resolve-Path 'build/packs/ColorParty.zip'));"+
        "try{$r=[IO.StreamReader]::new($z.GetEntry('manifest.json').Open());$id=($r.ReadToEnd()|ConvertFrom-Json).id}finally{$r.Dispose();$z.Dispose()};"+
        "@{id=$id;hash=(Get-FileHash build/packs/ColorParty.zip).Hash}|ConvertTo-Json"],{encoding:'utf8'}));
    cpSync('build/packs/ColorParty.zip',join(packs,'test.zip'));
    const sample='Preview '+id+':1 test tick=10 startAt=190\nHover '+id+':1 tick=130 releaseAt=190\nStarted '+id+':1 test revision '+hash+' layers 1 tick=190';
    writeFileSync(stub,sample);
    const replay=()=>ps(['scripts/LiveTest.ps1','-Game',id,'-Replay',stub]);
    assert.match(replay(),/OFFLINE/);
    for(const bad of [sample.replace('tick=130','tick=131'),sample.replace(hash,'wrong')]){
        writeFileSync(stub,bad);assert.throws(replay);
    }
});
test('archive repeats unchanged and rejects a tampered input',()=>{
    const primary=join(git('rev-parse','--path-format=absolute','--git-common-dir'),'..');
    const version=read(join(primary,'build.gradle')).match(/^version\s*=\s*'([^']+)'/m)[1];
    const dir=join(root,'dist',version);
    // Only the isolated fixture may be changed. Its release metadata must match the archived JAR.
    for(const f of ['build.gradle','CHANGELOG.md','API_REGISTRY.md','scripts/Interfaces.csv',
        'src/main/java/io/github/jiaotianjian67/smallgame/Schema.java','.local/winter28'])
        cpSync(join(primary,f),join(root,f),{recursive:true});
    for(const f of ['scripts/Deliver.ps1','scripts/Interfaces.ps1'])cpSync(f,join(root,f));
    const source=join(primary,'dist',version);
    cpSync(source,dir,{recursive:true});
    const pack=()=>ps(['scripts/Deliver.ps1','-PackageOnly']);
    pack();
    const archive=join(root,'dist','SmallGame-'+version+'-update.zip');
    const full=join(root,'dist','SmallGame-'+version+'-full-winter-hub.zip');
    const original=readFileSync(full);
    const bytes=readFileSync(archive);
    pack();assert.deepEqual(readFileSync(archive),bytes);assert.deepEqual(readFileSync(full),original);
    for(const f of ['Update-Local.ps1','FixedServer.ps1'])cpSync('scripts/'+f,join(root,'scripts',f));
    mkdirSync(join(root,'.local/server'),{recursive:true});
    writeFileSync(join(root,'.local/server/server.properties'),'server-ip=127.0.0.1\nserver-port=25585\nlevel-name=world\n');
    const local=join(root,'.local/server/world/smallgame/packs');
    mkdirSync(local,{recursive:true});
    writeFileSync(join(local,'unauthorized.zip'),'fixture');
    assert.throws(()=>ps(['scripts/Deliver.ps1']),/原服包/);
    assert.equal(read(join(local,'unauthorized.zip')),'fixture');
    appendFileSync(join(dir,'smallgame-'+version+'.jar'),'test');
    assert.throws(pack);assert.deepEqual(readFileSync(archive),bytes);assert.deepEqual(readFileSync(full),original);
});
