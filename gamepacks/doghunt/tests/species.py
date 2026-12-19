"""Offline design checks only. This file is never shipped inside a game pack."""
import json
import sys
from pathlib import Path
from zipfile import ZipFile

src=Path(__file__).resolve().parent.parent/"src"
read=lambda key:json.loads((src/(key+".json")).read_text("utf8"))
assert read("manifest")["name"]==read("views")["title"]=="疯狂抓捕"
rules=read("rules")
labels={"NChacker汪":"NChacker","萧沄喵":"萧沄","茂茂狐":"茂茂"}
types=["普通","幼年","极速","黄金","彩虹","幸运","冰冻","炸弹","巨型"]
cats=["tabby","ragdoll","siamese","red","calico","jellie","white","all_black","persian"]
foxes=["red","snow","red","red","snow","red","snow","red","snow"]
fox_colors=[None,"FF99BA","00C8BE","FFD020","FF28DC","50DB38","99DAFF","E32A22","783CC5"]
assert len(set(fox_colors))==9
assert len(set(cats))==len(types)==len(foxes)
assert set(foxes)=={"red","snow"}
with ZipFile(sys.argv[1]) as mc:
    for color in cats:
        assert "data/minecraft/cat_variant/"+color+".json" in mc.namelist()
assert [m["id"] for m in rules["modes"]]==["classic","party","team","gold","solo"]
cases=0
for mode in rules["modes"]:
    templates=mode.get("targets",rules["targets"])["templates"]
    for label,base in labels.items():
        names=set()
        for t in templates:
            prefix,_,name=t["name"].rpartition(" ")
            assert name=="NChacker"
            index=types.index(prefix or "普通")
            if label=="茂茂狐":
                assert fox_colors[index]==t.get("armorColor")
            display=(prefix+" " if prefix else "")+base
            assert display not in names and len(display)<=16
            names.add(display)
            cases+=1
        if mode["id"]=="party":
            assert len(names)==9 and base in names and "黄金 "+base in names
assert cases==66
print("Design checks: 15 mode/species pairs, 66 names, 9 distinct vanilla cat variants")
