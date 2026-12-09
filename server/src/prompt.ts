/**
 * 蓮寶's instructions put together on the service (docs/PROMPTS.md): the app, and later the web,
 * send what is true now (`lotus` in the body) and never the instructions themselves. This file
 * reads and checks that; the words are in prompts/, which is not published.
 */
import { answerV1 } from "./prompts/baolian.ts";
import { keepWords, tidyWords } from "./prompts/memory.ts";

export type Task = "answer" | "small_talk" | "memory_keep" | "memory_tidy";
export type Length = "short" | "usual" | "long";

export interface Brief {
  /** Which tools the asker has; a wording change keeps it, a tool added raises it. */
  v: number;
  task: Task;
  today: string;
  weekday: string;
  /** Worked out on the asker (農曆…, with a holy day's name); the service does not reckon it again. */
  lunar: string;
  clock: string;
  zone: string;
  categories: string[];
  tags: string[];
  /** 關於我, those chosen for this question. */
  about: string[];
  /**
   * 實況: what the asker's own phone knows of the user, worked out there with no model — the week
   * ahead, the 功課 of the last month, what they are reading and have been writing about. A 概況,
   * so the words say an exact number comes from a tool. Empty while 讓蓮寶了解我 is off.
   */
  living: string[];
  /**
   * What the asker's own search of the books on it already turned up for this question, each line a
   * pointer: the article, the paragraph and a few words. It saves the round that `search_corpus`
   * would have been, so the words send 蓮寶 straight to `read_passage`; a quote still comes from the
   * passage read, never from the line here, so every [n] still points at text the phone checked.
   */
  found: string[];
  /**
   * A 請教 — doctrine, a master, a book, a difficulty in practice — so it is answered on the careful
   * model rather than the quick one (`modelFor`, docs/PERFORMANCE.md). The asker sets it from the
   * words and keeps it set once a round of the question has asked a book.
   */
  asking: boolean;
  scripture: { id: string; source: string }[];
  length: Length;
  points: boolean;
  simplified: boolean;
  /** The interface is in English: answers in English, every quote still in the books' own Chinese. */
  english: boolean;
  /**
   * The user's own words from earlier in this talk that no longer fit in the messages sent: context
   * only, each cut short, oldest first.
   */
  earlier: string[];
  /** The question's last round, offered no tools. */
  closing: boolean;
  /** This round goes on with the answer before it, which the model's length ceiling cut off. */
  resume: boolean;
  /**
   * Asked from the web version (app.foyue.org), which carries the books whole and has no search of them, no
   * writing of recitation counts, no recordings to play and no web search: the words speak of what is there.
   */
  web: boolean;
}

/**
 * The versions the service has words for. 2 added read_passage, 3 count_recitation, 4 初一十五 as one
 * repeat, 5 open_page, 6 the brief's 實況 and the records 蓮寶 now reads whole (the user, 12-09),
 * 7 the door to 聽, summarize_period and the 定課 target that rides along with recitation_stats.
 */
export const PROMPT_VERSIONS = [1, 2, 3, 4, 5, 6, 7];

const TASKS: Task[] = ["answer", "small_talk", "memory_keep", "memory_tidy"];
const LENGTHS: Length[] = ["short", "usual", "long"];

const MAX_ITEMS = 40;
const MAX_ABOUT = 40;
const MAX_LIVING = 8;
const MAX_LIVING_LINE = 120;
const MAX_FOUND = 4;
const MAX_FOUND_LINE = 200;
const MAX_EARLIER = 8;
const MAX_EARLIER_LINE = 80;
const MAX_ITEM = 200;
const MAX_LINE = 40;

function line(x: unknown, max = MAX_LINE): string {
  return typeof x === "string" ? x.replace(/[\r\n]+/g, " ").trim().slice(0, max) : "";
}

function lines(x: unknown, count = MAX_ITEMS, max = MAX_ITEM): string[] {
  if (!Array.isArray(x)) return [];
  return x.map((e) => line(e, max)).filter((e) => e.length > 0).slice(0, count);
}

/**
 * The asker's `lotus` read leniently: anything of the wrong kind is taken as not given and
 * anything too long is cut, so nothing an asker sends can stretch the instructions. Null only
 * when it is not an object or names no version.
 */
