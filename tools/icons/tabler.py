"""
Writes 蓮寶's icon set into LotusIcons.kt, between the "BEGIN INK" and "END INK" lines. Every line goes through one
pen (pen.py), so that the Tabler marks and our own are one hand:

- the Tabler part from the SVGs kept in tools/icons/tabler/ (Tabler Icons 3.19.0, MIT, https://tabler.io/icons; see tabler/LICENSE);
- our own (OWN below): the things a practitioner has to hand, in the same 24 grid.

    python3 -I tools/icons/tabler.py          # writes the Kotlin
    python3 -I tools/icons/tabler.py --sheet out.svg     # and a sheet of them all, to look at
    python3 -I tools/icons/tabler.py --web web/src/icons.ts   # the marks the web uses (WEB below), the same ink

Each SVG element (path, circle, rect, line, polyline, polygon, ellipse) is turned into path data first.
"""
import os
import re
import sys
import xml.etree.ElementTree as ET

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)  # -I leaves the script's own folder out
import pen  # noqa: E402

ROOT = os.path.dirname(os.path.dirname(HERE))
TARGET = os.path.join(ROOT, "app/src/main/java/org/foyue/lotus/ui/components/LotusIcons.kt")

# Kotlin name -> (style, Tabler file). Directional ones flip in right-to-left layouts.
ICONS = [
    ("Close", "outline", "x"),
    ("Ripple", "outline", "ripple"),
    ("Check", "outline", "check"),
    ("Search", "outline", "search"),
    ("World", "outline", "world"),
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
    ("Copy", "outline", "copy"),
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
    ("Typography", "outline", "typography"),
    ("SelectAll", "outline", "select-all"),
    ("Refresh", "outline", "refresh"),
    ("User", "outline", "user"),
    ("Info", "outline", "info-circle"),
    ("Alert", "outline", "alert-circle"),
    ("Ban", "outline", "ban"),
    ("Messages", "outline", "messages"),
    ("MessageCircle", "outline", "message-circle"),
    ("Quote", "outline", "quote"),
    ("Download", "outline", "download"),
    ("ClipboardList", "outline", "clipboard-list"),
    ("Notes", "outline", "notes"),
    ("Volume", "outline", "volume"),
    ("Bookmark", "outline", "bookmark"),
    ("Lock", "outline", "lock"),
    ("Eye", "outline", "eye"),
    ("EyeOff", "outline", "eye-off"),
    ("Notebook", "outline", "notebook"),
    ("MoodSmile", "outline", "mood-smile"),
    ("Trash", "outline", "trash"),
    ("Microphone", "outline", "microphone"),
]
MIRRORED = {"ArrowLeft", "ChevronLeft", "ChevronRight", "Undo", "Reply", "ExternalLink", "Notes"}

# A long closed line is left a little open, near this point (氣口); small rings and busy marks stay whole.
UP_RIGHT = (18.4, 5.6)
DOWN_RIGHT = (20, 20)
GAPS = {
    "Search": (15, 15), "Copy": DOWN_RIGHT, "Calendar": DOWN_RIGHT, "CalendarMonth": DOWN_RIGHT, "CalendarEvent": DOWN_RIGHT,
    "Camera": DOWN_RIGHT, "Clock": UP_RIGHT, "Info": UP_RIGHT, "Alert": UP_RIGHT, "Ban": UP_RIGHT, "MoodSmile": UP_RIGHT,
    "Notes": DOWN_RIGHT, "Bookmark": (18, 19), "Tag": (3, 10),
}

