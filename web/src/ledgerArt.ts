// The 功過格's pictures, painted as the app paints them (feature/nianfo/LedgerArt.kt, LedgerShelf.kt's seal and heaps,
// StageChrome.kt's small pictures), line for line on a 2D canvas: the celadon bowl and its near lip, the beans in the 24
// ways they lie (the bean and its scar turn, the light on them does not), the 琉璃甕 behind and in front of its beans,
// a sealed month's paper cap, and the light the page lies in at this hour. Each is painted once into a sprite.

import { BowlShape } from "./beanPile.ts";
import {
  type Ctx, P, type Pt, type Rgb, type Sprite, TAU, Tones, brush, css, curve, inside, lerp, oval, paperOf, petal, rgb, rounded, sprite, trace, turned, wash,
} from "./brush.ts";
import { paintBead } from "./counterArt.ts";
import { JarShape, type JarSlot } from "./ledger.ts";

const PI = Math.PI;

/** Half the width of a bean's picture; its body has radius BEAN_BODY within it. */
export const BEAN_BOX = 24;
export const BEAN_BODY = 18;
export const SEED_TILT = -0.32;
export const TURNS = 24;
export const TURN = TAU / TURNS;
export const JAR_SHARP = 1.22;
export const JAR_BOX = { left: -62, top: -64, right: 62, bottom: 64 };
const TINY_TURNS = 12;

// The bowl.

function bowlBody(): Pt[] {
  const c = BowlShape.CENTER_X;
  const y = BowlShape.RIM_Y;
  const h = BowlShape.HEIGHT;
  const rx = BowlShape.RIM_RX;
  return curve(P(c - rx, y), P(c - rx - 10, y + 54), P(c - 84, y + h - 34), P(c - 48, y + h - 22), 26)
    .concat(oval(c, y + h - 11, 45, 11, PI, 0, 24), curve(P(c + 48, y + h - 22), P(c + 84, y + h - 34), P(c + rx + 10, y + 54), P(c + rx, y), 26));
}

/** The part of the page that lies in front of the beans: below the bowl's near lip. */
function bowlFront(ctx: Ctx): void {
  const c = BowlShape.CENTER_X;
  const y = BowlShape.RIM_Y;
  const rx = BowlShape.RIM_RX - 8;
  const ry = BowlShape.RIM_RY - 7;
  ctx.beginPath();
  ctx.moveTo(-40, y);
  ctx.lineTo(c - rx, y);
  for (let i = 1; i <= 48; i++) {
    const a = PI * (1 - i / 48);
    ctx.lineTo(c + rx * Math.cos(a), y + ry * Math.sin(a));
  }
  ctx.lineTo(420, y);
  ctx.lineTo(420, 460);
  ctx.lineTo(-40, 460);
  ctx.closePath();
}

