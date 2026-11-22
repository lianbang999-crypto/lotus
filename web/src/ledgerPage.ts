// 功過格 on the web, as the app's (feature/nianfo/LedgerScreen.kt), made for a page with a mouse and a keyboard: today's
// celadon bowl with today's beans lying in it, the white bean and the black bean waiting at its foot, and the month's
// 琉璃甕 between them. A click on a bean lets it go into the bowl, written at once; a bean in the bowl taken up is read on
// one line under the bowl (its hour, a line of one's own, turned over, moved to its day or taken out); a white bean
// offers the 回向偈, a black one 念佛. The bowl drawn down pours today's beans into the jar early, and the first opening of
// a new day pours the last day's by itself. The day's list, its other days and the masters' words open from the date;
// the jar opens the month's record, two heaps by colour with no figure, and the year's shelf. Nothing is totalled,
// scored or counted in a row; the page says nothing of how many.

import type { Library } from "./books.ts";
import { type Journal, type Record } from "./journal.ts";
import {
  JarShape, LEDGER_TALKS, backfilled, beanRow, beansOf, heapShares, isWhite, jarBeanOf, ledgerView, localIso, moveChange, pourChanges, pouredAtOf, removal,
  seenChange, seenOf, turnChange, vowChange, vowOf, wordsChange,
} from "./ledger.ts";
import {
  LedgerArt, hourLight, lightWash, paintBook, paintBroom, paintDayLeaf, paintHeap, paintMala, paintOpening, paintPlank, paintShelfJar, paintShelfMark,
  paintSmall, paintSmallBean, paintWritingBrush,
} from "./ledgerArt.ts";
import { DRAW_MOST, JAR, LedgerStage, POUR_PAST, ROOM, SEEDS, drawLedger, ledgerScale } from "./ledgerStage.ts";
import { Tones } from "./brush.ts";
import { ready } from "./script.ts";
import type { Change } from "./rows.ts";
import { h } from "./ui.ts";

export type LedgerHost = {
  journal(): Journal;
  /** Writes these at once; rejects if they were not kept. */
  write(changes: Change[]): Promise<void>;
  library: Library;
  openArticle(articleId: string): void;
  /** A white bean's offer: the 回向偈. */
  dedicate(): void;
  /** A black bean's offer: the counter. */
  recite(): void;
};

/** How long a taking-back stays under the bowl. */
const UNDO_MS = 8_000;
/** The first opening of a new day pours the last day's bowl a moment after the page is seen. */
const POUR_AFTER_MS = 700;
const WEEKDAYS = "日一二三四五六";

/** What the line under the bowl holds: nothing, a bean to read and change, or a taking-back for a little while. */
type Under =
  | { kind: "none" }
  | { kind: "bean"; id: string }
  | { kind: "back"; said: string; undo: () => Promise<void>; at: number }
  | { kind: "said"; said: string; at: number };

let page: HTMLElement | null = null;
let host: LedgerHost;
/** The earlier day on the page; null is today, whichever day that has become. */
let earlier: string | null = null;
let under: Under = { kind: "none" };
let underTimer = 0;
let pouringFor: string | null = null;
let seenWritten: string | null = null;
let jarSignature = "";
let redrawList: (() => void) | null = null;
let redrawMonth: (() => void) | null = null;

const stage = new LedgerStage();
let art: LedgerArt | null = null;
let dark = false;
let frame = 0;
let lastFrame = -1;

const parts = {
  canvas: null as unknown as HTMLCanvasElement,
  stageBox: null as unknown as HTMLElement,
  day: null as unknown as HTMLButtonElement,
  back: null as unknown as HTMLButtonElement,
  vow: null as unknown as HTMLElement,
  jar: null as unknown as HTMLButtonElement,
  under: null as unknown as HTMLElement,
};

const todayIso = () => localIso(Date.now());
const dayShown = () => (earlier !== null && earlier < todayIso() ? earlier : todayIso());

/** 11月21日 */
function dayName(iso: string): string {
  return `${Number(iso.slice(5, 7))}月${Number(iso.slice(8, 10))}日`;
}

function weekday(iso: string): string {
  const [y, m, d] = iso.split("-").map(Number);
  return `週${WEEKDAYS[new Date(y, m - 1, d).getDay()]}`;
}

function hourOf(r: Record): string {
  if (backfilled(r)) return "補記";
  const d = new Date(r.createdAt);
  return `${d.getHours()}:${String(d.getMinutes()).padStart(2, "0")}`;
}

/** A small painted picture as an icon, named for TalkBack and on a long hover. */
function pictureButton(label: string, paint: (c: HTMLCanvasElement) => void, onclick: () => void, cls = "picture"): HTMLButtonElement {
  const c = h("canvas", { "aria-hidden": "true" }) as HTMLCanvasElement;
  const b = h("button", { class: cls, "aria-label": label, title: label, onclick }, c) as HTMLButtonElement;
  requestAnimationFrame(() => paint(c));
  return b;
}

