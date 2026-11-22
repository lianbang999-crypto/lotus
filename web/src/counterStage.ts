// What moves on the counter's page, as the app's feature/nianfo/CounterStage (held to its CounterStageTest by
// web/test/counterStage.test.ts). It only ever follows the count that is kept, and a tap's own small answer: a write that
// failed moves no bead, and nothing here can add to a count or hold one up. All of it comes to rest: a page left alone
// asks for no frame, however long the sitting. Only the string of beads and the wooden fish are here; the lotus is
// exchanged on the phone.

/** Where a bead of the string lies, and how large it looks. */
export type BeadAt = { x: number; y: number; r: number };

/**
 * A string of 108 beads leaning away: large where the thumb is, at its foot, small far off. Neighbours touch all the way
 * round, so they are spaced by their sizes, and [at] finds a bead by its place along the string.
 */
export const MalaRing = (() => {
  const BEADS = 108;
  const CX = 170;
  const CY = 196;
  const RX = 130;
  const RY = 176;
  const NEAR = 14.5;
  const POWER = 2.3;
  const STEPS = 1500;
  const xs = new Float64Array(STEPS + 1);
  const ys = new Float64Array(STEPS + 1);
  const lengths = new Float64Array(STEPS + 1);
  const places = new Float64Array(STEPS + 1);
  let length = 0;
  for (let i = 0; i <= STEPS; i++) {
    const a = (6.283185 * i) / STEPS;
    xs[i] = CX + RX * Math.sin(a);
    ys[i] = CY + RY * Math.cos(a);
    if (i > 0) length += Math.hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]);
    lengths[i] = length;
  }
  const total = length;
  const size = (l: number, furthest: number) => {
    const d = Math.min(l, total - l) / (total / 2);
    return furthest + (NEAR - furthest) * Math.pow(1 - d, POWER);
  };
  const fitted = (furthest: number) => {
    let n = 0;
    for (let i = 1; i <= STEPS; i++) n += (lengths[i] - lengths[i - 1]) / (2 * size(lengths[i], furthest));
    return n;
  };
  // The size of the furthest bead, found so that exactly 108 go round.
  let low = 0.5;
  let high = 8;
  for (let k = 0; k < 40; k++) {
    const middle = (low + high) / 2;
    if (fitted(middle) > BEADS) low = middle;
    else high = middle;
  }
  const far = (low + high) / 2;
  let so = 0;
  for (let i = 1; i <= STEPS; i++) {
    so += (lengths[i] - lengths[i - 1]) / (2 * size(lengths[i], far));
    places[i] = so;
  }
  for (let i = 0; i <= STEPS; i++) places[i] /= so;

  /** The place [u] along the string, 0 at its foot, going round to 1. */
  const at = (u: number): BeadAt => {
    const place = u - Math.floor(u);
    let a = 0;
    let b = STEPS;
    while (b - a > 1) {
      const m = (a + b) >>> 1;
      if (places[m] <= place) a = m;
      else b = m;
    }
    // Between two steps of the table: a bead creeping along must not move by jerks.
    const k = (place - places[a]) / Math.max(places[b] - places[a], 1e-7);
    return { x: xs[a] + (xs[b] - xs[a]) * k, y: ys[a] + (ys[b] - ys[a]) * k, r: size(lengths[a] + (lengths[b] - lengths[a]) * k, far) };
  };
  return { BEADS, CX, CY, RX, RY, NEAR, far, at };
})();

/**
 * How many beads of the string in hand the thumb has passed, as the picture shows the count: all of them once a string
 * is complete, until the next 聲 begins another.
 */
export function handledOf(shown: number): number {
  if (shown <= 0) return 0;
  const p = shown % MalaRing.BEADS;
  return p < 1e-6 ? MalaRing.BEADS : p;
}

export const MALLET_REST = 0.1;
export const MALLET_DOWN = -0.265;
const MALLET_FALL = 0.05;
export const ARC_SECONDS = 0.5;
const HAND_MS = 2_000;
/** More than this at once (a number set right, say) is simply there: no spinning through it. */
const FURTHEST_MOVED = MalaRing.BEADS * 3;

