// 蓮寶's page on the web, as the app's 蓮寶 tab shows its one conversation: each day a page, today's words open and
// every earlier day folded to one line (its date and the first thing the user said; the last seven days one by one,
// anything older gathered to one line a month), the user's words in a grey pill on the right and 蓮寶's in a soft
// bubble on the left. A change 蓮寶 proposes stands as a card with 確認 and 不要, and nothing is written before the yes;
// the sources an answer points at fold under 「依 N 篇原文」, each found in the books this site serves (`books.ts`) and
// opened there lit by 打開原文; one whose words are not found in the book says it was not checked against the text.

import { HANS, said } from "./hans.ts";
import { type Day, dayOf, isoOf, today, weekday, ymd } from "./days.ts";
import { REPEATS, remindLabel } from "./editor.ts";
import type { Journal } from "./journal.ts";
import type { Engine } from "./lotus.ts";
import { letteringFor } from "./script.ts";
import { type Message, type Preview, type StoredCall, type Talk, isCut, outcomeOf, statusOf } from "./talk.ts";
import * as tools from "./tools.ts";
import { ask, h, say } from "./ui.ts";
import { memoryRow } from "./rows.ts";
import type { Change } from "./rows.ts";

const WEEKDAYS = ["一", "二", "三", "四", "五", "六", "日"];
const DAYS_ONE_BY_ONE = 7;

export type ChatContext = {
  journal: Journal;
  talk: Talk;
  engine: Engine;
  thread: string;
  /** Opens a day of the journal, from a card that wrote to it. */
  openDay(day: Day): void;
  /** Opens an article in 經書, lit at [paragraph]. */
  openPassage(articleId: string, paragraph: number | null): void;
  /** Writes 關於我 as the user changed it. */
  write(changes: Change[], said: string): Promise<void>;
  /** Something shown changed by itself (the lettering of the books came): draw it again. */
  changed(): void;
};

/** What stays across a redraw: the days and months opened, and where the list was scrolled to. */
const opened = new Set<string>();
const sourcesOpen = new Set<string>();
let stuck = true;
/** Words handed over from 經書 (問蓮寶這一段), put into the box when it is next drawn. */
let handed = "";

export function handOver(text: string): void {
  handed = text;
  stuck = true;
}
let scrolled = 0;

const dayOfMs = (ms: number) => today(new Date(ms));

function shortDate(d: Day): string {
  const { m, d: dd } = ymd(d);
  return `${m}月${dd}日`;
}