function paintBowl(ctx: Ctx, t: Tones): void {
  const c = BowlShape.CENTER_X;
  const y = BowlShape.RIM_Y;
  const h = BowlShape.HEIGHT;
  const rx = BowlShape.RIM_RX;
  const ry = BowlShape.RIM_RY;
  wash(ctx, oval(c + 10, y + h + 1, 86, 13, 0, TAU, 60, 1, 2), t.footShadow, 0.16 * t.footShadowStrength);
  wash(ctx, oval(c + 6, y + h, 60, 8, 0, TAU, 60, 1, 4), t.footShadowNear, 0.2 * t.footShadowStrength);
  const body = bowlBody();
  inside(ctx, body, () => {
    wash(ctx, body, t.clay(0xb7d0c2));
    ctx.save();
    ctx.translate(-13, -5);
    wash(ctx, body, t.clay(0xc4dace));
    ctx.restore();
    ctx.save();
    ctx.translate(-26, -9);
    wash(ctx, body, t.clay(0xcfe1d6));
    ctx.restore();
    for (const deg of [-66, 66, -44, 44, -22, 22, 0]) {
      const a = (deg * PI) / 180;
      const s = Math.sin(a);
      const co = Math.cos(a);
      const bx = c + 60 * s;
      const by = y + h - 20 + 14 * co;
      const tx = c + 114 * s;
      const ty = y + 19 + 45 * co;
      const w = 5 + 11.5 * co;
      const p = petal(bx, by, tx, ty, w);
      wash(ctx, p, t.clay(0xaecaba));
      wash(ctx, petal(bx, by, bx + (tx - bx) * 0.8, by + (ty - by) * 0.8, w * 0.72), t.clay(0xbfd7c9));
      brush(ctx, p, 1.8, t.line, { closed: true, alpha: 0.85, phase: deg, breath: 5 });
    }
    brush(ctx, oval(c, y + 13, rx + 3, ry, PI, 0, 60, 0.5, 1), 1.5, t.line, { alpha: 0.7, taper: 4 });
    wash(ctx, oval(c, y + h - 21, 47, 11, PI, 0, 26).concat(oval(c, y + h - 11, 45, 11, 0, PI, 26)), t.clay(0xc6dbcf));
    brush(ctx, curve(P(c - rx + 7, y + 24), P(c - rx + 7, y + 44), P(c - rx + 16, y + 58), P(c - rx + 27, y + 70)), 4.5, t.shine, { alpha: 0.62, taper: 4 });
  });
  brush(ctx, oval(c, y + h - 21, 47, 11, PI, 0, 26, 0.3, 2), 1.9, t.line, { alpha: 0.9, taper: 6 });
  brush(ctx, body, 2.9, t.line, { phase: 0.6, taper: 60 });
  const rim = oval(c, y, rx, ry, 0, TAU, 120, 0.7, 3);
  const inner = oval(c, y, rx - 8, ry - 7, 0, TAU, 120, 0.5, 1);
  wash(ctx, rim, t.clay(0xe4efe8));
  wash(ctx, inner, t.clay(0xdacdb3));
  inside(ctx, inner, () => {
    wash(ctx, oval(c + 5, y + 6, rx - 10, ry - 9, 0, TAU, 70, 1, 2), t.clay(0xe8dfca));
    wash(ctx, oval(c + 9, y + 12, rx - 22, ry - 14, 0, TAU, 70, 1.5, 3), t.clay(0xf1eada));
    wash(ctx, oval(c + 8, y + 18, 62, 22, 0, TAU, 50, 2, 5), t.clay(0xf7f2e6));
  });
  brush(ctx, inner, 1.9, t.line, { closed: true, alpha: 0.92, phase: 1.1, breath: 7 });
  brush(ctx, rim, 3, t.line, { closed: true, phase: 2, breath: 6 });
  brush(ctx, oval(c, y, rx - 4, ry - 3.5, 3.55, 4.35, 24), 2, t.shine, { alpha: 0.95, taper: 5 });
  brush(ctx, oval(c, y, rx - 4, ry - 3.5, 4.5, 4.72, 10), 1.8, t.shine, { alpha: 0.9, taper: 5 });
}

// The 琉璃甕.

/** The jar's outline, about its own middle, drawn in by [inset]. */
function jarOutline(inset = 0): Pt[] {
  const down = Array.from({ length: 70 }, (_, i) => -52 + (104 * i) / 69);
  return down.map((y) => P(-JarShape.halfWidth(y) + inset, y)).concat([P(0, 54)], [...down].reverse().map((y) => P(JarShape.halfWidth(y) - inset, y)));
}

function paintJarBack(ctx: Ctx, t: Tones): void {
  const o = jarOutline();
  // At night the glass is mostly the dark seen through it, a breath of green on it, or it reads as a stone jar.
  wash(ctx, o, t.glass(0xe2f0ec), t.dark ? 0.2 : 0.72);
  inside(ctx, o, () => {
    wash(ctx, oval(8, 16, 38, 40, 0, TAU, 40, 1.5, 2), t.glass(0xcfe4df), t.dark ? 0.16 : 0.7);
    wash(ctx, oval(-10, -6, 24, 26, 0, TAU, 30, 1, 5), t.glass(0xf2f8f6), t.dark ? 0.22 : 0.75);
  });
}

function paintJarFront(ctx: Ctx, t: Tones): void {
  const o = jarOutline();
  inside(ctx, o, () => {
    for (const deg of [-48, 48, -26, 26, 0]) {
      const a = (deg * PI) / 180;
      const si = Math.sin(a);
      const co = Math.cos(a);
      brush(ctx, petal(si * 16, 53, si * 33, 30 + 8 * co, 3 + 4.6 * co), 0.95, t.line, { closed: true, alpha: 0.55, phase: deg, breath: 5 });
    }
    brush(ctx, curve(P(-30, -16), P(-38, -6), P(-40, 8), P(-36, 22), 16), 3.2, t.shine, { alpha: 0.82, taper: 4 });
    brush(ctx, curve(P(-23, -13), P(-27, -9), P(-29, -4), P(-30, 1), 8), 1.6, t.shine, { alpha: 0.7, taper: 4 });
  });
  const rim = oval(0, -52, 15.5, 4, 0, TAU, 36, 0.2, 1);
  wash(ctx, rim, t.glass(0xeef6f3));
  brush(ctx, rim, 1.5, t.line, { closed: true, phase: 1, breath: 5 });
  brush(ctx, oval(0, -41, 12.5, 2.6, 0.1, 3.04, 18, 0.1, 2), 1, t.line, { alpha: 0.6, taper: 4 });
  const ys = Array.from({ length: 70 }, (_, i) => -51 + (103 * i) / 69);
  brush(ctx, ys.map((y) => P(-JarShape.halfWidth(y), y)), 2.2, t.line, { phase: 0.7, taper: 40 });
  brush(ctx, ys.map((y) => P(JarShape.halfWidth(y), y)), 2.2, t.line, { phase: 1.9, taper: 40 });
  brush(ctx, oval(0, 52, 25, 4.6, 0, 3.14, 20, 0.2, 3), 2.2, t.line, { taper: 14 });
}

