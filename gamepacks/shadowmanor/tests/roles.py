"""Independent cold / hot loader probe. Inputs are read only."""
import copy
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

base = Path(__file__).resolve().parents[1]
core = Path(sys.argv[1]).resolve()
jar = Path(sys.argv[2]).resolve()
if hashlib.sha256(jar.read_bytes()).hexdigest() != sys.argv[3].lower():
    raise RuntimeError('JAR 摘要不符')
jdk = Path(os.environ['APPDATA']) / '.minecraft/runtime/java-runtime-epsilon/bin'
libs = (core/'.local/server.cp').read_text(encoding='utf-8-sig').strip().split(os.pathsep)
gson = next(p for p in libs if Path(p).name.startswith('gson-') and Path(p).exists())
src = {p.stem: json.loads(p.read_text(encoding='utf8')) for p in sorted((base/'src').glob('*.json'))}
cases = [
    ('rules.retainFigure','true'), ('rules.retainFigure',1), ('rules.retainFigure',None),
    ('rules.groundDrops.steps.0.min',2), ('rules.groundDrops.steps.2.min',5),
    ('rules.groundDrops.steps.3.min',8), ('rules.groundDrops.steps.3.initial',37),
    ('rules.groundDrops.steps.0.batch',9), ('rules.groundDrops.steps',[]),
    ('rules.modes.0.roles.attackers',0), ('rules.modes.1.roles.investigators',5),
    ('rules.modes.1.id','classic'), ('manifest.min',3), ('manifest.max',7),
    ('rules.roundTicks.prepare',201), ('rules.roundTicks.play',12001),
    ('rules.roundTicks.reveal',19), ('rules.roundTicks.protect',-1),
    ('rules.roundTicks.result',601),
    ('rules.pursuit.swordDelay',201), ('rules.pursuit.compassTicks',8201),
    ('rules.pursuit.bladeCost',0), ('rules.pursuit.bladeCost',100),
    ('rules.pursuit.bladeUnlock',False), ('rules.pursuit.bladeUnlock','true'),
    ('rules.pursuit.bladeUnlock',1), ('rules.pursuit.bladeCost',9), ('rules.pursuit.swordDelay',199),
    ('rules.field.interval',99), ('rules.field.interval',2401), ('rules.field.chance',0),
    ('rules.field.interval',0), ('rules.field.chance',101), ('rules.field.swordSpeed','true'),
    ('rules.environment.waterDeath','死'*49), ('rules.environment.blockUse','false'),
    ('rules.environment',{'blockUse':True}),
    ('rules.modes.2.roles.steps',[]), ('rules.modes.2.roles.steps.0.from',4),
    ('rules.modes.2.roles.steps.0.from',7), ('rules.modes.2.roles.steps.0.from',25),
    ('rules.modes.2.roles.steps.0.attackers',0), ('rules.modes.2.roles.steps.0.investigators',5),
    ('rules.modes.2.roles.steps',src['rules']['modes'][2]['roles']['steps']*2),
    ('rules.modes.2.shop.min',0), ('rules.modes.2.shop.max',5), ('rules.modes.2.shop.max',11),
    ('rules.modes.2.shop.prices.speed',0), ('rules.modes.2.shop.prices.box',100),
    ('rules.modes.2.shop.prices',{'speed':2,'flash':4}),
    ('rules.modes.2.shop.prices',{'speed':2,'flash':4,'radar':6,'command':1}),
]
for name in ['rules:private_roles','items:ground_drops','arena:map_pool','rules:role_environment','rules:role_pursuit','rules:blade_unlock','rules:role_field']:
    cases.append(('manifest.requires',[s for s in src['manifest']['requires'] if s != name]))


def save(path, data):
    with zipfile.ZipFile(path, 'x') as z:
        for name, obj in data.items():
            z.writestr(zipfile.ZipInfo(name+'.json'),json.dumps(obj,ensure_ascii=False).encode())


