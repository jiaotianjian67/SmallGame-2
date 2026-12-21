"""Offline rc.41 baseline or --rc43/--rc47 route regression. No world or client connection."""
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
expected_pack="6a520e9ac04b8758d6918f0ca24ccef73783dba2c8e63b3023e8fa55f9429083"
expected="1e74d7f97fef708855e44122a0a92426534919ffdf2c702df96ccfeb25709622"
entry="MovementBaseline"
sources=[here/"MovementBaseline.java"]
if sys.argv[2:] in (["--rc43-a"],["--rc43"]):
    jar=root/".local/checks/rc43-a/core.jar"
    expected="eb3133e45e3fb1060391e5a1ed62bf4e1599a0e03c3f28020a46781b92f3cb65"
    if sys.argv[2]=="--rc43":
        jar=root/"dist/0.1.0-rc.43/smallgame-0.1.0-rc.43.jar"
        expected="e9642913611664d95ba0d88993dab392fc2e9c7676baaa70878d1da0912796bb"
    entry="MovementCheck"
    sources.append(here/"MovementCheck.java")
elif sys.argv[2:]==["--rc47"]:
    jar=root/"dist/0.1.0-rc.47/smallgame-0.1.0-rc.47.jar"
    expected="dff0e49d9b6eec00cb7834efe2629a563646a4c81dce15b9057349df5bd1ce96"
    pack=here.parent/"releases/1.1.0/candidate-01/doghunt.zip"
    expected_pack="46437944155e00a2fcb6b0a8b885560e2df861b48a7479d801a310000dc5b1ed"
    entry="PickingBaseline"
    sources.append(here/"PickingBaseline.java")
elif sys.argv[2:]:
    raise ValueError("expected core root and optional --rc43 or --rc43-a or --rc47")
revision=sha256(pack.read_bytes()).hexdigest()
if revision!=expected_pack:
    raise ValueError("unexpected candidate")
if sha256(jar.read_bytes()).hexdigest()!=expected:
    raise ValueError("unexpected core")

with tempfile.TemporaryDirectory(dir=here) as tmp:
    cp=os.pathsep.join([str(jar),gson,tmp])
    packs=Path(tmp)/"packs"
    packs.mkdir()
    shutil.copyfile(pack,packs/pack.name)
    subprocess.run([java/"javac.exe","-encoding","UTF-8","-proc:none","-cp",cp,
                    "-d",tmp,*sources],cwd=tmp,check=True)
    subprocess.run([java/"java.exe","-ea","-cp",cp,
                    "io.github.jiaotianjian67.smallgame."+entry,revision],cwd=tmp,check=True)
