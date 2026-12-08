// 蓮寶's conversation on the web, as the app's AssistantEngine runs it: the model answers through the project's
// service (`/v1/lotus/chat/completions`, the instructions put together there from what is true now, the account's
// credits counted as the app's are), may call the tools in tools.ts for a few rounds, and sees their outcomes. A
// reading tool runs at once; a change stops the loop with a card, and nothing is written until the user says yes.
// Greetings go to the service's small model, free; a plain sentence (明天三點看醫生) is carded here with no model.
//
// Every step is kept in the vault's rows as it happens, so the phone shows the same conversation; leaving the page
// loses at most the words still streaming.

import { HANS } from "./hans.ts";
import type { Library } from "./books.ts";
import { type Day, holyDayOn, isoOf, lunarDayName, lunarMonthName, lunarOf, today, weekday } from "./days.ts";
import type { Journal } from "./journal.ts";
import { AHEAD, minutesAhead, parse } from "./quick.ts";
import { type Change, messageRow, settingChange, threadRow } from "./rows.ts";
import type { Service, Session } from "./service.ts";
import {
  type Message, type StoredCall, type Talk, type ToolCall, LOTUS, MAIN_THREAD, MESSAGE_CUT, answered, isCut,
  openCalls, statusOf,
} from "./talk.ts";
import * as tools from "./tools.ts";
import type { BookAnswer } from "./tools.ts";

/**
 * Which tools the app has, as the service's words name them (the app's `Prompt.VERSION`).
 * 4 for 初一十五 as one repeat; count_recitation (3) the web has not, and the service's words
 * already answer the web on the 功課's counts before they look at this.
 */
export const PROMPT_VERSION = 4;

/** Model rounds per user message, cards and retries included, kept under the service's MAX_ROUNDS. */
export const MAX_ROUNDS = 6;

/** What the small model says when a greeting needs the full 蓮寶 (the app's `Prompt.HAND_ON`). */
const HAND_ON = "〔轉〕";
const KEPT = "記好了。";
const NOT_KEPT = "好，不記。";

export const WINDOW_TURNS = 24;
export const WINDOW_CHARS = 24_000;
const OLD_RESULT_CHARS = 400;
/** An earlier question's or answer's own words, cut past this: a long paste must not eat the day. */
const OLD_TEXT_CHARS = 1_200;
/** Lines of the user's own earlier words the brief carries once their turns fall out. */
export const EARLIER_LINES = 8;
const EARLIER_CHARS = 80;
const EARLIER_ALL = 600;
const MAX_IN_PROMPT = 20;
const MAX_PROMPT_CHARS = 2_000;

/** The model's own word for an answer it had to stop at its length ceiling. */
const LENGTH = "length";

const WEEKDAYS = ["週一", "週二", "週三", "週四", "週五", "週六", "週日"];
const DEFAULT_MODEL = "deepseek-ai/DeepSeek-V3";

// What is true now (the app's Prompt.brief).

export type Brief = {
  v: number;
  task: "answer" | "small_talk";
  today: string;
  weekday: string;
  lunar: string;
  clock: string;
  zone: string;
  categories: string[];
  tags: string[];
  about: string[];
  scripture: { id: string; source: string }[];
  length: "short" | "usual" | "long";
  points: boolean;
  simplified: boolean;
  closing: boolean;
  /** The user's own words from earlier in this talk that no longer fit in the messages sent. */
  earlier: string[];
  /** Writing on from where a cut answer stopped: the service's words then say to go on, not to start again. */
  resume: boolean;
  /** Asked from the web: the service's words then speak of what the web has (no 下載經書, no recordings, no web search). */
  web: true;
};

export function briefOf(j: Journal, talk: Talk, latest: string, now = new Date()): Brief {
  const day = today(now);
  const l = lunarOf(day);
  const holy = holyDayOn(day);
  const length = j.settings.get("assistant.answerLength");
  return {
    v: PROMPT_VERSION,
    task: "answer",
    today: isoOf(day),
    weekday: WEEKDAYS[weekday(day) - 1],
    lunar: l ? `農曆${lunarMonthName(l)}${lunarDayName(l)}${holy ? `（${holy.name}）` : ""}` : "",
    clock: `${String(now.getHours()).padStart(2, "0")}:${String(now.getMinutes()).padStart(2, "0")}`,
    zone: Intl.DateTimeFormat().resolvedOptions().timeZone ?? "",
    categories: [...j.categories.values()].sort((a, b) => a.sortOrder - b.sortOrder).map((c) => c.name),
    tags: popularTags(j),
    about: aboutFor(talk, latest),
    scripture: tools.BOOKS,
    length: length === "Short" ? "short" : length === "Long" ? "long" : "usual",
    points: j.settings.get("assistant.answerPoints") === true,
    // 蓮寶 answers in simplified to a simplified interface, as the app tells it (src/hans.ts).
    simplified: HANS,
    closing: false,
    earlier: [],
    resume: false,
    web: true,
  };
}

