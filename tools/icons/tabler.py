"""
Writes the Tabler part of 蓮寶's icon set into LotusIcons.kt, between the
"BEGIN TABLER" and "END TABLER" lines, from the SVGs kept in tools/icons/tabler/
(Tabler Icons 3.19.0, MIT, https://tabler.io/icons; see tabler/LICENSE).

    python3 -I tools/icons/tabler.py

Outline icons become strokes (the set's 2px, round ends); filled ones become fills.
Each SVG element (path, circle, rect, line, polyline, polygon, ellipse) is turned
into path data, so the Kotlin side needs only one builder.
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(HERE))
TARGET = os.path.join(ROOT, "app/src/main/java/org/foyue/lotus/ui/components/LotusIcons.kt")

# Kotlin name -> (style, Tabler file). Directional ones flip in right-to-left layouts.
ICONS = [
    ("Close", "outline", "x"),
    ("ListLines", "outline", "list"),
    ("Ripple", "outline", "ripple"),
    ("Check", "outline", "check"),
    ("Search", "outline", "search"),
    ("World", "outline", "world"),
    ("Pencil", "outline", "pencil"),
    ("FilePencil", "outline", "file-pencil"),
    ("FileText", "outline", "file-text"),
    ("Photo", "outline", "photo"),
    ("Camera", "outline", "camera"),
    ("ArrowLeft", "outline", "arrow-left"),
    ("ArrowUp", "outline", "arrow-up"),
    ("ChevronLeft", "outline", "chevron-left"),
    ("ChevronRight", "outline", "chevron-right"),
    ("ChevronDown", "outline", "chevron-down"),
    ("Undo", "outline", "arrow-back-up"),
    ("Reply", "outline", "corner-up-left"),
    ("ExternalLink", "outline", "external-link"),
    ("Bell", "outline", "bell"),
    ("Copy", "outline", "copy"),
    ("CircleCheck", "outline", "circle-check"),
    ("CircleCheckFilled", "filled", "circle-check"),
    ("Repeat", "outline", "repeat"),
    ("Plus", "outline", "plus"),
    ("Minus", "outline", "minus"),
    ("Hash", "outline", "hash"),
    ("Tag", "outline", "tag"),
    ("StopFilled", "filled", "player-stop"),
    ("Share", "outline", "share"),
    ("Settings", "outline", "settings"),
    ("Adjustments", "outline", "adjustments-horizontal"),
    ("Clock", "outline", "clock"),
    ("History", "outline", "history"),
    ("DotsVertical", "outline", "dots-vertical"),
    ("Menu", "outline", "menu"),
    ("Calendar", "outline", "calendar"),
    ("CalendarMonth", "outline", "calendar-month"),
    ("CalendarEvent", "outline", "calendar-event"),
    ("CalendarDue", "outline", "calendar-due"),
    ("CalendarSearch", "outline", "calendar-search"),
    ("Typography", "outline", "typography"),
    ("SelectAll", "outline", "select-all"),
    ("Refresh", "outline", "refresh"),
    ("User", "outline", "user"),
    ("Info", "outline", "info-circle"),
    ("Alert", "outline", "alert-circle"),
    ("Ban", "outline", "ban"),
    ("Messages", "outline", "messages"),
    ("MessageCircle", "outline", "message-circle"),
    ("Compose", "outline", "edit"),
    ("Quote", "outline", "quote"),
    ("Download", "outline", "download"),
    ("ClipboardList", "outline", "clipboard-list"),
    ("Notes", "outline", "notes"),
    ("Volume", "outline", "volume"),
    ("Highlight", "outline", "highlight"),
    ("Bookmark", "outline", "bookmark"),
    ("Lock", "outline", "lock"),
    ("Notebook", "outline", "notebook"),
    ("MoodSmile", "outline", "mood-smile"),
    ("Trash", "outline", "trash"),
    ("Microphone", "outline", "microphone"),
]
MIRRORED = {"ArrowLeft", "ChevronLeft", "ChevronRight", "Undo", "Reply", "ExternalLink", "Notes"}


def num(v):
    f = float(v)
    return str(int(f)) if f == int(f) else ("%g" % f)


def element_path(e):
    tag = e.tag.split("}")[-1]
    a = e.attrib
    if a.get("stroke") == "none" and a.get("fill") == "none":
        return None  # Tabler's invisible 24x24 frame
    if tag == "path":
        return a["d"].strip()
    if tag == "circle":
        cx, cy, r = (float(a[k]) for k in ("cx", "cy", "r"))
        return f"M{num(cx - r)} {num(cy)}a{num(r)} {num(r)} 0 1 0 {num(2 * r)} 0a{num(r)} {num(r)} 0 1 0 {num(-2 * r)} 0"
    if tag == "ellipse":
        cx, cy, rx, ry = (float(a[k]) for k in ("cx", "cy", "rx", "ry"))
        return f"M{num(cx - rx)} {num(cy)}a{num(rx)} {num(ry)} 0 1 0 {num(2 * rx)} 0a{num(rx)} {num(ry)} 0 1 0 {num(-2 * rx)} 0"
    if tag == "line":
        return f"M{num(a['x1'])} {num(a['y1'])}L{num(a['x2'])} {num(a['y2'])}"
    if tag in ("polyline", "polygon"):
        pts = re.findall(r"-?[\d.]+", a["points"])
        pairs = [f"{num(pts[i])} {num(pts[i + 1])}" for i in range(0, len(pts), 2)]
        return "M" + "L".join(pairs) + ("z" if tag == "polygon" else "")
    if tag == "rect":
        x, y, w, h = (float(a.get(k, 0)) for k in ("x", "y", "width", "height"))
        rx = float(a.get("rx", a.get("ry", 0)))
        ry = float(a.get("ry", rx))
        if rx == 0:
            return f"M{num(x)} {num(y)}h{num(w)}v{num(h)}h{num(-w)}z"
        return (
            f"M{num(x + rx)} {num(y)}h{num(w - 2 * rx)}a{num(rx)} {num(ry)} 0 0 1 {num(rx)} {num(ry)}"
            f"v{num(h - 2 * ry)}a{num(rx)} {num(ry)} 0 0 1 {num(-rx)} {num(ry)}h{num(-(w - 2 * rx))}"
            f"a{num(rx)} {num(ry)} 0 0 1 {num(-rx)} {num(-ry)}v{num(-(h - 2 * ry))}a{num(rx)} {num(ry)} 0 0 1 {num(rx)} {num(-ry)}z"
        )
    raise ValueError("unsupported element " + tag)


def paths(style, name):
    root = ET.parse(os.path.join(HERE, "tabler", style, name + ".svg")).getroot()
    out = [p for p in (element_path(e) for e in root.iter() if e is not root) if p]
    if not out:
        raise ValueError("no paths in " + name)
    return out


def kotlin():
    lines = []
    for kname, style, file in ICONS:
        ps = ", ".join('"' + p + '"' for p in paths(style, file))
        mirror = ", mirrored = true" if kname in MIRRORED else ""
        if style == "filled":
            lines.append(f'    val {kname}: ImageVector by lazy {{ icon("{kname}", emptyList(), fills = listOf({ps}){mirror}) }}')
        else:
            lines.append(f'    val {kname}: ImageVector by lazy {{ icon("{kname}", listOf({ps}){mirror}) }}')
    return "\n".join(lines)


def main():
    src = open(TARGET, encoding="utf-8").read()
    begin = "    // BEGIN TABLER: generated by tools/icons/tabler.py, do not edit by hand.\n"
    end = "    // END TABLER\n"
    if begin not in src or end not in src:
        sys.exit("LotusIcons.kt has no BEGIN/END TABLER block")
    head, rest = src.split(begin, 1)
    _, tail = rest.split(end, 1)
    # Made first: a missing SVG must fail before the file is opened for writing, not leave it empty.
    written = head + begin + kotlin() + "\n" + end + tail
    open(TARGET, "w", encoding="utf-8").write(written)
    print(f"wrote {len(ICONS)} Tabler icons into {os.path.relpath(TARGET, ROOT)}")


if __name__ == "__main__":
    main()
