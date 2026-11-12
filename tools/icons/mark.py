"""
蓮寶's mark: the child itself in one hand of ink, a round head with its one curl of hair, rising out of a lotus
of two petals (蓮花化生). Written with the icons' pen (`pen.py`), so it is the same line as every icon in the app.

    python3 -I tools/icons/mark.py           # writes every place the mark stands
    python3 -I tools/icons/mark.py --sheet out.svg

It writes the themed (one-colour) launcher icon and the notification mark in `res/drawable`, the website's
favicon and the mark in each page's bar, and `mark.path` beside this file, which `tools/art/Mark.java` draws
into the website's small PNGs. The app's own icon is the child in colour, drawn by its painter
(`tools/art/launcher.sh`).
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)  # run with -I, which leaves the script's own folder out
import pen  # noqa: E402

ROOT = os.path.normpath(os.path.join(HERE, "..", ".."))
RES = os.path.join(ROOT, "app", "src", "main", "res", "drawable")
SITE = os.path.join(ROOT, "site")

HEAD_Y, HEAD_R = 9.0, 3.5
HEAD = f"M12 {HEAD_Y}m-{HEAD_R} 0a{HEAD_R} {HEAD_R} 0 1 0 {2 * HEAD_R} 0a{HEAD_R} {HEAD_R} 0 1 0 -{2 * HEAD_R} 0"
# The one curl of hair, from the crown up and over to the left, as on 蓮寶.
TUFT = f"M12.4 {HEAD_Y - HEAD_R + .05}c.2-1.3-.6-2.3-1.8-2.4"
# The flower: from beside the chin out to the left petal's tip, round the foot, to the right tip and in again.
CUP = "M10.3 15.4c-1.3-2.1-3.6-3.4-6.5-3.5c.5 4.7 3.9 7.9 8.4 7.9s7.9-3.2 8.4-7.9c-2.9.1-5.2 1.4-6.5 3.5"


def path():
    return pen.outline(HEAD) + pen.outline(TUFT, weight=.95) + pen.outline(CUP)


def bounds(d):
    nums = [float(v) for v in re.findall(r"-?\d*\.?\d+", d)]
    xs, ys = nums[0::2], nums[1::2]
    return min(xs), min(ys), max(xs), max(ys)


def vector(d, comment, size_dp, scale, offset):
    group_open = (
        f'    <group android:scaleX="{scale}" android:scaleY="{scale}" android:translateX="{offset}" android:translateY="{offset}">\n'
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
        + f'        <path android:fillColor="#FFFFFFFF" android:pathData="{d}" />\n'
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
    # Themed launcher icons: the 24-unit mark in the 66dp the launcher is sure to show, as the old lotus stood.
    write(os.path.join(RES, "ic_launcher_monochrome.xml"), vector(d, "蓮寶's mark for themed icons; the launcher colours it.", 108, 2.8, 20.4))
    write(os.path.join(RES, "ic_stat_lotus.xml"), vector(d, "蓮寶's mark for the status bar.", 24, 1, 0))
    write(
        os.path.join(SITE, "assets", "favicon.svg"),
        '<svg xmlns="http://www.w3.org/2000/svg" viewBox="2 1.4 20.4 20.4">\n'
        "  <!-- 蓮寶's mark, written by tools/icons/mark.py. -->\n"
        "  <style>path{fill:#B5523B}@media (prefers-color-scheme:dark){path{fill:#E08C74}}</style>\n"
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
