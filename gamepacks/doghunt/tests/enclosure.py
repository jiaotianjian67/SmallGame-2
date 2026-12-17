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
bell = "--bell" in sys.argv[2:]
effects = bell or "--effects" in sys.argv[2:]
modes = effects or "--modes" in sys.argv[2:]
classic = modes or "--classic" in sys.argv[2:]
legacy_zip = here/"fixtures/classic-01/doghunt.zip"
new = root / ".local/checks/enclosure-116/enclosure-116.jar"
java = Path(os.environ["APPDATA"]) / ".minecraft/runtime/java-runtime-epsilon/bin"
if classic:
    new = root / ".local/checks/targets-114b/targets-114b.jar"
    if sha256(new.read_bytes()).hexdigest() != "ed98109da1ed509669c6c57f2833e7424c7962829a1a8370d52a56a5e6fa987b":
        raise ValueError("unexpected targets JAR")
    legacy = new
    if modes:
        new=root/".local/checks/targets-114c/targets-114c.jar"
        if sha256(new.read_bytes()).hexdigest()!="37daf8a04af1b25814ca33484e53085e59ff9bad80a42a423fdfad62ba17bb19":
            raise ValueError("unexpected modes JAR")
    if effects:
        previous_jar=new
        new=root/".local/checks/targets-114d/targets-114d.jar"
        if sha256(new.read_bytes()).hexdigest()!="b88a3cec7bf54b4b7166a2a1e588b24d5f3803fd80abb6111b6914e7555f0c3a":
            raise ValueError("unexpected effects JAR")
        if bell:
            new=root/".local/checks/targets-114e/targets-114e.jar"
            if sha256(new.read_bytes()).hexdigest()!="eb84745efc734fc607e264eac9ef076ef4ff211dfb45ee6a89b29f43e39392bb":
                raise ValueError("unexpected bell JAR")
elif sha256(new.read_bytes()).hexdigest() != "c565e404b3fe5f8e74f261265a8f96be4e3fc4d07f75ac459580c163977360df":
    raise ValueError("unexpected enclosure JAR")
if sha256(old.read_bytes()).hexdigest() != "36a5b17d6c135a711944c180a63516c1fc9e61a909bc8d1f2b2e4e5177a8ff0a":
    raise ValueError("unexpected rc.39")
deps = (root / ".local/server.cp").read_text().strip().split(os.pathsep)
gson = next(p for p in deps if Path(p).name.startswith("gson-") and p.endswith(".jar"))


def write(path, bad=None):
    if classic:
        with zipfile.ZipFile(path,"w") as z:
            for part in ("manifest","arena","rules","views"):
                raw=(src/(part+".json")).read_text("utf8")
                if not effects:
                    archive=here/"fixtures/modes-01/doghunt.zip" if modes else legacy_zip
                    with zipfile.ZipFile(archive) as previous:
                        raw=previous.read(part+".json").decode()
                if bad is not None and part=="rules":
                    rules=json.loads(raw)
                    spec=rules["targets"]
                    if effects:
                        party=rules["modes"][1]["targets"]
                        if bad==0:
                            party["events"].append("giant")
                        elif bad==1:
                            del party["eventTicks"]
                        elif bad==2:
                            party["templates"][-1]["tag"]="normal"
                        elif bad==3:
                            party["templates"][0]["effect"]="unknown"
                        elif bad==4:
                            party["templates"][-1]["scalePercent"]=201
                        else:
                            party["eventInterval"]=39
                    elif modes:
                        override=rules["modes"][1]["targets"]
                        if bad==0:
                            override["grouping"]="invalid"
                        elif bad==1:
                            del override["rushInterval"]
                        else:
                            key,value=[("speedPercent",201),("rare","yes"),("perHit",1),("speedPercent",49)][bad-2]
                            override["templates"][0][key]=value
                    elif bad==0:
                        spec["entity"]="minecraft:pig"
                    elif bad==1:
                        spec["cooldown"]=41
                    else:
                        key,value=[("name","§aNChacker"),("life",1801),("weight",0),("points",101)][bad-2]
                        spec["templates"][0][key]=value
                    raw=json.dumps(rules,ensure_ascii=False)
                z.writestr(zipfile.ZipInfo(part+".json"),raw)
        return
    parts = {k:json.loads((src/(k+".json")).read_text("utf8")) for k in ("manifest","arena","views")}
    parts["manifest"]["requires"] = ["core:1","arena:enclosure"]
    parts["views"]["fields"] = [f for f in parts["views"]["fields"] if f["id"]!="points"]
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
            data = (src/(k+".json")).read_text("utf8") if bad is None and k=="arena" else json.dumps(v,ensure_ascii=False)
            z.writestr(zipfile.ZipInfo(k+".json"),data)