/** The tags used most, as the app's `Agenda.popularTags`. */
function popularTags(j: Journal, limit = 20): string[] {
  const n = new Map<string, number>();
  for (const o of j.rows) if (o.table === "record_tag" && o.row) n.set(String((o.row as any).tag), (n.get(String((o.row as any).tag)) ?? 0) + 1);
  return [...n.entries()].sort((a, b) => b[1] - a[1] || (a[0] < b[0] ? -1 : 1)).slice(0, limit).map(([t]) => t);
}

// 關於我 for a question (the app's AboutMe.forPrompt and MemoryRank).

export function tokensOf(text: string): Set<string> {
  const out = new Set<string>();
  let word = "";
  let han: string[] = [];
  const endWord = () => { if (word) out.add(word.toLowerCase()); word = ""; };
  const endHan = () => {
    if (han.length === 1) out.add(han[0]);
    for (let i = 0; i < han.length - 1; i++) out.add(han[i] + han[i + 1]);
    han = [];
  };
  for (const ch of text) {
    if (/\p{Script=Han}/u.test(ch)) { endWord(); han.push(ch); }
    else if (/[\p{L}\p{N}]/u.test(ch)) { endHan(); word += ch; }
    else { endWord(); endHan(); }
  }
  endWord();
  endHan();
  return out;
}

export function aboutFor(talk: Talk, context: string): string[] {
  const all = talk.memories;
  const tokens = new Map(all.map((m) => [m.id, tokensOf(m.text)]));
  const df = new Map<string, number>();
  for (const t of tokens.values()) for (const w of t) df.set(w, (df.get(w) ?? 0) + 1);
  const asked = tokensOf(context);
  const score = (id: string) => [...tokens.get(id)!].filter((w) => asked.has(w)).reduce((s, w) => s + Math.log(1 + all.length / df.get(w)!), 0);
  const ranked = [...all].sort((a, b) =>
    Number(b.kind === "instruction") - Number(a.kind === "instruction") || score(b.id) - score(a.id) || b.updatedAt - a.updatedAt);
  let used = 0;
  const out: string[] = [];
  for (const m of ranked.slice(0, MAX_IN_PROMPT)) {
    used += m.text.length + 3;
    if (used > MAX_PROMPT_CHARS) break;
    out.push(m.text);
  }
  return out;
}

// Small talk and the plain sentence carded here (the app's OnPhone).

const NOT_SMALL_TALK = new RegExp(
  "[？?]|嗎|吗|呢|什麼|什么|怎|為何|为何|如何|哪|幾|几|誰|谁|請|请|幫|帮|要|想|能|可以" +
    "|今|明|昨|後天|后天|週|周|星期|禮拜|礼拜|月|號|号|點|点|時|时|早課|晚課|早课|晚课" +
    "|提醒|記|记|待辦|待办|日程|日記|日记|筆記|笔记|手帳|手帐|安排|改|刪|删|取消|完成" +
    "|念|聲|声|經|经|法|書|书|讀|读|查|找|搜|問|问|看",
);

// How the user is: a feeling, the body, home, something hard. These lines are what 蓮寶 is there
// for, so they go to 蓮寶 itself, never to the small model (the app's OnPhone.FEELING).
const FEELING = new RegExp(
  "累|煩|烦|亂|乱|怕|慌|悶|闷|哭|痛|病|委屈|壓力|压力|焦慮|焦虑|難過|难过|傷心|伤心|難受|难受|痛苦" +
    "|孤單|孤单|孤獨|孤独|生氣|生气|後悔|后悔|自責|自责|迷茫|空虛|空虚|失眠|睡不|吃不下|撐不|撑不" +
    "|受不了|放不下|想不開|想不开|不想活|沒意思|没意思|沒勁|没劲|不舒服|想家|吵架|離婚|离婚",
);

export function isSmallTalk(text: string): boolean {
  const t = text.trim();
  return t.length > 0 && t.length <= 16 && !t.includes("\n") && !/\d/.test(t) &&
    !NOT_SMALL_TALK.test(t) && !FEELING.test(t);
}

const ASKED = /^(請|请)?(提醒我|幫我記|帮我记|記一下|记一下|記得|记得|別忘了|别忘了|記下|记下)[：:，, ]?/;
const NOT_ONE_THING = new RegExp(
  "[？?，,；;、]|嗎|吗|呢|什麼|什么|怎麼|怎么|為什麼|为什么|如何|哪|幾|几|誰|谁|是不是|有沒有|有没有|可不可以|能不能" +
    "|和|跟|還有|还有|然後|然后|以及|再" +
    "|每|天天|週週|周周|初一十五|到.{0,4}為止|到.{0,4}为止|直到" +
    "|改|取消|刪|删|延後|延后|提前|不用|不要|別|别了|完成|做完|已經|已经" +
    "|查|找|搜|問|问|看看|告訴|告诉",
);