const hhmm = (m: number) => `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;

// The page.

export function chatPage(c: ChatContext): HTMLElement {
  const all = c.talk.messages(c.thread);
  const now = today();
  const byDay = new Map<Day, Message[]>();
  for (const m of all) {
    const d = dayOfMs(m.createdAt);
    const list = byDay.get(d) ?? [];
    list.push(m);
    byDay.set(d, list);
  }
  const earlier = [...byDay.keys()].filter((d) => d < now).sort((a, b) => a - b);
  const chain: HTMLElement[] = [];
  const months = new Map<string, Day[]>();
  for (const d of earlier) {
    if (now - d <= DAYS_ONE_BY_ONE) continue;
    const { y, m } = ymd(d);
    const key = `${y}-${m}`;
    months.set(key, [...(months.get(key) ?? []), d]);
  }
  for (const [key, days] of months) {
    const [y, m] = key.split("-");
    const open = opened.has(`m:${key}`);
    chain.push(h("button", { class: "tFold tMonth", "aria-expanded": String(open), onclick: () => toggle(`m:${key}`) },
      h("span", { class: "tWhen" }, `${y}年${m}月`), h("span", { class: "tGist" }, `${days.length} 天`)));
    if (open) for (const d of days) chain.push(...dayFold(c, d, byDay.get(d)!));
  }
  for (const d of earlier.filter((x) => now - x <= DAYS_ONE_BY_ONE)) chain.push(...dayFold(c, d, byDay.get(d)!));

  const todays = byDay.get(now) ?? [];
  const list = h("div", { class: "talk", role: "log", "aria-label": "和蓮寶的對話", onscroll: (e: Event) => {
    const el = e.currentTarget as HTMLElement;
    scrolled = el.scrollTop;
    stuck = el.scrollHeight - el.scrollTop - el.clientHeight < 40;
  } },
  ...chain,
  h("div", { class: "tToday" }, h("span", {}, `今天 · ${shortDate(now)} 週${WEEKDAYS[weekday(now) - 1]}`)),
  todays.length || c.engine.isRunning(c.thread) ? null : emptyDay(c, all.length === 0),
  ...messagesOf(c, todays, all),
  working(c),
  );
  return h("section", { class: "lotusPage" }, list, composer(c), h("p", { class: "aiNote" }, "AI 可能出錯，經文以原文為準"));
}

/**
 * A day with nothing said yet: 蓮寶 on its lotus and the one line. On a conversation never begun, a few things one
 * might say as well, each sent as it reads when chosen, so the first word need not be found alone; never again after.
 */
function emptyDay(c: ChatContext, never: boolean): HTMLElement {
  return h("div", { class: "talkEmpty" },
    h("img", { class: "talkLotus", src: "art/lotus-palms.png", alt: "", width: "396", height: "396", decoding: "async" }),
    h("p", {}, "想記下什麼、想問什麼，寫在下面就好。"),
    never ? h("div", { class: "choices starters" },
      // Sent as shown: on the simplified interface, in simplified.
      ...STARTERS.map((w) => h("button", { type: "button", class: "pill", onclick: () => void send(c, said(w)) }, w))) : null);
}

/** What a first word might be: one for the journal, one for the teaching, one for the calendar. */
const STARTERS = ["明天早上六點提醒我做早課", "念佛時妄念很多，怎麼辦？", "這個月的齋日是哪幾天？"];

/** 蓮寶's face beside what it says, as on the phone's page. */
const face = () => h("img", { class: "lotusFace", src: "art/lotus-bust.png", alt: "", width: "120", height: "120", decoding: "async" });

/** After the page is drawn: the list stays where the reader left it, or follows the newest words. */
export function afterChatDraw(): void {
  const el = document.querySelector<HTMLElement>(".talk");
  if (!el) return;
  el.scrollTop = stuck ? el.scrollHeight : scrolled;
}

function toggle(key: string): void {
  if (opened.has(key)) opened.delete(key);
  else opened.add(key);
  stuck = false;
  document.dispatchEvent(new Event("lotus:redraw"));
}

function dayFold(c: ChatContext, d: Day, messages: Message[]): HTMLElement[] {
  const key = `d:${isoOf(d)}`;
  const open = opened.has(key);
  const first = messages.find((m) => m.fromUser)?.text.replace(/\s+/g, " ").trim() ?? "";
  const line = h("button", { class: "tFold", "aria-expanded": String(open), onclick: () => toggle(key) },
    h("span", { class: "tWhen" }, `${shortDate(d)} 週${WEEKDAYS[weekday(d) - 1]}`), h("span", { class: "tGist" }, first || "…"));
  return open ? [line, h("div", { class: "dayOpen" }, ...messagesOf(c, messages, c.talk.messages(c.thread)))] : [line];
}

// The messages.

function messagesOf(c: ChatContext, shown: Message[], history: Message[]): HTMLElement[] {
  const out: HTMLElement[] = [];
  const newest = [...history].reverse().find((m) => !m.fromUser && !m.toolCallId);
  const lastUser = [...history].reverse().find((m) => m.fromUser);
  for (const m of shown) {
    if (m.toolCallId) continue;
    if (m.fromUser) {
      out.push(h("div", { class: "msg mine" }, h("p", { class: "pill" }, m.text)));
      continue;
    }
    const turn = turnOf(history, m);
    // A failure a retry replaced is not shown again.
    if (m.status === "Failed" && turn.some((x) => !x.fromUser && !x.toolCallId && x.createdAt > m.createdAt)) continue;
    const sources = turnSources(history, turn);
    const isNewest = newest?.id === m.id;
    if (m.text.trim() || m.status !== "Done") out.push(answer(c, m, sources, isNewest));
    const cards = m.calls.filter((s) => s.preview);
    if (cards.length) out.push(cardsOf(c, m, cards, history));
    for (const s of m.calls.filter((x) => x.call.name === tools.CHOICES)) {
      const o = outcomeOf(history, s.call.id);
      // Choices stand only while they are the last word: once the user says anything, they are gone.
      const offered = o && statusOf(o.text) === "done" && (!lastUser || lastUser.createdAt < m.createdAt) ? choices(c, s) : null;
      if (offered) out.push(offered);
    }
    if (endsTurn(history, m) && sources.length) {
      const cited = citedBy(history, turn, sources);
      if (cited.length) out.push(sourceList(c, m.id, cited));
    }
  }
  return out;
}

function turnOf(history: Message[], m: Message): Message[] {
  const at = history.indexOf(m);
  let start = at;
  while (start > 0 && !history[start].fromUser) start--;
  let end = at;
  while (end + 1 < history.length && !history[end + 1].fromUser) end++;
  return history.slice(start, end + 1);
}

/** The answer that ends its turn: the last of 蓮寶's own words before the user speaks again. */
function endsTurn(history: Message[], m: Message): boolean {
  const turn = turnOf(history, m);
  const last = [...turn].reverse().find((x) => !x.fromUser && !x.toolCallId);
  return last?.id === m.id;
}

type Source = { n: number; title: string; book: string; excerpt: string; url?: string; articleId?: string; paragraph?: number; verified: boolean };

function turnSources(history: Message[], turn: Message[]): Source[] {
  const out: Source[] = [];
  for (const m of turn) {
    if (!m.toolCallId) continue;
    try {
      const o = JSON.parse(m.text);
      for (const s of Array.isArray(o?.sources) ? o.sources : []) {
        if (Number.isInteger(s?.n)) {
          out.push({ n: s.n, title: String(s.title ?? ""), book: String(s.book ?? ""), excerpt: String(s.excerpt ?? ""), url: typeof s.url === "string" ? s.url : undefined,
            articleId: typeof s.articleId === "string" ? s.articleId : undefined, paragraph: Number.isInteger(s.paragraph) ? s.paragraph : undefined, verified: s.verified === true });
        }
      }
    } catch {
      // A reading tool's plain list carries no sources.
    }
  }
  return out;
}

/** The sources the turn's own words point at, one row to a passage. */
function citedBy(history: Message[], turn: Message[], sources: Source[]): Source[] {
  const words = turn.filter((m) => !m.fromUser && !m.toolCallId).map((m) => m.text).join("\n");
  const marks = new Set([...words.matchAll(/\[(\d{1,2})]/g)].map((x) => Number(x[1])));
  return sources.filter((s) => marks.has(s.n));
}

function sourceList(c: ChatContext, id: string, cited: Source[]): HTMLElement {
  const articles = new Set(cited.map((s) => `${s.book}|${s.title}`)).size;
  // A book's words are lettered as the reader chose for scripture; a web page's stay as the site wrote them.
  const L = letteringFor(c.changed);
  const t = (s: Source, x: string) => (s.url ? x : L.text(x));
  const d = h("details", { class: "sources", "data-for": id, ontoggle: (e: Event) => {
    if ((e.currentTarget as HTMLDetailsElement).open) sourcesOpen.add(id);
    else sourcesOpen.delete(id);
  } },
  h("summary", {}, `依 ${articles} 篇原文`),
  ...cited.map((s) => h("div", { class: "source", id: `src-${id}-${s.n}` },
    h("div", { class: "srcHead" }, h("span", { class: "num" }, String(s.n)), h("strong", {}, t(s, s.title || s.book)), s.title && s.book ? h("span", { class: "book" }, t(s, s.book)) : null),
    s.excerpt ? h("p", {}, t(s, s.excerpt)) : null,
    h("div", { class: "srcFoot" },
      s.url ? h("a", { href: s.url, target: "_blank", rel: "noopener noreferrer" }, "打開網頁") : null,
      s.articleId ? h("button", { class: "pill small", onclick: () => c.openPassage(s.articleId!, s.paragraph ?? null) }, "打開原文") : null,
      !s.url && !s.verified ? h("span", { class: "hint" }, "未能和原文逐字核對") : null))));
  if (sourcesOpen.has(id)) d.setAttribute("open", "");
  return d;
}

/** 蓮寶's words, its [n] marks drawn where they name a source of the turn and left out where they name none. */
function answer(c: ChatContext, m: Message, sources: Source[], newest: boolean): HTMLElement {
  const known = new Set(sources.map((s) => s.n));
  const body = h("div", { class: "bubble" }, ...prose(m.text, known, m.id));
  if (m.status === "Failed") body.append(h("p", { class: "trouble" }, failureWords(m.error)));
  if (m.status === "Stopped") body.append(h("p", { class: "hint" }, "已停止"));
  if (isCut(m)) body.append(h("p", { class: "hint" }, "這一則寫到長度上限，還沒說完"));
  const tools = newest ? h("div", { class: "answerTools" },
    m.text.trim() ? h("button", { class: "pill small", onclick: () => void copy(m.text) }, "複製") : null,
    m.text.trim() && "speechSynthesis" in window ? h("button", { class: "pill small", onclick: () => readAloud(m.text) }, speaking ? "停止朗讀" : "朗讀") : null,
    m.status !== "Done" && !c.engine.isRunning(c.thread) ? h("button", { class: "pill small", onclick: () => void c.engine.resume(c.thread) }, "重試") : null,
    isCut(m) && !c.engine.isRunning(c.thread) ? h("button", { class: "pill small", onclick: () => void c.engine.carryOn(c.thread) }, "接著寫") : null,
  ) : null;
  return h("div", { class: "msg lotus" }, h("div", { class: "lotusLine" }, face(), body), tools);
}

function failureWords(error: string | null): string {
  const [kind, ...rest] = (error ?? "").split(":");
  const said = rest.join(":").trim();
  if (said) return said;
  switch (kind) {
    case "Unauthorized": return "請重新登入。";
    case "RateLimited": return "提問太頻繁了，請稍候再試。";
    case "Unavailable": return "服務暫時不可用，請稍後再試。";
    case "Network": return "網絡連接失敗，請檢查網絡後重試。";
    default: return "回答出了點問題，請重試。";
  }
}

/** A line that begins a point of a list: "- ", "• ", or "1. " / "1、" / "1）". */
const BULLET = /^\s*[-*•・]\s+(.*)$/;
const NUMBERED = /^\s*(\d{1,2})[.、．)）]\s*(.+)$/;

/**
 * 蓮寶's words as paragraphs: a heading's marks taken off, **bold** kept, [n] drawn where it names a source, and the
 * points of a list set as a list (a blank line between two points does not end it).
 */
function prose(text: string, known: Set<number>, id: string): HTMLElement[] {
  const out: HTMLElement[] = [];
  let list: HTMLElement | null = null;
  for (const raw of text.replace(/\n{3,}/g, "\n\n").split(/\n/)) {
    if (!raw.trim()) continue;
    const bullet = raw.match(BULLET);
    const numbered = bullet ? null : raw.match(NUMBERED);
    if (bullet || numbered) {
      const tag = bullet ? "UL" : "OL";
      if (!list || list.tagName !== tag) {
        list = h(tag.toLowerCase(), numbered && numbered[1] !== "1" ? { start: numbered[1] } : {});
        out.push(list);
      }
      list.append(inline(h("li", {}), bullet ? bullet[1] : numbered![2], known, id));
      continue;
    }
    list = null;
    const heading = /^#{1,6}\s/.test(raw);
    out.push(inline(h("p", heading ? { class: "heading" } : {}), raw.replace(/^#{1,6}\s+/, ""), known, id));
  }
  return out;
}

function inline(el: HTMLElement, line: string, known: Set<number>, id: string): HTMLElement {
  for (const part of line.split(/(\*\*[^*]+\*\*|\[\d{1,2}])/)) {
    if (!part) continue;
    const bold = part.match(/^\*\*([^*]+)\*\*$/);
    const mark = part.match(/^\[(\d{1,2})]$/);
    if (bold) el.append(h("strong", {}, bold[1]));
    else if (mark) {
      const n = Number(mark[1]);
      // A mark naming no source is not drawn at all.
      if (known.has(n)) el.append(h("button", { class: "cite", "aria-label": `出處 ${n}`, onclick: () => openSource(id, n) }, String(n)));
    } else el.append(part);
  }
  return el;
}

function openSource(id: string, n: number): void {
  // The list stands under the answer that ends the turn, which may be a later one.
  const lists = [...document.querySelectorAll<HTMLDetailsElement>("details.sources")];
  const el = document.getElementById(`src-${id}-${n}`) ?? lists.map((d) => d.querySelector<HTMLElement>(`[id$="-${n}"]`)).find((x) => x) ?? null;
  const d = el?.closest("details") as HTMLDetailsElement | null;
  if (!el || !d) return;
  d.open = true;
  el.scrollIntoView({ block: "nearest", behavior: "smooth" });
  el.classList.add("lit");
  window.setTimeout(() => el.classList.remove("lit"), 1600);
}

async function copy(text: string): Promise<void> {
  try {
    await navigator.clipboard.writeText(text);
    say("複製好了");
  } catch {
    say("這個瀏覽器不讓複製");
  }
}

let speaking = false;

/** Read aloud with the computer's own voice; nothing is sent anywhere. */
function readAloud(text: string): void {
  const voice = window.speechSynthesis;
  if (speaking) {
    voice.cancel();
    speaking = false;
    document.dispatchEvent(new Event("lotus:redraw"));
    return;
  }
  const u = new SpeechSynthesisUtterance(text.replace(/\[\d{1,2}]/g, "").replace(/\*\*/g, "").replace(/^\s*(?:[-*•・]|#{1,6})\s+/gm, ""));
  u.lang = HANS ? "zh-CN" : "zh-TW";
  const zh = voice.getVoices().find((v) => v.lang.startsWith("zh"));
  if (zh) u.voice = zh;
  else if (voice.getVoices().length) {
    say("這台電腦沒有中文的聲音，念不出來");
    return;
  }
  u.onend = u.onerror = () => { speaking = false; document.dispatchEvent(new Event("lotus:redraw")); };
  speaking = true;
  voice.speak(u);
  document.dispatchEvent(new Event("lotus:redraw"));
}

// While 蓮寶 is at work.

function working(c: ChatContext): HTMLElement | null {
  if (!c.engine.isRunning(c.thread)) return null;
  const history = c.talk.messages(c.thread);
  const busy = history.flatMap((m) => m.calls).filter((s) => c.engine.busy.has(s.call.id));
  const live = [...c.engine.live.values()].pop();
  if (live) return h("div", { class: "msg lotus" }, h("div", { class: "lotusLine" }, face(), h("div", { class: "bubble" }, ...prose(live, new Set(), "live"))));
  const doing = busy.length ? lookupWords(busy[0]) : afterLookup(history);
  return h("div", { class: "msg lotus" }, h("div", { class: "lotusLine" }, face(),
    h("p", { class: "thinking", role: "status" }, h("span", { class: "ink", "aria-hidden": "true" }, h("i", {}), h("i", {}), h("i", {})), doing)));
}

function lookupWords(s: StoredCall): string {
  if (s.call.name === tools.ASK) {
    try {
      return JSON.parse(s.call.arguments).source === "daan" ? "正在查閱文庫…" : "正在查閱文鈔…";
    } catch {
      return "正在查閱…";
    }
  }
  if (s.call.name === tools.READ_PASSAGE) return "正在讀原文…";
  return s.preview ? "正在處理…" : "蓮寶在看手帳…";
}

/** What an answer being begun after a lookup reads. */
function afterLookup(history: Message[]): string {
  const last = [...history].reverse().find((m) => !m.fromUser && !m.toolCallId);
  const asked = history.map((m) => m.fromUser).lastIndexOf(true);
  if (!last || history.indexOf(last) < asked) return "蓮寶在想…";
  const names = last.calls.map((s) => s.call.name);
  if (names.includes(tools.ASK) || names.includes(tools.READ_PASSAGE)) return "蓮寶在讀找到的段落…";
  if (names.some((n) => [tools.QUERY, tools.AGENDA, tools.LUNAR].includes(n))) return "蓮寶在看手帳裡查到的…";
  return "蓮寶在想…";
}

// Cards.

function typeName(type: string | null | undefined): string {
  switch (type) {
    case tools.MEMORY: return "「關於我」";
    case "todo": return "待辦";
    case "event": return "日程";
    case "diary": return "日記";
    case "note": return "筆記";
    default: return "記錄";
  }
}

function whenOf(p: Preview): string {
  if (p.type === tools.MEMORY) return "";
  if (p.undated) return "不定日子";
  if (!p.date) return "";
  const d = dayOf(p.date);
  let s = `${shortDate(d)} 週${WEEKDAYS[weekday(d) - 1]}`;
  if (p.endDate) s += ` – ${shortDate(dayOf(p.endDate))}`;
  if (p.time !== null && p.time !== undefined) s += ` ${hhmm(p.time)}${p.endTime !== null && p.endTime !== undefined ? `–${hhmm(p.endTime)}` : ""}`;
  return s;
}

function detailsOf(p: Preview, j: Journal): string[] {
  const out: string[] = [];
  const when = whenOf(p);
  if (when) out.push(when);
  if (p.repeat && p.repeat !== "None") out.push((REPEATS.find(([r]) => r === p.repeat)?.[1] ?? "重複") + (p.repeatUntil ? `，到${shortDate(dayOf(p.repeatUntil))}為止` : ""));
  if (p.remindBefore !== null && p.remindBefore !== undefined) out.push(`${remindLabel(p.remindBefore)}提醒`);
  if (p.category) out.push(j.categories.get(p.category)?.name ?? "");
  if (p.tags?.length) out.push(p.tags.map((t) => `#${t}`).join(" "));
  return out.filter((x) => x);
}

