"""
The pen of 蓮寶's icons, the 功過格's (LedgerArt.brush) made small: a line of iron-wire drawing (鐵線描), even but
for a breath along it and a small tip at each end, and a long closed line left a little open (氣口).

A vector icon can hold no line whose width changes, so the line is written out as a shape: a polygon around each
stretch of it, broken at corners and tight bends with a round cap on either side, so that they overlap and
join as a round stroke does. All of one winding, they are filled non-zero.

No third-party modules: `python3 -I tools/icons/tabler.py` must run on a bare machine.
"""
import math
import re

WIDTH = 1.82  # against the set's former 2px, as a brush's line reads heavier than a machine's
BREATH = 0.05
TIP_LENGTH = 1.4
TIP = 0.6  # the width at the very end, of the width just behind it
GAP = 2.1  # the 氣口, centre to centre of the two ends
STEP = 0.1
CORNER = math.radians(30)
TIGHT_RADIUS = 1.15
TOKEN = re.compile(r"([MmLlHhVvCcSsQqTtAaZz])|([-+]?(?:\d*\.\d+|\d+\.?)(?:[eE][-+]?\d+)?)")
ARGS = {"M": 2, "L": 2, "H": 1, "V": 1, "C": 6, "S": 4, "Q": 4, "T": 2, "A": 7, "Z": 0}


def _lerp_line(a, b):
    n = max(1, int(math.ceil(math.dist(a, b) / STEP)))
    return [(a[0] + (b[0] - a[0]) * i / n, a[1] + (b[1] - a[1]) * i / n) for i in range(1, n + 1)]


def _cubic(a, b, c, d):
    est = math.dist(a, b) + math.dist(b, c) + math.dist(c, d)
    n = max(2, int(math.ceil(est / STEP)))
    out = []
    for i in range(1, n + 1):
        t = i / n
        u = 1 - t
        out.append((
            u ** 3 * a[0] + 3 * u * u * t * b[0] + 3 * u * t * t * c[0] + t ** 3 * d[0],
            u ** 3 * a[1] + 3 * u * u * t * b[1] + 3 * u * t * t * c[1] + t ** 3 * d[1],
        ))
    return out


def _quad(a, b, c):
    return _cubic(a, (a[0] + 2 / 3 * (b[0] - a[0]), a[1] + 2 / 3 * (b[1] - a[1])), (c[0] + 2 / 3 * (b[0] - c[0]), c[1] + 2 / 3 * (b[1] - c[1])), c)


def _arc(a, rx, ry, rot, large, sweep, b):
    if rx == 0 or ry == 0 or a == b:
        return _lerp_line(a, b)
    rx, ry = abs(rx), abs(ry)
    phi = math.radians(rot)
    cp, sp = math.cos(phi), math.sin(phi)
    dx, dy = (a[0] - b[0]) / 2, (a[1] - b[1]) / 2
    x1, y1 = cp * dx + sp * dy, -sp * dx + cp * dy
    lam = x1 * x1 / (rx * rx) + y1 * y1 / (ry * ry)
    if lam > 1:
        s = math.sqrt(lam)
        rx, ry = rx * s, ry * s
    num = rx * rx * ry * ry - rx * rx * y1 * y1 - ry * ry * x1 * x1
    den = rx * rx * y1 * y1 + ry * ry * x1 * x1
    co = math.sqrt(max(0, num / den)) * (-1 if bool(large) == bool(sweep) else 1)
    cxp, cyp = co * rx * y1 / ry, -co * ry * x1 / rx
    cx, cy = cp * cxp - sp * cyp + (a[0] + b[0]) / 2, sp * cxp + cp * cyp + (a[1] + b[1]) / 2
    t1 = math.atan2((y1 - cyp) / ry, (x1 - cxp) / rx)
    t2 = math.atan2((-y1 - cyp) / ry, (-x1 - cxp) / rx)
    d = t2 - t1
    if sweep and d < 0:
        d += 2 * math.pi
    if not sweep and d > 0:
        d -= 2 * math.pi
    n = max(2, int(math.ceil(abs(d) * max(rx, ry) / STEP)))
    out = []
    for i in range(1, n + 1):
        t = t1 + d * i / n
        x, y = rx * math.cos(t), ry * math.sin(t)
        out.append((cp * x - sp * y + cx, sp * x + cp * y + cy))
    out[-1] = b
    return out