/**
 * A month gone by, sealed as a jar of the year's making is: a paper cap over its mouth tied with a red cord, a slip down
 * its shoulder and a seal's red square on the slip. In the jar's own units.
 */
export function paintSeal(ctx: Ctx, t: Tones): void {
  const paper = paperOf(t);
  const skirt = [P(-18.5, -53.5), P(-17.2, -46.5), P(-6, -45.6), P(6, -46), P(17.4, -46.4), P(18.5, -53.5)];
  wash(ctx, skirt, paper);
  brush(ctx, [skirt[0], skirt[1]], 1, t.line, { alpha: 0.7, taper: 10 });
  brush(ctx, [skirt[5], skirt[4]], 1, t.line, { alpha: 0.7, taper: 10 });
  const cap = oval(0, -53.5, 18.5, 5.6, 0, TAU, 36, 0.4, 3);
  wash(ctx, cap, paper);
  brush(ctx, cap, 1.2, t.line, { closed: true, alpha: 0.8, breath: 4 });
  brush(ctx, oval(0, -48, 17.6, 3.4, 0.15, 3.0, 20, 0.2, 1), 1.5, t.clay(0xb0503c), { taper: 10 });
  const slip = [P(-4.4, -48.5), P(4.2, -48.8), P(4.8, -24), P(-3.9, -24.6)];
  wash(ctx, slip, paper);
  brush(ctx, slip, 0.9, t.line, { closed: true, alpha: 0.65, breath: 4 });
  brush(ctx, [P(0.1, -45), P(0.3, -38)], 1, t.line, { alpha: 0.55, taper: 6 });
  const stamp = [P(-2.9, -34.5), P(3.1, -34.8), P(3.2, -28.6), P(-2.8, -28.5)];
  wash(ctx, stamp, t.clay(0xb0503c), 0.85);
  brush(ctx, [P(-1.2, -32.6), P(1.3, -32.7)], 0.7, paper, { alpha: 0.8, taper: 6 });
  brush(ctx, [P(-1.1, -30.6), P(1.2, -30.5)], 0.7, paper, { alpha: 0.8, taper: 6 });
}

/** One jar as a shelf shows it: its beans, one place to a bean while they fit, as in the jar on the page. */
export function paintShelfJar(ctx: Ctx, t: Tones, slots: JarSlot[], sealed: boolean): void {
  paintJarBack(ctx, t);
  const white = rgb(0xf6eedd);
  const black = rgb(0x3d342d);
  const ring = rgb(t.dark ? 0x8c7d6e : 0x8a7458);
  for (const slot of [...slots].reverse()) {
    const shape = oval(slot.x, slot.y, JarShape.BEAN * 1.08, JarShape.BEAN * 0.82, 0, TAU, 12);
    wash(ctx, shape, slot.bean.white ? white : black);
    brush(ctx, shape, 0.7, slot.bean.white ? ring : t.blackRing, { closed: true, alpha: 0.7 });
  }
  paintJarFront(ctx, t);
  if (sealed) paintSeal(ctx, t);
}

/** The plank jars stand on, [w] units long, with its two brackets under it. */
export function paintPlank(ctx: Ctx, t: Tones, w: number): void {
  const y = 1;
  const board = [P(0, y), P(w, y - 1), P(w, y + 9), P(0, y + 9.5)];
  wash(ctx, board.map((p) => P(p.x, p.y + 3)), t.shadow, 0.1);
  wash(ctx, board, t.clay(0xc9a577));
  brush(ctx, [board[0], board[1]], 1.3, t.line, { alpha: 0.75, taper: 40 });
  brush(ctx, [board[3], board[2]], 1.1, t.line, { alpha: 0.6, taper: 40 });
  for (let k = 0; k <= 2; k++) {
    const gy = y + 2.6 + k * 2.4;
    brush(ctx, [P(w * (0.08 + k * 0.21), gy), P(w * (0.42 + k * 0.17), gy + 0.4)], 0.5, t.line, { alpha: 0.3, taper: 8 });
  }
  for (const x of [w * 0.035, w * 0.965]) {
    const top = y + 9.5;
    brush(ctx, [P(x, top), P(x, top + 12)], 2, t.clay(0xb98d58), { taper: 30 });
    brush(ctx, [P(x - 1.2, top), P(x - 1.2, top + 12)], 0.6, t.line, { alpha: 0.6, taper: 30 });
  }
}

