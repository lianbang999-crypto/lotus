// The beans in the bowl, as the app's feature/nianfo/BeanPile.kt: they fall, bounce a little, roll towards the middle and
// push each other aside. Plain arithmetic on a fixed step, so that the same beans in the same order always come to rest
// in the same places and a page opened again finds them where they were; no colour is treated differently from the
// other. Past ACTIVE beans the oldest stop moving and lie under the rest, so a full day is never a full bowl and never
// slows the page. There is no tilt on the web: a computer is not held.

import { mix } from "./counterStage.ts";

/**
 * The bowl as the beans know it, in the units the page is drawn in (340 wide). Seen from a little above, its floor is a
 * disc squashed by SQUASH: u runs across it, v from its back to its front, and the floor dips DEPTH towards the middle.
 */
export const BowlShape = {
  CENTER_X: 170,
  RIM_Y: 124,
  RIM_RX: 122,
  RIM_RY: 52,
  HEIGHT: 124,
  DEPTH: 20,
  /** How far from the middle a bean's centre can roll across the bowl. */
  FLOOR: 100,
  /** Front to back the walls come sooner: a bean at the back lies inside the rim's line, not on it. */
  WALLS: 1.2,
  BEAN: 10.5,
  SQUASH: 52 / 122,
  /** Where on the page the floor lies under (u, v). */
  groundY(u: number, v: number): number {
    const rho = Math.hypot(u, v) / 100;
    return 124 + v * (52 / 122) + 20 * (1 - rho * rho);
  },
};

/** A string's hash as Java's `String.hashCode`, so that a bean lies as it lies on the phone. */
export function javaHash(s: string): number {
  let h = 0;
  for (let i = 0; i < s.length; i++) h = (Math.imul(h, 31) + s.charCodeAt(i)) | 0;
  return h;
}

/** A bean in the bowl. [lively] is how long more it may roll by itself; when it runs out it stays where it lies. */
export class PiledBean {
  readonly id: string;
  readonly white: boolean;
  readonly seed: number;
  u = 0;
  v = 0;
  z = 0;
  vu = 0;
  vv = 0;
  vz = 0;
  rot = 0;
  lively = 0;
  /** Where on the floor it gathers, across the bowl: the middle. */
  home = 0;
  /** How hard it has just landed, for the moment it gives under its own weight; dies away at once. */
  squash = 0;

  constructor(id: string, white: boolean, seed: number) {
    this.id = id;
    this.white = white;
    this.seed = seed;
  }
}

/** Where a bean came to rest, kept while the page is open so that it is found there again. */
export type BeanRest = { u: number; v: number; rot: number };

const STEP = 1 / 120;
const GRAVITY = 1500;
const DEPTH_ROOM = 0.58;
const ACTIVE = 70;
const SETTLING_STEPS = 140;

export class BeanPile {
  private readonly all: PiledBean[] = [];
  private carried = 0;

  get beans(): readonly PiledBean[] {
    return this.all;
  }

  has(id: string): boolean {
    return this.all.some((b) => b.id === id);
  }

  /** A bean falling into the bowl from [z] above the floor at (u, v). */
  drop(id: string, white: boolean, u: number, v: number, z: number): void {
    const seed = javaHash(id);
    const b = new PiledBean(id, white, seed);
    b.u = u;
    b.v = v;
    b.z = Math.max(0, z);
    b.vz = -80;
    b.vu = (mix(seed + 5) - 0.5) * 40;
    b.vv = (mix(seed + 6) - 0.5) * 30;
    b.rot = mix(seed + 2) * 6;
    b.lively = 1.1;
    this.all.push(b);
    this.stillTheOldest();
  }