def subpaths(d):
    """The path's lines as point lists, each with whether it closes on itself."""
    tokens = TOKEN.findall(d)
    i = 0
    cur = (0.0, 0.0)
    start = cur
    ctrl = None
    last = None
    lines = []
    pts = None

    def finish(closed=False):
        nonlocal pts
        if pts is not None and len(pts) > 1:
            lines.append((pts, closed))
        pts = None

    while i < len(tokens):
        if tokens[i][0]:
            cmd = tokens[i][0]
            i += 1
        else:
            cmd = {"M": "L", "m": "l"}.get(last, last)
        up = cmd.upper()
        rel = cmd.islower()
        if up == "Z":
            if pts is not None:
                if math.dist(cur, start) > 1e-6:
                    pts.extend(_lerp_line(cur, start))
                finish(True)
            cur = start
            last = cmd
            ctrl = None
            continue
        n = ARGS[up]
        v = [float(tokens[i + k][1]) for k in range(n)]
        i += n
        ox, oy = cur if rel else (0.0, 0.0)
        if up == "M":
            finish()
            cur = (v[0] + ox, v[1] + oy)
            start = cur
            pts = [cur]
        else:
            if pts is None:
                pts = [cur]
            if up == "L":
                end = (v[0] + ox, v[1] + oy)
                pts.extend(_lerp_line(cur, end))
            elif up == "H":
                end = (v[0] + ox, cur[1])
                pts.extend(_lerp_line(cur, end))
            elif up == "V":
                end = (cur[0], v[0] + oy)
                pts.extend(_lerp_line(cur, end))
            elif up == "C":
                c1, c2, end = (v[0] + ox, v[1] + oy), (v[2] + ox, v[3] + oy), (v[4] + ox, v[5] + oy)
                pts.extend(_cubic(cur, c1, c2, end))
                ctrl = c2
            elif up == "S":
                c1 = (2 * cur[0] - ctrl[0], 2 * cur[1] - ctrl[1]) if ctrl and last.upper() in "CS" else cur
                c2, end = (v[0] + ox, v[1] + oy), (v[2] + ox, v[3] + oy)
                pts.extend(_cubic(cur, c1, c2, end))
                ctrl = c2
            elif up == "Q":
                c1, end = (v[0] + ox, v[1] + oy), (v[2] + ox, v[3] + oy)
                pts.extend(_quad(cur, c1, end))
                ctrl = c1
            elif up == "T":
                c1 = (2 * cur[0] - ctrl[0], 2 * cur[1] - ctrl[1]) if ctrl and last.upper() in "QT" else cur
                end = (v[0] + ox, v[1] + oy)
                pts.extend(_quad(cur, c1, end))
                ctrl = c1
            elif up == "A":
                end = (v[5] + ox, v[6] + oy)
                pts.extend(_arc(cur, v[0], v[1], v[2], v[3], v[4], end))
            cur = end
        last = cmd
    finish()
    # Line ends meeting by hand ("...-2 -2z" or ending where it began) close alike.
    out = []
    for p, closed in lines:
        out.append((p, closed or (len(p) > 8 and math.dist(p[0], p[-1]) < 0.06)))
    return out


def _dedupe(pts):
    out = [pts[0]]
    for p in pts[1:]:
        if math.dist(p, out[-1]) > 1e-4:
            out.append(p)
    return out


def _length(pts):
    return sum(math.dist(pts[i], pts[i + 1]) for i in range(len(pts) - 1))


def _wobble(a, f, p):
    return math.sin(a * f + p) * 0.6 + math.sin(a * f * 2.3 + p * 1.7) * 0.4


def _simplify(pts, tol=0.02):
    """Ramer–Douglas–Peucker, iterative, for an open run of points."""
    if len(pts) < 3:
        return pts
    keep = [False] * len(pts)
    keep[0] = keep[-1] = True
    stack = [(0, len(pts) - 1)]
    while stack:
        a, b = stack.pop()
        ax, ay = pts[a]
        bx, by = pts[b]
        dx, dy = bx - ax, by - ay
        ln = math.hypot(dx, dy) or 1e-9
        best, at = 0.0, -1
        for i in range(a + 1, b):
            e = abs((pts[i][0] - ax) * dy - (pts[i][1] - ay) * dx) / ln
            if e > best:
                best, at = e, i
        if best > tol:
            keep[at] = True
            stack.append((a, at))
            stack.append((at, b))
    return [p for p, k in zip(pts, keep) if k]


def _num(v):
    s = ("%.2f" % v).rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return s


def _polygon(points):
    return "M" + _num(points[0][0]) + " " + _num(points[0][1]) + "L" + " ".join(_num(x) + " " + _num(y) for x, y in points[1:]) + "Z"