const tones = () => new Tones(dark);

function smallBean(white: boolean, size = 22): HTMLCanvasElement {
  const c = h("canvas", { "aria-hidden": "true", class: "bean" }) as HTMLCanvasElement;
  const ratio = window.devicePixelRatio || 1;
  c.width = Math.round(size * ratio);
  c.height = Math.round(size * ratio);
  c.style.width = `${size}px`;
  c.style.height = `${size}px`;
  const ctx = c.getContext("2d");
  if (ctx) {
    ctx.scale(ratio, ratio);
    paintSmallBean(ctx, tones(), white, size);
  }
  return c;
}

// The page.

export function ledgerPage(h0: LedgerHost): HTMLElement {
  host = h0;
  if (!page) page = build();
  paint();
  return page;
}

function build(): HTMLElement {
  parts.canvas = h("canvas", { "aria-hidden": "true" }) as HTMLCanvasElement;
  const seed = (white: boolean) => {
    const at = SEEDS[white ? "white" : "black"];
    const label = white ? "放一顆白豆" : "放一顆黑豆";
    const b = h("button", { class: "seed", "aria-label": label, title: label, onclick: () => void put(white) }) as HTMLButtonElement;
    placeOver(b, at.x, at.y, 46, 46);
    return b;
  };
  parts.jar = h("button", { class: "seed jarButton", "aria-label": "這個月的豆子", title: "這個月的豆子", onclick: () => openMonth(monthOfJar()) }) as HTMLButtonElement;
  placeOver(parts.jar, JAR.x, JAR.y, 54, 104);
  parts.stageBox = h("div", { class: "ledgerStage" }, parts.canvas, seed(true), seed(false), parts.jar);
  parts.day = h("button", { class: "daySlip", onclick: () => openList() }) as HTMLButtonElement;
  parts.back = h("button", { class: "pill", hidden: true, onclick: () => turnTo(null) }, "回到今天") as HTMLButtonElement;
  parts.vow = h("div", { class: "vow" });
  parts.under = h("div", { class: "under", role: "status", "aria-live": "polite" });
  const section = h("section", { class: "ledger" },
    h("div", { class: "ledgerHead" }, parts.day, parts.back),
    parts.vow,
    parts.stageBox,
    parts.under);
  // A bean taken up goes back down at a click anywhere else on the page, as a tap elsewhere puts it down on the phone.
  section.addEventListener("click", (e) => {
    const t = e.target as Node;
    if (stage.heldId !== null && !parts.stageBox.contains(t) && !parts.under.contains(t)) touch(null);
  });
  watchCanvas();
  new ResizeObserver(() => fit()).observe(parts.canvas);
  watchPage();
  return section;
}

/** An overlay button over the picture at (x, y) in units, [w] by [hgt] units, so that each thing on it can be reached. */
function placeOver(el: HTMLElement, x: number, y: number, w: number, hgt: number): void {
  el.style.left = `${(((x - w / 2 - ROOM.left) / ROOM.width) * 100).toFixed(2)}%`;
  el.style.top = `${(((y - hgt / 2 - ROOM.top) / ROOM.height) * 100).toFixed(2)}%`;
  el.style.width = `${((w / ROOM.width) * 100).toFixed(2)}%`;
  el.style.height = `${((hgt / ROOM.height) * 100).toFixed(2)}%`;
}

/** The month whose jar is on the page: this month's, or the last day's while it is being poured into its own. */
let jarMonth = "";
const monthOfJar = () => jarMonth || todayIso().slice(0, 7);