  /** A bean that has already come to rest: where it lay before, or where falling would bring it. */
  settle(id: string, white: boolean, rest?: BeanRest): void {
    const seed = javaHash(id);
    const b = new PiledBean(id, white, seed);
    this.all.push(b);
    this.stillTheOldest();
    if (rest) {
      b.u = rest.u;
      b.v = rest.v;
      b.rot = rest.rot;
      return;
    }
    const a = mix(seed) * 6.283;
    const d = 8 + mix(seed + 9) * 26;
    b.u = Math.cos(a) * d;
    b.v = Math.sin(a) * d;
    b.z = 36;
    b.rot = mix(seed + 2) * 6;
    b.lively = 0.9;
    for (let i = 0; i < SETTLING_STEPS; i++) this.tick();
    this.hush();
  }

  /** A bean turned over to the other colour where it lies, keeping its place; [hop] lifts it a little as it turns. */
  turnOver(id: string, white: boolean, hop: boolean): void {
    const i = this.all.findIndex((b) => b.id === id);
    if (i < 0 || this.all[i].white === white) return;
    const was = this.all[i];
    const b = new PiledBean(id, white, was.seed);
    b.u = was.u;
    b.v = was.v;
    b.z = was.z;
    b.rot = was.rot;
    b.home = was.home;
    if (hop && i >= this.firstActive()) {
      b.vz = 200;
      b.lively = 0.3;
    }
    this.all[i] = b;
  }

  remove(id: string): void {
    const i = this.all.findIndex((b) => b.id === id);
    if (i >= 0) this.all.splice(i, 1);
    for (const b of this.all) b.lively = Math.max(b.lively, 0.5);
  }

  /** Takes a bean out with no stir among the others, as when many go at once. */
  lift(id: string): void {
    const i = this.all.findIndex((b) => b.id === id);
    if (i >= 0) this.all.splice(i, 1);
  }

  clear(): void {
    this.all.length = 0;
  }

  /** Everything at once, as when animations are off: what is moving lies still where it would have come to rest. */
  rest(): void {
    for (let i = 0; i < SETTLING_STEPS; i++) this.tick();
    this.hush();
  }

  restOf(b: PiledBean): BeanRest {
    return { u: b.u, v: b.v, rot: b.rot };
  }

  /** A click on the bowl: everything in it hops. */
  jolt(): void {
    for (let i = this.firstActive(); i < this.all.length; i++) {
      const b = this.all[i];
      b.vz += 120 + mix(b.seed) * 170;
      b.vu += (mix(b.seed + 3) - 0.5) * 70;
      b.vv += (mix(b.seed + 4) - 0.5) * 50;
      b.lively = 0.7;
    }
  }

  /** Whether anything is moving still. */
  get moving(): boolean {
    for (let i = this.firstActive(); i < this.all.length; i++) {
      const b = this.all[i];
      if (b.z > 0 || b.vz !== 0 || b.lively > 0 || b.squash > 0) return true;
    }
    return false;
  }

  /** The bean nearest (x, y) on the page, within reach of a finger. */
  at(x: number, y: number, reach: number): PiledBean | null {
    let best: PiledBean | null = null;
    let bestD = reach;
    for (const b of this.all) {
      const d = Math.hypot(x - (BowlShape.CENTER_X + b.u), y - (BowlShape.groundY(b.u, b.v) - b.z));
      if (d <= bestD) {
        bestD = d;
        best = b;
      }
    }
    return best;
  }

  advance(dt: number): void {
    // A pile that has stopped is left alone: nothing to work out, and nothing to creep.
    if (!this.moving) {
      this.carried = 0;
      return;
    }
    this.carried = Math.min(this.carried + dt, STEP * 8);
    while (this.carried >= STEP) {
      this.tick();
      this.carried -= STEP;
    }
  }

  private firstActive(): number {
    return Math.max(0, this.all.length - ACTIVE);
  }

  /** The bean that has just fallen out of those that move lies down where it is: nothing would ever bring it to rest. */
  private stillTheOldest(): void {
    const i = this.all.length - ACTIVE - 1;
    if (i < 0) return;
    const b = this.all[i];
    b.z = 0;
    b.vz = 0;
    b.vu = 0;
    b.vv = 0;
    b.lively = 0;
    b.squash = 0;
  }

