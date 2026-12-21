"""Run the previous-core rejection probe inside an isolated temporary directory."""
from pathlib import Path
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

base = Path(__file__).resolve().parents[1]
core = Path(sys.argv[1]).resolve()
dist = core / 'dist/0.2.0-rc.13'
jar = dist / 'smallgame-0.2.0-rc.13.jar'
if hashlib.sha256(jar.read_bytes()).hexdigest() != '6248c28928d53b3a9abac43b99eff229726881a6e2df17e77c3f6801079b3a4e':
    raise RuntimeError('rc.13 JAR 摘要不符')
cp = (core/'.local/server.cp').read_text(encoding='utf-8-sig').strip().split(os.pathsep)
gson = next(p for p in cp if Path(p).name.startswith('gson-') and Path(p).exists())
java = Path(os.environ['APPDATA']) / '.minecraft/runtime/java-runtime-epsilon/bin/java.exe'
with tempfile.TemporaryDirectory(dir=base) as tmp:
    root = Path(tmp)
    (root/'packs').mkdir()
    for p in dist.glob('*.zip'):
        shutil.copyfile(p, root/'packs'/p.name)
    with zipfile.ZipFile(root/'shadowmanor.zip', 'x') as z:
        for name in ('manifest','arena','rules','views'):
            file = base/'src'/(name+'.json')
            z.writestr(zipfile.ZipInfo(file.name), file.read_bytes())
    subprocess.run([java, '-Dfile.encoding=UTF-8', '-cp', str(jar)+os.pathsep+gson,
                    base/'tests/LoaderCheck.java', root], cwd=root, check=True)
