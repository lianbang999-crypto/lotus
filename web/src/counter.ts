// 功課 on the web, as the app's counter (feature/nianfo/NianfoScreen): the 功課's name, and the app's own painting of it
// (counterArt.ts): a string of 108 wooden beads with today's count in its middle, the beads this string has passed a
// warmer, handled wood, or the wooden fish under its mallet, chosen by two small pictures beside the name and kept by this
// browser as a phone keeps its own. A click on it, or the space bar (a ring's or pedal's arrow, enter or page key too),
// counts. The beads move only once the count is kept (practice.ts, counterStage.ts), and a write that failed stays said
// until read. 撤銷 shows for a little while after something is done;
// 結束本座 says plainly what the sitting held and opens the 回向偈 or 蓮池大師's 發願文 as the books print them;
// 改數目 sets a day right for seven days. Nothing here is compared, totalled across days or praised; a goal reached
// is said once, quietly.

import type { Library } from "./books.ts";
import type { Journal } from "./journal.ts";
import {
  type Counter, DEDICATION_ARTICLE, DEFAULT_PRACTICE, type Practices, VOW_ARTICLE, type Unit, addPractice, choicesOf, cleanName, cleanUnitWord,
  goalOf, guessUnit, localDay, minutesOf, nameOf, practiceIdOf, practiceUnit, practicesOf, unitWord, verseOf, vowOf,
} from "./practice.ts";
import { CounterArt, type CounterMode, MALA_MIDDLE, ROOM, drawCounter, scaleFor } from "./counterArt.ts";
import { CounterStage } from "./counterStage.ts";
import type { Change } from "./rows.ts";
import { ready } from "./script.ts";
import { h, say } from "./ui.ts";

export type PracticeHost = {
  journal(): Journal;
  counter: Counter;
  /** This browser's device id, once known; null before. */
  device(): string | null;
  /** A count was kept: the rows are read again and sent a little later, as a burst of taps goes as one. */
  wrote(): void;
  /** Writes shared settings (a 功課 of one's own) as the journal's changes are. */
  change(changes: Change[], said: string): Promise<void>;
  library: Library;
  openArticle(articleId: string): void;
};

/** How long 撤銷 stays in sight after something is done. */
const UNDO_SHOWN_MS = 8_000;
const STEPS = [1, 10];
const MODES: [CounterMode, string][] = [["mala", "念珠"], ["fish", "木魚"]];

// This browser's own choices, as each phone keeps its own: which 功課 is being counted, and how much a tap counts.

function kept(key: string): string | null {
  try {
    return localStorage.getItem(key);
  } catch {
    return null;
  }
}

function keepIt(key: string, value: string): void {
  try {
    localStorage.setItem(key, value);
  } catch {
    // Kept for this visit only.
  }
}

let practice = kept("lotus.practice") ?? DEFAULT_PRACTICE;
let step = STEPS.includes(Number(kept("lotus.step"))) ? Number(kept("lotus.step")) : 1;
let mode: CounterMode = kept("lotus.counterMode") === "fish" ? "fish" : "mala";

// The page, built once and painted in place at every count, so a burst of taps never redraws the whole page.

let page: HTMLElement | null = null;
let host: PracticeHost;
let practices: Practices | null = null;
let practicesFor = "";
let undoTimer = 0;

const parts = {
  name: null as unknown as HTMLSelectElement,
  canvas: null as unknown as HTMLCanvasElement,
  middle: null as unknown as HTMLElement,
  modes: null as unknown as HTMLElement,
  count: null as unknown as HTMLElement,
  unit: null as unknown as HTMLElement,
  goal: null as unknown as HTMLElement,
  tap: null as unknown as HTMLButtonElement,
  trouble: null as unknown as HTMLElement,
  undo: null as unknown as HTMLButtonElement,
  steps: null as unknown as HTMLElement,
};

export function practicePage(h0: PracticeHost): HTMLElement {
  host = h0;
  installKeys();
  const settings = host.journal().settings;
  const signature = JSON.stringify(["counter.phrases", "counter.names", "counter.units", "counter.goals"].map((k) => settings.get(k) ?? null));
  if (signature !== practicesFor) {
    practicesFor = signature;
    void practicesOf(settings).then((p) => {
      if (practicesFor !== signature) return;
      practices = p;
      if (!choicesOf(p, practice).includes(practice)) practice = DEFAULT_PRACTICE;
      paint();
    });
  }
  page ??= build();
  paint();
  return page;
}