function headOf(p: Preview): string {
  const t = typeName(p.type);
  switch (p.action) {
    case "Create": return p.type === tools.MEMORY ? "記到「關於我」" : `新增${t}`;
    case "Update": return `修改${t}`;
    case "Delete": return `刪除${t}`;
    case "MarkDone": return `標記${t}完成`;
    case "MarkUndone": return `標記${t}未完成`;
    default: return t;
  }
}

function cardsOf(c: ChatContext, m: Message, cards: StoredCall[], history: Message[]): HTMLElement {
  const open = cards.filter((s) => !outcomeOf(history, s.call.id));
  const running = c.engine.isRunning(c.thread);
  return h("div", { class: "cards" },
    ...cards.map((s) => card(c, s, outcomeOf(history, s.call.id), running)),
    open.length > 1 && !running ? h("button", { class: "pill strong all", onclick: () => void c.engine.acceptAll(c.thread) }, `全部確認（${open.length} 項）`) : null);
}

function card(c: ChatContext, s: StoredCall, outcome: Message | undefined, running: boolean): HTMLElement {
  const p = s.preview!;
  const title = p.title?.trim() || p.body?.trim() || "";
  const lines: (HTMLElement | null)[] = [
    h("div", { class: "cardHead" }, headOf(p)),
    title ? h("strong", { class: "cardTitle" }, title) : null,
    ...detailsOf(p, c.journal).map((x) => h("p", {}, x)),
  ];
  if (p.action === "Update" && p.before) {
    const was = [p.before.title, ...detailsOf(p.before, c.journal)].filter((x) => x).join(" · ");
    lines.push(h("p", { class: "hint" }, `原為：${was}`));
  }
  if (p.action === "Update" && p.from) lines.push(h("p", { class: "hint" }, `從${shortDate(dayOf(p.from))}起這樣改，之前的不變`));
  if (p.action === "Delete") {
    if (p.only) lines.push(h("p", { class: "hint" }, `只跳過${shortDate(dayOf(p.only))}這一次，其餘照舊`));
    else if (p.from) lines.push(h("p", { class: "hint" }, `刪除${shortDate(dayOf(p.from))}起的日子，之前的保留`));
    else if (p.repeat && p.repeat !== "None") lines.push(h("p", { class: "hint" }, "這是重複的安排，會刪除全部日子"));
  }
  if (p.similar?.length) lines.push(h("p", { class: "hint" }, `那天已有：${p.similar.join("、")}。確認前請看看是否重複。`));
  if (p.aiReadable === false) lines.push(h("p", { class: "hint" }, "這篇預設不讓蓮寶讀取，可以在手帳中改"));
  let foot: HTMLElement;
  if (!outcome) {
    const working = c.engine.busy.has(s.call.id);
    foot = working ? h("p", { class: "hint" }, "正在處理…") : h("div", { class: "answers" },
      h("button", { class: "pill", disabled: running, onclick: () => void c.engine.respond(c.thread, s.call.id, false) }, "不要"),
      h("button", { class: "pill strong", disabled: running, onclick: () => void c.engine.respond(c.thread, s.call.id, true) }, p.action === "Delete" ? "確認刪除" : "確認"));
  } else {
    const status = statusOf(outcome.text);
    let reason = "";
    try {
      reason = String(JSON.parse(outcome.text).reason ?? "");
    } catch {
      // No reason given.
    }
    const word = status === "done"
      ? p.action === "Create" ? "已記下" : p.action === "Update" ? "已修改" : p.action === "Delete" ? "已刪除" : "已標記"
      : status === "declined" ? "已取消，沒有改動" : reason ? `沒有完成：${reason}` : "沒有完成";
    const day = status === "done" && p.type !== tools.MEMORY && p.action !== "Delete" ? dayToOpen(p, outcome.text) : null;
    foot = h("div", { class: "answers" }, h("span", { class: "hint" }, word),
      day !== null ? h("button", { class: "pill small", onclick: () => c.openDay(day) }, "在手帳中查看") : null);
  }
  return h("div", { class: "card" }, ...lines, foot);
}

