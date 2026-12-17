"""Private ZIP fixtures only, never produce a playable release."""
from pathlib import Path
from hashlib import sha256
import json
import os
import shutil
import subprocess
import sys
import tempfile
import zipfile

here = Path(__file__).resolve().parent
src = here.parent / "src"
root = Path(sys.argv[1]).resolve()
dist = root / "dist/0.1.0-rc.39"
old = dist / "smallgame-0.1.0-rc.39.jar"
new = root / ".local/checks/enclosure-116/enclosure-116.jar"
java = Path(os.environ["APPDATA"]) / ".minecraft/runtime/java-runtime-epsilon/bin"
if sha256(new.read_bytes()).hexdigest() != "c565e404b3fe5f8e74f261265a8f96be4e3fc4d07f75ac459580c163977360df":
    raise ValueError("unexpected enclosure JAR")
if sha256(old.read_bytes()).hexdigest() != "36a5b17d6c135a711944c180a63516c1fc9e61a909bc8d1f2b2e4e5177a8ff0a":
    raise ValueError("unexpected rc.39")
deps = (root / ".local/server.cp").read_text().strip().split(os.pathsep)
gson = next(p for p in deps if Path(p).name.startswith("gson-") and p.endswith(".jar"))


def write(path, bad=None):
    parts = {k:json.loads((src/(k+".json")).read_text("utf8")) for k in ("manifest","arena","views")}
    parts["rules"] = dict(variables={}, events=[dict(on="fall",actions=[dict(op="eliminate")])],
                          end=dict(type="survival",timeout=1800), tie="none")
    spec = parts["arena"]["enclosure"]
    if bad == 0:
        spec["starts"].pop()
    elif bad == 1:
        spec["starts"][0] = spec["starts"][1]
    elif bad == 2:
        spec["starts"][0] = dict(x=4,z=4)
    elif bad == 3:
        spec["obstacles"][0]["x0"] = -9
    elif bad == 4:
        parts["manifest"]["requires"].remove("arena:enclosure")
    elif bad == 5:
        parts["rules"]["events"].append(dict(on="step",actions=[dict(op="erase",delay=1)]))
    with zipfile.ZipFile(path,"w") as z:
        for k,v in parts.items():
            data = (src/(k+".json")).read_text("utf8") if bad is None and k!="rules" else json.dumps(v,ensure_ascii=False)
            z.writestr(zipfile.ZipInfo(k+".json"),data)


with tempfile.TemporaryDirectory(dir=here) as tmp:
    cp = os.pathsep.join([str(new),gson,tmp])
    subprocess.run([java/"java.exe","-ea","-Djava.io.tmpdir="+tmp,"-cp",cp,
                    "io.github.jiaotianjian67.smallgame.EnclosedPackCheck"],cwd=root,check=True)
    subprocess.run([java/"javac.exe","-encoding","UTF-8","-proc:none","-cp",cp,"-d",tmp,
                    here/"TownCheck.java",here/"PackCheck.java"],cwd=tmp,check=True)
    for version,jar in [("new",new),("old",old)]:
        work=Path(tmp)/version
        (work/"packs").mkdir(parents=True)
        for source in dist.glob("*.zip"):
            shutil.copyfile(source,work/"packs"/source.name)
        write(work/"town.zip")
        if version=="new":
            print("fixture only",sha256((work/"town.zip").read_bytes()).hexdigest(),flush=True)
            for i in range(6):
                write(work/f"bad{i}.zip",i)
        subprocess.run([java/"java.exe","-ea","-Dstdout.encoding=UTF-8","-cp",
                        os.pathsep.join([str(jar),gson,tmp]),"io.github.jiaotianjian67.smallgame.PackCheck",
                        version],cwd=work,check=True)