function build(): HTMLElement {
  parts.name = h("select", { class: "practiceName", "aria-label": "功課", onchange: (e: Event) => {
    practice = (e.target as HTMLSelectElement).value;
    keepIt("lotus.practice", practice);
    paint();
  } }) as HTMLSelectElement;
  parts.canvas = h("canvas", { "aria-hidden": "true" }) as HTMLCanvasElement;
  parts.count = h("strong", { class: "count" });
  parts.unit = h("span", { class: "unit" });
  parts.middle = h("span", { class: "middle" }, parts.count, parts.unit);
  parts.goal = h("p", { class: "goal" });
  parts.tap = h("button", { class: "tapArea", onclick: () => tap() }, parts.middle, parts.canvas) as HTMLButtonElement;
  parts.modes = h("div", { class: "modes", role: "group", "aria-label": "怎麼計" }, ...MODES.map(([m, label]) =>
    h("button", { class: "modeTile", "aria-label": label, title: label, "data-mode": m, onclick: () => chooseMode(m) }, h("canvas", { "aria-hidden": "true" }))));
  new ResizeObserver(() => fit()).observe(parts.canvas);
  watchPage();
  parts.trouble = h("button", { class: "trouble quietLine", hidden: true, onclick: () => { host.counter.failureSeen(); paint(); } },
    "有一筆沒存成功，這裡是已存的數目。可用改數目補上；點一下收起。");
  parts.undo = h("button", { class: "pill", hidden: true, onclick: () => void host.counter.undo(practice, tapCounts()).then(() => { host.wrote(); paint(); }) }, "撤銷上一次") as HTMLButtonElement;
  parts.steps = h("div", { class: "views small", role: "group", "aria-label": "點一下算幾聲" });
  return h("section", { class: "practice" },
    h("div", { class: "practiceHead" }, parts.name,
      h("button", { class: "icon small", "aria-label": "自定義功課", title: "自定義功課", onclick: () => addDialog() }, "＋"),
      parts.modes),
    parts.tap,
    parts.goal,
    h("p", { class: "hint" }, "輕點計數，也可以按空白鍵、藍牙戒指或腳踏板"),
    parts.trouble,
    h("div", { class: "practiceTools" },
      parts.undo,
      h("button", { class: "pill", onclick: () => void endSitting() }, "結束本座"),
      h("button", { class: "pill", onclick: () => correctDialog() }, "改數目"),
      parts.steps));
}

const unitNow = (): Unit => (practices ? practiceUnit(practices, practice) : { kind: "sheng", word: null });
/** What a tap counts: a sutra or a bow is always one. */
const tapCounts = () => (unitNow().kind === "sheng" ? step : 1);

function todayCount(): number {
  return host.counter.dayOf(practice, localDay(Date.now()), host.journal().sittings, host.device());
}

function paint(): void {
  if (!page) return;
  const p = practices;
  const choices = p ? choicesOf(p, practice) : [practice];
  const names = choices.map((id) => (p ? nameOf(p, id) : id === DEFAULT_PRACTICE ? "南無阿彌陀佛" : "……"));
  if (parts.name.options.length !== choices.length || [...parts.name.options].some((o, k) => o.value !== choices[k] || o.text !== names[k])) {
    parts.name.replaceChildren(...choices.map((id, k) => h("option", { value: id }, names[k])));
  }
  parts.name.value = practice;
  const n = todayCount();
  const u = unitNow();
  if (practice !== stagedFor) {
    stage.forget();
    stagedFor = practice;
  }
  stage.setCount(Math.max(0, n));
  if (stage.awake) wakeUp();
  else draw();
  parts.tap.classList.toggle("fish", mode === "fish");
  parts.tap.classList.toggle("mala", mode === "mala");
  parts.middle.style.top = mode === "mala" ? `${(MALA_MIDDLE * 100).toFixed(2)}%` : "";
  for (const b of parts.modes.children) {
    const on = (b as HTMLElement).dataset.mode === mode;
    b.classList.toggle("on", on);
    b.setAttribute("aria-pressed", String(on));
  }
  parts.count.textContent = String(Math.max(0, n));
  parts.unit.textContent = unitWord(u);
  const goal = p ? goalOf(p, practice) : 0;
  parts.goal.textContent = goal > 0 ? (n >= goal ? "今日目標圓滿 · 隨喜" : `目標 ${goal} ${unitWord(u)}`) : "";
  parts.goal.classList.toggle("reached", goal > 0 && n >= goal);
  parts.tap.setAttribute("aria-label", `計數：${p ? nameOf(p, practice) : ""}，今天 ${n} ${unitWord(u)}`);
  parts.trouble.hidden = !host.counter.failed;
  const recent = Date.now() - host.counter.lastDone < UNDO_SHOWN_MS;
  parts.undo.hidden = !(recent && (host.counter.undoable(practice) || n > 0));
  clearTimeout(undoTimer);
  if (!parts.undo.hidden) undoTimer = window.setTimeout(paint, UNDO_SHOWN_MS - (Date.now() - host.counter.lastDone) + 50);
  parts.steps.hidden = u.kind !== "sheng";
  parts.steps.replaceChildren(...STEPS.map((s) => h("button", { class: step === s ? "tab on" : "tab", "aria-pressed": String(step === s), onclick: () => {
    step = s;
    keepIt("lotus.step", String(s));
    paint();
  } }, `×${s}`)));
}

