"""Read-only comparison of the same snippets, including rerun hints. Requires tiktoken."""
from collections import Counter
from pathlib import Path
from subprocess import check_output
from uuid import uuid4
import os
import re
import tiktoken

os.chdir(Path(__file__).resolve().parents[1])
if not __debug__:
    raise RuntimeError("Run without -O to retain source equality checks")
enc = tiktoken.get_encoding("o200k_base")
print("tiktoken", tiktoken.__version__, enc.name, "LF; one response per command")


def run(*args):
    return check_output(args, text=True, encoding="utf-8").rstrip("\n")


def tokens(s):
    return len(enc.encode_ordinary(s))


def report(label, before, after):
    print(f"{label} {before} -> {after} saved {before-after} ({(before-after)*100/before:.2f}%)")


# Verify every filename, line number and literal text before counting either response.
def expand(s):
    rows = []
    prefix = None
    for line in s.splitlines():
        if re.match(r"^\d+:", line):
            assert prefix
            rows.append(prefix + ":" + line)
        else:
            tree, path = line.split("/", 1)
            prefix = f"src/{tree}/java/io/github/jiaotianjian67/smallgame/{path}"
    return Counter(rows)


totals = [0, 0]
for term in ("OpeningCamera", "hovering", "SmallGame.watching", "Game"):
    before = run("rg", "--no-config", "--sort", "path", "--path-separator", "\\", "-n", "-F", "-g", "*.java", "--", term, "src")
    after = run("node", "scripts/Context.mjs", "refs", term, "--full")
    assert Counter(row.split(":", 1)[0].replace("\\", "/") + ":" + row.split(":", 1)[1]
                   for row in before.splitlines()) == expand(after), term
    report(term, tokens(before), tokens(after))
    totals[0] += tokens(before)
    totals[1] += tokens(after)
    if term == "SmallGame.watching":
        report("specific-only", *totals)
        specific = totals.copy()
report("all-refs", *totals)

# V1 read: number each source line, deduplicate exact ranges only.
task = "measure-" + uuid4().hex
read_totals = [0, 0]
for name, ranges in [("OpeningCamera", [(25, 84), (60, 106), (90, 131)]),
                     ("SmallGame", [(813, 850), (832, 877)])]:
    source, = Path("src/main/java").rglob(name + ".java")
    lines = source.read_text(encoding="utf-8").splitlines()
    seen = {}
    for a, b in ranges:
        expected = {n: lines[n - 1] for n in range(a, min(b, len(lines)) + 1)}
        before = "\n".join(f"{n} {s}" for n, s in expected.items())
        after = run("node", "scripts/Context.mjs", "read", name, f"{a}-{b}", task)
        for line in after.splitlines():
            if re.match(r"^\d+ ", line):
                n, value = line.split(" ", 1)
                seen[int(n)] = value
        assert all(seen[n] == s for n, s in expected.items())
        read_totals[0] += tokens(before)
        read_totals[1] += tokens(after)
report("overlapping-reads", *read_totals)
report("specific-plus-reads", specific[0]+read_totals[0], specific[1]+read_totals[1])
report("combined", totals[0]+read_totals[0], totals[1]+read_totals[1])