function paint(): void {
  if (!page) return;
  const j = host.journal();
  const today = todayIso();
  if (earlier !== null && earlier >= today) earlier = null;
  const all = beansOf(j);
  const pouredAt = pouredAtOf(j.settings);
  const seen = seenOf(j.settings);
  let month = today.slice(0, 7);
  let view = ledgerView(all, today, pouredAt, seen, earlier, month);
  // What is about to be poured goes into its own month's jar.
  const pourMonth = view.toPour[0]?.date.slice(0, 7);
  if (pourMonth && pourMonth !== month) {
    month = pourMonth;
    view = ledgerView(all, today, pouredAt, seen, earlier, month);
  }
  jarMonth = month;
  stage.showJar = earlier === null;
  stage.sync([...view.bowl, ...view.toPour].map((r) => ({ id: r.id, white: isWhite(r) })));
  const signature = view.jar.map((r) => r.id + (isWhite(r) ? "w" : "b")).join(",");
  if (signature !== jarSignature) {
    jarSignature = signature;
    stage.setJar(view.jar.map(jarBeanOf));
  }
  stage.sealed = month < today.slice(0, 7) && view.toPour.length === 0;
  if (earlier === null) {
    if (view.toPour.length && pouringFor !== today) {
      pouringFor = today;
      const day = today;
      window.setTimeout(() => {
        if (!page?.isConnected || earlier !== null) {
          pouringFor = null;
          return;
        }
        stage.pour(() => void host.write(pourChanges(Date.now(), day)).catch(() => (pouringFor = null)));
        wakeUp();
      }, POUR_AFTER_MS);
    } else if (!view.toPour.length && seen !== today && seenWritten !== today) {
      seenWritten = today;
      void host.write([seenChange(today)]).catch(() => (seenWritten = null));
    }
  }
  parts.day.replaceChildren(
    h("strong", {}, dayName(dayShown())),
    h("span", {}, earlier === null ? ` ${weekday(today)}` : " · 補記"));
  parts.day.setAttribute("aria-label", `${dayName(dayShown())}${earlier === null ? "，今天的豆子" : "，這天的豆子"}`);
  parts.back.hidden = earlier === null;
  parts.jar.hidden = earlier !== null;
  paintVow(j);
  paintUnder(j);
  page.style.background = lightWash(hourLight(new Date().getHours() * 60 + new Date().getMinutes(), dark), page.clientWidth || 600, page.clientHeight || 600);
  if (stage.awake) wakeUp();
  else draw();
  redrawList?.();
  redrawMonth?.();
}

// The picture: fitted to the room the page gives it, a frame asked for only while something moves.

function fit(): void {
  const c = parts.canvas;
  const ratio = window.devicePixelRatio || 1;
  const w = Math.round(c.clientWidth * ratio);
  const hgt = Math.round(c.clientHeight * ratio);
  if (w < 2 || hgt < 2) return;
  if (c.width !== w || c.height !== hgt) {
    c.width = w;
    c.height = hgt;
  }
  const scale = ledgerScale(w, hgt);
  if (!art || art.dark !== dark || Math.abs(art.scale - scale) > 1e-3) {
    art = new LedgerArt(scale, dark);
    stage.jarDirty = true;
  }
  draw();
}

function draw(): void {
  const c = parts.canvas;
  if (!art || !c?.isConnected) return;
  const ctx = c.getContext("2d");
  if (ctx) drawLedger(ctx, stage, art, c.width, c.height);
}

function wakeUp(): void {
  if (frame) return;
  lastFrame = -1;
  frame = requestAnimationFrame(step);
}

function step(now: number): void {
  frame = 0;
  if (lastFrame >= 0) stage.advance(Math.min((now - lastFrame) / 1000, 0.05));
  lastFrame = now;
  draw();
  if (stage.atRest) {
    stage.awake = false;
    return;
  }
  if (parts.canvas.isConnected) frame = requestAnimationFrame(step);
}

let watching = false;

/** The page's light or dark and whether things may move, as the computer's own settings say. */
function watchPage(): void {
  const night = matchMedia("(prefers-color-scheme: dark)");
  const calm = matchMedia("(prefers-reduced-motion: reduce)");
  dark = night.matches;
  stage.still = calm.matches;
  if (watching) return;
  watching = true;
  night.addEventListener("change", () => {
    dark = night.matches;
    fit();
    paint();
  });
  calm.addEventListener("change", () => {
    stage.still = calm.matches;
    wakeUp();
  });
}

/** A finger or a mouse on the picture: a bean in the bowl taken up or put back, the bowl drawn down to pour, a click on it for the day's list. */
function watchCanvas(): void {
  const c = parts.canvas;
  let down: { x: number; y: number; id: number; bowl: boolean } | null = null;
  const unitOf = (e: PointerEvent) => {
    const r = c.getBoundingClientRect();
    return { x: ROOM.left + ((e.clientX - r.left) / r.width) * ROOM.width, y: ROOM.top + ((e.clientY - r.top) / r.height) * ROOM.height };
  };
  const inBowl = (x: number, y: number) => ((x - 170) / 132) ** 2 + ((y - 186) / 84) ** 2 < 1;
  c.addEventListener("pointerdown", (e) => {
    const p = unitOf(e);
    down = { x: p.x, y: p.y, id: e.pointerId, bowl: inBowl(p.x, p.y) && earlier === null };
    c.setPointerCapture(e.pointerId);
  });
  c.addEventListener("pointermove", (e) => {
    if (!down || e.pointerId !== down.id || !down.bowl) return;
    const dy = unitOf(e).y - down.y;
    if (!stage.drawing && dy > 8) stage.drawing = true;
    if (stage.drawing) {
      stage.bowlDrop = Math.max(0, Math.min(DRAW_MOST, dy * 0.7));
      stage.awake = true;
      wakeUp();
    }
  });
  const up = (e: PointerEvent, cancelled: boolean) => {
    if (!down || e.pointerId !== down.id) return;
    const was = down;
    down = null;
    if (stage.drawing) {
      stage.drawing = false;
      const far = stage.bowlDrop > POUR_PAST;
      stage.awake = true;
      wakeUp();
      if (far && !cancelled) pourByHand();
      return;
    }
    if (cancelled) return;
    const p = unitOf(e);
    if (Math.hypot(p.x - was.x, p.y - was.y) > 12) return;
    const id = stage.beanAt(p.x, p.y);
    if (id) return touch(id);
    if (inBowl(p.x, p.y)) {
      if (stage.heldId) return touch(null);
      stage.jolt();
      wakeUp();
      return openList();
    }
    touch(null);
  };
  c.addEventListener("pointerup", (e) => up(e, false));
  c.addEventListener("pointercancel", (e) => up(e, true));
}

