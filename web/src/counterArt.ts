// The string of beads and the wooden fish, painted as the app paints them (feature/nianfo/CounterArt.kt, the brush
// helpers of LedgerArt.kt, and CounterCanvas.kt's drawing), line for line on a 2D canvas: a line that swells and thins as
// a brush's does, over washes, in the 功過格's hand. Each piece is painted once into a canvas of its own at the size it
// is shown (a sprite), and a frame only places them; nothing is painted again for a frame's sake.

import { type Ctx, P, type Pt, type Rgb, type Sprite, TAU, Tones, brush, css, curve, disc, groundShadow, inside, oval, rgb, rounded, sprite, trace, wash } from "./brush.ts";
import { ARC_SECONDS, type CounterStage, MalaRing, handledOf } from "./counterStage.ts";

export type CounterMode = "mala" | "fish";

const DEG = Math.PI / 180;

// The pieces.


/** The sizes beads are painted at, smallest first. */
const BEAD_SIZES = [4, 8, 20];

export function paintBead(ctx: Ctx, t: Tones, r: number, guru: boolean, worn: boolean): void {
  const shape = oval(0, 0, r, r, 0, TAU, 48, r * 0.012, guru ? 1 : 0);
  const tones = guru ? [0xd2a06b, 0xb9824f, 0x96623a, 0x7e4f2d]
    // Handled: a warmer, deeper wood, still lighter than the guru bead's.
    : worn ? [0xddb283, 0xc28f5d, 0xa2703f, 0x885c35]
    : [0xe3c196, 0xcba070, 0xad7f4f, 0x966b41];
  rounded(ctx, shape, P(-r * 0.36, -r * 0.42), r * 1.62, [[0, t.clay(tones[0])], [0.42, t.clay(tones[1])], [0.8, t.clay(tones[2])], [1, t.clay(tones[3])]]);
  inside(ctx, shape, () => {
    // The grain of the wood, only where a bead is large enough to show it.
    if (r > 6) {
      for (let i = 0; i < 4; i++) {
        const y = -r * 0.55 + i * r * 0.42;
        brush(ctx, oval(r * 0.1, y - r * 0.55, r * 1.25, r * 0.62, 0.5, 2.6, 14), r * 0.045, t.line, { alpha: 0.16, phase: i, taper: 3 });
      }
    }
    brush(ctx, curve(P(-r * 0.6, -r * 0.26), P(-r * 0.54, -r * 0.5), P(-r * 0.34, -r * 0.64), P(-r * 0.1, -r * 0.66), 10), r * 0.13, t.shine,
      { alpha: worn ? 0.9 : 0.72, taper: 4 });
  });
  brush(ctx, shape, Math.max(0.5, r * 0.1), t.line, { closed: true, phase: guru ? 2 : 1, breath: 6 });
}

function paintTassel(ctx: Ctx, t: Tones): void {
  [-0.24, 0, 0.24].forEach((d, i) => {
    const c = i === 1 ? 0xb9604d : 0xa95442;
    brush(ctx, curve(P(0, 0), P(d * 10, 16), P(d * 18, 34), P(d * 26, 54), 12), 3.4, t.clay(c), { phase: d * 9, taper: 6 });
  });
}

/**
 * A round body of dark lacquer, turned a little aside on a soft apricot cushion. Everything carved on it follows the
 * sphere: scales over the back, the long mouth as one line of latitude, two lines of gold at the foot. It is turned so
 * that the mouth never sits square under anything: this has no face, and must not seem to.
 */
