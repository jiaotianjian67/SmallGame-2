"""Run the real offline loader and ballot tests on a private staging copy."""
from pathlib import Path
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

base = Path(__file__).resolve().parents[1]
core, jar, stage = [Path(s).resolve() for s in sys.argv[1:4]]
assert hashlib.sha256(jar.read_bytes()).hexdigest() == sys.argv[4].lower()
jdk = Path(os.environ['APPDATA']) / '.minecraft/runtime/java-runtime-epsilon/bin'
dist = core/'dist/0.3.0-rc.13'
sums = {line[66:]: line[:64].lower() for line in
        (dist/'SHA256SUMS.txt').read_text(encoding='utf-8-sig').splitlines()}
libs = (core/'.local/server.cp').read_text(encoding='utf-8-sig').strip().split(os.pathsep)
with tempfile.TemporaryDirectory(dir=base) as tmp:
    root = Path(tmp)
    args = os.pathsep.join([tmp, str(jar)] + [
        p for p in libs if p.endswith('.jar') and 'smallgame-' not in Path(p).name.lower()])
    (root/'cp.args').write_text('-cp "'+args.replace(chr(92),'/')+'"', encoding='utf8')
    packs = root/'game/packs'
    packs.mkdir(parents=True)
    for p in dist.glob('*.zip'):
        assert hashlib.sha256(p.read_bytes()).hexdigest() == sums[p.name]
        shutil.copyfile(p, packs/p.name)
    shutil.copyfile(packs/'shadowmanor.zip', root/'old.zip')
    shutil.copyfile(Path(sys.argv[5]) if len(sys.argv)>5 else stage/'shadowmanor.zip', root/'candidate.zip')
    with zipfile.ZipFile(root/'candidate.zip') as z:
        assert z.testzip() is None and len(z.namelist()) == 4
        for p in (base/'src').glob('*.json'):
            assert z.read(p.name) == p.read_text(encoding='utf8').encode('utf8')

    world = root/'world/smallgame'
    for sub in ('templates','maps'):
        shutil.copytree(dist/'world/smallgame'/sub, world/sub)
        for p in (stage/'world/smallgame'/sub).iterdir():
            assert not (world/sub/p.name).exists()
            shutil.copyfile(p, world/sub/p.name)
    rows = (stage/'原件清单.tsv').read_text(encoding='utf-8-sig').splitlines()[1:]
    assert len(rows)==6
    for line in rows:
        key,title,size,seats,points,water,digest = line.split('\t')
        m = dict(s.split('=',1) for s in
                 (world/'maps'/(key+'.properties')).read_text(encoding='utf8').splitlines())
        assert m['template'] == key and m['title'] == title and m['pool']=='manor_full'
        assert m['max']==seats and m['large']=='true'
        assert sum(k.startswith('pickup.') for k in m)==int(points)
        assert len((world/'maps'/(key+'.water')).read_bytes().splitlines()) == int(water)
        assert hashlib.sha256((world/'templates'/(key+'.litematic')).read_bytes()).hexdigest()==digest
    subprocess.run([jdk/'javac.exe','@cp.args','-encoding','UTF-8','-d','.',
                    base/'tests/SixCheck.java'], cwd=root, check=True)
    subprocess.run([jdk/'java.exe','-Xmx2G','-ea','@cp.args','-Djava.io.tmpdir='+tmp,
                    'io.github.jiaotianjian67.smallgame.SixCheck'], cwd=root, check=True)
