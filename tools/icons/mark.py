"""
蓮寶's mark: the child itself, written by hand with a brush (毛筆) — a round head in one turn of the brush (圓相)
that runs dry as it closes and its one curl of hair, rising out of a lotus of two petals (蓮花化生). No face is
drawn: the head is the ring alone. The strokes press and lift and wander a little off true, as a hand's do
(`brush.py`). Its one colour is 敦煌石青, on white.

    python3 -I tools/icons/mark.py           # writes every place the mark stands
    python3 -I tools/icons/mark.py --sheet out.svg

It writes the app's icon (`ic_launcher_foreground`, the mark in 石青 over the white `icon_background`), the themed
(one-colour) launcher icon and the notification mark in `res/drawable`, the website's favicon and the mark in each
page's bar, and `mark.path` beside this file, which `tools/art/Mark.java` draws into the website's PNG icons.
"""
import math
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)  # run with -I, which leaves the script's own folder out
import brush  # noqa: E402

ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
RES = os.path.join(ROOT, "app", "src", "main", "res", "drawable")
SITE = os.path.join(ROOT, "site")


def _ring(cx, cy, r, a0, sweep, uneven, squash, steps=72):
    """A hand's circle: a little off round, begun at [a0] degrees and carried round [sweep] degrees."""
    pts = []
    for i in range(steps + 1):
        a = math.radians(a0 + sweep * i / steps)
        rr = r * (1 + uneven * math.sin(a * 2 + .7))
        pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a) * squash))
    return "M" + " L".join(f"{x:.3f} {y:.3f}" for x, y in pts)


def path():
    return "".join((
        # The head: begun under the curl, round over the top and down the left, pressed at the cheek, lifting on
        # the way up the right and running dry as it comes back.
        brush.stroke(_ring(12, 8.7, 3.55, -80, -350, .025, .97), 1.9,
                     [(0, .55), (.06, 1.0), (.3, .82), (.5, 1.05), (.75, .7), (.92, .5), (1, .15)], dry=(.72, 1.3), seed=3),
        # The curl: pressed at the crown, swept up and over to the left, and a flick back.
        brush.stroke("M12.0 6.0C12.6 4.5 12.1 3.0 10.8 2.8C10.0 2.7 9.5 3.15 9.65 3.7", 1.9,
                     [(0, .4), (.25, .95), (.55, .62), (.85, .3), (1, .08)], seed=5, wobble=.025),
        # The petals' outer edges, each come in to a point at its tip and pressed in the belly; the left stops
        # full at the foot, the right runs dry.
        brush.stroke("M3.4 11.8C3.7 16.8 7.3 19.9 11.9 20.1", 1.7,
                     [(0, .04), (.06, .5), (.18, .85), (.55, 1.08), (.86, .95), (.95, .8), (1, .5)], seed=7, start_cap=False),
        brush.stroke("M20.7 11.6C20.2 16.6 16.8 19.7 11.6 20.05", 1.7,
                     [(0, .04), (.06, .5), (.2, .8), (.55, 1.02), (.85, .85), (1, .35)], dry=(.76, 1.1), seed=11,
                     start_cap=False),
        # Their inner edges, from beside the chin out to the tips, lifting off a little past them.
        brush.stroke("M10.3 15.3C8.9 13.2 6.4 11.8 3.05 11.65", 1.35, [(0, .15), (.3, .85), (.75, .7), (1, .04)],
                     seed=13, wobble=.04, start_cap=False),
        brush.stroke("M13.8 15.2C15.2 13.2 17.6 11.7 21.05 11.45", 1.35, [(0, .15), (.3, .8), (.75, .65), (1, .04)],
                     seed=17, wobble=.04, start_cap=False),
    ))


# The app's icon: the mark at this many dp of the 108dp foreground, of which a launcher shows the middle 72.
ICON_MARK = 50.0
# 敦煌石青, the mark's one colour on white; lighter where the ground is dark (the site's dark --shiqing).
SHIQING = "#2F5E80"
SHIQING_DARK = "#8DB0C8"


def placed(d, side, share, offset=0.0):
    """scale, tx, ty that put the mark's bounds, its longer side [share] of [side], in the middle of that square."""
    x0, y0, x1, y1 = bounds(d)
    k = side * share / max(x1 - x0, y1 - y0)
    return k, offset + side / 2 - (x0 + x1) / 2 * k, offset + side / 2 - (y0 + y1) / 2 * k