// Putting a bean down, and what is done with one.

async function put(white: boolean): Promise<void> {
  const id = crypto.randomUUID();
  const day = dayShown();
  stage.press(white);
  stage.launch(id, white);
  wakeUp();
  try {
    await host.write([beanRow(id, white, day, Date.now())]);
    stage.hold(null);
    setUnder({ kind: "bean", id });
  } catch {
    // Nothing offers anything until the write is kept: a bean not kept never lands.
    stage.cancel(id);
    wakeUp();
    setUnder({ kind: "said", said: "沒有放下，再放一次", at: Date.now() });
  }
}

/** A bean in the bowl taken up to be read, or the one held put back down ([id] null). */
function touch(id: string | null): void {
  if (id === null || stage.heldId === id) {
    stage.hold(null);
    if (under.kind === "bean") setUnder({ kind: "none" });
  } else {
    stage.hold(id);
    setUnder({ kind: "bean", id });
  }
  wakeUp();
}

function setUnder(u: Under): void {
  under = u;
  clearTimeout(underTimer);
  if (u.kind === "back" || u.kind === "said") underTimer = window.setTimeout(() => {
    if (under === u) setUnder({ kind: "none" });
  }, UNDO_MS);
  if (page) paintUnder(host.journal());
}

async function quietly(changes: Change[]): Promise<boolean> {
  try {
    await host.write(changes);
    return true;
  } catch {
    setUnder({ kind: "said", said: "沒有存好，再試一次", at: Date.now() });
    return false;
  }
}

async function turnOver(id: string): Promise<void> {
  const c = turnChange(host.journal(), id, Date.now());
  if (c) await quietly([c]);
}

async function setWords(id: string, words: string): Promise<void> {
  const c = wordsChange(host.journal(), id, words, Date.now());
  if (c) await quietly([c]);
}

async function takeOut(id: string): Promise<void> {
  const j = host.journal();
  const r = j.records.get(id);
  if (!r) return;
  const { changes, before } = removal(j, [id]);
  stage.takeOut(id);
  wakeUp();
  if (!(await quietly(changes))) return;
  setUnder({ kind: "back", said: isWhite(r) ? "拿掉了一顆白豆" : "拿掉了一顆黑豆", at: Date.now(), undo: async () => { await quietly(before); } });
}

async function move(id: string, to: string): Promise<void> {
  const moved = moveChange(host.journal(), id, to, todayIso(), Date.now());
  if (!moved) return;
  if (to !== dayShown()) stage.takeOut(id);
  wakeUp();
  if (!(await quietly([moved.change]))) return;
  setUnder({ kind: "back", said: `移到了${dayName(to)}`, at: Date.now(), undo: async () => { await quietly([moved.back]); } });
}

/** The bowl drawn down: today's beans go over its lip into the jar, and for a little while that can be taken back. */
function pourByHand(): void {
  const j = host.journal();
  if (earlier !== null || stage.pile.beans.length === 0) return;
  const before = pouredAtOf(j.settings);
  const day = todayIso();
  setUnder({ kind: "none" });
  stage.pour(() => void quietly(pourChanges(Date.now(), day)).then((ok) => {
    if (ok) setUnder({ kind: "back", said: "倒進甕裡了", at: Date.now(), undo: async () => { await quietly(pourChanges(before, day)); } });
  }));
  wakeUp();
}

function turnTo(day: string | null): void {
  const next = day !== null && day < todayIso() ? day : null;
  if (next === earlier) return;
  earlier = next;
  stage.clearDay();
  jarSignature = "";
  setUnder({ kind: "none" });
  paint();
}

// The line under the bowl.

