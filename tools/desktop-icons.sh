#!/bin/sh
# Renders the Android launcher icon into desktopApp/icons: sponka.svg, PNGs at 16-512 px and sponka.ico.
# Needs python3 and ImageMagick with librsvg. macOS later: iconutil -c icns on a sponka.iconset made from the PNGs.
set -e
cd "$(dirname "$0")/.."
OUT=desktopApp/icons
mkdir -p "$OUT"
python3 - shared/src/androidMain/res/drawable/ic_launcher_foreground.xml "$OUT/sponka.svg" <<'PY'
import sys, xml.etree.ElementTree as ET
A = '{http://schemas.android.com/apk/res/android}'
root = ET.parse(sys.argv[1]).getroot()
size = float(root.get(A + 'viewportWidth'))
# Adaptive icons draw on 108 dp and show the middle 72; that middle becomes the tile.
crop = size * 18 / 108
view = size - 2 * crop

def walk(el):
    out = []
    for c in el:
        tag = c.tag
        if tag == 'group':
            px, py = float(c.get(A + 'pivotX', 0)), float(c.get(A + 'pivotY', 0))
            sx, sy = c.get(A + 'scaleX', '1'), c.get(A + 'scaleY', '1')
            tx, ty = c.get(A + 'translateX', '0'), c.get(A + 'translateY', '0')
            t = f'translate({tx} {ty}) translate({px} {py}) scale({sx} {sy}) translate({-px} {-py})'
            out.append(f'<g transform="{t}">' + ''.join(walk(c)) + '</g>')
        elif tag == 'path':
            rule = 'evenodd' if c.get(A + 'fillType') == 'evenOdd' else 'nonzero'
            out.append(f'<path fill="{c.get(A + "fillColor", "#000000")}" fill-rule="{rule}" d="{c.get(A + "pathData")}"/>')
    return out

svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{crop} {crop} {view} {view}">'
       f'<rect x="{crop}" y="{crop}" width="{view}" height="{view}" rx="{view * 0.22}" fill="#FFFFFF"/>'
       + ''.join(walk(root)) + '</svg>')
open(sys.argv[2], 'w').write(svg)
PY
for s in 16 24 32 48 64 128 256 512; do
    magick -background none -density 300 "$OUT/sponka.svg" -resize ${s}x$s "$OUT/sponka-$s.png"
done
magick "$OUT/sponka-16.png" "$OUT/sponka-24.png" "$OUT/sponka-32.png" "$OUT/sponka-48.png" "$OUT/sponka-64.png" "$OUT/sponka-128.png" "$OUT/sponka-256.png" "$OUT/sponka.ico"