function dayToOpen(p: Preview, outcome: string): Day | null {
  if (p.undated) return null;
  try {
    const date = JSON.parse(outcome).date;
    if (typeof date === "string" && /^\d{4}-\d{2}-\d{2}$/.test(date)) return dayOf(date);
  } catch {
    // Then the card's own day.
  }
  return p.date ? dayOf(p.date) : null;
}

function choices(c: ChatContext, s: StoredCall): HTMLElement | null {
  const got = tools.choicesOf(s.call.arguments);
  if (!got) return null;
  const running = c.engine.isRunning(c.thread);
  return h("div", { class: "choices" },
    ...got.options.map((o) => h("button", { class: "pill", disabled: running, onclick: () => void send(c, o) }, o)));
}

// The box.

async function send(c: ChatContext, text: string): Promise<void> {
  const t = text.trim();
  if (!t) return;
  stuck = true;
  // The conversation is begun with its first word, as on the phone.
  if (!c.thread) c.thread = await c.engine.mainThread();
  await c.engine.send(c.thread, t);
}

function composer(c: ChatContext): HTMLElement {
  const running = c.engine.isRunning(c.thread);
  const box = h("textarea", { class: "box", "data-keep": "talk", rows: "1", placeholder: "說點什麼…", "aria-label": "說點什麼…", maxlength: "4000",
    oninput: () => { fit(); sync(); },
    onkeydown: (e: Event) => {
      const k = e as KeyboardEvent;
      if (k.key === "Enter" && !k.shiftKey && !k.isComposing && k.keyCode !== 229) {
        k.preventDefault();
        go();
      }
    } }) as HTMLTextAreaElement;
  // As tall as its words, up to 200px; only then does it scroll.
  const fit = () => {
    box.style.height = "auto";
    box.style.height = `${Math.min(box.scrollHeight + 2, 200)}px`;
    box.style.overflowY = box.scrollHeight > 200 ? "auto" : "hidden";
  };
  const button = h("button", { class: "icon send", type: "button", onclick: () => (c.engine.isRunning(c.thread) ? c.engine.stop(c.thread) : go()) }) as HTMLButtonElement;
  const sync = () => {
    const stop = c.engine.isRunning(c.thread);
    button.textContent = stop ? "■" : "↑";
    button.setAttribute("aria-label", stop ? "停止" : "送出");
    button.disabled = !stop && !box.value.trim();
  };
  const go = () => {
    if (c.engine.isRunning(c.thread)) return;
    const t = box.value;
    if (!t.trim()) return;
    box.value = "";
    fit();
    sync();
    void send(c, t);
  };
  if (handed) {
    box.value = handed;
    handed = "";
    requestAnimationFrame(() => {
      box.focus();
      box.setSelectionRange(box.value.length, box.value.length);
    });
  }
  sync();
  requestAnimationFrame(fit);
  return h("div", { class: "composer" + (running ? " busy" : "") },
    h("button", { class: "pill small", type: "button", onclick: () => aboutMe(c) }, "關於我"),
    box, button);
}