// The bean.

/** The bean itself, a little bent, its scar on the inner side; black and white are the same bean. */
function beanOutline(r: number): Pt[] {
  return Array.from({ length: 73 }, (_, i) => {
    const a = (TAU * i) / 72;
    const ca = Math.cos(a);
    const sa = Math.sin(a);
    return P(r * 1.16 * ca, r * 0.86 * sa - r * 0.11 * ca * ca + r * 0.05);
  });
}

/** The white bean's light: bright where the light falls, and a warm shade round where it turns away. */
function whiteBeanLight(ctx: Ctx, r: number): CanvasGradient {
  const g = ctx.createRadialGradient(-r * 0.4, -r * 0.5, 0, -r * 0.4, -r * 0.5, r * 2.1);
  g.addColorStop(0, css(rgb(0xfffdf8)));
  g.addColorStop(0.45, css(rgb(0xf8f1e3)));
  g.addColorStop(1, css(rgb(0xdcccad)));
  return g;
}

/** The bean lying turned by [turn]: its shape and scar go with it, but the light stays where it is, above and to the left. */
function paintBean(ctx: Ctx, t: Tones, white: boolean, turn: number): void {
  const r = BEAN_BODY;
  const shape = turned(beanOutline(r), turn);
  if (white) {
    trace(ctx, shape);
    ctx.fillStyle = whiteBeanLight(ctx, r);
    ctx.fill();
  } else {
    wash(ctx, shape, rgb(0x3d342d));
    inside(ctx, shape, () => {
      wash(ctx, oval(r * 0.1, r, r * 1.3, r * 0.56, 0, TAU, 30), rgb(0x2c2520));
      brush(ctx, curve(P(-r * 0.92, -r * 0.2), P(-r * 0.72, -r * 0.42), P(-r * 0.5, -r * 0.34), P(-r * 0.34, -r * 0.22), 10), r * 0.17, rgb(0x85776a), { alpha: 0.9, taper: 4 });
    });
  }
  brush(ctx, turned(curve(P(-r * 0.24, -r * 0.62), P(-r * 0.1, -r * 0.54), P(r * 0.12, -r * 0.54), P(r * 0.24, -r * 0.62), 12), turn), r * 0.15,
    rgb(white ? 0xbba886 : 0x958676), { taper: 4 });
  brush(ctx, shape, r * 0.17, white ? t.line : t.blackRing, { closed: true, phase: white ? 1 : 2, breath: 6 });
}

/** A small bean for the lists, lying aslant, scar and all, ringed in the page's own ink so either shows on any ground. */
export function paintSmallBean(ctx: Ctx, t: Tones, white: boolean, size: number): void {
  const r = size / 2.5;
  ctx.save();
  ctx.translate(size / 2, size / 2);
  ctx.rotate((-24 * PI) / 180);
  const outline = beanOutline(r);
  trace(ctx, outline);
  if (white) {
    ctx.fillStyle = whiteBeanLight(ctx, r);
    ctx.fill();
  } else {
    ctx.fillStyle = css(rgb(0x3d342d));
    ctx.fill();
    inside(ctx, outline, () => {
      wash(ctx, oval(r * 0.1, r, r * 1.3, r * 0.56, 0, TAU, 20), rgb(0x2c2520));
      brush(ctx, curve(P(-r * 0.92, -r * 0.2), P(-r * 0.72, -r * 0.42), P(-r * 0.5, -r * 0.34), P(-r * 0.34, -r * 0.22), 8), r * 0.2, rgb(0x85776a), { alpha: 0.9, taper: 4 });
    });
  }
  brush(ctx, curve(P(-r * 0.3, -r * 0.56), P(-r * 0.1, -r * 0.46), P(r * 0.12, -r * 0.46), P(r * 0.3, -r * 0.56), 8), r * 0.2, rgb(white ? 0xbba886 : 0x958676), { taper: 4 });
  trace(ctx, outline);
  ctx.strokeStyle = css(white ? t.line : t.blackRing);
  ctx.lineWidth = Math.max(1, r * 0.2);
  ctx.stroke();
  ctx.restore();
}

