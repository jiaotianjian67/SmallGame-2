"""Compile the verified upstream contract test against dev.17, with our proposed policy."""
from pathlib import Path
import os
import json
import hashlib
import tempfile
import subprocess
import sys

base = Path(__file__).resolve().parents[1]
core = Path(sys.argv[1]).resolve()
jar = core / '.local/map-vote-dev17/smallgame-0.2.0-dev.17.jar'
if hashlib.sha256(jar.read_bytes()).hexdigest() != '1cd20477248a24b0cb8c37399f6d9afa343db574a9027d17b53c22f05d37b1ae':
    raise RuntimeError('dev.17 JAR 摘要不符')
cp = (core/'.local/server.cp').read_text(encoding='utf-8-sig').strip().split(os.pathsep)
libs = [p for p in cp if p.endswith('.jar') and 'smallgame-' not in Path(p).name.lower()]
jdk = Path(os.environ['APPDATA']) / '.minecraft/runtime/java-runtime-epsilon/bin'
sha = '10882f8268d53dbf4d855924a6e7ceb678ab891c'
source = subprocess.check_output(['git','-C',core,'show',sha+':src/test/java/io/github/jiaotianjian67/smallgame/MapVoteCheck.java']).decode()
policy = json.loads((base/'src/arena.json').read_text(encoding='utf8'))['mapPool']
old = '{"pool":"test","choices":3,"voteTicks":200,"avoidRepeat":true}'
if old not in source or 'Entry("test",' not in source:
    raise RuntimeError('请核对夹具')
source = source.replace(old, json.dumps(policy)).replace('Entry("test",', 'Entry("' + policy['pool'] + '",')
with tempfile.TemporaryDirectory(dir=base) as tmp:
    file = Path(tmp)/'MapVoteCheck.java'
    file.write_text(source,encoding='utf8')
    classpath = os.pathsep.join([tmp,str(jar),*libs])
    argfile = Path(tmp)/'classpath.args'
    argfile.write_text('-cp "'+classpath.replace(chr(92),'/')+'"',encoding='utf8')
    subprocess.run([jdk/'javac.exe','-encoding','UTF-8','@classpath.args','-d','.',file],cwd=tmp,check=True)
    subprocess.run([jdk/'java.exe','-ea','@classpath.args','io.github.jiaotianjian67.smallgame.MapVoteCheck'],cwd=tmp,check=True)
    print('dev.17 MapVoteCheck PASS')