function paintWoodenFish(ctx: Ctx, t: Tones): void {
  const c = 170;
  const y = 252;
  const rx = 111;
  const ry = 93;
  const gold = rgb(t.dark ? 0xb0935e : 0xc9a566);
  const carve = rgb(t.dark ? 0x22110a : 0x2e140a);
  const inner = rgb(t.dark ? 0x0c0705 : 0x120905);
  const edge = rgb(t.dark ? 0x7a4a30 : 0x2e160c);
  /** A point on the sphere: latitude down from the equator, longitude across, both in radians. */
  const on = (lat: number, lon: number): Pt => {
    const across = rx * Math.cos(lat);
    return P(c + across * Math.sin(lon), y + ry * Math.sin(lat) + across * 0.14 * Math.cos(lon));
  };

  // The cushion: one soft, full shape, not a plate.
  wash(ctx, oval(c + 4, y + 110, 128, 12, 0, TAU, 50, 1, 2), t.footShadow, 0.28 * t.footShadowStrength);
  const cushion: Pt[] = [];
  for (let i = 0; i <= 90; i++) {
    const a = (TAU * i) / 90;
    const ca = Math.cos(a);
    const sa = Math.sin(a);
    cushion.push(P(c + 125 * Math.sign(ca || 1) * Math.pow(Math.abs(ca), 0.72), y + 83 + 26 * Math.sign(sa || 1) * Math.pow(Math.abs(sa), 0.82)));
  }
  rounded(ctx, cushion, P(c - 26, y + 66), 158, [[0, t.plant(0xf0ddb4)], [0.5, t.plant(0xe2c48e)], [0.86, t.plant(0xc8a36a)], [1, t.plant(0xb08a54)]]);
  brush(ctx, oval(c, y + 84, 117, 20, 0.16, 2.98, 34, 0.3, 3), 1.2, t.plant(0xa07b47), { alpha: 0.75, taper: 7 });
  brush(ctx, cushion, 2, t.line, { closed: true, phase: 1.5, breath: 6 });
  // Where the fish presses into it: a shade with no edge.
  ctx.save();
  ctx.translate(c + 3, y + 79);
  ctx.scale(1, 0.17);
  ctx.translate(-(c + 3), -(y + 79));
  const press = t.plant(0x6e4e26);
  disc(ctx, c + 3, y + 79, 108, [[0, press, 0.8], [0.62, press, 0.55], [1, press, 0]]);
  ctx.restore();

  const body = oval(c, y, rx, ry, 0, TAU, 120, 0.5, 3);
  rounded(ctx, body, P(c - 42, y - 44), 188, [[0, t.clay(0x9a4a32)], [0.34, t.clay(0x782f20)], [0.72, t.clay(0x531c14)], [1, t.clay(0x36100b)]]);
  inside(ctx, body, () => {
    // Light coming back off the cushion, and a broad sheen, before anything is carved over them.
    const back = t.clay(0xb5583f);
    disc(ctx, c + 66, y + 74, 62, [[0, back, 0.34], [1, back, 0]]);
    disc(ctx, c - 46, y - 44, 66, [[0, t.shine, 0.16], [1, t.shine, 0]]);
    ctx.save();
    ctx.translate(c, y);
    ctx.rotate(-4.5 * DEG);
    ctx.translate(-c, -y);
    // The scales: each row a line of latitude, narrowing as it turns away.
    const spacing = 24;
    for (let row = 0; row < 5; row++) {
      const lat = (-64 + row * 13.6) * DEG;
      const across = rx * Math.cos(lat);
      const step = spacing / across;
      const start = row % 2 === 0 ? 0 : step / 2;
      let k = -40;
      while (k <= 40) {
        const lon = start + k * step + 7 * DEG;
        k++;
        if (Math.abs(lon) > 86 * DEG) continue;
        const turn = Math.cos(lon);
        const p = on(lat, lon);
        const w = (spacing / 2) * Math.pow(turn, 0.8);
        brush(ctx, oval(p.x, p.y - 5, w, 10, 0.3, 2.84, 12), 1.15, carve, { alpha: 0.78 * Math.min(1, turn * 1.8), phase: k + row, taper: 3 });
      }
    }
    // The foot: two fine lines of gold, and nothing more.
    [37, 42].forEach((lat, i) => {
      const line: Pt[] = [];
      for (let k = 0; k <= 48; k++) line.push(on(lat * DEG, (-86 + (172 * k) / 48) * DEG));
      brush(ctx, line, i === 0 ? 1.5 : 0.9, gold, { alpha: 0.72, phase: i + 2, taper: 6 });
    });
    // The mouth: one line of latitude, narrow in the middle and opening to a round end each side.
    const mouthLat = 13 * DEG;
    const from = -56 * DEG;
    const to = 62 * DEG;
    const along: Pt[] = [];
    for (let k = 0; k <= 60; k++) along.push(on(mouthLat, from + ((to - from) * k) / 60));
    const opening = (i: number) => 1.5 + 3.9 * Math.pow(Math.abs(i - 30) / 30, 10);
    const upper = along.map((p, i) => P(p.x, p.y - opening(i)));
    const lower = along.map((p, i) => P(p.x, p.y + opening(i)));
    wash(ctx, upper.concat([...lower].reverse()), inner);
    wash(ctx, oval(along[0].x, along[0].y, 5.4, 5.4, 0, TAU, 20), inner);
    wash(ctx, oval(along[60].x, along[60].y, 5.4, 5.4, 0, TAU, 20), inner);
    // A thin lip below, catching the light; the upper edge stays in shadow.
    brush(ctx, lower.map((p) => P(p.x, p.y + 1.5)), 1.3, t.clay(0xc07c58), { alpha: 0.72, taper: 7 });
    ctx.restore();
  });
  // One clean stroke of light where lacquer turns away.
  brush(ctx, curve(P(c - 50, y - 76), P(c - 72, y - 66), P(c - 92, y - 46), P(c - 102, y - 24), 16), 2.8, t.shine, { alpha: 0.36, taper: 4 });
  brush(ctx, body, 2.4, edge, { closed: true, phase: 0.6, breath: 6 });
}