/** The one thing a plain sentence says, made into the call 蓮寶 would make; null when it is not that plain. */
export function onPhone(text: string, day: Day): ToolCall | null {
  let line = text.trim().replace(/[。.！!]+$/, "");
  if (!line || line.length > 30 || line.includes("\n")) return null;
  let before: number | null = null;
  const ahead = line.match(AHEAD);
  if (ahead && ahead.index !== undefined) {
    line = line.slice(0, ahead.index);
    before = minutesAhead(ahead);
  }
  const asked = line.match(ASKED);
  const rest = asked ? line.slice(asked[0].length) : line;
  if (NOT_ONE_THING.test(rest)) return null;
  const g = parse(rest, day);
  if (g.date === null || g.date < day) return null;
  if (g.time === null && g.endDate === null && !asked) return null;
  if (g.kind !== "event" && g.kind !== "todo") return null;
  const title = g.title.trim();
  if (title.length < 2 || title === rest) return null;
  if (before !== null && g.time === null) return null;
  const hhmm = (m: number) => `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;
  const args: { [k: string]: unknown } = { type: g.kind, title, date: isoOf(g.date) };
  if (g.time !== null) args.time = hhmm(g.time);
  if (g.endTime !== null) args.end_time = hhmm(g.endTime);
  if (g.endDate !== null) args.end_date = isoOf(g.endDate);
  if (before !== null) args.remind_before_minutes = before;
  return { id: `phone-${crypto.randomUUID()}`, name: tools.CREATE, arguments: JSON.stringify(args) };
}

// The conversation as the model sees it (the app's window() and toLlm()).

/**
 * What the model is sent of a long talk, as the app's `AssistantEngine.window()`: `sent`, and
 * `earlier`, the user's own words from the turns that no longer fit (the brief carries them).
 * Earlier turns are shortened first and only then fitted, so a long result of three days ago
 * does not push a whole question of today out.
 */
export type Window = { sent: Message[]; earlier: string[] };

export function windowOf(history: Message[]): Window {
  const starts = history.flatMap((m, i) => (m.fromUser ? [i] : []));
  if (!starts.length) return { sent: history, earlier: [] };
  const current = starts[starts.length - 1];
  const short = history.map((m, i) => (i < current ? shorter(m) : m));
  let first = starts.slice(-WINDOW_TURNS)[0];
  const size = (from: number) => short.slice(from).reduce((s, m) => s + m.text.length + (m.toolCalls?.length ?? 0), 0);
  for (const s of starts.filter((x) => x >= first && x < current)) {
    if (size(first) <= WINDOW_CHARS) break;
    first = starts.find((x) => x > s)!;
  }
  return { sent: short.slice(first), earlier: earlierWords(history.slice(0, first)) };
}

/** An earlier message as the model needs it: the gist of a long result, the first part of long words. */
function shorter(m: Message): Message {
  if (m.toolCallId) return m.text.length > OLD_RESULT_CHARS ? { ...m, text: shortened(m.text) } : m;
  return m.text.length > OLD_TEXT_CHARS ? { ...m, text: `${clip(m.text, OLD_TEXT_CHARS)}……` } : m;
}

/** The last few things the user said in the turns that fell out, each a line of their own words. */
function earlierWords(dropped: Message[]): string[] {
  const lines: string[] = [];
  let chars = 0;
  for (let i = dropped.length - 1; i >= 0; i -= 1) {
    const m = dropped[i];
    if (!m.fromUser || !m.text.trim()) continue;
    if (lines.length >= EARLIER_LINES) break;
    const line = clip(m.text.trim().replace(/\n/g, " "), EARLIER_CHARS);
    if (chars + line.length > EARLIER_ALL) break;
    lines.unshift(line);
    chars += line.length;
  }
  return lines;
}

/** Cut to [limit] UTF-16 units, never through a character (the app's `core/Clip`). */
function clip(text: string, limit: number): string {
  if (text.length <= limit) return text;
  const end = limit > 0 && text.charCodeAt(limit - 1) >= 0xd800 && text.charCodeAt(limit - 1) <= 0xdbff ? limit - 1 : limit;
  return text.slice(0, end);
}

function shortened(result: string): string {
  try {
    const o = JSON.parse(result);
    if (o && typeof o.answer === "string") {
      const titles = (Array.isArray(o.sources) ? o.sources : []).map((s: any) => s?.title).filter((t: unknown) => typeof t === "string");
      return JSON.stringify({ ...(o.source ? { source: o.source } : {}), answer: o.answer.slice(0, OLD_RESULT_CHARS - 100) + "……", sources: titles.join("、") });
    }
  } catch {
    // Not a scripture answer.
  }
  return "（較早的結果，已省略；要用到時請再查一次）";
}

type Llm = { role: string; content: string | null; tool_calls?: object[]; tool_call_id?: string };

/** Each day's first question by id, the newest day's left out: that one is simply now. */
function datesOf(history: Message[]): Map<string, string> {
  const firsts = new Map<string, string>();
  for (const m of history) {
    if (!m.fromUser) continue;
    const day = isoOf(today(new Date(m.createdAt)));
    if (!firsts.has(day)) firsts.set(day, m.id);
  }
  const days = [...firsts.keys()].sort();
  const out = new Map<string, string>();
  for (const day of days.slice(0, -1)) out.set(firsts.get(day)!, day);
  return out;
}

/**
 * The talk as the model sees it. A conversation goes on day after day, so the first question of
 * every day before the newest one carries its date: without it the talk reads as one long today
 * (the app's `toLlm`).
 */
export function toLlm(history: Message[]): Llm[] {
  const out: Llm[] = [];
  const dates = datesOf(history);
  for (const m of history) {
    if (m.fromUser) out.push({ role: "user", content: dates.has(m.id) ? `（${dates.get(m.id)}）\n\n${m.text}` : m.text });
    else if (m.toolCallId) out.push({ role: "tool", tool_call_id: m.toolCallId, content: m.text });
    else if (m.calls.length) {
      out.push({ role: "assistant", content: m.text || null,
        tool_calls: m.calls.map((s) => ({ id: s.call.id, type: "function", function: { name: s.call.name, arguments: s.call.arguments } })) });
    } else if (m.status !== "Failed" && m.text.trim()) out.push({ role: "assistant", content: m.text });
  }
  return out;
}

// Talking to the service.

/** Why an answer did not come, kept in its `error` as the app keeps it: the kind, then the service's own words. */
export class AskFailure extends Error {
  readonly kind: "Unauthorized" | "RateLimited" | "Unavailable" | "Network" | "Protocol";

  constructor(kind: AskFailure["kind"], message = "") {
    super(message);
    this.kind = kind;
  }

  get stored(): string {
    return this.kind + (this.message ? `:${this.message}` : "");
  }
}

async function failureOf(r: Response): Promise<AskFailure> {
  const text = await r.text().catch(() => "");
  let message = "";
  try {
    const o = JSON.parse(text);
    message = o?.reply ?? o?.error?.message ?? o?.message ?? "";
  } catch {
    if (text && text.length < 200 && !text.trimStart().startsWith("<")) message = text;
  }
  const kind = r.status === 401 || r.status === 403 ? "Unauthorized" : r.status === 429 ? "RateLimited" : r.status >= 500 ? "Unavailable" : "Protocol";
  return new AskFailure(kind, String(message));
}

/** Server-Sent Events, each event's name and its joined data lines. */
async function* sse(r: Response): AsyncGenerator<{ event: string; data: string }> {
  const reader = r.body!.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  let event = "message";
  let data: string[] = [];
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += value;
    let at: number;
    while ((at = buffer.indexOf("\n")) >= 0) {
      const line = buffer.slice(0, at).replace(/\r$/, "");
      buffer = buffer.slice(at + 1);
      if (line === "") {
        if (data.length) yield { event, data: data.join("\n") };
        event = "message";
        data = [];
      } else if (line.startsWith(":")) continue;
      else if (line.startsWith("event:")) event = line.slice(6).trim();
      else if (line.startsWith("data:")) data.push(line.slice(5).replace(/^ /, ""));
    }
  }
  if (data.length) yield { event, data: data.join("\n") };
}

/** Newline-delimited JSON, one object a line. */
async function* ndjson(r: Response): AsyncGenerator<any> {
  const reader = r.body!.pipeThrough(new TextDecoderStream()).getReader();
  let buffer = "";
  for (;;) {
    const { value, done } = await reader.read();
    if (done) break;
    buffer += value;
    let at: number;
    while ((at = buffer.indexOf("\n")) >= 0) {
      const line = buffer.slice(0, at).trim();
      buffer = buffer.slice(at + 1);
      if (line) try { yield JSON.parse(line); } catch { /* a broken line is passed over */ }
    }
  }
  if (buffer.trim()) try { yield JSON.parse(buffer); } catch { /* as above */ }
}

export type Reply = { text: string; calls: ToolCall[]; /** The model stopped at its length ceiling. */ cut: boolean };

export class Model {
  private readonly service: Service;
  private readonly session: () => Promise<Session | null>;

  constructor(service: Service, session: () => Promise<Session | null>) {
    this.service = service;
    this.session = session;
  }

  private async post(path: string, body: unknown, extra: Record<string, string>, signal: AbortSignal): Promise<Response> {
    const as = await this.session();
    if (!as) throw new AskFailure("Unauthorized", "請重新登入");
    const headers: Record<string, string> = { "content-type": "application/json", authorization: `Bearer ${as.install}`, ...extra };
    if (as.account) headers["x-lotus-account"] = as.account;
    let r: Response;
    try {
      r = await fetch(this.service.base + path, { method: "POST", headers, body: JSON.stringify(body), cache: "no-store", signal });
    } catch (e) {
      if (signal.aborted) throw e;
      throw new AskFailure("Network");
    }
    if (!r.ok || !r.body) throw await failureOf(r);
    return r;
  }

  /** One round with 蓮寶: the words as they come to [onText], then the whole reply. */
  async chat(messages: Llm[], specs: tools.Spec[], brief: Brief, turn: string | null, onText: (delta: string) => void, signal: AbortSignal): Promise<Reply> {
    const body: { [k: string]: unknown } = { model: DEFAULT_MODEL, stream: true, temperature: 0.3, messages, lotus: brief };
    if (specs.length) body.tools = specs.map((t) => ({ type: "function", function: { name: t.name, description: t.description, parameters: t.parameters } }));
    const extra: Record<string, string> = { accept: "text/event-stream" };
    if (turn) extra["x-lotus-turn"] = turn;
    const r = await this.post("/lotus/chat/completions", body, extra, signal);
    let text = "";
    let stop = "";
    const parts = new Map<number, { id: string; name: string; args: string }>();
    for await (const { data } of sse(r)) {
      if (data.trim() === "[DONE]") continue;
      let o: any;
      try {
        o = JSON.parse(data);
      } catch {
        throw new AskFailure("Protocol", "Malformed stream event");
      }
      if (o?.error) throw new AskFailure("Unavailable", String(o.error.message ?? ""));
      const choice = o?.choices?.[0];
      if (typeof choice?.finish_reason === "string" && choice.finish_reason) stop = choice.finish_reason;
      const delta = choice?.delta;
      if (!delta) continue;
      if (typeof delta.content === "string" && delta.content) {
        text += delta.content;
        onText(delta.content);
      }
      for (const c of Array.isArray(delta.tool_calls) ? delta.tool_calls : []) {
        const i = Number.isInteger(c?.index) ? c.index : 0;
        const p = parts.get(i) ?? { id: "", name: "", args: "" };
        if (c?.id) p.id = c.id;
        if (c?.function?.name) p.name = c.function.name;
        if (typeof c?.function?.arguments === "string") p.args += c.function.arguments;
        parts.set(i, p);
      }
    }
    const calls = [...parts.entries()].sort((a, b) => a[0] - b[0]).filter(([, p]) => p.name)
      .map(([i, p]) => ({ id: p.id || `call_${i}`, name: p.name, arguments: p.args.trim() || "{}" }));
    return { text, calls, cut: stop === LENGTH };
  }

  /** A question to one of the books through the service, as the app's WenchaoAskClient and FoyueAskClient ask it. */
  async ask(source: string, question: string, signal: AbortSignal): Promise<BookAnswer> {
    const out: BookAnswer = { answer: "", sources: [], faithful: null };
    if (source === "wenchao") {
      const r = await this.post("/ask/wenchao", { messages: [{ role: "user", content: question }] }, {}, signal);
      for await (const o of ndjson(r)) {
        if (o?.type === "meta") {
          out.sources = (Array.isArray(o.passages) ? o.passages : []).filter((p: any) => Number.isInteger(p?.n))
            .map((p: any) => ({ n: p.n, ref: String(p.aid ?? ""), title: String(p.title ?? ""), book: String(p.volName ?? ""), excerpt: String(p.text ?? "") }));
        } else if (o?.type === "delta" && typeof o.text === "string") out.answer += o.text;
        else if (o?.type === "done" && typeof o.verify?.faithful === "boolean") out.faithful = o.verify.faithful;
      }
      return out;
    }
    const r = await this.post("/ask/daan", { q: question.slice(0, 300), history: [] }, { accept: "text/event-stream" }, signal);
    for await (const { event, data } of sse(r)) {
      let o: any;
      try {
        o = JSON.parse(data);
      } catch {
        continue;
      }
      if (event === "sources" && Array.isArray(o)) {
        out.sources = o.filter((p: any) => Number.isInteger(p?.n))
          .map((p: any) => ({ n: p.n, ref: String(p.path ?? ""), title: String(p.title ?? ""), book: String(p.series ?? ""), excerpt: String(p.x ?? "") }));
      } else if (event === "delta" && typeof o?.text === "string") out.answer += o.text;
      else if (event === "done" && typeof o?.verify?.faithful === "boolean") out.faithful = o.verify.faithful;
    }
    return out;
  }
}

// The engine.

export type EngineHost = {
  /** The rows as they stand now. */
  read(): Promise<{ journal: Journal; talk: Talk }>;
  /** Keeps [changes] together, then shows them. */
  write(changes: Change[]): Promise<void>;
  /** Something being written or carried out changed: the page draws it again. */
  changed(): void;
  model: Model;
  /** The books, so a source is checked against its text and a passage read whole. */
  library?: Library | null;
};

export class Engine {
  /** messageId → the words so far, for answers being written. */
  readonly live = new Map<string, string>();
  /** Ids of tool calls being carried out right now. */
  readonly busy = new Set<string>();
  private readonly running = new Map<string, AbortController>();
  private queues = new Map<string, Promise<void>>();
  private lastAt = 0;
  private readonly host: EngineHost;

  constructor(host: EngineHost) {
    this.host = host;
  }

  isRunning(threadId: string): boolean {
    return this.running.has(threadId);
  }

  /** The account's one conversation with 蓮寶, begun here if no device has begun it yet. */
  async mainThread(): Promise<string> {
    const { talk } = await this.host.read();
    if (talk.mainThread) {
      if (!talk.threads.has(talk.mainThread)) {
        const now = Date.now();
        await this.host.write([{ table: "chat_thread", key: talk.mainThread, row: threadRow(talk.mainThread, LOTUS, "", now, now) }]);
      }
      return talk.mainThread;
    }
    const id = crypto.randomUUID();
    const now = Date.now();
    await this.host.write([{ table: "chat_thread", key: id, row: threadRow(id, LOTUS, "", now, now) }, settingChange(MAIN_THREAD, id)]);
    return id;
  }

  send(threadId: string, text: string): Promise<void> {
    return this.launch(threadId, false, async (signal) => {
      // A new message answers any card left open: those changes are not made.
      await this.settleOpenCalls(threadId, "用戶沒有確認，改說了別的");
      const id = crypto.randomUUID();
      await this.save(threadId, { id, threadId, fromUser: 1, text, createdAt: await this.next(threadId) });
      if (!(await this.cardHere(threadId, text))) await this.converse(threadId, signal);
    });
  }

  /** Asks again after a failed or stopped answer; a plain sentence that never reached a card is carded here first. */
  resume(threadId: string): Promise<void> {
    return this.launch(threadId, false, async (signal) => {
      const history = (await this.host.read()).talk.messages(threadId);
      const at = history.map((m) => m.fromUser).lastIndexOf(true);
      const asked = at >= 0 ? history[at] : null;
      const untouched = asked !== null && history.slice(at + 1).every((m) => !m.calls.length && !m.toolCallId);
      if (!(untouched && asked && (await this.cardHere(threadId, asked.text)))) await this.converse(threadId, signal);
    });
  }

  /** Writes on from where a cut answer stopped; the rest comes as an answer of its own under it. */
  carryOn(threadId: string): Promise<void> {
    return this.launch(threadId, false, async (signal) => {
      const history = (await this.host.read()).talk.messages(threadId);
      if (openCalls(history).length) return;
      const last = [...history].reverse().find((m) => !m.fromUser && !m.toolCallId);
      if (!last || !isCut(last)) return;
      await this.converse(threadId, signal, true);
    });
  }

  respond(threadId: string, callId: string, accept: boolean): Promise<void> {
    return this.launch(threadId, true, async (signal) => {
      const { journal, talk } = await this.host.read();
      const history = talk.messages(threadId);
      if (answered(history).has(callId)) return;
      const call = history.flatMap((m) => m.calls).find((s) => s.call.id === callId)?.call;
      if (!call) return;
      if (accept) {
        const done = await this.carryOut(threadId, call, journal, talk, signal);
        await this.saveOutcome(threadId, callId, tools.confirmed(done.outcome), done.changes);
      } else await this.saveOutcome(threadId, callId, tools.declined("用戶選擇不要"));
      await this.goOn(threadId, signal);
    });
  }

  /** The user's yes to every card still open; each change carried out on its own, in order; the answer goes on once. */
  acceptAll(threadId: string): Promise<void> {
    return this.launch(threadId, true, async (signal) => {
      const open = openCalls((await this.host.read()).talk.messages(threadId));
      for (const s of open) {
        const { journal, talk } = await this.host.read();
        if (answered(talk.messages(threadId)).has(s.call.id)) continue;
        const done = await this.carryOut(threadId, s.call, journal, talk, signal);
        await this.saveOutcome(threadId, s.call.id, tools.confirmed(done.outcome), done.changes);
      }
      await this.goOn(threadId, signal);
    });
  }

  stop(threadId: string): void {
    this.running.get(threadId)?.abort();
  }

  /**
   * Runs [block] for the thread, one at a time. A new message while one runs is passed over (the page offers stop
   * instead); an answer to a card waits its turn, so a quick second tap is not lost.
   */
  private launch(threadId: string, queue: boolean, block: (signal: AbortSignal) => Promise<void>): Promise<void> {
    if (this.running.has(threadId) && !queue) return Promise.resolve();
    const before = this.queues.get(threadId) ?? Promise.resolve();
    const run = before.then(async () => {
      const controller = new AbortController();
      this.running.set(threadId, controller);
      this.host.changed();
      try {
        await block(controller.signal);
      } catch (e) {
        if (!controller.signal.aborted) throw e;
      } finally {
        this.running.delete(threadId);
        this.host.changed();
      }
    });
    const settled = run.catch(() => {});
    this.queues.set(threadId, settled);
    return run;
  }

  /** A plain sentence made into its card here, with no model: nothing sent, no credit used. */
  private async cardHere(threadId: string, text: string): Promise<boolean> {
    const call = onPhone(text, today());
    if (!call) return false;
    const { journal } = await this.host.read();
    let preview;
    try {
      preview = tools.propose(call, journal);
    } catch {
      return false;
    }
    const stored: StoredCall[] = [{ call, preview, onPhone: true }];
    await this.save(threadId, { id: crypto.randomUUID(), threadId, fromUser: 0, text: "", createdAt: await this.next(threadId), toolCalls: JSON.stringify(stored) });
    return true;
  }

  /** After the last open card is answered: a card made here gets its few words; any other goes back to the model. */
  private async goOn(threadId: string, signal: AbortSignal): Promise<void> {
    const history = (await this.host.read()).talk.messages(threadId);
    if (openCalls(history).length) return;
    const last = [...history].reverse().find((m) => !m.fromUser && !m.toolCallId);
    const calls = last?.calls ?? [];
    if (!calls.length || !calls.every((s) => s.onPhone)) return this.converse(threadId, signal);
    const accepted = calls.some((s) => history.some((m) => m.toolCallId === s.call.id && statusOf(m.text) === "done"));
    await this.save(threadId, { id: crypto.randomUUID(), threadId, fromUser: 0, text: accepted ? KEPT : NOT_KEPT, createdAt: await this.next(threadId) });
  }

  private async converse(threadId: string, signal: AbortSignal, carryingOn = false): Promise<void> {
    for (;;) {
      const { journal, talk } = await this.host.read();
      const history = talk.messages(threadId);
      if (openCalls(history).length) return;
      const asked = history.map((m) => m.fromUser).lastIndexOf(true);
      const used = history.slice(asked + 1).filter((m) => !m.fromUser && !m.toolCallId).length;
      // The last round has no tools, so it ends in words.
      const closing = used >= MAX_ROUNDS - 1;
      const question = history[asked];
      const id = crypto.randomUUID();
      const createdAt = await this.next(threadId);
      let text = "";
      const onText = (delta: string) => {
        text += delta;
        this.live.set(id, text);
        this.host.changed();
      };
      if (used === 0 && question && (await this.smallTalk(threadId, id, createdAt, history, question, journal, talk, signal))) return;
      const window = windowOf(history);
      let reply: Reply;
      this.live.set(id, "");
      this.host.changed();
      try {
        const brief = { ...briefOf(journal, talk, question?.text ?? ""), closing: closing && !carryingOn, resume: carryingOn, earlier: window.earlier };
        const offered = closing || carryingOn ? [] : tools.SPECS;
        reply = await this.host.model.chat(toLlm(window.sent), offered, brief, question?.id ?? null, onText, signal);
      } catch (e) {
        this.live.delete(id);
        if (signal.aborted) {
          await this.save(threadId, { id, threadId, fromUser: 0, text, status: "Stopped", createdAt });
          throw e;
        }
        const error = e instanceof AskFailure ? e.stored : "Protocol";
        await this.save(threadId, { id, threadId, fromUser: 0, text, status: "Failed", error, createdAt });
        return;
      }
      this.live.delete(id);

      // With no tools offered, a call is the model's mistake; its words are the answer.
      const calls = closing || carryingOn ? [] : reply.calls;
      const problems = new Map<string, string>();
      const offered = new Set<string>();
      const stored: StoredCall[] = calls.map((c) => {
        const held = this.restraint(c.name, history, offered) ?? this.once(c.name, history.slice(asked + 1), offered);
        if (held) {
          problems.set(c.id, held);
          return { call: c };
        }
        if (!tools.needsConfirmation(c.name)) return { call: c };
        try {
          return { call: c, preview: tools.propose(c, journal) };
        } catch (e) {
          problems.set(c.id, e instanceof tools.ToolArgumentError ? e.message : "無法確認這個操作");
          return { call: c };
        }
      });
      // Nothing said and nothing asked for: read as a failure rather than left as silence under the
      // question, so 重試 stands there (the app's AssistantEngine does the same).
      const words = reply.text || text;
      const silent = !words.trim() && !stored.length;
      // Cut at the length ceiling with nothing asked for: the chat says so and offers to write on.
      const cut = reply.cut && !stored.length && !!words.trim();
      await this.save(threadId, { id, threadId, fromUser: 0, text: words, status: silent ? "Failed" : "Done", createdAt,
        error: silent ? "Protocol" : cut ? MESSAGE_CUT : null, toolCalls: stored.length ? JSON.stringify(stored) : null });
      if (silent || !calls.length) return;

      let waiting = false;
      for (const s of stored) {
        const card = tools.needsConfirmation(s.call.name) || !!s.preview;
        if (problems.has(s.call.id) && !card) await this.saveOutcome(threadId, s.call.id, tools.failed(problems.get(s.call.id)!));
        else if (!card) {
          const now = await this.host.read();
          const done = await this.carryOut(threadId, s.call, now.journal, now.talk, signal);
          await this.saveOutcome(threadId, s.call.id, done.outcome, done.changes);
          // Choices on screen: the user's tap is the next message.
          if (tools.endsTurn(s.call.name) && statusOf(done.outcome) === "done") waiting = true;
        } else if (!s.preview) await this.saveOutcome(threadId, s.call.id, tools.failed(problems.get(s.call.id) ?? "無法確認這個操作"));
      }
      if (waiting) return;
    }
  }

  /** Greetings and thanks answered by the small model, free; false (nothing shown) when it hands them on or fails. */
  private async smallTalk(threadId: string, id: string, createdAt: number, history: Message[], question: Message, journal: Journal, talk: Talk, signal: AbortSignal): Promise<boolean> {
    if (!question.fromUser || !isSmallTalk(question.text)) return false;
    let said = "";
    try {
      const brief: Brief = { ...briefOf(journal, talk, question.text), task: "small_talk" };
      said = (await this.host.model.chat(toLlm(windowOf(history).sent), [], brief, question.id, () => {}, signal)).text.trim();
    } catch (e) {
      // Stopped on a greeting: the page says so, as the app's engine does, rather than
      // leave the question with nothing at all under it.
      if (signal.aborted) {
        await this.save(threadId, { id, threadId, fromUser: 0, text: said, status: "Stopped", createdAt });
        throw e;
      }
      return false;
    }
    if (!said || said.includes(HAND_ON)) return false;
    await this.save(threadId, { id, threadId, fromUser: 0, text: said, status: "Done", createdAt });
    return true;
  }

  /** Why an unasked offer (remember) is held back: one per answer, and none after a no unless the user asks. */
  private restraint(name: string, history: Message[], offered: Set<string>): string | null {
    if (!tools.restrained(name)) return null;
    if (offered.has(name)) return "一次只提議一件，先等用戶回覆這一件";
    offered.add(name);
    const ids = new Set(history.flatMap((m) => m.calls).filter((s) => s.call.name === name).map((s) => s.call.id));
    const saidNo = history.some((m) => m.toolCallId && ids.has(m.toolCallId) && statusOf(m.text) === "declined");
    const last = [...history].reverse().find((m) => m.fromUser);
    return saidNo && !(last && tools.asksFor(name, last.text)) ? "用戶在這段對話裡婉拒過，不要再提議；用戶自己要求時才可以" : null;
  }

  /** Why a book asked a second time in one question is held, as the app's `AssistantEngine.once`. */
  private once(name: string, question: Message[], offered: Set<string>): string | null {
    if (!tools.oncePerQuestion(name)) return null;
    const ids = new Set(question.flatMap((m) => m.calls).filter((s) => s.call.name === name).map((s) => s.call.id));
    const done = question.some((m) => m.toolCallId && ids.has(m.toolCallId) && statusOf(m.text) !== "error");
    if (offered.has(name) || done) return tools.ONE_BOOK;
    offered.add(name);
    return null;
  }

  private async carryOut(threadId: string, call: ToolCall, journal: Journal, talk: Talk, signal: AbortSignal): Promise<tools.Done> {
    this.busy.add(call.id);
    this.host.changed();
    try {
      const done = await tools.execute(call, { journal, talk, threadId, library: this.host.library ?? null, ask: (source, question) => this.host.model.ask(source, question, signal) });
      // Numbered on from the sources this turn already found, so one [n] never names two things.
      const history = talk.messages(threadId);
      const turn = history.map((m) => m.fromUser).lastIndexOf(true);
      const from = history.slice(turn + 1).filter((m) => m.toolCallId).reduce((n, m) => n + tools.sourceCount(m.text), 0);
      return { ...done, outcome: tools.renumber(done.outcome, from) };
    } catch (e) {
      if (signal.aborted) throw e;
      return { outcome: tools.failed("執行失敗"), changes: [] };
    } finally {
      this.busy.delete(call.id);
      this.host.changed();
    }
  }

  /** Cards still waiting, and any reading call cut off before it finished. */
  private async settleOpenCalls(threadId: string, reason: string): Promise<void> {
    const history = (await this.host.read()).talk.messages(threadId);
    for (const s of openCalls(history)) {
      const card = tools.needsConfirmation(s.call.name) || !!s.preview;
      await this.saveOutcome(threadId, s.call.id, card ? tools.declined(reason) : tools.failed("被中斷"));
    }
  }

  private async saveOutcome(threadId: string, callId: string, outcome: string, changes: Change[] = []): Promise<void> {
    const row = messageRow({ id: crypto.randomUUID(), threadId, fromUser: 0, text: outcome, createdAt: await this.next(threadId), toolCallId: callId });
    await this.host.write([...changes, { table: "chat_message", key: String(row.id), row }]);
  }

  /** A message kept, its thread touched (as `ChatDao.touch`), in one write. */
  private async save(threadId: string, m: Parameters<typeof messageRow>[0]): Promise<void> {
    const { talk } = await this.host.read();
    const row = messageRow(m);
    const thread = talk.threads.get(threadId);
    const changes: Change[] = [{ table: "chat_message", key: m.id, row }];
    if (thread) changes.push({ table: "chat_thread", key: threadId, row: threadRow(thread.id, thread.agent, thread.title, thread.createdAt, Date.now(), thread.memoryUntil) });
    await this.host.write(changes);
  }

  /** Strictly increasing times, past anything already said in the thread, so the saved order is the order things happened. */
  private async next(threadId: string): Promise<number> {
    const { talk } = await this.host.read();
    this.lastAt = Math.max(Date.now(), this.lastAt + 1, talk.lastAt(threadId) + 1);
    return this.lastAt;
  }
}