# ── Our own ──────────────────────────────────────────────────────────────────────
BUBBLE = "M8.63 17.95A9 7.5 0 1 0 4.63 15.3Q4.9 18.5 3.5 20.5Q6.6 20.3 8.63 17.95Z"
EAR_L = "M4 15a2 2 0 0 1 2 -2h1a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-1a2 2 0 0 1 -2 -2z"
EAR_R = "M15 15a2 2 0 0 1 2 -2h1a2 2 0 0 1 2 2v3a2 2 0 0 1 -2 2h-1a2 2 0 0 1 -2 -2z"
BAND = "M4 15v-3a8 8 0 0 1 16 0v3"
# 手帳's page: a leaf with one corner turned, room on it for today's day.
PAGE = "M6.2 3.2h8.9l4.7 4.7v11.3a1.6 1.6 0 0 1 -1.6 1.6h-12a1.6 1.6 0 0 1 -1.6 -1.6v-14.4a1.6 1.6 0 0 1 1.6 -1.6z"
FOLD = "M15 3.4v3.1a1.4 1.4 0 0 0 1.4 1.4h3.2"
# 線裝經冊: as the books on the shelf, a cover, its spine and the title's slip. Its stitches are too fine for 24dp.
COVER = "M6.3 3.3h11.9a1.6 1.6 0 0 1 1.6 1.6v14.2a1.6 1.6 0 0 1 -1.6 1.6h-11.9a1.6 1.6 0 0 1 -1.6 -1.6v-14.2a1.6 1.6 0 0 1 1.6 -1.6z"
SPINE = "M8.5 3.5v17"
SLIP = "M12.2 6.6h3.6v7h-3.6z"
TASSEL = "M12 18.3v2.7"
RING = "M20.8 12a8.8 8.8 0 1 1 -17.6 0a8.8 8.8 0 1 1 17.6 0z"
TICK = "M8.6 12.2l2.5 2.5l4.5 -4.7"
LOTUS_LINE = "M12 19c-4.2 0-7.6-3.1-8.2-8.2c3.1 .2 5.6 1.6 7 3.9c-1.2-3.5-.6-7.4 1.2-9.7c1.8 2.3 2.4 6.2 1.2 9.7c1.4-2.3 3.9-3.7 7-3.9c-.6 5.1-4 8.2-8.2 8.2z"
# 毛筆: a handle, the ferrule, and a tip loaded with ink.
BRUSH = ["M20.2 3.8L11 13", ("M8.9 11.9l3.2 3.2", .86)]
BRUSH_TIP = "M9.9 12.9c-2.1 -.1 -3.6 1.1 -4 3.1c-.3 1.6 -1 2.8 -2.4 3.6c3 .6 6 -.4 7.1 -2.4c.8 -1.5 .6 -3.1 -.7 -4.3z"
NOTE_TIP = "M13.6 9.4c-1.5 -.1 -2.5 .8 -2.8 2.1c-.2 1 -.6 1.8 -1.5 2.3c2 .4 4 -.3 4.7 -1.6c.5 -1 .4 -2 -.4 -2.8z"
NOTE = ["M12.2 3.4h-6.2a1.6 1.6 0 0 0 -1.6 1.6v14.4a1.6 1.6 0 0 0 1.6 1.6h12a1.6 1.6 0 0 0 1.6 -1.6v-6.4", "M20.7 3.3L14.2 9.8"]
BELL = "M7.2 9.4c0 -3 2 -5.2 4.8 -5.2s4.8 2.2 4.8 5.2v5.2c0 2 .8 3.4 2.6 4.2h-14.8c1.8 -.8 2.6 -2.2 2.6 -4.2z"


def bead_circles(bead, guru):
    import math
    out = []
    for k in range(1, 12):
        a = math.radians(90 + 30 * k)
        out.append(pen.circle(12 + 6.6 * math.cos(a), 9.6 + 6.6 * math.sin(a), bead))
    out.append(pen.circle(12, 16.2, guru))
    return out