def circle(cx, cy, r):
    return f"M{_num(cx - r)} {_num(cy)}a{_num(r)} {_num(r)} 0 1 0 {_num(2 * r)} 0a{_num(r)} {_num(r)} 0 1 0 {_num(-2 * r)} 0Z"


def _cap(c, r, direction, n):
    """A half circle from the left of direction round the front to its right (one winding with the run's sides)."""
    base = math.atan2(direction[1], direction[0])
    return [(c[0] + r * math.cos(base + math.pi / 2 - math.pi * i / n), c[1] + r * math.sin(base + math.pi / 2 - math.pi * i / n)) for i in range(n + 1)]


def _run_shape(pts, widths):
    """One stretch with no corner in it: its two sides and a round cap at each end."""
    n = len(pts)
    left, right = [], []
    dirs = []
    for i in range(n):
        a = pts[max(0, i - 1)]
        b = pts[min(n - 1, i + 1)]
        d = math.dist(a, b) or 1e-9
        dirs.append(((b[0] - a[0]) / d, (b[1] - a[1]) / d))
    for i in range(n):
        h = widths[i] / 2
        dx, dy = dirs[i]
        left.append((pts[i][0] - dy * h, pts[i][1] + dx * h))
        right.append((pts[i][0] + dy * h, pts[i][1] - dx * h))
    caps = 6
    # left side forward, round the end, right side back, round the start. (Left of travel in a y-down grid.)
    end = _cap(pts[-1], widths[-1] / 2, dirs[-1], caps)
    start = _cap(pts[0], widths[0] / 2, (-dirs[0][0], -dirs[0][1]), caps)
    poly = _simplify(left) + end[1:-1] + list(reversed(_simplify(right))) + start[1:-1]
    return _polygon(poly)


def outline(d, gap=None, weight=1.0, open_by=GAP, seed=0):
    """The shape of a line: [gap] is the point of a closed line nearest which it is left open; weight lightens inner lines."""
    shapes = []
    for idx, (raw, closed) in enumerate(subpaths(d)):
        pts = _dedupe(raw)
        length = _length(pts)
        if length < 0.3:  # Tabler's dot: a line of no length
            shapes.append(circle(pts[0][0], pts[0][1], 1.05))
            continue
        if closed and length < 8:  # a ring too small to have a hole worth the name
            cx = sum(p[0] for p in pts) / len(pts)
            cy = sum(p[1] for p in pts) / len(pts)
            shapes.append(circle(cx, cy, 1.3))
            continue
        ended = not closed
        if closed and gap is not None:
            at = min(range(len(pts)), key=lambda i: math.dist(pts[i], gap))
            # A loop's last point repeats its first.
            ring = pts[:-1] if math.dist(pts[0], pts[-1]) < 1e-3 else pts
            at = min(at, len(ring) - 1)
            pts = ring[at:] + ring[:at]
            drop = 0.0
            while drop < open_by and len(pts) > 2:
                drop += math.dist(pts[-1], pts[-2])
                pts.pop()
            ended = True
            length = _length(pts)
        n = len(pts)
        widths = []
        s = 0.0
        ph = idx * 1.3 + len(d) * 0.1 + seed
        tip = min(TIP_LENGTH, length * 0.32)
        for i in range(n):
            if i:
                s += math.dist(pts[i], pts[i - 1])
            e = min(1.0, min(s, length - s) / tip) if ended and tip > 0 else 1.0
            k = (0.97 + BREATH * _wobble(s, 0.7, ph)) * (TIP + (1 - TIP) * e)
            widths.append(WIDTH * k * weight)
        # Stretches: broken at a corner, and often within a tight bend where the inner side would fold over.
        breaks = {0, n - 1}
        since = 0
        for i in range(1, n - 1):
            ax, ay = pts[i][0] - pts[i - 1][0], pts[i][1] - pts[i - 1][1]
            bx, by = pts[i + 1][0] - pts[i][0], pts[i + 1][1] - pts[i][1]
            la, lb = math.hypot(ax, ay) or 1e-9, math.hypot(bx, by) or 1e-9
            turn = abs(math.atan2(ax * by - ay * bx, ax * bx + ay * by))
            since += 1
            if turn > CORNER:
                breaks.add(i)
                since = 0
            elif turn > 1e-6 and (la + lb) / 2 / turn < TIGHT_RADIUS and since >= 3:
                breaks.add(i)
                since = 0
        order = sorted(breaks)
        for a, b in zip(order, order[1:]):
            shapes.append(_run_shape(pts[a:b + 1], widths[a:b + 1]))
    return "".join(shapes)
