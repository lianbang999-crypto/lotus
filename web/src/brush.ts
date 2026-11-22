// The 功過格's hand, which the 功課's pictures share, as the app's LedgerArt.kt keeps it: a line that swells and thins as
// a brush's does (a polygon, never a machine's stroke), over washes, and the colours dimmed for a dark page. The counter
// (counterArt.ts) and the 功過格 (ledgerArt.ts) both paint with these, line for line as the app does.

export const TAU = 6.283185;

// Colours, as Compose keeps them: sRGB, mixed in Oklab as its `lerp` mixes them.

export type Rgb = [number, number, number];

export const rgb = (c: number): Rgb => [((c >> 16) & 255) / 255, ((c >> 8) & 255) / 255, (c & 255) / 255];

const toLinear = (v: number) => (v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4));
const toGamma = (v: number) => (v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1 / 2.4) - 0.055);

function oklab([r0, g0, b0]: Rgb): Rgb {
  const r = toLinear(r0), g = toLinear(g0), b = toLinear(b0);
  const l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
  const m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
  const s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
  return [0.2104542553 * l + 0.793617785 * m - 0.0040720468 * s, 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s, 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s];
}

function fromOklab([L, A, B]: Rgb): Rgb {
  const l = (L + 0.3963377774 * A + 0.2158037573 * B) ** 3;
  const m = (L - 0.1055613458 * A - 0.0638541728 * B) ** 3;
  const s = (L - 0.0894841775 * A - 1.291485548 * B) ** 3;
  const c = (v: number) => Math.min(1, Math.max(0, toGamma(v)));
  return [c(4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s), c(-1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s), c(-0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s)];
}

export function lerp(a: Rgb, b: Rgb, f: number): Rgb {
  const x = oklab(a), y = oklab(b);
  return fromOklab([x[0] + (y[0] - x[0]) * f, x[1] + (y[1] - x[1]) * f, x[2] + (y[2] - x[2]) * f]);
}

export const css = ([r, g, b]: Rgb, alpha = 1) => `rgba(${Math.round(r * 255)},${Math.round(g * 255)},${Math.round(b * 255)},${alpha})`;

const WHITE: Rgb = [1, 1, 1];
const BLACK: Rgb = [0, 0, 0];
const NIGHT = rgb(0x121212);
const DEEP_WATER = rgb(0x10252b);

/** The colours, dimmed for a dark page so that nothing glares at night: water most, as there is most of it (`Tones`). */
export class Tones {
  readonly dark: boolean;
  readonly line = rgb(0x8a5233);
  readonly blackRing: Rgb;
  readonly waterLine: Rgb;
  /** A shadow on a dark page is darker than the page, never a glow on it. */
  readonly shadow: Rgb;
  readonly footShadow: Rgb;
  readonly footShadowNear: Rgb;
  readonly footShadowStrength: number;
  readonly shine: Rgb;

  constructor(dark: boolean) {
    this.dark = dark;
    this.blackRing = rgb(dark ? 0x8c7d6e : 0x2a221d);
    this.waterLine = rgb(dark ? 0x6f9498 : 0x7fa3a6);
    this.shadow = dark ? BLACK : rgb(0x6e5338);
    this.footShadow = dark ? BLACK : rgb(0xb99f7e);
    this.footShadowNear = dark ? BLACK : rgb(0xa98c6b);
    this.footShadowStrength = dark ? 2.4 : 1;
    this.shine = dark ? lerp(WHITE, NIGHT, 0.3) : WHITE;
  }

  clay(c: number): Rgb {
    return this.dark ? lerp(rgb(c), NIGHT, 0.28) : rgb(c);
  }

  plant(c: number): Rgb {
    return this.dark ? lerp(rgb(c), NIGHT, 0.32) : rgb(c);
  }

  water(c: number): Rgb {
    return this.dark ? lerp(rgb(c), DEEP_WATER, 0.76) : rgb(c);
  }

  glass(c: number): Rgb {
    return this.dark ? lerp(rgb(c), DEEP_WATER, 0.7) : rgb(c);
  }
}

/** The paper things are written on: a slip, a cap of paper over a jar. */
export const paperOf = (t: Tones): Rgb => (t.dark ? t.clay(0x3a3530) : rgb(0xfbf7ef));

// The brush.

export type Pt = { x: number; y: number };
export type Ctx = CanvasRenderingContext2D;

export const P = (x: number, y: number): Pt => ({ x, y });

export const wobble = (a: number, f: number, p: number) => Math.sin(a * f + p) * 0.6 + Math.sin(a * f * 2.3 + p * 1.7) * 0.4;

export function oval(cx: number, cy: number, rx: number, ry: number, from = 0, to = TAU, n = 60, wob = 0, p = 0): Pt[] {
  const out: Pt[] = [];
  for (let i = 0; i <= n; i++) {
    const a = from + ((to - from) * i) / n;
    const w = wob === 0 ? 0 : wobble(a, 3, p) * wob;
    out.push({ x: cx + (rx + w) * Math.cos(a), y: cy + (ry + (w * ry) / rx) * Math.sin(a) });
  }
  return out;
}

export function curve(a: Pt, b: Pt, c: Pt, d: Pt, n = 18): Pt[] {
  const out: Pt[] = [];
  for (let i = 0; i <= n; i++) {
    const t = i / n;
    const u = 1 - t;
    const k0 = u * u * u, k1 = 3 * u * u * t, k2 = 3 * u * t * t, k3 = t * t * t;
    out.push({ x: a.x * k0 + b.x * k1 + c.x * k2 + d.x * k3, y: a.y * k0 + b.y * k1 + c.y * k2 + d.y * k3 });
  }
  return out;
}