with tempfile.TemporaryDirectory(dir=base) as tmp:
    root = Path(tmp)
    (root/'packs').mkdir()
    dist = core/'dist/0.3.0-rc.13'
    sums = {s[66:]:s[:64].lower() for s in (dist/'SHA256SUMS.txt').read_text(encoding='utf-8-sig').splitlines()}
    for p in dist.glob('*.zip'):
        if hashlib.sha256(p.read_bytes()).hexdigest() != sums[p.name]:
            raise RuntimeError(p.name)
        if p.name != 'shadowmanor.zip':
            shutil.copyfile(p, root/'packs'/p.name)
    if '--candidate' in sys.argv:
        candidate = Path(sys.argv[sys.argv.index('--candidate') + 1])
        with zipfile.ZipFile(candidate) as z:
            assert sorted(z.namelist()) == sorted(k+'.json' for k in src)
            assert all(z.read(k+'.json') == (base/'src'/(k+'.json')).read_text(encoding='utf8').encode('utf8') for k in src)
        shutil.copyfile(candidate, root/'valid.zip')
    else:
        save(root/'valid.zip', src)
    bad = []
    for i,(path,value) in enumerate([] if '--legacy' in sys.argv else cases):
        data = copy.deepcopy(src)
        obj = data
        *keys,last = path.split('.')
        for k in keys:
            obj = obj[int(k) if k.isdecimal() else k]
        obj[last] = value
        bad.append(f'bad{i}.zip')
        save(root/bad[-1], data)
    cp = os.pathsep.join([tmp,str(jar),gson])
    old = base/'releases/1.1.0/candidate-01/shadowmanor.zip'
    assert hashlib.sha256(old.read_bytes()).hexdigest() == 'ed5092c58c0d580d0194e013b2bc7dda773da3ce430ba62771b8a55ed3f51ce1'
    shutil.copyfile(old,root/'previous.zip')
    if '--legacy' in sys.argv:
        # Exercise actual same-name hot rejection, not just an unknown option.
        (root/'valid.zip').rename(root/'party.zip')
        shutil.copyfile(old,root/'valid.zip')
        bad = ['party.zip']
    files = [base/'tests/RoleLoaderCheck.java']
    if '--preview' in sys.argv:
        print('LOCAL SOURCE PREVIEW ONLY', flush=True)
        for name in ['Schema.java','RolePlan.java']:
            files.append(shutil.copyfile(core/'src/main/java/io/github/jiaotianjian67/smallgame'/name,root/name))
    subprocess.run([jdk/'javac.exe','-encoding','UTF-8','-cp',cp,'-d','.',*files],cwd=root,check=True)
    subprocess.run([jdk/'java.exe','-ea','-cp',cp,'io.github.jiaotianjian67.smallgame.RoleLoaderCheck',
                    root,*bad],cwd=root,check=True)
    if '--pursuit' in sys.argv:
        subprocess.run([jdk/'javac.exe','-encoding','UTF-8','-cp',cp,'-d','.',base/'tests/ManorRoundCheck.java'],cwd=root,check=True)
        subprocess.run([jdk/'java.exe','-ea','-cp',cp,'io.github.jiaotianjian67.smallgame.ManorRoundCheck',root],cwd=root,check=True)
    if '--party' in sys.argv:
        subprocess.run([jdk/'javac.exe','-encoding','UTF-8','-cp',cp,'-d','.',
                        base/'tests/PartyCheck.java'],cwd=root,check=True)
        subprocess.run([jdk/'java.exe','-ea','-cp',cp,'io.github.jiaotianjian67.smallgame.PartyCheck',
                        root],cwd=root,check=True)
    if '--round' in sys.argv:
        sha = sys.argv[sys.argv.index('--round') + 1]
        if len(sha) != 40 or not all(c in '0123456789abcdef' for c in sha):
            raise ValueError('请为 --round 指定与 JAR 匹配的完整核心提交 SHA')
        test = 'src/test/java/io/github/jiaotianjian67/smallgame/RoleRoundCheck.java'
        upstream = root/'RoleRoundCheck.java'
        upstream.write_bytes(subprocess.check_output(['git','-C',core,'show',sha+':'+test]))
        subprocess.run([jdk/'javac.exe','-encoding','UTF-8','-cp',cp,'-d','.',upstream,
                        base/'tests/ManorRoundCheck.java'],cwd=root,check=True)
        runtime = os.pathsep.join([cp]+[p for p in libs if p.endswith('.jar') and 'smallgame-' not in Path(p).name.lower()])
        (root/'runtime.args').write_text('-cp "'+runtime.replace(chr(92),'/')+'"',encoding='utf8')
        for name in ['RoleRoundCheck','ManorRoundCheck']:
            subprocess.run([jdk/'java.exe','-ea','-Djava.io.tmpdir='+tmp,'@runtime.args',
                            'io.github.jiaotianjian67.smallgame.'+name,root],cwd=root,check=True)
