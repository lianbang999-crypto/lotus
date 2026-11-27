/**
 * 蓮寶's instructions put together on the service (docs/PROMPTS.md): the app, and later the web,
 * send what is true now (`lotus` in the body) and never the instructions themselves. This file
 * reads and checks that; the words are in prompts/, which is not published.
 */
import { answerV1 } from "./prompts/baolian.ts";
import { KEEP_V1, TIDY_V1 } from "./prompts/memory.ts";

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
  scripture: { id: string; source: string }[];
  length: Length;
  points: boolean;
  simplified: boolean;
  /** The interface is in English: answers in English, every quote still in the books' own Chinese. */
  english: boolean;
  /** The question's last round, offered no tools. */
  closing: boolean;
  /**
   * Asked from the web version (app.foyue.org), which carries the books whole and has no search of them, no
   * recitation counts, no recordings to play and no web search: the words speak of what is there.
   */
  web: boolean;
}

/** The versions the service has words for. 2 added read_passage. */
export const PROMPT_VERSIONS = [1, 2];

const TASKS: Task[] = ["answer", "small_talk", "memory_keep", "memory_tidy"];
const LENGTHS: Length[] = ["short", "usual", "long"];

const MAX_ITEMS = 40;
const MAX_ABOUT = 20;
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
    scripture,
    length: LENGTHS.includes(o.length as Length) ? (o.length as Length) : "usual",
    points: o.points === true,
    simplified: o.simplified === true,
    english: o.english === true,
    closing: o.closing === true,
    web: o.web === true,
  };
}

/** The instructions for [b], or null when the service has none for its version. */
export function compose(b: Brief): string | null {
  if (!PROMPT_VERSIONS.includes(b.v)) return null;
  switch (b.task) {
    case "memory_keep": return KEEP_V1;
    case "memory_tidy": return TIDY_V1;
    default: return answerV1(b);
  }
}

/** How the request is counted: keeping 關於我 and greetings apart from the user's questions. */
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

/**
 * The services a key of the user's own is passed on to: those the app's KeyFinder knows, at their
 * own addresses. A typed address is not passed on, or anyone could have the instructions sent to
 * a server of their own.
 */
export const OWN_BASES = [
  "https://api.siliconflow.cn/v1",
  "https://api.deepseek.com/v1",
  "https://dashscope.aliyuncs.com/compatible-mode/v1",
  "https://api.moonshot.cn/v1",
  "https://openrouter.ai/api/v1",
  "https://api.openai.com/v1",
  "https://api.anthropic.com/v1",
  "https://generativelanguage.googleapis.com/v1beta/openai",
  "https://api.groq.com/openai/v1",
  "https://api.x.ai/v1",
];

/** [raw] when it is one of [OWN_BASES], trailing slash aside; otherwise null. */
export function ownBase(raw: string | null): string | null {
  const base = raw?.trim().replace(/\/+$/, "") ?? "";
  return OWN_BASES.includes(base) ? base : null;
}

export const OWN_MAX_TOKENS = 4096;

/**
 * What goes to the user's own service: the fields a chat needs, with the model they chose and
 * our instructions in place of none.
 */
export function ownBody(body: Record<string, unknown>, messages: unknown[]): Record<string, unknown> {
  const out: Record<string, unknown> = {
    model: typeof body.model === "string" ? body.model.slice(0, 120) : "",
    messages,
    stream: body.stream === true,
  };
  if (typeof body.temperature === "number") out.temperature = Math.max(0, Math.min(body.temperature, 1.5));
  if (typeof body.max_tokens === "number") out.max_tokens = Math.max(1, Math.min(body.max_tokens, OWN_MAX_TOKENS));
  if (Array.isArray(body.tools) && body.tools.length > 0) out.tools = body.tools;
  return out;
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