def bounds(d):
    nums = [float(v) for v in re.findall(r"-?\d*\.?\d+", d)]
    xs, ys = nums[0::2], nums[1::2]
    return min(xs), min(ys), max(xs), max(ys)


def vector(d, comment, size_dp, scale, tx, ty=None, fill="#FFFFFFFF"):
    ty = tx if ty is None else ty
    group_open = (
        f'    <group android:scaleX="{scale:.4f}" android:scaleY="{scale:.4f}" android:translateX="{tx:.3f}" android:translateY="{ty:.3f}">\n'
        if scale != 1 else "    <group>\n"
    )
    return (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        f"<!-- {comment} Written by tools/icons/mark.py. -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        f'    android:width="{size_dp}dp"\n'
        f'    android:height="{size_dp}dp"\n'
        f'    android:viewportWidth="{size_dp}"\n'
        f'    android:viewportHeight="{size_dp}">\n'
        + group_open
        + f'        <path android:fillColor="{fill}" android:pathData="{d}" />\n'
        "    </group>\n"
        "</vector>\n"
    )


BRAND = re.compile(r'(<a class="brand" href="\./">\s*)<svg.*?</svg>', re.S)


def inline(d):
    return f'<svg viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="{d}"/></svg>'


def write(p, text):
    with open(p, "w", encoding="utf-8") as f:
        f.write(text)


def main():
    d = path()
    if len(sys.argv) > 2 and sys.argv[1] == "--sheet":
        cells = []
        for i, (bg, fg) in enumerate((("#ffffff", "#1f1f1f"), ("#121212", "#ededed"))):
            cells.append(f'<rect x="{i * 360}" width="360" height="360" fill="{bg}"/>')
            cells.append(f'<g transform="translate({i * 360 + 12} 12) scale(10)"><path d="{d}" fill="{fg}"/></g>')
            for j, s in enumerate((16, 24, 32, 48)):
                cells.append(f'<g transform="translate({i * 360 + 20 + j * 70} 290) scale({s / 24})"><path d="{d}" fill="{fg}"/></g>')
        write(sys.argv[2], '<svg xmlns="http://www.w3.org/2000/svg" width="720" height="360" viewBox="0 0 720 360">' + "".join(cells) + "</svg>")
        return
    write(os.path.join(HERE, "mark.path"), d + "\n")
    # The app's icon: the mark in 石青 on white (@color/icon_background).
    k, tx, ty = placed(d, 108, ICON_MARK / 108)
    write(os.path.join(RES, "ic_launcher_foreground.xml"),
          vector(d, "蓮寶's mark in 石青: the app's icon over the white @color/icon_background.", 108, k, tx, ty, "#FF" + SHIQING[1:]))
    # Themed launcher icons: the same mark in the same place; the launcher colours it.
    write(os.path.join(RES, "ic_launcher_monochrome.xml"), vector(d, "蓮寶's mark for themed icons; the launcher colours it.", 108, k, tx, ty))
    write(os.path.join(RES, "ic_stat_lotus.xml"), vector(d, "蓮寶's mark for the status bar.", 24, 1, 0))
    write(
        os.path.join(SITE, "assets", "favicon.svg"),
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="2 1.4 20.4 20.4">\n'
        "  <!-- 蓮寶's mark in 石青, written by tools/icons/mark.py. -->\n"
        f"  <style>path{{fill:{SHIQING}}}@media (prefers-color-scheme:dark){{path{{fill:{SHIQING_DARK}}}}}</style>\n"
        f'  <path d="{d}"/>\n'
        "</svg>\n",
    )
    pages = 0
    for name in sorted(os.listdir(SITE)):
        if not name.endswith(".html"):
            continue
        p = os.path.join(SITE, name)
        src = open(p, encoding="utf-8").read()
        out, n = BRAND.subn(lambda m: m.group(1) + inline(d), src)
        if n:
            write(p, out)
            pages += 1
    x0, y0, x1, y1 = bounds(d)
    print(f"mark written: {len(d)} chars, bounds {x0:.1f},{y0:.1f} – {x1:.1f},{y1:.1f}; {pages} pages")


if __name__ == "__main__":
    main()