function paintUnder(j: Journal): void {
  const box = parts.under;
  if (under.kind === "none") return void box.replaceChildren();
  if (under.kind === "said") return void box.replaceChildren(h("span", { class: "said" }, under.said));
  if (under.kind === "back") {
    const u = under;
    return void box.replaceChildren(h("span", { class: "said" }, u.said),
      h("button", { class: "pill", onclick: () => { setUnder({ kind: "none" }); void u.undo(); } }, "撤銷"));
  }
  const r = j.records.get(under.id);
  if (!r) return void box.replaceChildren();
  const id = r.id;
  const white = isWhite(r);
  // One line, as the app's slip under the bowl: the bean (turned over by a click), its hour, its words, and what it offers.
  const turn = h("button", { class: "slipBean", "aria-label": white ? "換成黑豆" : "換成白豆", title: white ? "換成黑豆" : "換成白豆", onclick: () => void turnOver(id) }, smallBean(white, 26));
  const words = wordsBox(r, (text) => void setWords(id, text));
  const offer = white
    ? pictureButton("回向", (c) => paintSmall(c, 32, (ctx) => paintOpening(ctx, tones(), 1)), () => host.dedicate(), "picture offer")
    : pictureButton("念佛", (c) => paintSmall(c, 32, (ctx) => paintMala(ctx, tones())), () => host.recite(), "picture offer");
  const keep = document.activeElement === box.querySelector("input") ? (box.querySelector("input") as HTMLInputElement) : null;
  if (keep && keep.dataset.id === id) return;
  box.replaceChildren(
    h("div", { class: "slip" }, turn, h("span", { class: "when" }, hourOf(r)), words, dayChip(r),
      offer,
      h("button", { class: "pill", onclick: () => void takeOut(id) }, "拿掉")));
}

/** A line written on a paper slip with a pale brush stroke under it; Enter or leaving it keeps it. */
function wordsBox(r: Record, keep: (text: string) => void): HTMLInputElement {
  const box = h("input", { type: "text", class: "words", placeholder: "寫一句", "aria-label": "寫一句", maxlength: "200", value: r.title }) as HTMLInputElement;
  box.dataset.id = r.id;
  box.value = r.title;
  let kept = r.title;
  const done = () => {
    if (box.value.trim() === kept.trim()) return;
    kept = box.value;
    keep(box.value);
  };
  box.addEventListener("keydown", (e) => {
    if (e.key === "Enter") {
      e.preventDefault();
      done();
      box.blur();
    } else if (e.key === "Escape") {
      box.value = kept;
      box.blur();
    }
  });
  box.addEventListener("blur", done);
  return box;
}

/** The day at the head of a bean's line, which moves it to its right day (never a later one than today). */
function dayChip(r: Record): HTMLElement {
  const pick = h("input", { type: "date", class: "dayPick", max: todayIso(), value: r.date, "aria-label": "移到另一天", title: "移到另一天" }) as HTMLInputElement;
  pick.addEventListener("change", () => {
    const to = pick.value;
    if (/^\d{4}-\d\d-\d\d$/.test(to) && to <= todayIso() && to !== r.date) void move(r.id, to);
  });
  const chip = h("button", { class: "dayChip", "aria-label": `${dayName(r.date)}，移到另一天`, title: "移到另一天", onclick: () => {
    try {
      pick.showPicker();
    } catch {
      pick.focus();
    }
  } }, dayName(r.date));
  return h("span", { class: "dayChipBox" }, chip, pick);
}

// The vow: one line of the user's own, on a slip hung by a cord over the bowl, blank but for a brush until written.

let writingVow = false;

function paintVow(j: Journal): void {
  if (writingVow) return;
  const vow = vowOf(j.settings);
  const slip = vow
    ? h("button", { class: "vowSlip", "aria-label": `自己的願：${vow}`, onclick: () => writeVow(vow) }, vow)
    : pictureButton("寫一句自己的願", (c) => paintSmall(c, 32, (ctx) => paintWritingBrush(ctx, tones())), () => writeVow(""), "vowSlip empty");
  parts.vow.replaceChildren(h("span", { class: "cord", "aria-hidden": "true" }), slip);
}

function writeVow(was: string): void {
  writingVow = true;
  const box = h("input", { type: "text", class: "vowBox", placeholder: "發願行＿＿善", "aria-label": "自己的願", maxlength: "60", value: was }) as HTMLInputElement;
  box.value = was;
  let ended = false;
  const end = (keep: boolean) => {
    if (ended) return;
    ended = true;
    writingVow = false;
    if (keep && box.value.trim() !== was.trim()) void quietly([vowChange(box.value)]).then(() => paint());
    else paint();
  };
  box.addEventListener("keydown", (e) => {
    if (e.key === "Enter") end(true);
    if (e.key === "Escape") end(false);
  });
  box.addEventListener("blur", () => end(true));
  parts.vow.replaceChildren(h("span", { class: "cord", "aria-hidden": "true" }), box);
  box.focus();
}

// The day's list: the beans of the day, each with its hour and line, put right or left for another day.