function tap(): void {
  // The hand's own answer first, which does not wait; the beads move only once the count is kept.
  stage.expectChange();
  stage.tap();
  wakeUp();
  void host.counter.recite(practice, tapCounts()).then(() => {
    host.wrote();
    paint();
  });
}

// The painting: the app's own, fitted to the room the page gives it, a frame asked for only while something moves.

const stage = new CounterStage();
let stagedFor = "";
let art: CounterArt | null = null;
let frame = 0;
let lastFrame = -1;
let dark = false;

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
  const scale = scaleFor(mode, w, hgt);
  if (!art || art.mode !== mode || art.dark !== dark || Math.abs(art.scale - scale) > 1e-3) art = new CounterArt(mode, scale, dark);
  draw();
}

function draw(): void {
  const c = parts.canvas;
  if (!art || !c?.isConnected) return;
  const ctx = c.getContext("2d");
  if (ctx) drawCounter(ctx, stage, art, c.width, c.height);
}

function wakeUp(): void {
  if (frame || !stage.awake) return;
  lastFrame = -1;
  frame = requestAnimationFrame(step0);
}

function step0(now: number): void {
  frame = 0;
  if (lastFrame >= 0) stage.advance(Math.min((now - lastFrame) / 1000, 0.05));
  lastFrame = now;
  draw();
  if (stage.atRest) {
    stage.sleep();
    return;
  }
  // Off the page it waits where it is; the page coming back takes it up (paint, wakeUp).
  if (stage.awake && parts.canvas.isConnected) frame = requestAnimationFrame(step0);
}

/** The two ways it is told on, each drawn small as it looks: the string's foot with its guru bead and tassel, the fish whole. */
function drawTiles(): void {
  const still = new CounterStage();
  still.setCount(0);
  const rooms: Record<CounterMode, typeof ROOM.mala> = { mala: { left: 46, top: 248, width: 248, height: 220 }, fish: { left: 30, top: 82, width: 290, height: 298 } };
  for (const b of parts.modes.children) {
    const m = (b as HTMLElement).dataset.mode as CounterMode;
    const c = b.querySelector("canvas")!;
    const ratio = window.devicePixelRatio || 1;
    const size = Math.round((c.clientWidth || 36) * ratio);
    c.width = size;
    c.height = size;
    const ctx = c.getContext("2d");
    if (ctx) drawCounter(ctx, still, new CounterArt(m, scaleFor(m, size, size, rooms[m]), dark), size, size, rooms[m]);
  }
}

let watching = false;

/** The page's light or dark and whether things may move, as the phone's own settings say. */
function watchPage(): void {
  const night = matchMedia("(prefers-color-scheme: dark)");
  const calm = matchMedia("(prefers-reduced-motion: reduce)");
  dark = night.matches;
  stage.holdStill(calm.matches);
  requestAnimationFrame(drawTiles);
  if (watching) return;
  watching = true;
  night.addEventListener("change", () => {
    dark = night.matches;
    fit();
    drawTiles();
  });
  calm.addEventListener("change", () => {
    stage.holdStill(calm.matches);
    draw();
  });
}

function chooseMode(m: CounterMode): void {
  if (m === mode) return;
  mode = m;
  keepIt("lotus.counterMode", m);
  paint();
  // The room changes shape with the picture; the observer paints it once it has.
  requestAnimationFrame(fit);
}

// Keys: the space bar and enter count, and a ring's or pedal's arrows and page key, never while words are typed.

let keysInstalled = false;
const COUNTING_KEYS = new Set([" ", "Enter", "ArrowRight", "ArrowDown", "PageDown"]);