/** The mallet, its pivot at the origin and its head out to the left: a slim dark handle and a turned wooden head. */
function paintMallet(ctx: Ctx, t: Tones): void {
  const handle = curve(P(-112, -2.4), P(-70, -2.2), P(-30, -2.5), P(0, -3), 12)
    .concat(oval(0, 0, 3, 3, -1.57, 1.57, 10), curve(P(0, 3), P(-30, 2.5), P(-70, 2.2), P(-112, 2.4), 12));
  trace(ctx, handle);
  const g = ctx.createLinearGradient(0, -3, 0, 3);
  g.addColorStop(0, css(t.clay(0xae8056)));
  g.addColorStop(0.5, css(t.clay(0x8f6339)));
  g.addColorStop(1, css(t.clay(0x6e4726)));
  ctx.fillStyle = g;
  ctx.fill();
  brush(ctx, handle, 1.2, t.line, { closed: true, phase: 1, breath: 6 });
  const head = oval(-124, 0, 16, 14.5, 0, TAU, 40, 0.3, 1);
  rounded(ctx, head, P(-130, -6), 28, [[0, t.clay(0xe2c49a)], [0.48, t.clay(0xc39868)], [1, t.clay(0x8f6a3e)]]);
  inside(ctx, head, () => {
    brush(ctx, curve(P(-134, -9), P(-130, -11.5), P(-125, -12), P(-120, -11), 8), 1.8, t.shine, { alpha: 0.55, taper: 4 });
  });
  brush(ctx, head, 1.8, t.line, { closed: true, phase: 2, breath: 6 });
  // The collar where the handle meets the head.
  wash(ctx, oval(-108.5, 0, 2.2, 3.8, 0, TAU, 14), t.clay(0x5f3b1e));
}

/** The pieces of one mode, painted once at [scale] pixels to the unit. */
export class CounterArt {
  readonly mode: CounterMode;
  readonly scale: number;
  readonly dark: boolean;
  readonly shadow: Rgb;
  readonly line: Rgb;
  /** A bead at three sizes, each drawn for its size, so that a far one is not a large one shrunk to mud. */
  readonly beads: Sprite[] = [];
  readonly guru: Sprite[] = [];
  /** The same bead after the thumb has passed it: darker and with more sheen, as handled wood is. */
  readonly worn: Sprite[] = [];
  readonly tassel: Sprite | null = null;
  readonly fish: Sprite | null = null;
  readonly mallet: Sprite | null = null;