function openList(start?: string): void {
  document.querySelector("dialog.ledgerList")?.remove();
  if (start !== undefined) turnTo(start);
  let calendar = false;
  let calMonth = dayShown().slice(0, 7);
  let talks = false;
  const body = h("div", { class: "listBody" });
  const dialog = h("dialog", { class: "detail ledgerList", "aria-label": "這天的豆子", onclose: () => { redrawList = null; dialog.remove(); } },
    body) as HTMLDialogElement;
  const draw = () => {
    const j = host.journal();
    const day = dayShown();
    const today = todayIso();
    const beans = beansOf(j).filter((r) => r.date === day);
    // Keep a line being written while the list is drawn again around it.
    const typing = dialog.querySelector("input.words:focus") as HTMLInputElement | null;
    if (typing && beans.some((r) => r.id === typing.dataset.id)) return;
    const shift = (by: number) => {
      const [y, m, d] = day.split("-").map(Number);
      const next = localIso(new Date(y, m - 1, d + by).getTime());
      if (next <= today) turnTo(next);
    };
    const head = h("div", { class: "listHead" },
      h("button", { class: "icon", "aria-label": "前一天", onclick: () => shift(-1) }, "‹"),
      h("h2", {}, dayName(day), h("small", {}, day === today ? ` ${weekday(day)} · 今天` : ` ${weekday(day)}`)),
      h("button", { class: "icon", "aria-label": "後一天", disabled: day >= today, onclick: () => shift(1) }, "›"),
      pictureButton("其他日子", (c) => paintSmall(c, 32, (ctx) => paintDayLeaf(ctx, tones())), () => { calendar = !calendar; calMonth = day.slice(0, 7); draw(); }, "picture"),
      h("button", { class: "icon close", "aria-label": "關閉", onclick: () => dialog.close() }, "✕"));
    const rows = beans.map((r) => {
      const white = isWhite(r);
      return h("li", { class: "beanRow" },
        h("button", { class: "slipBean", "aria-label": white ? "白豆，換成黑豆" : "黑豆，換成白豆", title: white ? "換成黑豆" : "換成白豆", onclick: () => void turnOver(r.id) }, smallBean(white, 24)),
        h("span", { class: "when" }, hourOf(r)),
        wordsBox(r, (text) => void setWords(r.id, text)),
        h("button", { class: "icon small", "aria-label": "拿掉", title: "拿掉", onclick: () => void takeOut(r.id) }, "✕"));
    });
    const old = [...j.records.values()].filter((r) => r.type === "reflection" && r.date === day && r.body.trim());
    body.replaceChildren(
      head,
      calendar ? monthGrid(calMonth, day, (m) => { calMonth = m; draw(); }, (d) => { calendar = false; turnTo(d); }) : h("span"),
      rows.length ? h("ul", { class: "beanRows" }, ...rows) : h("p", { class: "hint" }, day === today ? "今天還沒有豆子" : "這天還沒有豆子"),
      ...old.map((r) => h("p", { class: "oldReflection" }, r.body)),
      h("div", { class: "listFoot" },
        beans.length ? pictureButton("清空這天的豆子", (c) => paintSmall(c, 32, (ctx) => paintBroom(ctx, tones())), () => clearDay(beans), "picture") : h("span"),
        h("span", { class: "grow" }),
        pictureButton("開示", (c) => paintSmall(c, 32, (ctx) => paintBook(ctx, tones())), () => { talks = !talks; draw(); }, "picture")),
      talks ? talksList(dialog) : h("span"));
  };
  redrawList = draw;
  draw();
  document.body.append(dialog);
  dialog.showModal();
}

/** A month's days to choose another from: the days that hold a bean are dotted, only that they do; no day after today. */
function monthGrid(month: string, chosen: string, turnMonth: (m: string) => void, choose: (d: string) => void): HTMLElement {
  const [y, m] = month.split("-").map(Number);
  const today = todayIso();
  const has = new Set(beansOf(host.journal()).map((r) => r.date));
  const first = new Date(y, m - 1, 1).getDay();
  const days = new Date(y, m, 0).getDate();
  const cells: HTMLElement[] = [...WEEKDAYS].map((w) => h("span", { class: "wd" }, w));
  for (let i = 0; i < first; i++) cells.push(h("span"));
  for (let d = 1; d <= days; d++) {
    const iso = `${month}-${String(d).padStart(2, "0")}`;
    cells.push(h("button", { class: `${iso === chosen ? "on " : ""}${has.has(iso) ? "has" : ""}`.trim() || undefined, disabled: iso > today, "aria-label": `${m}月${d}日${has.has(iso) ? "，有豆子" : ""}`, onclick: () => choose(iso) }, String(d)));
  }
  const shift = (by: number) => {
    const d = new Date(y, m - 1 + by, 1);
    turnMonth(`${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`);
  };
  return h("div", { class: "beanCalendar" },
    h("div", { class: "calHead" },
      h("button", { class: "icon", "aria-label": "上個月", onclick: () => shift(-1) }, "‹"),
      h("strong", {}, `${y}年${m}月`),
      h("button", { class: "icon", "aria-label": "下個月", disabled: month >= today.slice(0, 7), onclick: () => shift(1) }, "›")),
    h("div", { class: "calDays" }, ...cells));
}