# name -> lines; a line is its path, or (path, weight), or (path, weight, gap). "solid" adds shapes already filled.
OWN = {
    "Headphones": dict(lines=[BAND, (EAR_L, .95), (EAR_R, .95)]),
    "PlayFilled": dict(lines=[], solid=["M6 4v16a1 1 0 0 0 1.524 .852l13 -8a1 1 0 0 0 0 -1.704l-13 -8a1 1 0 0 0 -1.524 .852z"]),
    "PauseFilled": dict(lines=[], solid=["M9 4h-2a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h2a2 2 0 0 0 2 -2v-12a2 2 0 0 0 -2 -2z", "M17 4h-2a2 2 0 0 0 -2 2v12a2 2 0 0 0 2 2h2a2 2 0 0 0 2 -2v-12a2 2 0 0 0 -2 -2z"]),
    "SkipBack": dict(lines=["M20 5v14l-12 -7z", "M4 5l0 14"]),
    "SkipForward": dict(lines=["M4 5v14l12 -7z", "M20 5l0 14"]),
    "Sleep": dict(lines=["M4 12h6l-6 8h6", "M14 4h6l-6 8h6"]),
    # A look to choose: a round fan (團扇) on its handle, as a painting is mounted.
    "Fan": dict(lines=[("M12 2.8a7 7 0 1 1 0 14a7 7 0 1 1 0 -14z", 1, UP_RIGHT), ("M12 16.8v4.6", .9), ("M8.6 9.8c1.6 -1.9 5.2 -1.9 6.8 0", .8)]),
    # What a record holds: its recordings as lines, the one playing marked.
    "Playlist": dict(lines=["M4 6h16", "M4 12h9", "M4 18h9", ("M16 13v6l5 -3z", .9)]),
    "Moon": dict(lines=[("M12 3c.132 0 .263 0 .393 0a7.5 7.5 0 0 0 7.92 12.446a9 9 0 1 1 -8.313 -12.454z", 1, (20, 16))]),
    "Lotus": dict(lines=[LOTUS_LINE]),
    "Chat": dict(lines=[(BUBBLE, 1, (16.6, 18.6))]),
    "ChatSelected": dict(lines=[BUBBLE], solid=[BUBBLE]),
    "Mala": dict(lines=[TASSEL], solid=bead_circles(1.3, 1.8)),
    "Bowl": dict(lines=[("M3.5 9.5h17a8.5 8.5 0 0 1 -17 0z", 1, (20.5, 9.5)), "M9.5 20.5h5"]),
    "Book": dict(lines=[(COVER, 1, DOWN_RIGHT), (SPINE, .85), (SLIP, .72)]),
    # A bookmark kept: the same ribbon, filled in.
    "BookmarkFilled": dict(lines=["M18 7v14l-6 -4l-6 4v-14a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4z"], solid=["M18 7v14l-6 -4l-6 4v-14a4 4 0 0 1 4 -4h4a4 4 0 0 1 4 4z"]),
    "BookDownload": dict(lines=[(COVER, 1, DOWN_RIGHT), (SPINE, .85), ("M14.2 7.2v8.2", .9), ("M11.6 12.9l2.6 2.6l2.6 -2.6", .9)]),
    "BookUpload": dict(lines=[(COVER, 1, DOWN_RIGHT), (SPINE, .85), ("M14.2 15.5v-8.2", .9), ("M11.6 10l2.6 -2.6l2.6 2.6", .9)]),
    "ViewWeek": dict(lines=[("M3 8.5h18v7h-18z", 1, DOWN_RIGHT), ("M9 8.5v7", .86), ("M15 8.5v7", .86)]),
    "ViewDay": dict(lines=[("M3 4h18v16h-18z", 1, DOWN_RIGHT), ("M3 9.33h18", .86)]),
    "ViewMonth": dict(lines=[("M3 4h18v16h-18z", 1, DOWN_RIGHT), ("M3 9.33h18", .86), ("M3 14.67h18", .86), ("M9 4v16", .86), ("M15 4v16", .86)]),
    "CalendarPage": dict(lines=[("M4 7a2 2 0 0 1 2-2h12a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2h-12a2 2 0 0 1-2-2v-12z", 1, DOWN_RIGHT), "M16 3v4", "M8 3v4", ("M4 9h16", .86)]),
    "Practice": dict(lines=[(RING, 1, UP_RIGHT), TICK]),
    "CircleCheck": dict(lines=[(RING, 1, UP_RIGHT), TICK]),
    "Vibrate": dict(lines=["M4 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-8a1 1 0 0 1-1-1v-14a1 1 0 0 1 1-1", ("M7 5h2", .8), "M8 17v.01", "M21 6l-2 3l2 3l-2 3l2 3"]),
    "VibrateOff": dict(lines=["M4 4h8a1 1 0 0 1 1 1v14a1 1 0 0 1-1 1h-8a1 1 0 0 1-1-1v-14a1 1 0 0 1 1-1", ("M7 5h2", .8), "M8 17v.01"]),
    "VolumeOff": dict(lines=["M6 15h-2a1 1 0 0 1 -1 -1v-4a1 1 0 0 1 1 -1h2l3.5 -4.5a.8 .8 0 0 1 1.5 .5v14a.8 .8 0 0 1 -1.5 .5l-3.5 -4.5"]),
    "Pencil": dict(lines=BRUSH, solid=[BRUSH_TIP]),
    "FilePencil": dict(lines=NOTE, solid=[NOTE_TIP]),
    "Compose": dict(lines=NOTE, solid=[NOTE_TIP]),
    "Highlight": dict(lines=["M20 3.4L12.6 10.8", ("M11.2 9.6l2.6 2.6", .86), "M3.5 20.6h17"], solid=["M11.8 11c-1.7 -.1 -2.9 .9 -3.2 2.4c-.2 1.1 -.7 2 -1.7 2.6c2.3 .4 4.5 -.3 5.3 -1.8c.6 -1.1 .5 -2.3 -.4 -3.2z"]),
    # The 放生池's places: hills over water, as a landscape is drawn.
    "Places": dict(lines=["M3.5 15.5l4.5 -6.5l3.5 4.5l2.5 -3l6.5 5", "M3.5 19.6c1.5 -1 3 -1 4.5 0s3 1 4.5 0s3 -1 4.5 0s3 1 3.5 .4"]),
    # 商店: a cloth bag with its one handle.
    "Bag": dict(lines=[("M5.5 8.4h13l-.95 10.2a2 2 0 0 1 -2 1.8h-7.1a2 2 0 0 1 -2 -1.8z", 1, DOWN_RIGHT), "M9 11.2v-4.8a3 3 0 0 1 6 0v4.8"]),
    "Bell": dict(lines=[(BELL, 1, (18.6, 18.4)), "M12 4v-1.6", ("M7.4 13.6h9.2", .86), ("M10.4 21.3c.9 .5 2.3 .5 3.2 0", .9)]),
}