  private hush(): void {
    for (const b of this.all) {
      b.z = 0;
      b.vz = 0;
      b.vu = 0;
      b.vv = 0;
      b.lively = 0;
      b.squash = 0;
    }
  }

  private tick(): void {
    const from = this.firstActive();
    const all = this.all;
    const n = all.length;
    for (let i = from; i < n; i++) {
      const b = all[i];
      b.squash = Math.max(0, b.squash - STEP * 7);
      b.vz -= GRAVITY * STEP;
      b.z += b.vz * STEP;
      if (b.z <= 0) {
        if (b.vz < -70) b.squash = Math.min(1, -b.vz / 420);
        b.z = 0;
        b.vz = b.vz < -26 ? -b.vz * 0.36 : 0;
        if (b.lively > 0) {
          b.vu -= (b.u - b.home) * 3.2 * STEP;
          b.vv -= b.v * 3.2 * STEP;
          b.vu *= 1 - 1.5 * STEP;
          b.vv *= 1 - 1.5 * STEP;
          b.lively = Math.max(0, b.lively - STEP);
        } else {
          b.vu = 0;
          b.vv = 0;
        }
      }
      b.u += b.vu * STEP;
      b.v += b.vv * STEP;
      b.rot += ((b.vu * 0.9 + b.vv * 0.3) * STEP) / BowlShape.BEAN;
    }
    for (let k = 0; k < 2; k++) {
      for (let i = from; i < n; i++) {
        for (let j = i + 1; j < n; j++) {
          const a = all[i];
          const b = all[j];
          if (Math.abs(a.z - b.z) > 18) continue;
          // Across the floor beans meet at full width; front to back the view squashes them, so they keep more room.
          const du = b.u - a.u;
          const dv = (b.v - a.v) * DEPTH_ROOM;
          const d = Math.max(Math.hypot(du, dv), 0.01);
          const m = BowlShape.BEAN * 2.14;
          if (d >= m) continue;
          const nu = du / d;
          const nv = dv / d;
          const p = (m - d) / 2;
          a.u -= nu * p;
          a.v -= (nv * p) / DEPTH_ROOM;
          b.u += nu * p;
          b.v += (nv * p) / DEPTH_ROOM;
          const rv = (b.vu - a.vu) * nu + (b.vv - a.vv) * nv;
          if (rv < -14) {
            const q = -rv * 0.62;
            a.vu -= q * nu;
            a.vv -= q * nv;
            b.vu += q * nu;
            b.vv += q * nv;
            // Only a real knock wakes a neighbour: beans merely leaning together must be let come to rest.
            if (rv < -40) {
              a.lively = Math.max(a.lively, 0.45);
              b.lively = Math.max(b.lively, 0.45);
            }
            if (rv < -60) a.vz += -rv * 0.12;
          }
        }
      }
      for (let i = from; i < n; i++) {
        const b = all[i];
        const d = Math.hypot(b.u, b.v * BowlShape.WALLS);
        if (d <= BowlShape.FLOOR) continue;
        b.u *= BowlShape.FLOOR / d;
        b.v *= BowlShape.FLOOR / d;
        const w = Math.max(Math.hypot(b.u, b.v * BowlShape.WALLS * BowlShape.WALLS), 0.01);
        const nu = b.u / w;
        const nv = (b.v * BowlShape.WALLS * BowlShape.WALLS) / w;
        const vn = b.vu * nu + b.vv * nv;
        if (vn > 0) {
          b.vu -= 1.42 * vn * nu;
          b.vv -= 1.42 * vn * nv;
        }
      }
    }
  }
}

/** Where a bean with this id falls if nothing says otherwise (the app's `landingOf`). */
export function landingOf(id: string): { u: number; v: number } {
  const s = javaHash(id);
  const a = mix(s) * 6.283;
  const d = 6 + mix(s + 9) * 30;
  return { u: Math.cos(a) * d, v: Math.sin(a) * d };
}