/**
 * A month's beans poured out of its jar onto the paper, white to the left and black to the right, each heap as large as
 * its beans make it: the month's contrast at a glance, with no figure. In the heap's own units, its foot at 0.
 */
export function paintHeap(ctx: Ctx, t: Tones, white: boolean, n: number, x: number): void {
  if (n <= 0) return;
  const ring = white ? (t.dark ? rgb(0x8c7d6e) : t.line) : t.blackRing;
  const body = rgb(white ? 0xf6eedd : 0x3d342d);
  const shade = rgb(white ? 0xdcccad : 0x2c2520);
  // The widest row that the beans need, then each row one fewer, as beans poured from a jar lie.
  let base = 1;
  while ((base * (base + 1)) / 2 < n) base++;
  wash(ctx, oval(x, 2, base * 4.6 + 6, 4.2, 0, TAU, 30, 0.4, x), t.shadow, 0.1);
  let left = n;
  let row = 0;
  // mix() as the app's, for the beans' small scatter.
  const scatter = (k: number) => {
    let hh = Math.imul(k | 0, -1640531535);
    hh ^= hh >>> 13;
    hh = Math.imul(hh, 1540483477);
    return ((hh >>> 4) % 1000) / 1000;
  };
  while (left > 0) {
    const count = Math.min(left, base - row);
    for (let i = 0; i < count; i++) {
      const bx = x + (i - (count - 1) / 2) * 8.4 + scatter(row * 31 + i) * 1.6 - 0.8;
      const by = -3.6 - row * 5.6 + scatter(row * 17 + i + 3) * 1.2;
      const shape = oval(bx, by, 4.6, 3.4, 0, TAU, 14, 0.15, bx);
      wash(ctx, shape, body);
      inside(ctx, shape, () => wash(ctx, oval(bx + 0.6, by + 2, 4.4, 2, 0, TAU, 12), shade, 0.6));
      brush(ctx, shape, 0.7, ring, { closed: true, alpha: 0.75 });
    }
    left -= count;
    row++;
  }
}

// Small pictures, each about 24 units across its middle, for what a bean offers and what the list holds.

/** 回向: a lotus, [open] from a bud (0) to its petals spread (1). Five petals, the near ones paler, on a pad of water's line. */
export function paintOpening(ctx: Ctx, t: Tones, open: number): void {
  ctx.save();
  ctx.translate(0, -1.5);
  ctx.scale(1.3, 1.3);
  const o = Math.min(1, Math.max(0, open));
  brush(ctx, curve(P(-9, 9.5), P(-3, 10.6), P(3, 10.6), P(9, 9.5), 12), 1, t.waterLine, { alpha: 0.7, taper: 6 });
  const one = (a: number, length: number, w: number, fill: number) => {
    const turn = a * (0.18 + 0.82 * o);
    const bx = Math.sin(turn) * 1.4;
    const by = 7.5;
    const tx = bx + Math.sin(turn) * length;
    const ty = by - Math.cos(turn) * length;
    const p = petal(bx, by, tx, ty, w);
    wash(ctx, p, t.plant(fill));
    inside(ctx, p, () => wash(ctx, oval(tx, ty, w * 1.1, length * 0.34, 0, TAU, 16), t.plant(0xe9a794), 0.45));
    brush(ctx, p, 1, t.line, { closed: true, phase: a * 5, breath: 5 });
  };
  for (const a of [-1.25, 1.25]) one(a, 10, 4.2, 0xf4d2c4);
  for (const a of [-0.62, 0.62]) one(a, 12.5, 4.4, 0xf6d8cb);
  one(0, 14, 4.6, 0xf8ded2);
  ctx.restore();
}

/** 念佛: a string of beads, its guru bead and tassel at its foot. */
export function paintMala(ctx: Ctx, t: Tones): void {
  const n = 15;
  for (let i = 0; i < n; i++) {
    const a = ((i + 0.5) / n) * 6.283;
    ctx.save();
    ctx.translate(Math.sin(a) * 9.4, -2.5 - Math.cos(a) * 9.4);
    ctx.scale(0.135, 0.135);
    paintBead(ctx, t, 14, false, false);
    ctx.restore();
  }
  ctx.save();
  ctx.translate(0, 7.6);
  ctx.scale(0.19, 0.19);
  paintBead(ctx, t, 14, true, false);
  ctx.restore();
  for (const x of [-0.8, 0.8]) brush(ctx, [P(x * 0.4, 9.8), P(x * 1.2, 13.5)], 1, t.clay(0xb0503c), { taper: 8 });
}