export function briefOf(raw: unknown): Brief | null {
  if (!raw || typeof raw !== "object" || Array.isArray(raw)) return null;
  const o = raw as Record<string, unknown>;
  if (typeof o.v !== "number" || !Number.isInteger(o.v)) return null;
  const task = TASKS.includes(o.task as Task) ? (o.task as Task) : "answer";
  const scripture = Array.isArray(o.scripture)
    ? o.scripture.flatMap((s) => {
      const r = s as Record<string, unknown> | null;
      const id = line(r?.id);
      const source = line(r?.source);
      return /^[a-z0-9_-]{1,32}$/.test(id) && source ? [{ id, source }] : [];
    }).slice(0, 12)
    : [];
  return {
    v: o.v,
    task,
    today: /^\d{4}-\d{2}-\d{2}$/.test(String(o.today)) ? String(o.today) : "",
    weekday: line(o.weekday, 4),
    lunar: line(o.lunar),
    clock: /^\d{2}:\d{2}$/.test(String(o.clock)) ? String(o.clock) : "",
    zone: /^[A-Za-z_+\-/0-9]{1,40}$/.test(String(o.zone)) ? String(o.zone) : "",
    categories: lines(o.categories, MAX_ITEMS, MAX_LINE),
    tags: lines(o.tags, MAX_ITEMS, MAX_LINE),
    about: lines(o.about, MAX_ABOUT),
    living: lines(o.living, MAX_LIVING, MAX_LIVING_LINE),
    found: lines(o.found, MAX_FOUND, MAX_FOUND_LINE),
    asking: o.asking === true,
    earlier: lines(o.earlier, MAX_EARLIER, MAX_EARLIER_LINE),
    scripture,
    length: LENGTHS.includes(o.length as Length) ? (o.length as Length) : "usual",
    points: o.points === true,
    simplified: o.simplified === true,
    english: o.english === true,
    closing: o.closing === true,
    resume: o.resume === true,
    web: o.web === true,
  };
}

/** The instructions for [b], or null when the service has none for its version. */
export function compose(b: Brief): string | null {
  if (!PROMPT_VERSIONS.includes(b.v)) return null;
  switch (b.task) {
    case "memory_keep": return keepWords(b);
    case "memory_tidy": return tidyWords(b);
    default: return answerV1(b);
  }
}

/** The small model's answer when the words are more than small talk: nothing was answered. */
export { HAND_ON } from "./prompts/baolian.ts";

/** How the request is counted: keeping 關於我 apart from what the user says, which is all charged. */
export function purposeOf(task: Task): "memory" | "chat" | null {
  if (task === "memory_keep" || task === "memory_tidy") return "memory";
  if (task === "small_talk") return "chat";
  return null;
}

/**
 * The conversation as the model is sent it: ours the only system message, the asker's dropped.
 * The rest keeps its order.
 */
export function withInstructions(messages: unknown[], system: string): unknown[] {
  const rest = messages.filter((m) => !(m && typeof m === "object" && (m as { role?: unknown }).role === "system"));
  return [{ role: "system", content: system }, ...rest];
}

export type Net = "wifi" | "mobile" | "other";
export interface ReachRow { day: string; net: Net; n: number }

const NETS: Net[] = ["wifi", "mobile", "other"];
/** The days an app may tell of, and how many times a day are believed. */
const REACH_DAYS = 14;
const REACH_MAX = 500;

/**
 * What an app says of the times it could not reach the service: `{days: [{day, wifi, mobile, other}]}`.
 * Only recent days, only counts, each capped, so no one install can move the numbers much.
 */
export function reachOf(raw: unknown, now: number): ReachRow[] {
  const days = (raw as { days?: unknown } | null)?.days;
  if (!Array.isArray(days)) return [];
  const earliest = new Date(now - REACH_DAYS * 86400_000).toISOString().slice(0, 10);
  const latest = new Date(now + 86400_000).toISOString().slice(0, 10);
  const seen = new Set<string>();
  const out: ReachRow[] = [];
  for (const d of days.slice(0, REACH_DAYS)) {
    const o = d as Record<string, unknown> | null;
    const day = typeof o?.day === "string" && /^\d{4}-\d{2}-\d{2}$/.test(o.day) ? o.day : null;
    if (!day || day < earliest || day > latest || seen.has(day)) continue;
    seen.add(day);
    for (const net of NETS) {
      const n = o?.[net];
      if (typeof n === "number" && Number.isInteger(n) && n > 0) out.push({ day, net, n: Math.min(n, REACH_MAX) });
    }
  }
  return out;
}
