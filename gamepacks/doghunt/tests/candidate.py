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
dest=here.parent/"releases/1.4.0/candidate-01"
dist=root/"dist/0.1.0-rc.40"
old=dist/"smallgame-0.1.0-rc.40.jar"
api=Path(sys.argv[2]).resolve()
jar=api/"build/libs/smallgame-0.3.0-rc.14+api246.jar"
rc14=root/"dist/0.3.0-rc.14/smallgame-0.3.0-rc.14.jar"
last=here.parent/"releases/1.3.0/candidate-01/doghunt.zip"
rc8=root/"dist/0.2.0-rc.8/smallgame-0.2.0-rc.8.jar"
recent=root/"dist/0.1.0-rc.47/smallgame-0.1.0-rc.47.jar"
prev=root/"dist/0.1.0-rc.43/smallgame-0.1.0-rc.43.jar"
java=Path(os.environ["APPDATA"])/".minecraft/runtime/java-runtime-epsilon/bin"
classes=api/"build/classes/java/test"
deps=[p for p in (root/".local/server.cp").read_text().strip().split(os.pathsep) if p.endswith(".jar")]
pkg="io.github.jiaotianjian67.smallgame."


def digest(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()


def verify(p,expected):
    if digest(p)!=expected.lower():
        raise ValueError(p.name+" digest")


verify(jar,"e55ccc1040a665bf310a318df513f5a7fafdf0cb7e5637b591273afe00042851")
verify(rc14,"049e8e28df5fc9a5af24896f6b02579c26aebad21537ebcf7c6875d9bb5a6af8")
verify(last,"530cb4f39a07d4ea896a61332149ef9dae3b4b6674eeddabbf43c8aa8f0d65a0")
verify(rc8,"c3f041e1dde185fbfe423b866d6562d20f74518aa3e534ca005bbd0cc331952b")
verify(recent,"dff0e49d9b6eec00cb7834efe2629a563646a4c81dce15b9057349df5bd1ce96")
verify(prev,"e9642913611664d95ba0d88993dab392fc2e9c7676baaa70878d1da0912796bb")
verify(old,"acb945861cc64e736ee255b6d35c0d2359f8a437aa88008bd0c3fa1c8401b43d")
with zipfile.ZipFile(jar) as core:
    if json.loads(core.read("fabric.mod.json"))["version"]!="0.3.0-rc.14+api246":
        raise ValueError("core version")
sums={name:key for key,name in (row.split(None,1) for row in
      (dist/"SHA256SUMS.txt").read_text("utf-8-sig").splitlines() if row.strip())}
packs=list(dist.glob("*.zip"))
for p in packs:
    verify(p,sums[p.name])
legacy=here.parent/"releases/1.0.1/candidate-01/doghunt.zip"
verify(legacy,"1281475734d97de9a88063748411a4e8a37f0b6c1bd245c62f6137df919513cc")


prior=here.parent/"releases/1.1.0/candidate-01/doghunt.zip"
verify(prior,"46437944155e00a2fcb6b0a8b885560e2df861b48a7479d801a310000dc5b1ed")

previous=here.parent/"releases/1.2.0/candidate-01/doghunt.zip"
verify(previous,"f2dd30792e2d8c08b75b2594a601f5b8a06a358b31ad9225a12c4d9d8b7f8893")

def build(path,invalid=-1):
    with zipfile.ZipFile(path,"w") as out:
        for part in ["manifest","arena","rules","views"]:
            raw=(src/(part+".json")).read_text("utf8")
            data=json.loads(raw)
            if invalid in (9,10,14,15) and part=="manifest":
                data["requires"].remove("targets:"+{9:"agility",10:"armor",14:"pick",15:"wander"}[invalid])
                raw=json.dumps(data,ensure_ascii=False)
            if invalid in (16,17) and part=="rules":
                data["targetProfiles"]["choices"][1]["looks"][0]["variant"]="invalid" if invalid==16 else "snow"
                raw=json.dumps(data,ensure_ascii=False)
            if 18<=invalid<=24 and part=="rules":
                t=data["modes"][1]["targets"]["templates"][6]
                if invalid==18:t["selfStatus"]["damage"]=21
                if invalid==19:t["feedback"]="unknown"
                if invalid==20:t["key"]="normal"
                if invalid==22:data["targetProfiles"]["choices"][3]["looks"][0]["variant"]="warm"
                if invalid==23:data["targetProfiles"]["choices"][4]["looks"][0]["variant"]="cod"
                if invalid==24:data["targets"]["wander"]=False
                if invalid==21:data["targetProfiles"]["choices"][2]["looks"].pop()
                raw=json.dumps(data,ensure_ascii=False)
            if 11<=invalid<=13 and part=="rules":
                data["modes"][1]["targets"].update([{"reachTenths":41},{"pickPercent":301},{"wander":1}][invalid-11])
                raw=json.dumps(data,ensure_ascii=False)
            if 6<=invalid<9 and part=="rules":
                data["modes"][1]["targets"]["templates"][1].update(
                    [{"agile":1},{"armorColor":"#FF99BA"},{"armorColor":"Z12345"}][invalid-6])
                raw=json.dumps(data,ensure_ascii=False)
            if 0<=invalid<6 and part=="rules":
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
    subprocess.run([java/"java.exe","-ea","-cp",cp,pkg+"CaptureCheck"],cwd=work,check=True)
    files=["CombinedCheck","PickingBaseline","WanderCheck","CandidateCheck","DogModesCheck","EffectsCheck","BellCheck"]
    subprocess.run([java/"javac.exe","-proc:none","-encoding","UTF-8","-cp",cp,"-d",tmp,
                    *(here/(f+".java") for f in files)],cwd=tmp,check=True)
    for check in ["rc40","rc43","rc47","rc8","rc14","CombinedCheck","WanderCheck","CandidateCheck","EffectsCheck","BellCheck"]:
        folder=work/check
        (folder/"packs").mkdir(parents=True)
        for p in packs:
            shutil.copyfile(p,folder/"packs"/p.name)
        shutil.copyfile(target,folder/"town.zip")
        if check=="CombinedCheck":
            shutil.copyfile(last,folder/"previous.zip")
            build(folder/"bad.zip",18)
        if check in ("CombinedCheck","BellCheck","WanderCheck"):
            shutil.copyfile(previous if check=="BellCheck" else target,folder/"packs/doghunt.zip")
        if check=="EffectsCheck":
            shutil.copyfile(legacy,folder/"legacy.zip")
            for i in range(25):
                build(folder/f"bad{i}.zip",i)
        main="CandidateCheck" if check=="EffectsCheck" else check
        runtime=cp
        if check=="CandidateCheck":
            shutil.copyfile(prior,folder/"prior.zip")
        if check=="rc14":
            shutil.copyfile(last,folder/"legacy.zip")
            runtime=os.pathsep.join([str(rc14),tmp,str(classes),*deps])
            main="CandidateCheck"
        if check=="rc8":
            shutil.copyfile(previous,folder/"legacy.zip")
            runtime=os.pathsep.join([str(rc8),tmp,str(classes),*deps])
            main="CandidateCheck"
        if check=="rc47":
            shutil.copyfile(prior,folder/"legacy.zip")
            runtime=os.pathsep.join([str(recent),tmp,str(classes),*deps])
            main="CandidateCheck"
        if check in ("rc40","rc43"):
            shutil.copyfile(legacy,folder/"legacy.zip")
            runtime=os.pathsep.join([str(old if check=="rc40" else prev),tmp,str(classes),*deps])
            main="CandidateCheck"
        subprocess.run([java/"java.exe","-Dstdout.encoding=UTF-8","-Ddoghunt.faster=true","-ea","-cp",runtime,pkg+main,
                        check,sha,"1.4.0"],cwd=folder,check=True)
    if dest.exists():
        verify(dest/target.name,sha)
        if (dest/"SHA256SUMS.txt").read_text("utf8").strip()!=sha+"  doghunt.zip":
            raise ValueError("manifest mismatch")
    elif "--write" in sys.argv[2:]:
        dest.mkdir(parents=True,exist_ok=False)
        shutil.copyfile(target,dest/target.name)
        verify(dest/target.name,sha)
        (dest/"SHA256SUMS.txt").write_text(sha+"  doghunt.zip\n","utf8")
