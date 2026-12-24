"""Run against an existing JAR or classes directory, without rebuilding the pack."""
import hashlib
import argparse
from pathlib import Path
import os
import shutil
import subprocess
import sys
import tempfile

base = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('core', type=Path)
parser.add_argument('runtime', type=Path)
checks = parser.add_mutually_exclusive_group()
checks.add_argument('--rejoin', type=Path, metavar='MAP_ROOT', help='包含 maps 和 templates 的只读目录')
checks.add_argument('--archery', action='store_true', help='原版箭、身份大字与定位属性')
args = parser.parse_args()
core = args.core.resolve(strict=True)
runtime = args.runtime.resolve(strict=True)
jdk = Path(os.environ['APPDATA']) / '.minecraft/runtime/java-runtime-epsilon/bin'
libs = (runtime / '.local/server.cp').read_text(encoding='utf-8-sig').strip().split(os.pathsep)
gson = next(p for p in libs if Path(p).name.startswith('gson-') and Path(p).is_file())
original = base / 'releases/1.2.0/candidate-01/shadowmanor.zip'
expected = 'b3133f1e97e8f5f5fcf162e57c8d6c778ef60353a9467e580d2bb122ac514ccd'
name, inputs, dependencies = 'InteractionCheck', [base / 'src'], [gson]
if args.rejoin or args.archery:
    name = 'RejoinCoreCheck' if args.rejoin else 'ArcheryCheck'
    if args.rejoin:
        inputs.append(args.rejoin.resolve(strict=True))
    dependencies = [p for p in libs if p.endswith('.jar') and not Path(p).name.lower().startswith('smallgame')]
probe = core if core.is_file() else core / 'io/github/jiaotianjian67/smallgame' / (
    'RolePlan.class' if args.rejoin else 'RoleRuntime.class' if args.archery else 'RoleRound.class')
print(probe.name, hashlib.sha256(probe.read_bytes()).hexdigest(), flush=True)
with tempfile.TemporaryDirectory() as tmp:
    folder = Path(tmp) / 'packs'
    folder.mkdir()
    copied = shutil.copyfile(original, folder / original.name)
    if hashlib.sha256(copied.read_bytes()).hexdigest() != expected:
        raise RuntimeError('1.2.0 原件摘要不符')
    cp = os.pathsep.join([tmp, str(core), *dependencies]).replace('\\', '/')
    (Path(tmp) / 'cp.args').write_text(f'-cp "{cp}"', encoding='utf-8')
    sources = [base/'tests'/(name+'.java')]
    if name == 'InteractionCheck':
        sources.extend([base/'tests/ManorRoundCheck.java', base/'tests/PartyCheck.java'])
    subprocess.run([jdk/'javac.exe', '-encoding', 'UTF-8', '@cp.args', '-d', '.', *sources], cwd=tmp, check=True)
    sys.exit(subprocess.run([jdk/'java.exe', '-ea', '-Xmx3G', '-Djava.io.tmpdir='+tmp,
                             '-Dstderr.encoding=UTF-8', '@cp.args',
                             'io.github.jiaotianjian67.smallgame.'+name, *inputs], cwd=tmp).returncode)
