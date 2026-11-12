"""
A hand brush (毛筆) for 蓮寶's mark: a line that presses and lifts along its way, wanders a little off true, and
may run dry at its end (飛白), the bristles parting and giving out one by one.

Like `pen.py`, a vector can hold no line whose width changes, so each line is written out as filled polygons:
one for the stretch where the brush is full of ink and, where it runs dry, one for each band of bristles across
it, all of one winding and filled non-zero. Its wandering is seeded, so the same line comes out every time.

No third-party modules: `python3 -I tools/icons/mark.py` must run on a bare machine.
"""
import math
import random

import pen

STEP = 0.06


def _ease(t):
    return t * t * (3 - 2 * t)


def _pressure(keys):
    """The pressure along a line from (t, p) keys, eased between them."""
    def at(t):
        for (t0, p0), (t1, p1) in zip(keys, keys[1:]):
            if t <= t1:
                u = 0 if t1 == t0 else (t - t0) / (t1 - t0)
                return p0 + (p1 - p0) * _ease(max(0.0, min(1.0, u)))
        return keys[-1][1]
    return at


def _resample(pts):
    out = [pts[0]]
    acc = 0.0
    for a, b in zip(pts, pts[1:]):
        d = math.dist(a, b)
        if d == 0:
            continue
        acc += d
        while acc >= STEP:
            acc -= STEP
            u = 1 - acc / d
            out.append((a[0] + (b[0] - a[0]) * u, a[1] + (b[1] - a[1]) * u))
    if math.dist(out[-1], pts[-1]) > 1e-3:
        out.append(pts[-1])
    return out


def _wander(rng, amp, wave):
    """A hand's unsteadiness: a few slow sines of random phase."""
    parts = [(rng.uniform(0.5, 1.5) / wave, rng.uniform(0, 6.28), rng.uniform(.4, 1)) for _ in range(3)]
    total = sum(p[2] for p in parts)
    return lambda s: amp * sum(a * math.sin(s * f + ph) for f, ph, a in parts) / total


def _band(centre, dirs, widths, offs, frac, start_cap, end_cap=False, gives_out=False):
    """One run of ink: [offs] places it across the line's width, [frac] is how much of that width it covers."""
    n = len(centre)
    left, right = [], []
    for i in range(n):
        nx, ny = -dirs[i][1], dirs[i][0]
        w = widths[i]
        c = (centre[i][0] + nx * offs[i] * w, centre[i][1] + ny * offs[i] * w)
        h = w * frac[i] / 2
        if gives_out:
            h *= min(1, (n - 1 - i) / 10)
        left.append((c[0] + nx * h, c[1] + ny * h))
        right.append((c[0] - nx * h, c[1] - ny * h))
    poly = pen._simplify(left, .015)
    if end_cap and widths[-1] * frac[-1] > .05:
        c = ((left[-1][0] + right[-1][0]) / 2, (left[-1][1] + right[-1][1]) / 2)
        poly += pen._cap(c, math.dist(left[-1], right[-1]) / 2, dirs[-1], 8)[1:-1]
    poly += list(reversed(pen._simplify(right, .015)))
    if start_cap and widths[0] * frac[0] > .05:
        c = ((left[0][0] + right[0][0]) / 2, (left[0][1] + right[0][1]) / 2)
        poly += pen._cap(c, math.dist(left[0], right[0]) / 2, (-dirs[0][0], -dirs[0][1]), 8)[1:-1]
    return pen._polygon(poly)


def stroke(d, width, keys, dry=None, seed=1, wobble=.07, start_cap=True, bristles=6):
    """
    A brush line along the path [d], [width] at full pressure, [keys] its pressure from start (t 0) to end (t 1).
    [dry] is (t, how fast): from there on the brush runs out. [start_cap] False lets the line come in to a point.
    """
    rng = random.Random(seed)
    (raw, _), = pen.subpaths(d)
    pts = _resample(pen._dedupe(raw))
    n = len(pts)
    along = [0.0]
    for a, b in zip(pts, pts[1:]):
        along.append(along[-1] + math.dist(a, b))
    length = along[-1]
    press = _pressure(keys)
    off_true = _wander(rng, wobble, 1.6)
    swell = _wander(rng, .07, .9)
    dirs = []
    for i in range(n):
        a, b = pts[max(0, i - 2)], pts[min(n - 1, i + 2)]
        dd = math.dist(a, b) or 1e-9
        dirs.append(((b[0] - a[0]) / dd, (b[1] - a[1]) / dd))
    centre, widths = [], []
    for i in range(n):
        s = along[i]
        o = off_true(s)
        centre.append((pts[i][0] - dirs[i][1] * o, pts[i][1] + dirs[i][0] * o))
        widths.append(max(0.0, width * press(s / length) * (1 + swell(s))))
    if dry is None:
        return _band(centre, dirs, widths, [0] * n, [1] * n, start_cap, end_cap=True)
    t0, how = dry
    full = max(i for i in range(n) if along[i] / length <= t0 + .04)
    first = max(i for i in range(n) if along[i] / length <= max(0.0, t0 - .03))
    shapes = [_band(centre[:full + 1], dirs[:full + 1], widths[:full + 1], [0] * (full + 1), [1] * (full + 1), start_cap)]
    # The bristles: overlapping while there is ink, then each thinner, parting a little, and giving out at its own
    # place; the middle one goes on to the end.
    k = bristles
    ends = sorted(rng.uniform(t0 + (1 - t0) * .35, 1.0) for _ in range(k))
    rng.shuffle(ends)
    ends[k // 2] = 1.0
    for j in range(k):
        off = (j + .5) / k - .5
        thin = rng.uniform(.35, .8)
        offs, frac = [], []
        for i in range(n):
            t = along[i] / length
            dryness = 0 if t < t0 else min(1, (t - t0) / (1 - t0) * how)
            offs.append(off * (1 + .25 * dryness))
            frac.append((1.0 if t <= ends[j] else 0.0) * (1.25 / k * (1 - dryness) + thin / k * dryness))
        last = max(i for i in range(n) if frac[i] > 0)
        a = first
        shapes.append(_band(centre[a:last + 1], dirs[a:last + 1], widths[a:last + 1], offs[a:last + 1], frac[a:last + 1],
                            False, gives_out=along[last] / length < .999))
    return "".join(shapes)
