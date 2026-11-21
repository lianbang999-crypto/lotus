// 功課 on the web, as the app's counter (feature/nianfo/NianfoScreen): the 功課's name, a string of 108 beads with
// today's count in its middle, the beads this string has passed a warmer, handled wood; a click on it, or the space bar
// (a ring's or pedal's arrow, enter or page key too), counts. The number moves only once the count is kept
// (practice.ts), and a write that failed stays said until read. 撤銷 shows for a little while after something is done;
// 結束本座 says plainly what the sitting held and opens the 回向偈 or 蓮池大師's 發願文 as the books print them;
// 改數目 sets a day right for seven days. Nothing here is compared, totalled across days or praised; a goal reached
// is said once, quietly.

import type { Library } from "./books.ts";
import type { Journal } from "./journal.ts";
import {
  type Counter, DEDICATION_ARTICLE, DEFAULT_PRACTICE, type Practices, VOW_ARTICLE, type Unit, addPractice, choicesOf, cleanName, cleanUnitWord,
  goalOf, guessUnit, localDay, minutesOf, nameOf, practiceIdOf, practiceUnit, practicesOf, unitWord, verseOf, vowOf,
} from "./practice.ts";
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

const BEADS = 108;
/** How long 撤銷 stays in sight after something is done. */
const UNDO_SHOWN_MS = 8_000;
const STEPS = [1, 10];
const SVG = "http://www.w3.org/2000/svg";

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

// The page, built once and painted in place at every count, so a burst of taps never redraws the whole page.

let page: HTMLElement | null = null;
let host: PracticeHost;
let practices: Practices | null = null;
let practicesFor = "";
let undoTimer = 0;

const parts = {
  name: null as unknown as HTMLSelectElement,
  beads: [] as SVGCircleElement[],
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
  const ring = document.createElementNS(SVG, "svg");
  ring.setAttribute("viewBox", "0 0 240 240");
  ring.setAttribute("class", "mala");
  ring.setAttribute("aria-hidden", "true");
  const string = document.createElementNS(SVG, "circle");
  for (const [k, v] of [["cx", "120"], ["cy", "120"], ["r", "108"], ["class", "string"]]) string.setAttribute(k, v);
  ring.append(string);
  parts.beads = [];
  // The guru bead at the top, then the 108 round the string.
  for (let i = 0; i <= BEADS; i++) {
    const a = -Math.PI / 2 + (i * 2 * Math.PI) / (BEADS + 1);
    const c = document.createElementNS(SVG, "circle");
    c.setAttribute("cx", (120 + 108 * Math.cos(a)).toFixed(2));
    c.setAttribute("cy", (120 + 108 * Math.sin(a)).toFixed(2));
    c.setAttribute("r", i === 0 ? "6.4" : "2.9");
    c.setAttribute("class", i === 0 ? "bead guru" : "bead");
    ring.append(c);
    if (i > 0) parts.beads.push(c);
  }
  parts.count = h("strong", { class: "count" });
  parts.unit = h("span", { class: "unit" });
  parts.goal = h("p", { class: "goal" });
  parts.tap = h("button", { class: "tapArea", onclick: () => tap() }, ring, h("span", { class: "middle" }, parts.count, parts.unit)) as HTMLButtonElement;
  parts.trouble = h("button", { class: "trouble quietLine", hidden: true, onclick: () => { host.counter.failureSeen(); paint(); } },
    "有一筆沒存成功，這裡是已存的數目。可用改數目補上；點一下收起。");
  parts.undo = h("button", { class: "pill", hidden: true, onclick: () => void host.counter.undo(practice, tapCounts()).then(() => { host.wrote(); paint(); }) }, "撤銷上一次") as HTMLButtonElement;
  parts.steps = h("div", { class: "views small", role: "group", "aria-label": "點一下算幾聲" });
  return h("section", { class: "practice" },
    h("div", { class: "practiceHead" }, parts.name,
      h("button", { class: "icon small", "aria-label": "自定義功課", title: "自定義功課", onclick: () => addDialog() }, "＋")),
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
  const passed = n <= 0 ? 0 : ((n - 1) % BEADS) + 1;
  parts.beads.forEach((b, k) => b.classList.toggle("passed", k < passed));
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
  void host.counter.recite(practice, tapCounts()).then(() => {
    host.wrote();
    paint();
  });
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
  const body = h("div", { class: "vowBody" }, h("p", { class: "hint loading" }, "……"));
  const dialog = h("dialog", { class: "detail vowDialog", "aria-label": "回向", onclose: () => dialog.remove() },
    held ? h("p", { class: "held" }, held) : null,
    body,
    h("div", { class: "answers" }, h("span", { class: "grow" }), h("button", { class: "pill", onclick: () => dialog.close() }, "好"))) as HTMLDialogElement;
  document.body.append(dialog);
  dialog.showModal();
  paint();
  const L = await ready();
  const vows: { id: string; name: string; lines: string[]; verse: boolean; book: string; title: string }[] = [];
  try {
    const d = await host.library.article(DEDICATION_ARTICLE);
    const lines = d ? verseOf(d.article.paras[0]?.[1] ?? "") : null;
    if (d && lines) vows.push({ id: DEDICATION_ARTICLE, name: "回向偈", lines, verse: true, book: d.book.title, title: d.article.title });
    const v = await host.library.article(VOW_ARTICLE);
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
      h("button", { class: "source", onclick: () => { dialog.close(); host.openArticle(v.id); } }, `——《${L.text(v.book)}》〈${L.text(v.title)}〉`));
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
  practices = null;
  practicesFor = "";
}
