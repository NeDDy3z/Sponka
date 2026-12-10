# Play and F-Droid allow 500 characters: keep whole lines up to that, or cut the first line.
import sys

src, dst = sys.argv[1], sys.argv[2]
text = open(src, encoding="utf-8").read()
out = ""
for line in text.splitlines(keepends=True):
    if len(out) + len(line) > 500:
        break
    out += line
if not out.strip():
    out = text[:497] + "..."
open(dst, "w", encoding="utf-8").write(out)
if out != text:
    print(f"::warning::Release notes cut to 500 characters for {dst}")
