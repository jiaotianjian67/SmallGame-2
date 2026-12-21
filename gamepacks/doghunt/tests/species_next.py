"""Offline design and rc.14 rejection checks. Never writes to a server or release."""
import copy
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

here = Path(__file__).resolve().parent
core = Path(sys.argv[1]).resolve()
jar = core / "dist/0.3.0-rc.14/smallgame-0.3.0-rc.14.jar"
old = here.parent / "releases/1.3.0/candidate-01/doghunt.zip"
assert hashlib.sha256(jar.read_bytes()).hexdigest() == "049e8e28df5fc9a5af24896f6b02579c26aebad21537ebcf7c6875d9bb5a6af8"
assert hashlib.sha256(old.read_bytes()).hexdigest() == "530cb4f39a07d4ea896a61332149ef9dae3b4b6674eeddabbf43c8aa8f0d65a0"
with zipfile.ZipFile(old) as z:
    files = {k: z.read(k) for k in z.namelist()}
base = json.loads(files["rules.json"])
# Design only. Keys describe scoring types, values are native visual choices.
looks = {
    "normal": ("cod", "warm"), "baby": ("salmon", "temperate"),
    "fast": ("salmon", "cold"), "gold": ("tropical_fish", "warm"),
    "rainbow": ("tropical_fish", "temperate"), "lucky": ("pufferfish", "warm"),
    "ice": ("cod", "cold"), "bomb": ("pufferfish", "temperate"),
    "giant": ("salmon", "cold"),
}
fox = next(p for p in base["targetProfiles"]["choices"] if p["id"] == "fox")
assert set(looks) == {o["key"] for o in fox["looks"]}


def design(label, column):
    result = {}
    for look in fox["looks"]:
        key = look["key"]
        name = look["name"].replace("茂茂", label)
        color = look.get("color", "FFDD33" if column else None)
        result[key] = (name, looks[key][column], color, bool(color))
    return result


fish = design("老咸鱼", 0)
bird = design("涩口涩口", 1)
assert bird["normal"] == ("涩口涩口", "warm", "FFDD33", True)
assert fish["normal"][0] == "老咸鱼"
assert len({v[1] for v in fish.values()}) == 4
assert len({v[1] for v in bird.values()}) == 3
with zipfile.ZipFile(sys.argv[2]) as mc:
    for _, species, _, _ in fish.values():
        mc.getinfo(f"data/minecraft/loot_table/entities/{species}.json")
    for _, variant, _, _ in bird.values():
        mc.getinfo(f"data/minecraft/chicken_variant/{variant}.json")
assert len(base["modes"]) == 5
for mode in base["modes"]:
    settings = mode.get("targets", base["targets"])
    assert settings["pickPercent"] * 3 // 2 == 300 and settings["reachTenths"] == 40
    for t in settings["templates"]:
        key = t["key"]
        assert key in fish and key in bird
        if key == "normal":
            assert not t["baby"]

java = Path(os.environ["APPDATA"]) / ".minecraft/runtime/java-runtime-epsilon/bin"
deps = (core / ".local/server.cp").read_text().strip()
with tempfile.TemporaryDirectory(dir=here) as temp:
    root = Path(temp)
    (root / "packs").mkdir()
    (root / "packs/doghunt.zip").write_bytes(old.read_bytes())
    # Independent negative inputs use existing fields only.
    cases = ["cod", "chicken", "pick300"]
    for case in cases:
        rules = copy.deepcopy(base)
        if case == "pick300":
            rules["targets"]["pickPercent"] = 300
        else:
            rules["targetProfiles"]["choices"][0]["entity"] = "minecraft:" + case
        with zipfile.ZipFile(root / (case + ".zip"), "w") as z:
            for k, data in files.items():
                z.writestr(k, json.dumps(rules, ensure_ascii=False) if k == "rules.json" else data)
    cp = os.pathsep.join([str(jar), temp, deps])
    subprocess.run([java / "javac.exe", "-encoding", "UTF-8", "-cp", cp, "-d", temp,
                    here / "SpeciesBoundary.java"], cwd=root, check=True)
    subprocess.run([java / "java.exe", "-ea", "-cp", cp,
                    "io.github.jiaotianjian67.smallgame.SpeciesBoundary", *cases], cwd=root, check=True)