function installKeys(): void {
  if (keysInstalled) return;
  keysInstalled = true;
  document.addEventListener("keydown", (e) => {
    if (!page?.isConnected || !COUNTING_KEYS.has(e.key) || e.ctrlKey || e.metaKey || e.altKey) return;
    const t = e.target as HTMLElement | null;
    if (t?.closest("input, textarea, select, [contenteditable], dialog")) return;
    // Enter on another button is that button's own; on the beads, or nowhere in particular, it counts.
    if (e.key === "Enter" && t?.closest("button, a") && t !== parts.tap) return;
    e.preventDefault();
    if (!e.repeat) tap();
  });
}

// 結束本座: what the sitting held, plainly, then the 回向偈 or the 發願文.

async function endSitting(): Promise<void> {
  const s = await host.counter.end();
  const u = unitNow();
  const held = s ? (minutesOf(s) > 0 ? `這一座 ${s.count} ${unitWord(u)} · ${minutesOf(s)} 分鐘` : `這一座 ${s.count} ${unitWord(u)}`) : null;
  paint();
  await vowDialog(host.library, host.openArticle, held);
}

/**
 * The 回向偈 or 蓮池大師's 發願文, read word for word from the books, as the app's Dedication: after a sitting with one
 * plain line of what it held ([held]), or offered by a white bean in the 功過格 with none. Nothing is kept or counted.
 */
export async function vowDialog(library: Library, openArticle: (id: string) => void, held: string | null): Promise<void> {
  const body = h("div", { class: "vowBody" }, h("p", { class: "hint loading" }, "……"));
  const dialog = h("dialog", { class: "detail vowDialog", "aria-label": "回向", onclose: () => dialog.remove() },
    held ? h("p", { class: "held" }, held) : null,
    body,
    h("div", { class: "answers" }, h("span", { class: "grow" }), h("button", { class: "pill", onclick: () => dialog.close() }, "好"))) as HTMLDialogElement;
  document.body.append(dialog);
  dialog.showModal();
  const L = await ready();
  const vows: { id: string; name: string; lines: string[]; verse: boolean; book: string; title: string }[] = [];
  try {
    const d = await library.article(DEDICATION_ARTICLE);
    const lines = d ? verseOf(d.article.paras[0]?.[1] ?? "") : null;
    if (d && lines) vows.push({ id: DEDICATION_ARTICLE, name: "回向偈", lines, verse: true, book: d.book.title, title: d.article.title });
    const v = await library.article(VOW_ARTICLE);
    const vow = v ? vowOf(v.article.paras.map((p) => p[1])) : null;
    if (v && vow) vows.push({ id: VOW_ARTICLE, name: "蓮池大師發願文", lines: vow, verse: false, book: v.book.title, title: v.article.title });
  } catch {
    // The books did not come: the way a sitting ends is the user's own.
  }
  if (!vows.length) {
    body.replaceChildren(h("p", { class: "hint" }, "書裡沒有找到回向文。"));
    return;
  }
  let shown = 0;
  const draw = () => {
    const v = vows[shown];
    const choices = h("div", { class: "views small", role: "group", "aria-label": "回向" }, ...vows.map((x, k) =>
      h("button", { class: k === shown ? "tab on" : "tab", "aria-pressed": String(k === shown), onclick: () => { shown = k; draw(); } }, x.name)));
    body.replaceChildren(
      ...(vows.length > 1 ? [choices] : []),
      h("div", { class: v.verse ? "vow verse" : "vow" }, ...v.lines.map((line) => h("p", {}, L.text(line)))),
      h("button", { class: "source", onclick: () => { dialog.close(); openArticle(v.id); } }, `——《${L.text(v.book)}》〈${L.text(v.title)}〉`));
  };
  draw();
}

// 改數目: a day of the last seven set right, all or nothing; 撤銷 takes it back whole.