# The tab icons' parts, for the tab bar to put together as they move (ui/TabIcon.kt). Line: the pen's, left open. Edge: whole.
TAB_PARTS = {
    "BUBBLE_LINE": (BUBBLE, 1, (16.6, 18.6)), "BUBBLE_EDGE": (BUBBLE, 1, None), "BUBBLE_FILL": BUBBLE,
    "TASSEL_LINE": (TASSEL, 1, None),
    "PAGE_LINE": (PAGE, 1, (5, 20)), "PAGE_EDGE": (PAGE, 1, None), "PAGE_FILL": PAGE,
    "FOLD_LINE": (FOLD, .85, None), "FOLD_CUT": (FOLD, .72, None),
    "COVER_LINE": (COVER, 1, DOWN_RIGHT), "COVER_EDGE": (COVER, 1, None), "COVER_FILL": COVER,
    "SPINE_LINE": (SPINE, .85, None), "SPINE_CUT": (SPINE, .72, None),
    "SLIP_LINE": (SLIP, .72, None), "SLIP_FILL": SLIP,
    "BAND_LINE": (BAND, 1, None),
    "EAR_L_LINE": (EAR_L, .95, None), "EAR_L_FILL": EAR_L,
    "EAR_R_LINE": (EAR_R, .95, None), "EAR_R_FILL": EAR_R,
}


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


def tabler_shape(kname, style, file):
    if style == "filled":
        return "".join(paths(style, file))
    gap = GAPS.get(kname)
    # Only the first closed line takes the gap: the mark's outer one.
    out = []
    for k, d in enumerate(paths(style, file)):
        inner = k > 0 and gap is not None
        out.append(pen.outline(d, gap=None if inner else gap, seed=k))
    return "".join(out)


def own_shape(spec):
    out = []
    for k, line in enumerate(spec.get("lines", [])):
        if isinstance(line, str):
            out.append(pen.outline(line, seed=k))
        else:
            d, weight, *rest = line
            out.append(pen.outline(d, gap=rest[0] if rest else None, weight=weight, seed=k))
    out.extend(spec.get("solid", []))
    return "".join(out)


def all_shapes():
    """Own and Tabler together, sorted by name, each a single string of filled shapes."""
    shapes = {name: (own_shape(spec), False) for name, spec in OWN.items()}
    for kname, style, file in ICONS:
        if kname in shapes:
            sys.exit(kname + " is both ours and Tabler's")
        shapes[kname] = (tabler_shape(kname, style, file), kname in MIRRORED)
    return dict(sorted(shapes.items()))


def tab_parts():
    out = {}
    for name, part in TAB_PARTS.items():
        if isinstance(part, str):
            out[name] = part
        else:
            d, weight, gap = part
            out[name] = pen.outline(d, gap=gap, weight=weight)
    return out


def kotlin():
    lines = []
    for name, (d, mirrored) in all_shapes().items():
        mirror = ", mirrored = true" if mirrored else ""
        lines.append(f'    val {name}: ImageVector by lazy {{ ink("{name}", "{d}"{mirror}) }}')
    lines.append("")
    lines.append("    /** The tab icons' parts, for `ui/TabIcon.kt` to put together as they move. */")
    lines.append("    internal object TabInk {")
    for name, d in tab_parts().items():
        lines.append(f'        const val {name} = "{d}"')
    lines.append("    }")
    return "\n".join(lines)


