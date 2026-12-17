"""Offline rc.41 regression baseline. No world or client connection."""
from hashlib import sha256
from pathlib import Path
import os
import shutil
import subprocess
import sys
import tempfile

root=Path(sys.argv[1]).resolve()
here=Path(__file__).resolve().parent
jar=root/"dist/0.1.0-rc.41/smallgame-0.1.0-rc.41.jar"
pack=here.parent/"releases/1.0.0/candidate-01/doghunt.zip"
java=Path(os.environ["APPDATA"])/".minecraft/runtime/java-runtime-epsilon/bin"
deps=(root/".local/server.cp").read_text().strip().split(os.pathsep)
gson=next(p for p in deps if Path(p).name.startswith("gson-") and p.endswith(".jar"))
revision=sha256(pack.read_bytes()).hexdigest()
if revision!="6a520e9ac04b8758d6918f0ca24ccef73783dba2c8e63b3023e8fa55f9429083":
    raise ValueError("unexpected candidate")
if sha256(jar.read_bytes()).hexdigest()!="1e74d7f97fef708855e44122a0a92426534919ffdf2c702df96ccfeb25709622":
    raise ValueError("unexpected rc.41")

with tempfile.TemporaryDirectory(dir=here) as tmp:
    cp=os.pathsep.join([str(jar),gson,tmp])
    packs=Path(tmp)/"packs"
    packs.mkdir()
    shutil.copyfile(pack,packs/pack.name)
    subprocess.run([java/"javac.exe","-encoding","UTF-8","-proc:none","-cp",cp,
                    "-d",tmp,here/"MovementBaseline.java"],cwd=tmp,check=True)
    subprocess.run([java/"java.exe","-ea","-cp",cp,
                    "io.github.jiaotianjian67.smallgame.MovementBaseline",revision],cwd=tmp,check=True)