  constructor(mode: CounterMode, scale: number, dark: boolean) {
    this.mode = mode;
    this.scale = scale;
    this.dark = dark;
    const t = new Tones(dark);
    this.shadow = t.shadow;
    this.line = t.line;
    if (mode === "mala") {
      for (const r of BEAD_SIZES) {
        // Each is painted at the size it will mostly be shown, a little over so that it stays sharp.
        const box = { left: -r * 1.4, top: -r * 1.4, right: r * 1.4, bottom: r * 1.4 };
        this.beads.push(this.sprite(box, (ctx) => paintBead(ctx, t, r, false, false)));
        this.guru.push(this.sprite(box, (ctx) => paintBead(ctx, t, r, true, false)));
        this.worn.push(this.sprite(box, (ctx) => paintBead(ctx, t, r, false, true)));
      }
      this.tassel = this.sprite({ left: -14, top: -2, right: 14, bottom: 58 }, (ctx) => paintTassel(ctx, t));
    } else {
      this.fish = this.sprite({ left: 30, top: 150, right: 318, bottom: 378 }, (ctx) => paintWoodenFish(ctx, t));
      this.mallet = this.sprite({ left: -146, top: -22, right: 8, bottom: 22 }, (ctx) => paintMallet(ctx, t));
    }
  }

  private sprite(box: Sprite["box"], paint: (ctx: Ctx) => void): Sprite {
    return sprite(box, this.scale, paint);
  }

}

// Drawing a frame: only placing what was painted.

function piece(ctx: Ctx, sprite: Sprite, s: number): void {
  ctx.drawImage(sprite.image, sprite.box.left * s, sprite.box.top * s);
}

/** A sprite placed at (x, y) in units and drawn [by] times the size it was painted. */
function placed(ctx: Ctx, sprite: Sprite, art: CounterArt, x: number, y: number, by = 1, alpha = 1): void {
  const s = art.scale;
  ctx.save();
  ctx.translate(x * s, y * s);
  ctx.scale(by, by);
  ctx.globalAlpha = alpha;
  ctx.drawImage(sprite.image, sprite.box.left * s, sprite.box.top * s);
  ctx.restore();
}

function softShadow(ctx: Ctx, art: CounterArt, x: number, y: number, rx: number, alpha: number): void {
  groundShadow(ctx, art.shadow, art.scale, x, y, rx, alpha);
}

/** The guru bead's least size in the string's units: about half its size at the thumb. */
const GURU_LEAST = 7;
/** The tassel's least size, against the size it was painted. */
const TASSEL_LEAST = 0.5;

function drawMala(ctx: Ctx, stage: CounterStage, art: CounterArt): void {
  const s = art.scale;
  const hx = MalaRing.CX * s;
  const hy = (MalaRing.CY - MalaRing.RY) * s;
  ctx.save();
  ctx.translate(hx, hy);
  ctx.rotate(stage.swing);
  ctx.translate(-hx, -hy);
  const offset = stage.shown % MalaRing.BEADS;
  const list = Array.from({ length: MalaRing.BEADS }, (_, i) => ({ i, at: MalaRing.at((i - offset) / MalaRing.BEADS) }));
  ctx.beginPath();
  list.forEach((b, k) => (k === 0 ? ctx.moveTo(b.at.x * s, b.at.y * s) : ctx.lineTo(b.at.x * s, b.at.y * s)));
  ctx.closePath();
  ctx.strokeStyle = css(art.line, 0.55);
  ctx.lineWidth = 1.1 * s;
  ctx.stroke();
  const thumbX = MalaRing.CX;
  const thumbY = MalaRing.CY + MalaRing.RY;
  const handled = handledOf(stage.shown);
  // The guru bead is the largest whatever its place, so that the string's start reads even at its far side.
  list.sort((a, b) => (a.i === 0 ? Infinity : a.at.r) - (b.i === 0 ? Infinity : b.at.r));
  for (const b of list) {
    const isGuru = b.i === 0;
    const near = Math.max(0, 1 - Math.hypot(b.at.x - thumbX, b.at.y - thumbY) / 24);
    const sized = isGuru ? Math.max(b.at.r * 1.32, GURU_LEAST) : b.at.r;
    const r = sized * (1 - 0.07 * stage.press * near);
    if (b.at.r > 6) softShadow(ctx, art, b.at.x, b.at.y + r * 0.9, r * 0.92, 0.16 * Math.min(1, (b.at.r - 6) / 5));
    // The tassel hangs from it at a size that still reads as cords, never a scratch of red.
    if (isGuru && art.tassel) placed(ctx, art.tassel, art, b.at.x, b.at.y + r * 0.7, Math.max(r / MalaRing.NEAR, TASSEL_LEAST));
    // The nearest size painted that is not smaller; the far beads fade a little, as far things do.
    let index = BEAD_SIZES.findIndex((z) => z >= r);
    if (index < 0) index = BEAD_SIZES.length - 1;
    const by = r / BEAD_SIZES[index];
    const fade = 0.74 + 0.26 * Math.min(1, (sized - 2) / 8);
    if (isGuru) {
      placed(ctx, art.guru[index], art, b.at.x, b.at.y, by, fade);
      continue;
    }
    // A bead the thumb has passed this string is darker and brighter, as beads grow with handling.
    const worn = Math.min(1, Math.max(0, handled - b.i + 1));
    if (worn < 1) placed(ctx, art.beads[index], art, b.at.x, b.at.y, by, fade);
    if (worn > 0) placed(ctx, art.worn[index], art, b.at.x, b.at.y, by, fade * worn);
  }
  ctx.restore();
}

