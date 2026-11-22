// Everything that moves on the 功過格's page, in the page's units (340 wide), as the app's LedgerStage, made smaller for a
// page with no tilt and no water: a bean let go from its place flies in an arc and falls into the bowl (beanPile.ts),
// a bean is taken up over the rim to be read and put back where it lay, one taken out rises and fades, the bowl drawn
// down tips and its beans go over the lip into the month's 琉璃甕. It knows nothing of what a bean means; the page tells
// it what the records hold (sync) and it follows. All of it comes to rest, and then asks for no frame.

import { type BeanRest, BeanPile, BowlShape, javaHash, landingOf } from "./beanPile.ts";
import { type Ctx, type Sprite, groundShadow } from "./brush.ts";
import { mix } from "./counterStage.ts";
import { type JarBean, JarShape, type JarSlot } from "./ledger.ts";
import { BEAN_BODY, BEAN_BOX, JAR_SHARP, type LedgerArt, SEED_TILT, TURN, TURNS } from "./ledgerArt.ts";

type Pt = { x: number; y: number };

export const SEED_SIZE = 17;
/** Where the white and the black bean wait, either side of the jar at the page's foot. */
export const SEEDS: { [k in "white" | "black"]: Pt } = { white: { x: 84, y: 340 }, black: { x: 256, y: 340 } };
export const JAR = { x: 170, y: 330, size: 0.95 };
/** The page's room in units: the bowl, a bean held over it, and the seeds and the jar at its foot. */
export const ROOM = { left: 0, top: 30, width: 340, height: 360 };

const FLIGHT_SECONDS = 0.4;
const HELD_UP_SECONDS = 0.36;
const HELD_DOWN_SECONDS = 0.24;
const HELD_ABOVE = 58;
const LIFT_SECONDS = 0.38;
const GROW_SECONDS = 0.35;
/** How far the bowl may be drawn down, and how far it must be for its beans to go into the jar. */
export const DRAW_MOST = 46;
export const POUR_PAST = 30;

type Flight = { id: string; white: boolean; from: Pt; to: Pt; u: number; v: number; started: number; lasts: number; high: number };
type Stream = { id: string; white: boolean; from: Pt; to: Pt; started: number; lasts: number; high: number; rot: number };
type Lifted = { white: boolean; at: Pt; rot: number; started: number };

export class LedgerStage {
  readonly pile = new BeanPile();
  clock = 0;
  /** Animations off: everything arrives at once. */
  still = false;
  awake = false;
  readonly flights: Flight[] = [];
  readonly streams: Stream[] = [];
  readonly lifted: Lifted[] = [];
  private pourQueue: string[] = [];
  private nextOut = 0;
  private pouredThen: (() => void) | null = null;
  /** The bean taken up to be read, and how far up it is (0 lying, 1 held over the rim). */
  heldId: string | null = null;
  heldT = 0;
  private holding = false;
  /** The bowl drawn down by a finger, whether a finger is on it, and its tip as it pours. */
  bowlDrop = 0;
  drawing = false;
  bowlTip = 0;
  private seedBorn = { white: -9, black: -9 };
  private hop = { white: 0, black: 0 };
  private hopSpeed = { white: 0, black: 0 };
  jarWob = 0;
  private jarWobSpeed = 0;
  showJar = true;
  sealed = false;
  slots: JarSlot[] = [];
  private jarList: JarBean[] = [];
  /** Beans poured out of the bowl not yet reached the jar: they are not shown in it twice. */
  readonly jarGone = new Set<string>();
  jarDirty = true;
  /** Where each bean came to rest, kept while the page is open, so a bean taken back returns to where it lay. */
  readonly rests = new Map<string, BeanRest>();
  /** Beans on their way somewhere (flying in, being poured or taken out): sync leaves them to it. */
  private readonly busy = new Set<string>();

  private wake(): void {
    if (!this.still) this.awake = true;
  }

  /** The bowl holds exactly [bowl]: what has gone elsewhere is lifted out quietly, what has come settles where it lay. */
  sync(bowl: { id: string; white: boolean }[]): void {
    const want = new Map(bowl.map((b) => [b.id, b.white]));
    for (const b of [...this.pile.beans]) {
      if (this.busy.has(b.id)) continue;
      if (!want.has(b.id)) {
        this.rests.set(b.id, this.pile.restOf(b));
        this.pile.lift(b.id);
        if (this.heldId === b.id) this.heldId = null;
      } else if (want.get(b.id) !== b.white) {
        this.pile.turnOver(b.id, want.get(b.id)!, !this.still);
        this.wake();
      }
    }
    for (const [id, white] of want) {
      if (this.pile.has(id) || this.busy.has(id)) continue;
      this.pile.settle(id, white, this.rests.get(id));
    }
  }