/** [points] turned by [a] radians about the origin. */
export const turned = (points: Pt[], a: number): Pt[] => {
  const c = Math.cos(a);
  const s = Math.sin(a);
  return points.map((p) => P(p.x * c - p.y * s, p.x * s + p.y * c));
};

export function trace(ctx: Ctx, points: Pt[]): void {
  ctx.beginPath();
  ctx.moveTo(points[0].x, points[0].y);
  for (let i = 1; i < points.length; i++) ctx.lineTo(points[i].x, points[i].y);
  ctx.closePath();
}

export function wash(ctx: Ctx, points: Pt[], color: Rgb, alpha = 1): void {
  trace(ctx, points);
  ctx.fillStyle = css(color, alpha);
  ctx.fill();
}

export function inside(ctx: Ctx, points: Pt[], block: () => void): void {
  ctx.save();
  trace(ctx, points);
  ctx.clip();
  block();
  ctx.restore();
}

export type Stops = [number, Rgb, number?][];

export function radial(ctx: Ctx, cx: number, cy: number, radius: number, stops: Stops): CanvasGradient {
  const g = ctx.createRadialGradient(cx, cy, 0, cx, cy, radius);
  for (const [at, c, a] of stops) g.addColorStop(at, css(c, a ?? 1));
  return g;
}

/** Light from the upper left, falling off smoothly: a round thing shaded by a hard-edged wash reads as a marble. */
export function rounded(ctx: Ctx, points: Pt[], at: Pt, radius: number, stops: Stops): void {
  trace(ctx, points);
  ctx.fillStyle = radial(ctx, at.x, at.y, radius, stops);
  ctx.fill();
}

export function disc(ctx: Ctx, cx: number, cy: number, radius: number, stops: Stops): void {
  ctx.beginPath();
  ctx.arc(cx, cy, radius, 0, TAU);
  ctx.fillStyle = radial(ctx, cx, cy, radius, stops);
  ctx.fill();
}

export type BrushOpts = { closed?: boolean; alpha?: number; phase?: number; breath?: number; taper?: number };

/**
 * A line of brush: an outline around [points] whose width breathes, tapering at the ends if it is open. The polygon is
 * what makes it read as drawn by hand rather than stroked by a machine.
 */
export function brush(ctx: Ctx, points: Pt[], width: number, color: Rgb, o: BrushOpts = {}): void {
  const { closed = false, alpha = 1, phase = 0, breath = 9, taper = 7 } = o;
  const n = points.length;
  const left: Pt[] = [];
  const right: Pt[] = [];
  for (let i = 0; i < n; i++) {
    const a = points[Math.max(0, i - 1)];
    const b = points[Math.min(n - 1, i + 1)];
    const d = Math.hypot(b.x - a.x, b.y - a.y) || 1;
    const dx = (b.x - a.x) / d;
    const dy = (b.y - a.y) / d;
    const t = i / (n - 1);
    let k = 0.84 + 0.26 * wobble(t, breath, phase);
    if (!closed) k *= Math.min(1, 0.28 + Math.min(t, 1 - t) * taper);
    const h = (width * k) / 2;
    left.push(P(points[i].x - dy * h, points[i].y + dx * h));
    right.push(P(points[i].x + dy * h, points[i].y - dx * h));
  }
  wash(ctx, left.concat(right.reverse()), color, alpha);
}

/** A lotus petal from its base to its tip, broad at the shoulders. */
export function petal(bx: number, by: number, tx: number, ty: number, w: number): Pt[] {
  const dx = tx - bx;
  const dy = ty - by;
  const d = Math.hypot(dx, dy) || 1;
  const nx = -dy / d;
  const ny = dx / d;
  const base = P(bx, by);
  const tip = P(tx, ty);
  const one = curve(base, P(bx + nx * w * 1.25 + dx * 0.2, by + ny * w * 1.25 + dy * 0.2), P(tx - dx * 0.2 + nx * w * 1.02, ty - dy * 0.2 + ny * w * 1.02), tip, 14);
  const other = curve(tip, P(tx - dx * 0.2 - nx * w * 1.02, ty - dy * 0.2 - ny * w * 1.02), P(bx - nx * w * 1.25 + dx * 0.2, by - ny * w * 1.25 + dy * 0.2), base, 14);
  return one.concat(other);
}

/** A picture painted once into a canvas of its own, [scale] pixels to the unit, with its box in units. */
export type Sprite = { image: HTMLCanvasElement; box: { left: number; top: number; right: number; bottom: number } };

export function sprite(box: Sprite["box"], scale: number, paint: (ctx: Ctx) => void): Sprite {
  const image = document.createElement("canvas");
  image.width = Math.max(1, Math.ceil((box.right - box.left) * scale));
  image.height = Math.max(1, Math.ceil((box.bottom - box.top) * scale));
  const ctx = image.getContext("2d")!;
  ctx.scale(scale, scale);
  ctx.translate(-box.left, -box.top);
  paint(ctx);
  return { image, box };
}

/** A shadow on the ground under something, an oval the app draws the same everywhere. */
export function groundShadow(ctx: Ctx, color: Rgb, s: number, x: number, y: number, rx: number, alpha: number): void {
  ctx.beginPath();
  ctx.ellipse((x + 1.5) * s, y * s, rx * s, rx * 0.36 * s, 0, 0, TAU);
  ctx.fillStyle = css(color, alpha);
  ctx.fill();
}