/** 開示: a thread-bound book lying shut, its title slip pale on the cover. */
export function paintBook(ctx: Ctx, t: Tones): void {
  ctx.save();
  ctx.scale(0.56, 0.56);
  ctx.translate(-24, -24);
  const cover = [P(11, 7), P(37, 7), P(37, 41), P(11, 41)];
  wash(ctx, oval(25, 43, 14, 2.5, 0, TAU, 20), t.shadow, 0.15);
  wash(ctx, cover, t.clay(0x4f6e8a));
  brush(ctx, cover, 1.3, t.line, { closed: true, breath: 4 });
  wash(ctx, [P(26, 11), P(32, 11), P(32, 30), P(26, 30)], t.clay(0xf3e9d2));
  for (const y of [12, 20, 28, 36]) brush(ctx, [P(11, y), P(15, y)], 0.9, t.clay(0xede3ce), { taper: 30 });
  brush(ctx, [P(15, 7), P(15, 41)], 0.8, t.line, { alpha: 0.6, taper: 30 });
  ctx.restore();
}

/** 清掉這一天: a small broom, its handle and a fan of straw. */
export function paintBroom(ctx: Ctx, t: Tones): void {
  brush(ctx, [P(7.5, -10), P(-1, 1.5)], 1.6, t.clay(0xb98d58), { taper: 60 });
  brush(ctx, [P(7.5, -10), P(-1, 1.5)], 0.6, t.line, { alpha: 0.5, taper: 60 });
  const fan = curve(P(-2.2, 0.2), P(-6, 3), P(-9.5, 7), P(-10, 10), 8).concat(curve(P(-10, 10), P(-6, 10.5), P(-2, 8), P(0.6, 2.8), 8));
  wash(ctx, fan, t.clay(0xe3c98e));
  brush(ctx, fan, 1, t.line, { closed: true, breath: 4 });
  for (let k = 0; k <= 2; k++) brush(ctx, [P(-2.5 - k * 0.8, 2.5 + k * 0.5), P(-8.5 + k * 1.6, 9.6 - k * 0.2)], 0.6, t.line, { alpha: 0.55, taper: 8 });
  brush(ctx, [P(-3.4, 0.3), P(0.4, 3.6)], 1.2, t.clay(0xb0503c), { taper: 20 });
}

/** 其他日子: a leaf torn from a day-by-day calendar, its two rings at its head and a day's line on it. */
export function paintDayLeaf(ctx: Ctx, t: Tones): void {
  const w = 9;
  const top = -9;
  const bottom = 10;
  const r = 2.4;
  const leaf = curve(P(-w + r, top), P(0, top - 0.4), P(0, top + 0.3), P(w - r, top), 6).concat(
    curve(P(w - r, top), P(w, top), P(w, top), P(w, top + r), 4),
    curve(P(w, top + r), P(w + 0.3, 0), P(w - 0.3, 4), P(w, bottom - r), 6),
    curve(P(w, bottom - r), P(w, bottom), P(w, bottom), P(w - r, bottom), 4),
    curve(P(w - r, bottom), P(2, bottom + 0.4), P(-2, bottom - 0.3), P(-w + r, bottom), 6),
    curve(P(-w + r, bottom), P(-w, bottom), P(-w, bottom), P(-w, bottom - r), 4),
    curve(P(-w, bottom - r), P(-w - 0.3, 3), P(-w + 0.3, -3), P(-w, top + r), 6),
    curve(P(-w, top + r), P(-w, top), P(-w, top), P(-w + r, top), 4),
  );
  wash(ctx, leaf, paperOf(t));
  brush(ctx, leaf, 1.1, t.line, { closed: true, breath: 4 });
  brush(ctx, [P(-8, -4.5), P(8, -4.3)], 0.9, t.clay(0xb0503c), { alpha: 0.8, taper: 20 });
  for (const x of [-4, 4]) brush(ctx, [P(x, -11), P(x, -7)], 1.4, t.line, { taper: 6 });
  brush(ctx, [P(-3.5, 2), P(3.5, 2.2)], 1.4, t.line, { alpha: 0.75, taper: 6 });
  brush(ctx, [P(-3.5, 5.8), P(1.5, 6)], 1.4, t.line, { alpha: 0.5, taper: 6 });
}

