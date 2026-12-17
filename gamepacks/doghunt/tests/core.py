"""Run with Python 3.11+ and the path to the rc.39 main checkout."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

root = Path(sys.argv[1]).resolve()
here = Path(__file__).resolve().parent
dist = root / "dist/0.1.0-rc.39"
jar = dist / "smallgame-0.1.0-rc.39.jar"
java = Path(os.environ["APPDATA"]) / ".minecraft/runtime/java-runtime-epsilon/bin"
if hashlib.sha256(jar.read_bytes()).hexdigest() != "36a5b17d6c135a711944c180a63516c1fc9e61a909bc8d1f2b2e4e5177a8ff0a":
    raise ValueError("rc.39 digest")
deps = (root / ".local/server.cp").read_text().strip().split(os.pathsep)
cp = os.pathsep.join([str(jar), *(p for p in deps if p.endswith(".jar")), "."])
with tempfile.TemporaryDirectory(dir=here) as tmp:
    work = Path(tmp)
    (work / "packs").mkdir()
    for source in dist.glob("*.zip"):
        shutil.copyfile(source, work / "packs" / source.name)
    for name in ["fixture", "invalid"]:
        with zipfile.ZipFile(work / (name + ".zip"), "w") as z:
            manifest = json.loads((here.parent/"src/manifest.json").read_text("utf8"))
            manifest["requires"] = ["core:1"]
            z.writestr("manifest.json", json.dumps(manifest, ensure_ascii=False))
            views=json.loads((here.parent/"src/views.json").read_text("utf8"))
            views["fields"]=[f for f in views["fields"] if f["id"]!="points"]
            z.writestr("views.json",json.dumps(views,ensure_ascii=False))
            z.writestr("arena.json", json.dumps(dict(size=25, layers=1, spacing=4, palette={"stone":"石头"})))
            # Deliberate negative control, never a proposed capability.
            end = dict(type="survival" if name == "fixture" else "invalid", timeout=1800)
            fall = dict(on="fall", actions=[dict(op="eliminate")])
            z.writestr("rules.json", json.dumps(dict(variables={}, events=[fall], end=end, tie="none")))
    subprocess.run([java/"javac.exe","-proc:none","-encoding","UTF-8","-cp",cp,"-d",".",here/"Check.java"],cwd=work,check=True)
    subprocess.run([java/"java.exe","-Dstdout.encoding=UTF-8","-ea","-cp",cp,"Check"],cwd=work,check=True)