function correctDialog(): void {
  const days = host.counter.editableDays();
  let day = days[0];
  const box = h("input", { type: "number", min: "0", max: "1000000", inputmode: "numeric", class: "numberBox", "aria-label": "數目" }) as HTMLInputElement;
  const dayRow = h("div", { class: "views small", role: "group", "aria-label": "哪一天" });
  const countOn = (d: string) => host.counter.dayOf(practice, d, host.journal().sittings, host.device());
  const label = (d: string, k: number) => (k === 0 ? "今天" : k === 1 ? "昨天" : k === 2 ? "前天" : `${Number(d.slice(5, 7))}/${Number(d.slice(8))}`);
  const drawDays = () => {
    dayRow.replaceChildren(...days.map((d, k) => h("button", { class: d === day ? "tab on" : "tab", "aria-pressed": String(d === day), onclick: () => {
      day = d;
      box.value = String(countOn(d));
      drawDays();
    } }, label(d, k))));
  };
  box.value = String(countOn(day));
  drawDays();
  const name = practices ? nameOf(practices, practice) : "";
  const save = async () => {
    const total = Math.floor(Number(box.value));
    if (!Number.isFinite(total) || total < 0 || total > 1_000_000) return box.focus();
    dialog.close();
    const ok = await host.counter.correct(practice, day, total);
    host.wrote();
    paint();
    if (ok) say(`${label(day, days.indexOf(day))}改為 ${total} ${unitWord(unitNow())}`);
  };
  const dialog = h("dialog", { class: "detail correctDialog", "aria-label": `改「${name}」的數目`, onclose: () => dialog.remove() },
    h("div", { class: "kinds" }, h("strong", {}, `改「${name}」的數目`)),
    dayRow,
    h("label", { class: "numberRow" }, box, h("span", {}, unitWord(unitNow()))),
    h("div", { class: "answers" }, h("span", { class: "grow" }),
      h("button", { class: "pill", onclick: () => dialog.close() }, "取消"),
      h("button", { class: "pill strong", onclick: () => void save() }, "保存"))) as HTMLDialogElement;
  box.addEventListener("keydown", (e) => { if (e.key === "Enter") void save(); });
  document.body.append(dialog);
  dialog.showModal();
  box.select();
}

// 自定義功課: a name and what it is counted in, kept in the account's shared settings as the phone keeps it.

function addDialog(): void {
  const name = h("input", { type: "text", class: "nameBox", maxlength: "24", placeholder: "大悲咒、阿彌陀經、拜佛…", "aria-label": "功課的名稱" }) as HTMLInputElement;
  const word = h("input", { type: "text", class: "wordBox", maxlength: "4", placeholder: "支香、部、卷…", "aria-label": "自己的單位", hidden: true }) as HTMLInputElement;
  let kind: Unit["kind"] = "sheng";
  let chosen = false;
  const units = h("div", { class: "views small", role: "group", "aria-label": "計數的單位" });
  const drawUnits = () => {
    units.replaceChildren(...([["sheng", "聲"], ["bian", "遍"], ["bai", "拜"], ["own", "自己的"]] as [Unit["kind"], string][]).map(([k, l]) =>
      h("button", { class: kind === k ? "tab on" : "tab", "aria-pressed": String(kind === k), onclick: () => {
        kind = k;
        chosen = true;
        word.hidden = k !== "own";
        drawUnits();
        if (k === "own") word.focus();
      } }, l)));
  };
  name.addEventListener("input", () => {
    if (chosen) return;
    kind = guessUnit(name.value);
    drawUnits();
  });
  drawUnits();
  const add = async () => {
    const n = cleanName(name.value);
    if (!n) return name.focus();
    const w = kind === "own" ? cleanUnitWord(word.value) : null;
    if (kind === "own" && !w) return word.focus();
    dialog.close();
    const p = practices ?? (await practicesOf(host.journal().settings));
    const id = await practiceIdOf(n);
    const had = p.units.has(id);
    const { changes, unit } = addPractice(p, id, n, { kind, word: w });
    practice = id;
    keepIt("lotus.practice", id);
    const before = had && (unit.kind !== kind || unit.word !== w) ? `這個名稱先前用${unitWord(unit)}計，原有的數目接著算` : "";
    if (changes.length) await host.change(changes, before || `加入了「${n}」`);
    else if (before) say(before);
    paint();
  };
  const dialog = h("dialog", { class: "detail addDialog", "aria-label": "自定義功課", onclose: () => dialog.remove() },
    h("div", { class: "kinds" }, h("strong", {}, "自定義功課")),
    name, units, word,
    h("div", { class: "answers" }, h("span", { class: "grow" }),
      h("button", { class: "pill", onclick: () => dialog.close() }, "取消"),
      h("button", { class: "pill strong", onclick: () => void add() }, "加入"))) as HTMLDialogElement;
  for (const b of [name, word]) b.addEventListener("keydown", (e) => { if ((e as KeyboardEvent).key === "Enter") void add(); });
  document.body.append(dialog);
  dialog.showModal();
  name.focus();
}

/** Forgets the page, as on signing out. */
export function leavePractice(): void {
  page = null;
  art = null;
  stage.forget();
  practices = null;
  practicesFor = "";
}