const MALLET_PIVOT = P(296, 112);

function drawFish(ctx: Ctx, stage: CounterStage, art: CounterArt): void {
  const s = art.scale;
  const e = stage.give;
  if (art.fish) {
    ctx.save();
    ctx.translate(170 * s, 334 * s);
    ctx.scale(1 + 0.018 * e, 1 - 0.03 * e);
    ctx.translate(-170 * s, -334 * s);
    piece(ctx, art.fish, s);
    ctx.restore();
  }
  for (const at of stage.arcs) {
    const p = (stage.clock - at) / ARC_SECONDS;
    if (p < 0 || p > 1) continue;
    const rr = 30 + p * 44;
    for (const side of [-1, 1]) {
      const sweep = 50;
      const start = side < 0 ? 180 + 8 : 360 - 8 - sweep;
      ctx.beginPath();
      ctx.ellipse(170 * s, 160 * s, rr * 1.5 * s, rr * 0.72 * s, 0, start * DEG, (start + sweep) * DEG);
      ctx.strokeStyle = css(art.line, (1 - p) * 0.55);
      ctx.lineWidth = (1.7 - p * 0.7) * s;
      ctx.stroke();
    }
  }
  if (art.mallet) {
    ctx.save();
    ctx.translate(MALLET_PIVOT.x * s, MALLET_PIVOT.y * s);
    ctx.rotate(stage.mallet);
    piece(ctx, art.mallet, s);
    ctx.restore();
  }
}

/** The part of the art's units each mode needs: the fish keeps a margin of white round it, as the app's does. */
export const ROOM: Record<CounterMode, { left: number; top: number; width: number; height: number }> = {
  // Down to the tassel's end when the guru bead hangs at the thumb.
  mala: { left: 0, top: 4, width: 340, height: 464 },
  fish: { left: -35, top: 62, width: 410, height: 318 },
};

/** Where the middle of the string falls in its room, as a fraction of the room's height. */
export const MALA_MIDDLE = (MalaRing.CY - ROOM.mala.top) / ROOM.mala.height;

/** The mode's picture as it stands now, fitted into a canvas of [width] by [height] pixels with [room] (by default its own). */
export function drawCounter(ctx: Ctx, stage: CounterStage, art: CounterArt, width: number, height: number, room = ROOM[art.mode]): void {
  ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.clearRect(0, 0, width, height);
  const s = art.scale;
  ctx.translate((width - room.width * s) / 2 - room.left * s, (height - room.height * s) / 2 - room.top * s);
  ctx.imageSmoothingQuality = "high";
  if (art.mode === "mala") drawMala(ctx, stage, art);
  else drawFish(ctx, stage, art);
}

/** Pixels to the unit for [room] in a canvas of [width] by [height]. */
export const scaleFor = (mode: CounterMode, width: number, height: number, room = ROOM[mode]) => Math.min(width / room.width, height / room.height);