/** Every bean of the day taken out together, asked once as it is many at once; 撤銷 puts them back. */
function clearDay(beans: Record[]): void {
  const ask = h("dialog", { class: "detail", "aria-label": "清空這天所有的豆子？", onclose: () => ask.remove() },
    h("h2", {}, "清空這天所有的豆子？"),
    h("p", {}, "這一天放下的豆子和寫下的話都會拿掉；拿掉之後，底下的撤銷一會兒內可以放回。"),
    h("div", { class: "answers" }, h("span", { class: "grow" }),
      h("button", { class: "pill", onclick: () => ask.close() }, "取消"),
      h("button", { class: "pill strong", onclick: () => {
        ask.close();
        const { changes, before } = removal(host.journal(), beans.map((r) => r.id));
        for (const r of beans) stage.takeOut(r.id);
        wakeUp();
        void quietly(changes).then((ok) => {
          if (ok) setUnder({ kind: "back", said: "清空了這天的豆子", at: Date.now(), undo: async () => { await quietly(before); } });
        });
      } }, "清空"))) as HTMLDialogElement;
  document.body.append(ask);
  ask.showModal();
}

/** 開示: 印光大師's and 大安法師's words on the 功過格 itself, and nothing beside them, each whole in the reader. */
function talksList(dialog: HTMLDialogElement): HTMLElement {
  const list = h("ul", { class: "talks" }, h("li", { class: "hint" }, "……"));
  // Titles in the script the reader chose, as the shelf shows them.
  void Promise.all([ready(), Promise.all(LEDGER_TALKS.map((id) => host.library.entry(id).catch(() => null)))]).then(([L, found]) => {
    const rows = found.map((f, i) => f && h("li", {}, h("button", { class: "talk", onclick: () => { dialog.close(); host.openArticle(LEDGER_TALKS[i]); } },
      h("span", {}, L.text(f.entry[3])), h("small", {}, L.text(f.book.title)))));
    list.replaceChildren(...rows.filter((r): r is HTMLElement => !!r));
  });
  return list;
}

// The month's record and the year's shelf: no number anywhere.

function openMonth(month: string): void {
  document.querySelector("dialog.ledgerMonth")?.remove();
  let shown = month;
  let shelf: number | null = null;
  const body = h("div", { class: "monthBody" });
  const dialog = h("dialog", { class: "detail ledgerMonth", "aria-label": "這個月的豆子", onclose: () => { redrawMonth = null; dialog.remove(); } }, body) as HTMLDialogElement;
  const draw = () => {
    const all = beansOf(host.journal());
    const today = todayIso();
    if (shelf !== null) return void body.replaceChildren(...shelfView(all, shelf, (y) => { shelf = y; draw(); }, (m) => { shelf = null; shown = m; draw(); }, () => dialog.close()));
    const [y, m] = shown.split("-").map(Number);
    const beans = all.filter((r) => r.date.startsWith(shown));
    const shift = (by: number) => {
      const d = new Date(y, m - 1 + by, 1);
      shown = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
      draw();
    };
    const heaps = h("canvas", { class: "heaps", role: "img", "aria-label": "這個月的白豆和黑豆，各倒成一堆" }) as HTMLCanvasElement;
    const days = [...new Set(beans.map((r) => r.date))].sort();
    body.replaceChildren(
      h("div", { class: "roller", "aria-hidden": "true" }),
      h("div", { class: "listHead" },
        h("button", { class: "icon", "aria-label": "上個月", onclick: () => shift(-1) }, "‹"),
        h("h2", {}, `${y}年${m}月`),
        h("button", { class: "icon", "aria-label": "下個月", disabled: shown >= today.slice(0, 7), onclick: () => shift(1) }, "›"),
        pictureButton("甕架", (c) => paintSmall(c, 32, (ctx) => paintShelfMark(ctx, tones())), () => { shelf = y; draw(); }, "picture"),
        h("button", { class: "icon close", "aria-label": "關閉", onclick: () => dialog.close() }, "✕")),
      beans.length ? heaps : h("p", { class: "hint" }, "這個月的甕還是空的。"),
      h("ul", { class: "monthDays" }, ...days.map((d) => {
        const ofDay = beans.filter((r) => r.date === d);
        const lines = ofDay.filter((r) => r.title.trim());
        return h("li", {}, h("button", { class: "monthDay", onclick: () => { dialog.close(); openList(d); } },
          h("span", { class: "date" }, dayName(d), h("small", {}, ` ${weekday(d)}`)),
          h("span", { class: "beans" }, ...ofDay.map((r) => smallBean(isWhite(r), 14))),
          ...lines.map((r) => h("span", { class: "line" }, smallBean(isWhite(r), 12), r.title))));
      })));
    if (beans.length) requestAnimationFrame(() => paintHeaps(heaps, beans));
  };
  redrawMonth = draw;
  draw();
  document.body.append(dialog);
  dialog.showModal();
}