  /** Another day's bowl: nothing of this one stays, not even what is in the air. */
  clearDay(): void {
    for (const b of this.pile.beans) this.rests.set(b.id, this.pile.restOf(b));
    this.pile.clear();
    this.flights.length = 0;
    this.streams.length = 0;
    this.lifted.length = 0;
    this.pourQueue = [];
    this.pouredThen = null;
    this.busy.clear();
    this.jarGone.clear();
    this.heldId = null;
    this.heldT = 0;
  }

  setJar(beans: JarBean[]): void {
    this.jarList = beans;
    this.slots = JarShape.slots(beans);
    this.jarDirty = true;
  }

  /** A bean let go from its place: it flies in an arc over the bowl and falls in where its id says. */
  launch(id: string, white: boolean): void {
    const { u, v } = landingOf(id);
    this.seedBorn[white ? "white" : "black"] = this.clock;
    const ground = BowlShape.groundY(u, v);
    const from = SEEDS[white ? "white" : "black"];
    const to = { x: BowlShape.CENTER_X + u, y: Math.min(ground - 66, BowlShape.RIM_Y - 16) };
    const f: Flight = { id, white, from, to, u, v, started: this.clock, lasts: FLIGHT_SECONDS, high: Math.min(from.y, to.y) - 58 };
    this.busy.add(id);
    if (this.still) this.land(f);
    else this.flights.push(f);
    this.wake();
  }

  /** The write failed: the bean never lands. */
  cancel(id: string): void {
    const i = this.flights.findIndex((f) => f.id === id);
    if (i >= 0) this.flights.splice(i, 1);
    this.pile.lift(id);
    this.busy.delete(id);
    this.wake();
  }

  private land(f: Flight): void {
    this.busy.delete(f.id);
    this.pile.drop(f.id, f.white, f.u, f.v, BowlShape.groundY(f.u, f.v) - f.to.y);
    if (this.still) this.pile.rest();
  }

  /** A bean taken out of the bowl: it rises and is gone; its place is kept, so that one put back lies where it lay. */
  takeOut(id: string): void {
    const b = this.pile.beans.find((x) => x.id === id);
    if (!b) return;
    this.rests.set(id, this.pile.restOf(b));
    if (!this.still) this.lifted.push({ white: b.white, at: { x: BowlShape.CENTER_X + b.u, y: BowlShape.groundY(b.u, b.v) - b.z }, rot: b.rot, started: this.clock });
    if (this.heldId === id) {
      this.heldId = null;
      this.heldT = 0;
    }
    this.pile.remove(id);
    this.wake();
  }

  /** A bean taken up over the rim to be read, or ([id] null) put back down where it lies. */
  hold(id: string | null): void {
    if (id !== null && this.heldId !== null && this.heldId !== id) this.heldT = 0;
    if (id !== null) {
      this.heldId = id;
      this.holding = true;
    } else this.holding = false;
    if (this.still) {
      this.heldT = this.holding ? 1 : 0;
      if (!this.holding) this.heldId = null;
    }
    this.wake();
  }

  /** The waiting bean answers a finger on it with a little hop. */
  press(white: boolean): void {
    this.hopSpeed[white ? "white" : "black"] += 90;
    this.wake();
  }

  /** Everything in the bowl hops, as a bowl knocked does. */
  jolt(): void {
    if (this.still) return;
    this.pile.jolt();
    this.wake();
  }

  /** The bowl's beans over its lip into the jar, one after another; [done] once the last is in. */
  pour(done: () => void): void {
    const list = [...this.pile.beans].sort((a, b) => Math.abs(a.v) - Math.abs(b.v)).map((b) => b.id);
    if (this.heldId) this.hold(null);
    if (this.still || list.length === 0) {
      for (const id of list) this.arrive(id, this.pile.beans.find((b) => b.id === id)?.white ?? true);
      for (const id of list) this.pile.lift(id);
      done();
      return;
    }
    for (const id of list) this.busy.add(id);
    this.pourQueue.push(...list);
    this.nextOut = this.clock + 0.25;
    const earlier = this.pouredThen;
    this.pouredThen = () => {
      earlier?.();
      done();
    };
    this.wake();
  }

  /** A bean poured in lies in the jar at once, before the records say so. */
  private arrive(id: string, white: boolean): void {
    this.busy.delete(id);
    if (this.jarList.some((b) => b.id === id)) return;
    this.setJar([...this.jarList, { id, white, date: "", words: "" }]);
  }

