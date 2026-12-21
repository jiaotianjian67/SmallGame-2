"""Check the pinned experimental #116 artifact, without touching the server."""
from hashlib import sha256
from pathlib import Path
import os
import subprocess
import sys
import tempfile

here = Path(__file__).resolve().parent
jar = Path(sys.argv[1]).resolve()
digest = sha256(jar.read_bytes()).hexdigest()
enclosure = digest == "c565e404b3fe5f8e74f261265a8f96be4e3fc4d07f75ac459580c163977360df"
fixed = enclosure or digest == "db680deba152161a92be905d02e1504519b6b35b3c58fc9b55d721e390b3eb16"
capture = fixed or digest == '98973f88a8b54c8af947c329cf55449ab341cbae5316ee861bf4c85bd739c0e8'
if not capture and digest != "df802bc3911dfd2bd055e8a8fcdcab6005c0c4cc3ad3720e7afa92299701f445":
    raise ValueError("unexpected #116 artifact")
bin_dir = Path(os.environ["APPDATA"]) / ".minecraft/runtime/java-runtime-epsilon/bin"
with tempfile.TemporaryDirectory(dir=here) as tmp:
    tests = ["TownCheck"]
    builtins = ["EnclosedLayoutCheck"]
    if capture:
        tests += ["HuntCheck", "SeasonCheck"]
        builtins.append("CaptureCheck")
    if fixed:
        tests.append("RefillCheck")
    subprocess.run([bin_dir/"javac.exe", "-encoding", "UTF-8", "-proc:none", "-cp", jar,
                    "-d", tmp, *(here/(name+".java") for name in tests)], cwd=tmp, check=True)
    # The newer enclosure artifact ships EnclosedPackCheck instead (see enclosure.py).
    for name in ([] if enclosure else builtins) + tests:
        subprocess.run([bin_dir/"java.exe", "-ea", "-cp", str(jar)+os.pathsep+tmp,
                        "io.github.jiaotianjian67.smallgame."+name, "fixed" if fixed else "baseline"],
                       cwd=tmp, check=True)