with tempfile.TemporaryDirectory(dir=here) as tmp:
    cp = os.pathsep.join([str(new),gson,tmp])
    subprocess.run([java/"java.exe","-ea","-Djava.io.tmpdir="+tmp,"-cp",cp,
                    "io.github.jiaotianjian67.smallgame.EnclosedPackCheck"],cwd=root,check=True)
    extra=[here/"ClassicCheck.java"] if classic else []
    if modes:
        extra.append(here/"DogModesCheck.java")
    if effects:
        extra.append(here/"EffectsCheck.java")
    if bell:
        extra.append(here/"BellCheck.java")
    subprocess.run([java/"javac.exe","-encoding","UTF-8","-proc:none","-cp",cp,"-d",tmp,
                    here/"TownCheck.java",here/"PackCheck.java",*extra],cwd=tmp,check=True)
    versions=[("new",new),("old",old)]
    if classic:
        layout=root / ".local/checks/enclosure-116/enclosure-116.jar"
        if sha256(layout.read_bytes()).hexdigest()!="c565e404b3fe5f8e74f261265a8f96be4e3fc4d07f75ac459580c163977360df":
            raise ValueError("unexpected enclosure JAR")
        versions.append(("layout",layout))
    if modes:
        versions.append(("single",legacy))
    if effects:
        versions.append(("previous",previous_jar))
    for version,jar in versions:
        work=Path(tmp)/version
        (work/"packs").mkdir(parents=True)
        for source in dist.glob("*.zip"):
            shutil.copyfile(source,work/"packs"/source.name)
        write(work/"town.zip")
        if version=="new":
            print("fixture only",sha256((work/"town.zip").read_bytes()).hexdigest(),flush=True)
            for i in range(6):
                write(work/f"bad{i}.zip",i)
        entry="ClassicCheck" if classic and version=="new" else "PackCheck"
        if modes and version in ("new","single"):
            entry="DogModesCheck"
            shutil.copyfile(legacy_zip,work/"legacy.zip")
        if effects and version in ("new","previous"):
            entry="EffectsCheck" if version=="new" else "DogModesCheck"
            shutil.copyfile(here/"fixtures/modes-01/doghunt.zip",work/"legacy.zip")
        subprocess.run([java/"java.exe","-ea","-Dstdout.encoding=UTF-8","-cp",
                        os.pathsep.join([str(jar),gson,tmp]),"io.github.jiaotianjian67.smallgame."+entry,
                        version],cwd=work,check=True)
        if bell and version=="new":
            shutil.copyfile(work/"town.zip",work/"packs/doghunt.zip")
            subprocess.run([java/"java.exe","-ea","-cp",cp,
                            "io.github.jiaotianjian67.smallgame.BellCheck"],cwd=work,check=True)
    if classic and "--export" in sys.argv[2:]:
        data=(Path(tmp)/"new/town.zip").read_bytes()
        out=here/"fixtures/modes-01/doghunt.zip" if modes else legacy_zip
        if effects:
            out=here/"fixtures/effects-01/doghunt.zip"
        out.parent.mkdir(parents=True,exist_ok=True)
        if out.exists():
            if out.read_bytes()!=data:
                raise ValueError("fixture changed, use a new revision")
        else:
            with out.open("xb") as f:
                f.write(data)