/** 甕架: two jars standing on a plank. */
export function paintShelfMark(ctx: Ctx, t: Tones): void {
  for (const x of [-5.8, 5.8]) {
    ctx.save();
    ctx.translate(x, -2.5);
    ctx.scale(0.12, 0.12);
    paintJarBack(ctx, t);
    paintJarFront(ctx, t);
    ctx.restore();
  }
  brush(ctx, [P(-12, 4.5), P(12, 4.2)], 2.6, t.clay(0xb98d58), { taper: 30 });
  brush(ctx, [P(-12, 5.9), P(12, 5.6)], 0.8, t.line, { alpha: 0.7, taper: 30 });
  for (const x of [-9.5, 9.5]) brush(ctx, [P(x, 6), P(x + 0.3, 10.5)], 1.3, t.line, { alpha: 0.7, taper: 6 });
}

/** 寫一句, or a vow not yet made: a 毛筆, its bamboo shaft and its inked tip (the app's `WritingBrush`). */
export function paintWritingBrush(ctx: Ctx, t: Tones): void {
  brush(ctx, [P(8, -9.5), P(-2.5, 3.5)], 3.4, t.clay(0xb98d58), { taper: 60 });
  brush(ctx, [P(8, -9.5), P(-2.5, 3.5)], 0.8, t.line, { alpha: 0.6, taper: 60 });
  brush(ctx, [P(7.4, -8.8), P(8.4, -10)], 2.8, t.line, { taper: 60 });
  const tip = curve(P(-0.6, 2), P(-3.5, 4.5), P(-6.5, 8), P(-9, 11), 8).concat(curve(P(-9, 11), P(-7.5, 7), P(-6, 5.5), P(-4.4, 5.6), 8));
  wash(ctx, tip, t.blackRing);
}

/** A small picture painted into [canvas] at its CSS size, crisp on this screen. */
export function paintSmall(canvas: HTMLCanvasElement, cssSize: number, paint: (ctx: Ctx) => void): void {
  const ratio = window.devicePixelRatio || 1;
  const px = Math.round(cssSize * ratio);
  canvas.width = px;
  canvas.height = px;
  const ctx = canvas.getContext("2d");
  if (!ctx) return;
  ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.clearRect(0, 0, px, px);
  ctx.scale(px / 28, px / 28);
  ctx.translate(14, 14);
  paint(ctx);
}

/** The pieces of the page, painted for [scale] pixels to the unit. */
export class LedgerArt {
  readonly scale: number;
  readonly dark: boolean;
  readonly tones: Tones;
  readonly shadow: Rgb;
  readonly bowl: Sprite;
  /** The bowl's near lip and side alone, laid over the beans; painted once rather than clipped out every frame. */
  readonly bowlLip: Sprite;
  readonly whiteSmall: Sprite[];
  readonly blackSmall: Sprite[];
  readonly whiteLarge: Sprite;
  readonly blackLarge: Sprite;
  readonly jarBack: Sprite;
  readonly jarFront: Sprite;
  readonly seal: Sprite;
  private readonly tinyWhite: Sprite[];
  private readonly tinyBlack: Sprite[];
  /** What lies in the jar, made again only when that changes. */
  readonly jarBeans: HTMLCanvasElement;

  constructor(scale: number, dark: boolean) {
    this.scale = scale;
    this.dark = dark;
    const t = (this.tones = new Tones(dark));
    this.shadow = t.shadow;
    const box = { left: 26, top: 62, right: 314, bottom: 268 };
    this.bowl = sprite(box, scale, (ctx) => paintBowl(ctx, t));
    this.bowlLip = sprite(box, scale, (ctx) => {
      ctx.save();
      bowlFront(ctx);
      ctx.clip();
      paintBowl(ctx, t);
      ctx.restore();
    });
    const beanBox = { left: -BEAN_BOX, top: -BEAN_BOX, right: BEAN_BOX, bottom: BEAN_BOX };
    const bean = (white: boolean, sharp: number, turn: number) => sprite(beanBox, scale * sharp, (ctx) => paintBean(ctx, t, white, turn));
    this.whiteSmall = Array.from({ length: TURNS }, (_, i) => bean(true, 0.75, i * TURN));
    this.blackSmall = Array.from({ length: TURNS }, (_, i) => bean(false, 0.75, i * TURN));
    this.whiteLarge = bean(true, 1.25, SEED_TILT);
    this.blackLarge = bean(false, 1.25, SEED_TILT);
    this.jarBack = sprite(JAR_BOX, scale * JAR_SHARP, (ctx) => paintJarBack(ctx, t));
    this.jarFront = sprite(JAR_BOX, scale * JAR_SHARP, (ctx) => paintJarFront(ctx, t));
    this.seal = sprite(JAR_BOX, scale * JAR_SHARP, (ctx) => paintSeal(ctx, t));
    const tinySharp = (JarShape.BEAN * JAR_SHARP) / BEAN_BODY;
    this.tinyWhite = Array.from({ length: TINY_TURNS }, (_, i) => sprite(beanBox, scale * tinySharp, (ctx) => paintBean(ctx, t, true, (i * TAU) / TINY_TURNS)));
    this.tinyBlack = Array.from({ length: TINY_TURNS }, (_, i) => sprite(beanBox, scale * tinySharp, (ctx) => paintBean(ctx, t, false, (i * TAU) / TINY_TURNS)));
    this.jarBeans = document.createElement("canvas");
    this.jarBeans.width = this.jarBack.image.width;
    this.jarBeans.height = this.jarBack.image.height;
  }