// 關於我: what 蓮寶 keeps in mind, every one the user's to read, change and delete.

function aboutMe(c: ChatContext): void {
  const list = h("div", { class: "memories" });
  const add = h("input", { type: "text", "aria-label": "加一件事", placeholder: "加一件事，例如「早上六點做早課」", maxlength: "200" }) as HTMLInputElement;
  const draw = () => {
    const mems = [...c.talk.memories].reverse();
    list.replaceChildren(...(mems.length ? mems.map((m) => {
      const text = h("input", { type: "text", value: m.text, "aria-label": "這件事", maxlength: "200" }) as HTMLInputElement;
      return h("div", { class: "memory" }, text,
        h("button", { class: "pill small", onclick: () => {
          const t = text.value.trim();
          if (!t || t === m.text) return;
          void c.write([{ table: "memory", key: m.id, row: memoryRow(m.id, t, "user", m.createdAt, Date.now(), m.threadId, m.kind) }], "改好了");
        } }, "保存"),
        h("button", { class: "icon small", "aria-label": `刪除「${m.text}」`, onclick: async () => {
          if (!(await ask(`從「關於我」刪除「${m.text}」？`, "刪除"))) return;
          void c.write([{ table: "memory", key: m.id, row: null }], "刪了");
        } }, "✕"));
    }) : [h("p", { class: "hint" }, "還沒有。蓮寶在手機上會從你說的話裡記下；這裡也可以自己寫。")]));
  };
  draw();
  const dialog = h("dialog", { class: "detail about", "aria-label": "關於我", onclose: () => dialog.remove() },
    h("div", { class: "editHead" },
      h("button", { class: "icon close-left", "aria-label": "關閉", onclick: () => dialog.close() }, "✕"),
      h("strong", {}, "關於我")),
    h("p", { class: "hint" }, "蓮寶回答時記得的事。每一件都可以改、可以刪。"),
    h("form", { class: "addMemory", onsubmit: (e: Event) => {
      e.preventDefault();
      const t = add.value.trim();
      if (!t) return;
      add.value = "";
      const id = crypto.randomUUID();
      const now = Date.now();
      void c.write([{ table: "memory", key: id, row: memoryRow(id, t, "user", now, now) }], "記下了");
    } }, add, h("button", { class: "pill", type: "submit" }, "加上")),
    list) as HTMLDialogElement;
  document.body.append(dialog);
  dialog.showModal();
  // Drawn again from the rows as they stand after each change (the page keeps [c] current).
  const again = () => { if (dialog.open) draw(); };
  document.addEventListener("lotus:memories", again);
  dialog.addEventListener("close", () => document.removeEventListener("lotus:memories", again));
}