  /** The jar's mouth, where poured beans go in. */
  mouth(): Pt {
    return { x: JAR.x, y: JAR.y - 52 * JAR.size };
  }

  advance(dt: number): void {
    this.clock += dt;
    this.pile.advance(dt);
    for (let i = this.flights.length - 1; i >= 0; i--) {
      const f = this.flights[i];
      if (this.clock - f.started >= f.lasts) {
        this.flights.splice(i, 1);
        this.land(f);
      }
    }
    for (let i = this.lifted.length - 1; i >= 0; i--) if (this.clock - this.lifted[i].started > LIFT_SECONDS) this.lifted.splice(i, 1);
    // A bean taken up rises over the rim, and goes back down to where it lies.
    if (this.heldId !== null) {
      if (this.holding) this.heldT = Math.min(1, this.heldT + dt / HELD_UP_SECONDS);
      else {
        this.heldT = Math.max(0, this.heldT - dt / HELD_DOWN_SECONDS);
        if (this.heldT === 0) this.heldId = null;
      }
    }
    for (const k of ["white", "black"] as const) {
      this.hopSpeed[k] += (-this.hop[k] * 260 - this.hopSpeed[k] * 16) * dt;
      this.hop[k] = Math.max(0, this.hop[k] + this.hopSpeed[k] * dt);
      if (this.hop[k] === 0 && this.hopSpeed[k] < 0) this.hopSpeed[k] = 0;
    }
    if (!this.drawing) this.bowlDrop += (0 - this.bowlDrop) * (1 - Math.exp(-dt * 12));
    const goalTip = this.pourQueue.length || this.streams.length ? 0.17 : 0;
    this.bowlTip += (goalTip - this.bowlTip) * Math.min(1, dt * 9);
    this.jarWobSpeed += (-this.jarWob * 90 - this.jarWobSpeed * 6) * dt;
    this.jarWob = Math.max(-0.3, Math.min(0.3, this.jarWob + this.jarWobSpeed * dt));
    if (this.pourQueue.length && this.clock >= this.nextOut) {
      const id = this.pourQueue.shift()!;
      this.nextOut = this.clock + (this.pourQueue.length > 40 ? 0.022 : 0.042);
      const b = this.pile.beans.find((x) => x.id === id);
      if (b) {
        this.pile.lift(id);
        const n = javaHash(id);
        const ground = BowlShape.groundY(b.u, b.v) + this.bowlDrop;
        const m = this.mouth();
        this.streams.push({
          id, white: b.white, from: { x: BowlShape.CENTER_X + b.u, y: ground - b.z }, to: { x: m.x + (mix(n) - 0.5) * 8, y: m.y + 4 },
          started: this.clock, lasts: 0.43 + mix(n + 1) * 0.09, high: Math.min(ground, BowlShape.RIM_Y + this.bowlDrop - 6) - 34, rot: b.rot,
        });
        this.jarGone.add(id);
      } else this.busy.delete(id);
    }
    for (let i = this.streams.length - 1; i >= 0; i--) {
      const f = this.streams[i];
      if (this.clock - f.started < f.lasts) continue;
      this.streams.splice(i, 1);
      this.jarWobSpeed += (mix(javaHash(f.id)) - 0.5) * 0.5;
      this.jarGone.delete(f.id);
      this.arrive(f.id, f.white);
    }
    if (this.pourQueue.length === 0 && this.streams.length === 0 && this.pouredThen) {
      const then = this.pouredThen;
      this.pouredThen = null;
      then();
    }
  }

  /** Nothing is moving: the page wants no more frames until something is done. */
  get atRest(): boolean {
    return !this.pile.moving && this.flights.length === 0 && this.lifted.length === 0 && this.streams.length === 0 && this.pourQueue.length === 0 &&
      (this.heldId === null || (this.holding && this.heldT === 1)) && this.hop.white === 0 && this.hop.black === 0 && Math.abs(this.bowlDrop) < 0.05 && !this.drawing &&
      Math.abs(this.bowlTip) < 0.001 && Math.abs(this.jarWob) < 0.001 && Math.abs(this.jarWobSpeed) < 0.01 && this.clock - Math.max(this.seedBorn.white, this.seedBorn.black) > GROW_SECONDS;
  }

  /** How grown the waiting bean is again, after one was let go. */
  grown(white: boolean): number {
    const p = Math.min(1, Math.max(0, (this.clock - this.seedBorn[white ? "white" : "black"]) / GROW_SECONDS));
    return this.still ? 1 : p * p * (3 - 2 * p);
  }

