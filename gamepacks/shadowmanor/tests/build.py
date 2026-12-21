"""Build the four-file pack locally. Never include private maps or overwrite a release."""
from pathlib import Path
from hashlib import sha256
import json
import sys
import zipfile

base = Path(__file__).resolve().parents[1]
files = sorted((base/'src').glob('*.json'))
assert [p.name for p in files] == ['arena.json','manifest.json','rules.json','views.json']
content = {p.name:p.read_text(encoding='utf-8').encode('utf-8') for p in files}
manifest = json.loads(content['manifest.json'])
if (manifest['id'],manifest['version']) != ('shadowmanor','1.2.0'):
    raise ValueError('请核对版本')
out = Path(sys.argv[1])
with zipfile.ZipFile(out,'x') as z:
    for name,data in content.items():
        z.writestr(zipfile.ZipInfo(name),data)
with zipfile.ZipFile(out) as z:
    assert z.testzip() is None and len(z.namelist()) == 4
    assert all(z.read(name) == data for name,data in content.items())
print(sha256(out.read_bytes()).hexdigest())
