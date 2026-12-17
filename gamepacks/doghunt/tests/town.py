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
capture = digest == '98973f88a8b54c8af947c329cf55449ab341cbae5316ee861bf4c85bd739c0e8'
if not capture and digest != "df802bc3911dfd2bd055e8a8fcdcab6005c0c4cc3ad3720e7afa92299701f445":
    raise ValueError("unexpected #116 artifact")
bin_dir = Path(os.environ["APPDATA"]) / ".minecraft/runtime/java-runtime-epsilon/bin"
with tempfile.TemporaryDirectory(dir=here) as tmp:
    subprocess.run([bin_dir/"javac.exe", "-proc:none", "-cp", jar, "-d", tmp,
                    here/"TownCheck.java"] + ([here/"HuntCheck.java", here/"SeasonCheck.java"] if capture else []), cwd=tmp, check=True)
    for name in ("EnclosedLayoutCheck", "TownCheck") + (("CaptureCheck","HuntCheck","SeasonCheck") if capture else ()):
        subprocess.run([bin_dir/"java.exe", "-ea", "-cp", str(jar)+os.pathsep+tmp,
                        "io.github.jiaotianjian67.smallgame."+name], cwd=tmp, check=True)
