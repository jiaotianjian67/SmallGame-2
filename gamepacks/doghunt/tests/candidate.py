"""Validate candidate-01 in disposable copies. Only --write creates a new release folder."""
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile

here=Path(__file__).resolve().parent
root=Path(sys.argv[1]).resolve()
src=here.parent/"src"
dest=here.parent/"releases/1.0.1/candidate-01"
dist=root/"dist/0.1.0-rc.40"
old=dist/"smallgame-0.1.0-rc.40.jar"
jar=root/"dist/0.1.0-rc.43/smallgame-0.1.0-rc.43.jar"
java=Path(os.environ["APPDATA"])/".minecraft/runtime/java-runtime-epsilon/bin"
classes=root/"build/classes/java/test"
deps=[p for p in (root/".local/server.cp").read_text().strip().split(os.pathsep) if p.endswith(".jar")]
pkg="io.github.jiaotianjian67.smallgame."


def digest(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def verify(p,expected):
    if digest(p)!=expected.lower():
        raise ValueError(p.name+" digest")


verify(jar,"e9642913611664d95ba0d88993dab392fc2e9c7676baaa70878d1da0912796bb")
verify(old,"acb945861cc64e736ee255b6d35c0d2359f8a437aa88008bd0c3fa1c8401b43d")
with zipfile.ZipFile(jar) as core:
    if json.loads(core.read("fabric.mod.json"))["version"]!="0.1.0-rc.43":
        raise ValueError("core version")
sums={name:key for key,name in (row.split(None,1) for row in
      (dist/"SHA256SUMS.txt").read_text("utf-8-sig").splitlines() if row.strip())}
packs=list(dist.glob("*.zip"))
for p in packs:
    verify(p,sums[p.name])
legacy=here.parent/"releases/1.0.0/candidate-01/doghunt.zip"
verify(legacy,"6a520e9ac04b8758d6918f0ca24ccef73783dba2c8e63b3023e8fa55f9429083")


def build(path,invalid=-1):
    with zipfile.ZipFile(path,"w") as out:
        for part in ["manifest","arena","rules","views"]:
            raw=(src/(part+".json")).read_text("utf8")
            data=json.loads(raw)
            if invalid>=0 and part=="rules":
                settings=data["modes"][1]["targets"]
                settings.update([{"perSeat":65},{"cooldown":41},{"events":["bad"]},
                                 {"grouping":"bad"},{"eventInterval":39},{"rushTicks":1801}][invalid])
                raw=json.dumps(data,ensure_ascii=False)
            out.writestr(zipfile.ZipInfo(part+".json"),raw)
    with zipfile.ZipFile(path) as z:
        if z.testzip() or len(z.namelist())!=4:
            raise ValueError("ZIP verification")
        if invalid<0:
            for name in z.namelist():
                if z.read(name).decode("utf8")!=(src/name).read_text("utf8"):
                    raise ValueError(name)


with tempfile.TemporaryDirectory(dir=here) as tmp:
    work=Path(tmp)
    target=work/"doghunt.zip"
    build(target)
    sha=digest(target)
    print("candidate SHA256",sha,flush=True)
    cp=os.pathsep.join([str(jar),tmp,str(classes),*deps])
    files=["CandidateCheck","DogModesCheck","EffectsCheck","BellCheck"]
    subprocess.run([java/"javac.exe","-proc:none","-encoding","UTF-8","-cp",cp,"-d",tmp,
                    *(here/(f+".java") for f in files)],cwd=tmp,check=True)
    for check in ["rc40","CandidateCheck","EffectsCheck","BellCheck"]:
        folder=work/check
        (folder/"packs").mkdir(parents=True)
        for p in packs:
            shutil.copyfile(p,folder/"packs"/p.name)
        shutil.copyfile(target,folder/"town.zip")
        if check=="BellCheck":
            shutil.copyfile(target,folder/"packs/doghunt.zip")
        if check=="EffectsCheck":
            shutil.copyfile(legacy,folder/"legacy.zip")
            for i in range(6):
                build(folder/f"bad{i}.zip",i)
        main=check
        runtime=cp
        if check=="rc40":
            runtime=os.pathsep.join([str(old),tmp,str(classes),*deps])
            main="CandidateCheck"
        subprocess.run([java/"java.exe","-Dstdout.encoding=UTF-8","-Ddoghunt.faster=true","-ea","-cp",runtime,pkg+main,
                        check,sha,"1.0.1"],cwd=folder,check=True)
    if dest.exists():
        verify(dest/target.name,sha)
        if (dest/"SHA256SUMS.txt").read_text("utf8").strip()!=sha+"  doghunt.zip":
            raise ValueError("manifest mismatch")
    elif "--write" in sys.argv[2:]:
        dest.mkdir(parents=True,exist_ok=False)
        shutil.copyfile(target,dest/target.name)
        verify(dest/target.name,sha)
        (dest/"SHA256SUMS.txt").write_text(sha+"  doghunt.zip\n","utf8")