/** A number's own fixed scatter, 0 to 1, as the app's `mix` (BeanPile.kt): Int arithmetic that wraps as Kotlin's does. */
export function mix(n: number): number {
  let h = Math.imul(n | 0, -1640531535);
  h ^= h >>> 13;
  h = Math.imul(h, 1540483477);
  return ((h >>> 4) % 1000) / 1000;
}

export class CounterStage {
  /** Whether anything is moving, so frames are wanted at all. */
  awake = false;
  count = 0;
  /** The count as the picture shows it, on its way to [count]. */
  shown = 0;
  clock = 0;
  /** The bead under the thumb giving a little. */
  press = 0;
  /** The string's swing, in radians. */
  swing = 0;
  private swingSpeed = 0;
  /** The mallet's angle, and the wooden fish giving under it. */
  mallet = MALLET_REST;
  give = 0;
  private fallingFor = 0;
  readonly arcs: number[] = [];

  private known = false;
  private handAt = -Infinity;
  private still = false;
  /** When the hand last moved the count: performance.now() in the page, anything steady in tests. */
  now: () => number = () => (typeof performance === "object" ? performance.now() : Date.now());

  private wake(): void {
    if (!this.still) this.awake = true;
  }

  sleep(): void {
    this.awake = false;
  }

  /** Animations off: everything arrives at once and nothing moves by itself. */
  holdStill(on: boolean): void {
    this.still = on;
    if (on) {
      this.rest();
      this.awake = false;
    }
  }

  private rest(): void {
    this.shown = this.count;
    this.press = 0;
    this.swing = 0;
    this.swingSpeed = 0;
    this.mallet = MALLET_REST;
    this.give = 0;
    this.fallingFor = 0;
    this.arcs.length = 0;
  }

  /** The user's hand is on the count: what comes next is to be seen moving. */
  expectChange(): void {
    this.handAt = this.now();
  }

  /** Another 功課 is on the page, or the page has just been opened: what comes next simply is. */
  forget(): void {
    this.known = false;
    this.handAt = -Infinity;
  }

  /** The count that is kept now. */
  setCount(n: number): void {
    if (n === this.count && this.known) return;
    const jump = Math.abs(n - this.count);
    // What the day turning over or anything else brings is simply there; only the hand's own moves.
    const byHand = this.now() - this.handAt < HAND_MS;
    const moves = this.known && byHand && !this.still && jump <= FURTHEST_MOVED;
    this.count = n;
    this.known = true;
    if (!moves) {
      this.rest();
      this.awake = false;
      return;
    }
    this.wake();
  }

  /** A click or a key, before the write: the hand's own answer, which does not wait. */
  tap(): void {
    if (this.still) return;
    this.press = 1;
    this.swingSpeed += (mix(this.count) - 0.5) * 0.05 + 0.012;
    this.fallingFor = MALLET_FALL;
    this.wake();
  }

  advance(dt: number): void {
    this.clock += dt;
    const gap = this.count - this.shown;
    this.shown += gap * (1 - Math.exp(-dt * (Math.abs(gap) > 3 ? 9 : 19)));
    this.press = Math.max(0, this.press - dt * 5);
    this.swingSpeed += (-this.swing * 70 - this.swingSpeed * 7) * dt;
    this.swing += this.swingSpeed * dt;
    if (this.fallingFor > 0) {
      this.mallet += (MALLET_DOWN - this.mallet) * Math.min(1, dt / this.fallingFor);
      this.fallingFor -= dt;
      if (this.fallingFor <= 0) {
        this.mallet = MALLET_DOWN;
        this.give = 1;
        this.arcs.push(this.clock);
        if (this.arcs.length > 6) this.arcs.shift();
      }
    } else {
      this.mallet += (MALLET_REST - this.mallet) * (1 - Math.exp(-dt * 11));
    }
    this.give *= Math.exp(-dt * 20);
    while (this.arcs.length && this.clock - this.arcs[0] > ARC_SECONDS) this.arcs.shift();
    if (this.atRest) this.rest();
  }

  /** Nothing is moving: the page wants no more frames until the next 聲. */
  get atRest(): boolean {
    return Math.abs(this.count - this.shown) < 0.002 && this.press < 0.01 && Math.abs(this.swing) < 0.0005 && Math.abs(this.swingSpeed) < 0.002 &&
      this.fallingFor <= 0 && Math.abs(this.mallet - MALLET_REST) < 0.002 && this.give < 0.003 && this.arcs.length === 0;
  }
}