# The marks the web version uses (web/src/shell.ts), so that its bars and menus are the app's own ink.
WEB = [
    "ArrowLeft", "Bag", "Book", "CalendarMonth", "Chat", "ChatSelected", "Check", "ChevronLeft", "ChevronRight", "CircleCheck",
    "ClipboardList", "Close", "Download", "ExternalLink", "Headphones", "Info", "Lotus", "Mala", "Menu", "MessageCircle",
    "Notebook", "Pencil", "Plus", "Search", "Settings", "Trash", "Typography", "Undo", "User", "ViewDay", "ViewMonth", "ViewWeek",
]


def web(path):
    shapes = all_shapes()
    missing = [n for n in WEB if n not in shapes]
    if missing:
        sys.exit("no such marks: " + ", ".join(missing))
    out = [
        "// Generated by tools/icons/tabler.py --web from the app's LotusIcons: the same pen, the same 24 grid. Do not edit by hand.",
        "// Tabler Icons 3.19.0 (MIT, https://tabler.io/icons) for the signs; our own for what a practitioner has to hand.",
        "",
        "/** Each mark as filled shapes in a 24 grid; a mark flips in a right-to-left page where it says so. */",
        "export const INK: { [name: string]: string } = {",
    ]
    for name in WEB:
        out.append(f'  {name}: "{shapes[name][0]}",')
    out.append("};")
    out.append("")
    out.append("/** The tab marks' parts, for the tab bar to put together as the app's TabIcon does. */")
    out.append("export const TAB_INK: { [part: string]: string } = {")
    for name, d in tab_parts().items():
        out.append(f'  {name}: "{d}",')
    out.append("};")
    open(path, "w", encoding="utf-8").write("\n".join(out) + "\n")
    print(f"wrote {len(WEB)} marks and {len(TAB_PARTS)} tab parts into {path}: {os.path.getsize(path) // 1024} KB")


def sheet(path):
    """Every mark at true size and at four times, on white and on the dark ground, for looking at."""
    shapes = all_shapes()
    cols = 12
    rows = (len(shapes) + cols - 1) // cols
    cell, big = 36, 96
    w = cols * big
    h = rows * (big + cell)
    body = []
    for bg, fg, ox in (("#ffffff", "#1f1f1f", 0), ("#121212", "#ededed", w)):
        body.append(f'<rect x="{ox}" width="{w}" height="{h}" fill="{bg}"/>')
        for i, (name, (d, _)) in enumerate(shapes.items()):
            x = ox + (i % cols) * big
            y = (i // cols) * (big + cell)
            body.append(f'<path transform="translate({x + 8} {y + 4}) scale(3.3)" d="{d}" fill="{fg}"/>')
            body.append(f'<path transform="translate({x + 8} {y + big})" d="{d}" fill="{fg}"/>')
    open(path, "w", encoding="utf-8").write(f'<svg xmlns="http://www.w3.org/2000/svg" width="{2 * w}" height="{h}" viewBox="0 0 {2 * w} {h}">' + "".join(body) + "</svg>")
    print("sheet at", path, "order:", ", ".join(shapes))


def main():
    if len(sys.argv) > 2 and sys.argv[1] == "--sheet":
        sheet(sys.argv[2])
        return
    if len(sys.argv) > 2 and sys.argv[1] == "--web":
        web(sys.argv[2])
        return
    src = open(TARGET, encoding="utf-8").read()
    begin = "    // BEGIN INK: generated by tools/icons/tabler.py, do not edit by hand.\n"
    end = "    // END INK\n"
    if begin not in src or end not in src:
        sys.exit("LotusIcons.kt has no BEGIN/END INK block")
    head, rest = src.split(begin, 1)
    _, tail = rest.split(end, 1)
    # Made first: a missing SVG must fail before the file is opened for writing, not leave it empty.
    written = head + begin + kotlin() + "\n" + end + tail
    open(TARGET, "w", encoding="utf-8").write(written)
    print(f"wrote {len(OWN) + len(ICONS)} icons into {os.path.relpath(TARGET, ROOT)}: {len(written) // 1024} KB")


if __name__ == "__main__":
    main()