  hopOf(white: boolean): number {
    return this.hop[white ? "white" : "black"];
  }

  /** The bean nearest (x, y) on the page within reach, lying in the bowl or held over it. */
  beanAt(x: number, y: number): string | null {
    if (this.heldId !== null && this.heldT > 0.5) {
      const held = { x: BowlShape.CENTER_X, y: BowlShape.RIM_Y - HELD_ABOVE + this.bowlDrop };
      if (Math.hypot(x - held.x, y - held.y) < 26) return this.heldId;
    }
    return this.pile.at(x, y - this.bowlDrop, 15)?.id ?? null;
  }
}

// Drawing a frame: only placing what was painted.

function piece(ctx: Ctx, sprite: Sprite, s: number, alpha = 1): void {
  ctx.globalAlpha = alpha;
  ctx.drawImage(sprite.image, sprite.box.left * s, sprite.box.top * s);
  ctx.globalAlpha = 1;
}

/** A bean at (x, y) with the body radius [size], lying turned by [rot]; [squash] is how hard it has just landed. */
function bean(ctx: Ctx, art: LedgerArt, white: boolean, x: number, y: number, size: number, rot: number, alpha = 1, squash = 0): void {
  let sprite: Sprite;
  let left: number;
  if (size > 14) {
    sprite = white ? art.whiteLarge : art.blackLarge;
    left = rot - SEED_TILT;
  } else {
    // The nearest of its pictures, and the small rest turned: the light on it stays above and to the left.
    const near = Math.round(rot / TURN);
    sprite = (white ? art.whiteSmall : art.blackSmall)[((near % TURNS) + TURNS) % TURNS];
    left = rot - near * TURN;
  }
  const to = ((size / BEAN_BODY) * (BEAN_BOX * 2 * art.scale)) / sprite.image.width;
  ctx.save();
  ctx.translate(x * art.scale, y * art.scale);
  if (squash > 0) ctx.scale(1 + 0.12 * squash, 1 - 0.16 * squash);
  ctx.rotate(left);
  ctx.scale(to, to);
  ctx.globalAlpha = alpha;
  ctx.drawImage(sprite.image, -sprite.image.width / 2, -sprite.image.height / 2);
  ctx.restore();
}

function drawJar(ctx: Ctx, stage: LedgerStage, art: LedgerArt): void {
  if (stage.jarDirty) {
    art.paintJarBeans(stage.slots, stage.jarGone);
    stage.jarDirty = false;
  }
  const s = art.scale;
  groundShadow(ctx, art.shadow, s, JAR.x, JAR.y + 52 * JAR.size, 25 * JAR.size, 0.16);
  const to = JAR.size / JAR_SHARP;
  ctx.save();
  ctx.translate(JAR.x * s, JAR.y * s);
  ctx.rotate(stage.jarWob);
  ctx.scale(to, to);
  const w = art.jarBack.image.width / 2;
  const h = art.jarBack.image.height / 2;
  ctx.drawImage(art.jarBack.image, -w, -h);
  ctx.drawImage(art.jarBeans, -w, -h);
  ctx.drawImage(art.jarFront.image, -w, -h);
  if (stage.sealed) ctx.drawImage(art.seal.image, -w, -h);
  ctx.restore();
}

function drawBowl(ctx: Ctx, stage: LedgerStage, art: LedgerArt): void {
  const s = art.scale;
  const fx = BowlShape.CENTER_X * s;
  const fy = (BowlShape.RIM_Y + BowlShape.HEIGHT) * s;
  ctx.save();
  ctx.translate(0, stage.bowlDrop * s);
  ctx.translate(fx, fy);
  ctx.rotate(stage.bowlTip);
  ctx.translate(-fx, -fy);
  piece(ctx, art.bowl, s);
  const beans = stage.pile.beans;
  // What is higher goes over what is lower, and the nearer over the further; the oldest lie beneath them all.
  const order = beans.map((_, i) => i).sort((a, b) => {
    const oa = a >= beans.length - 70 ? 1 : 0;
    const ob = b >= beans.length - 70 ? 1 : 0;
    if (oa !== ob) return oa - ob;
    return BowlShape.groundY(beans[a].u, beans[a].v) + beans[a].z * 2 - (BowlShape.groundY(beans[b].u, beans[b].v) + beans[b].z * 2);
  });
  for (const i of order) {
    const b = beans[i];
    // A bean taken up is drawn over the bowl, not in it.
    if (b.id === stage.heldId) continue;
    const ground = BowlShape.groundY(b.u, b.v);
    const up = Math.min(1, b.z / 90);
    groundShadow(ctx, art.shadow, s, BowlShape.CENTER_X + b.u, ground + BowlShape.BEAN * 0.62, BowlShape.BEAN * (1 - 0.35 * up), 0.2 * (1 - 0.6 * up));
    bean(ctx, art, b.white, BowlShape.CENTER_X + b.u, ground - b.z, BowlShape.BEAN * (1 + b.z / 380), b.rot, 1, b.squash);
  }
  // What lies in front of the beans goes over them: the near lip hides the ones beneath it.
  piece(ctx, art.bowlLip, s);
  ctx.restore();
}