/** The month's beans poured out by colour into two heaps, white left and black right, each as large as its beans make it. */
function paintHeaps(c: HTMLCanvasElement, beans: Record[]): void {
  const white = beans.filter(isWhite).length;
  const [w, b] = heapShares(white, beans.length - white);
  const cssW = c.clientWidth || 300;
  const cssH = 120;
  const ratio = window.devicePixelRatio || 1;
  c.width = Math.round(cssW * ratio);
  c.height = Math.round(cssH * ratio);
  const ctx = c.getContext("2d");
  if (!ctx) return;
  const s = 1.7 * ratio;
  ctx.scale(s, s);
  const unitsW = c.width / s;
  ctx.translate(0, c.height / s - 10);
  const t = tones();
  paintHeap(ctx, t, true, w, unitsW * 0.3);
  paintHeap(ctx, t, false, b, unitsW * 0.7);
}

/** 甕架: a year's jars on wooden planks, three to a plank, only the months that hold beans, each as full as its beans make it. */
function shelfView(all: Record[], year: number, turnYear: (y: number) => void, open: (m: string) => void, close: () => void): HTMLElement[] {
  const today = todayIso();
  const months = [...new Set(all.filter((r) => r.date.startsWith(`${year}-`)).map((r) => r.date.slice(0, 7)))].sort();
  const years = new Set(all.map((r) => Number(r.date.slice(0, 4))));
  const head = h("div", { class: "listHead" },
    h("button", { class: "icon", "aria-label": "上一年", disabled: ![...years].some((y) => y < year), onclick: () => turnYear(year - 1) }, "‹"),
    h("h2", {}, `${year}年`),
    h("button", { class: "icon", "aria-label": "下一年", disabled: year >= Number(today.slice(0, 4)), onclick: () => turnYear(year + 1) }, "›"),
    h("button", { class: "icon close", "aria-label": "關閉", onclick: close }, "✕"));
  if (!months.length) return [head, h("p", { class: "hint" }, "這一年還沒有甕。")];
  const planks: HTMLElement[] = [];
  for (let i = 0; i < months.length; i += 3) {
    const row = months.slice(i, i + 3);
    planks.push(h("div", { class: "jarPlank" },
      h("div", { class: "jars" }, ...row.map((m) => {
        const c = h("canvas", { "aria-hidden": "true" }) as HTMLCanvasElement;
        const beans = all.filter((r) => r.date.startsWith(m)).map(jarBeanOf);
        requestAnimationFrame(() => paintSmallJar(c, beans, m < today.slice(0, 7)));
        return h("button", { class: "shelfJar", "aria-label": `${Number(m.slice(5))}月`, onclick: () => open(m) }, c, h("small", {}, `${Number(m.slice(5))}月`));
      })),
      plankCanvas()));
  }
  return [head, ...planks];
}

function paintSmallJar(c: HTMLCanvasElement, beans: ReturnType<typeof jarBeanOf>[], sealed: boolean): void {
  const cssW = 72;
  const cssH = 90;
  const ratio = window.devicePixelRatio || 1;
  c.width = Math.round(cssW * ratio);
  c.height = Math.round(cssH * ratio);
  c.style.width = `${cssW}px`;
  c.style.height = `${cssH}px`;
  const ctx = c.getContext("2d");
  if (!ctx) return;
  const s = (cssH * ratio) / 124;
  ctx.scale(s, s);
  ctx.translate(c.width / s / 2, 64);
  paintShelfJar(ctx, tones(), JarShape.slots(beans), sealed);
}

function plankCanvas(): HTMLCanvasElement {
  const c = h("canvas", { class: "plankWood", "aria-hidden": "true" }) as HTMLCanvasElement;
  requestAnimationFrame(() => {
    const cssW = c.clientWidth || 280;
    const ratio = window.devicePixelRatio || 1;
    c.width = Math.round(cssW * ratio);
    c.height = Math.round(26 * ratio);
    const ctx = c.getContext("2d");
    if (!ctx) return;
    ctx.scale(ratio, ratio);
    paintPlank(ctx, tones(), cssW);
  });
  return c;
}

/** The page opened on [day] with its list up, as from the journal: the beans of that day to read and put right. */
export function openLedgerOn(day: string): void {
  requestAnimationFrame(() => openList(day));
}

/** Today's bowl, as the page opens from the 功課 page; an earlier day is only ever opened from where it is named. */
export function ledgerToday(): void {
  if (page) turnTo(null);
}

/** Forgets the page, as on signing out. */
export function leaveLedger(): void {
  page = null;
  art = null;
  earlier = null;
  under = { kind: "none" };
  pouringFor = null;
  seenWritten = null;
  jarSignature = "";
  stage.clearDay();
  document.querySelector("dialog.ledgerList")?.remove();
  document.querySelector("dialog.ledgerMonth")?.remove();
}