  /** The beans as they lie in the jar, oldest at its foot drawn last, so it lies over those dropped after it. */
  paintJarBeans(slots: JarSlot[], gone: Set<string>): void {
    const s = this.scale * JAR_SHARP;
    const ctx = this.jarBeans.getContext("2d");
    if (!ctx) return;
    ctx.setTransform(1, 0, 0, 1, 0, 0);
    ctx.clearRect(0, 0, this.jarBeans.width, this.jarBeans.height);
    ctx.save();
    ctx.scale(s, s);
    ctx.translate(-JAR_BOX.left, -JAR_BOX.top);
    trace(ctx, jarOutline(1.4));
    ctx.clip();
    ctx.scale(1 / s, 1 / s);
    for (let i = slots.length - 1; i >= 0; i--) {
      const slot = slots[i];
      if (gone.has(slot.bean.id)) continue;
      const list = slot.bean.white ? this.tinyWhite : this.tinyBlack;
      const image = list[(((Math.floor((slot.rot / TAU) * TINY_TURNS)) % TINY_TURNS) + TINY_TURNS) % TINY_TURNS].image;
      ctx.drawImage(image, slot.x * s - image.width / 2, slot.y * s - image.height / 2);
    }
    ctx.restore();
  }
}

// The light the page lies in at this hour, as paper by a window does: rose and gold from the left at dawn, hardly
// anything at noon, amber low from the right at dusk, a cool pool of moonlight at night. Nothing is said of the hour.

type Key = [hour: number, color: number, light: number, dark: number, x: number, y: number];
const KEYS: Key[] = [
  [0, 0xb8c8da, 0.24, 0.1, 0.82, 0.06], [4.5, 0xb8c8da, 0.24, 0.1, 0.82, 0.06], [6, 0xf2cfa0, 0.3, 0.1, 0.12, 0.1], [9, 0xf6e3b8, 0.16, 0.06, 0.25, 0],
  [12, 0xf7ebcf, 0.08, 0.04, 0.5, 0], [15.5, 0xf4ddb0, 0.14, 0.05, 0.7, 0.02], [18, 0xebb57a, 0.3, 0.1, 0.9, 0.14], [19.5, 0xc9b6c8, 0.22, 0.08, 0.85, 0.1],
  [21, 0xb8c8da, 0.24, 0.1, 0.82, 0.06], [24, 0xb8c8da, 0.24, 0.1, 0.82, 0.06],
];

export type HourLight = { color: Rgb; strength: number; x: number; y: number };

/** The light at [minuteOfDay] (0 to 1439), between the hours above. */
export function hourLight(minuteOfDay: number, dark: boolean): HourLight {
  const h = Math.min(1439, Math.max(0, minuteOfDay)) / 60;
  const b = Math.max(1, KEYS.findIndex((k) => k[0] > h));
  const from = KEYS[b - 1];
  const to = KEYS[b];
  const f = Math.min(1, Math.max(0, (h - from[0]) / (to[0] - from[0])));
  const mix = (a: number, z: number) => a + (z - a) * f;
  return { color: lerp(rgb(from[1]), rgb(to[1]), f), strength: dark ? mix(from[3], to[3]) : mix(from[2], to[2]), x: mix(from[4], to[4]), y: mix(from[5], to[5]) };
}

/** The light as a CSS background for a page [width] by [height]: a pool fading out long before its edges. */
export function lightWash(l: HourLight, width: number, height: number): string {
  const r = Math.round(Math.max(width, height) * 0.8);
  return `radial-gradient(circle ${r}px at ${(l.x * 100).toFixed(1)}% ${(l.y * 100).toFixed(1)}%, ${css(l.color, l.strength)} 0%, ${css(l.color, l.strength * 0.45)} 45%, ${css(l.color, 0)} 100%)`;
}