/** The page as it stands now, fitted into a canvas of [width] by [height] pixels. */
export function drawLedger(ctx: Ctx, stage: LedgerStage, art: LedgerArt, width: number, height: number): void {
  ctx.setTransform(1, 0, 0, 1, 0, 0);
  ctx.clearRect(0, 0, width, height);
  const s = art.scale;
  ctx.translate((width - ROOM.width * s) / 2 - ROOM.left * s, (height - ROOM.height * s) / 2 - ROOM.top * s);
  ctx.imageSmoothingQuality = "high";
  // Behind the bowl: on its way up a held bean passes at the back.
  if (stage.showJar) drawJar(ctx, stage, art);
  drawBowl(ctx, stage, art);
  const held = stage.heldId === null ? null : stage.pile.beans.find((b) => b.id === stage.heldId);
  if (held) {
    // Taken up out of the bowl to be looked at: it rises over the rim, grows as it comes nearer, and turns once in the
    // light, which stays where it is; let go, it goes back down the same way to where it lies.
    const e = 1 - (1 - stage.heldT) ** 3;
    const from = { x: BowlShape.CENTER_X + held.u, y: BowlShape.groundY(held.u, held.v) - held.z + stage.bowlDrop };
    const to = { x: BowlShape.CENTER_X, y: BowlShape.RIM_Y - HELD_ABOVE + stage.bowlDrop };
    const x = from.x + (to.x - from.x) * e;
    const y = from.y + (to.y - from.y) * e - Math.sin(e * Math.PI) * 18;
    groundShadow(ctx, art.shadow, s, x, y + 14 + 26 * e, BowlShape.BEAN * (1 + 0.9 * e), 0.18 * (1 - 0.5 * e));
    bean(ctx, art, held.white, x, y, BowlShape.BEAN * (1 + 1.5 * e), held.rot + e * 2.4);
  }
  for (const l of stage.lifted) {
    const p = (stage.clock - l.started) / LIFT_SECONDS;
    bean(ctx, art, l.white, l.at.x, l.at.y - p * 34 + stage.bowlDrop, BowlShape.BEAN, l.rot, Math.min(1, Math.max(0, 1 - p)));
  }
  for (const f of stage.flights) {
    const p = Math.min(1, Math.max(0, (stage.clock - f.started) / f.lasts));
    const q = 1 - (1 - p) * (1 - p);
    const u = 1 - q;
    const midX = (f.from.x + f.to.x) / 2;
    const x = u * u * f.from.x + 2 * u * q * midX + q * q * f.to.x;
    const y = u * u * f.from.y + 2 * u * q * f.high + q * q * f.to.y;
    bean(ctx, art, f.white, x, y, SEED_SIZE + (BowlShape.BEAN - SEED_SIZE) * q, SEED_TILT + p * 2.6);
  }
  for (const f of stage.streams) {
    const p = Math.min(1, Math.max(0, (stage.clock - f.started) / f.lasts));
    const u = 1 - p;
    const x = u * u * f.from.x + 2 * u * p * (f.from.x + f.to.x) / 2 + p * p * f.to.x;
    const y = u * u * f.from.y + 2 * u * p * f.high + p * p * f.to.y;
    bean(ctx, art, f.white, x, y, BowlShape.BEAN + (3.4 - BowlShape.BEAN) * p, f.rot + p * 3);
  }
  for (const white of [true, false]) {
    const at = SEEDS[white ? "white" : "black"];
    const hop = stage.hopOf(white);
    const grown = stage.grown(white);
    groundShadow(ctx, art.shadow, s, at.x, at.y + 13, (SEED_SIZE - hop * 0.5) * grown, 0.2);
    bean(ctx, art, white, at.x, at.y - hop, SEED_SIZE * (0.6 + 0.4 * grown), SEED_TILT, grown);
  }
}

/** Pixels to the unit for a canvas of [width] by [height]. */
export const ledgerScale = (width: number, height: number) => Math.min(width / ROOM.width, height / ROOM.height);
