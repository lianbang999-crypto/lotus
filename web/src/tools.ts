// 蓮寶's tools on the web, as the app's assistant/RecordTools.kt has them, word for word where the web has the same
// tool: reading the journal (only what the user lets it read), the lunar calendar, asking the books through the
// service, and changing the journal, which is always a card first and written only on the user's yes. The tools that
// need the books or the player on the phone (search_corpus, read_passage, the 聽 tools), the web and the recitation
// record are not offered here, so the model is never told of a tool this page cannot carry out.
//
// A change is worked out from the rows as they stand when it is carried out (as the journal's own writes are), and
// written together with its outcome, so a card is never kept without what it did.

import { saved, split } from "./agenda.ts";
import { type Library, locate, original } from "./books.ts";
import { type Day, type Schedule, dayOf, holyDayOn, isFastDay, isoOf, lunarDayName, lunarMonthName, lunarOf, nextOnOrAfter, occurrences, today } from "./days.ts";
import type { Journal, Record } from "./journal.ts";
import { type Change, type Row, SEP, deletionOf, doneRow, memoryRow, newRecord, recordRow, skipRow } from "./rows.ts";
import { type Memory, type Preview, type ToolCall, type Talk } from "./talk.ts";

export const QUERY = "query_records";
export const AGENDA = "list_agenda";
export const LUNAR = "lunar_calendar";
export const ASK = "ask_scripture";
export const READ_PASSAGE = "read_passage";
export const CREATE = "create_record";
export const UPDATE = "update_record";
export const DONE = "set_todo_done";
export const DELETE = "delete_record";
export const REMEMBER = "remember";
export const FORGET = "forget";
export const CHOICES = "offer_choices";

/** The card type of a memory for 關於我. */
export const MEMORY = "memory";

export const EVENT_REMIND_MINUTES = 30;
const MAX_TITLE = 200;
const MAX_BODY = 5_000;
const MAX_TAGS = 5;
const EXCERPT_CHARS = 160;
const MAX_PASSAGES = 5;
const PASSAGE_CHARS = 2_400;
const WRITES = new Set([CREATE, UPDATE, DONE, DELETE, REMEMBER]);
const CREATABLE = ["todo", "event", "diary", "note"];
const SCHEDULED = new Set(["todo", "event"]);
const TYPES = ["todo", "event", "diary", "note", "reflection", "merit", "fault"];
const LEDGER = new Set(["reflection", "merit", "fault"]);
const REPEATS: { [id: string]: string } = {
  none: "None", daily: "Daily", weekly: "Weekly", monthly: "Monthly", yearly: "Yearly",
  lunar_monthly: "LunarMonthly", lunar_twice_monthly: "LunarTwiceMonthly", lunar_yearly: "LunarYearly",
};
const ASKS_TO_REMEMBER = /記住|记住|記下|记下|別忘|别忘/;

/** The books 蓮寶 can ask, as the app's AgentRegistry lists them. */
export const BOOKS = [
  { id: "wenchao", source: "《印光大師文鈔》" },
  { id: "daan", source: "大安法師文庫" },
];

export type Spec = { name: string; description: string; parameters: object };

/** What a book answered, as the app's AskEvent stream gathers it. */
export type BookAnswer = { answer: string; sources: { n: number; ref: string; title: string; book: string; excerpt: string }[]; faithful: boolean | null };

export type Done = { outcome: string; changes: Change[] };

export class ToolArgumentError extends Error {}

// The specs, as RecordTools writes them.

const string = (description: string, options?: string[]) => ({ type: "string", description, ...(options ? { enum: options } : {}) });
const integer = (description: string) => ({ type: "integer", description });
const boolean = (description: string) => ({ type: "boolean", description });
const strings = (description: string) => ({ type: "array", items: { type: "string" }, description });
const schema = (required: string[], props: { [name: string]: object }) => ({ type: "object", properties: props, required });

export const SPECS: Spec[] = [
  {
    name: QUERY,
    description: "查詢用戶允許你讀取的記錄（待辦、日程、日記、筆記等），可按類型、日期範圍和關鍵字篩選，新的在前。修改或刪除前先用它找到 id。",
    parameters: schema([], {
      type: string("記錄類型", TYPES),
      from: string("起始日期 YYYY-MM-DD（含）"),
      to: string("結束日期 YYYY-MM-DD（含）"),
      text: string("在標題、內容、標籤中搜尋的關鍵字"),
      limit: integer("最多幾條，預設 20，最多 50"),
    }),
  },
  {
    name: AGENDA,
    description: "列出一段日期內每天的待辦和日程（重複項目會展開到每一天），含是否已完成。回答「今天/這週有什麼安排」時用。",
    parameters: schema(["from", "to"], { from: string("起始日期 YYYY-MM-DD"), to: string("結束日期 YYYY-MM-DD，最多 62 天") }),
  },
  {
    name: LUNAR,
    description: "查看日期的農曆、佛菩薩聖誕與紀念日、齋日（六齋日、十齋日）。要知道某天是農曆幾月幾日，或找初一、十五、某位佛菩薩聖誕是國曆哪一天時用；不要自己推算農曆。",
    parameters: schema(["from", "to"], {
      from: string("起始日期 YYYY-MM-DD"),
      to: string("結束日期 YYYY-MM-DD；不加篩選最多 62 天，加了篩選最多 400 天"),
      lunar_day: integer("只列農曆的這一天，1–30，例如 1 是初一、15 是十五"),
      holy_only: boolean("只列佛菩薩聖誕與紀念日"),
    }),
  },
  {
    name: ASK,
    description: "請教經典：把問題交給" + BOOKS.map((b) => `${b.source} (${b.id})`).join("、") + " 之中的一部的依書問答，返回依原文的回答和可核對的出處。一個問題只請教一部，不兩部都問。",
    parameters: schema(["source", "question"], {
      source: string(BOOKS.map((b) => b.id).join(" 或 "), BOOKS.map((b) => b.id)),
      question: string("要請教的問題，寫完整"),
    }),
  },
  {
    name: READ_PASSAGE,
    description: "讀出經書裡的一整段原文（和白話，如果那一篇有）。ask_scripture 的出處只給短短的片段，" +
      "用戶要看或要念整段原文、你要逐字引用時，用它把那一段讀出來。",
    parameters: schema(["article_id"], {
      article_id: string("篇的 id，來自 ask_scripture 出處的 articleId"),
      paragraph: integer("從第幾段起，來自出處的 paragraph；不填從頭讀"),
      count: integer(`讀幾段，預設 1，最多 ${MAX_PASSAGES}`),
    }),
  },
  {
    name: CREATE,
    description: "新增一條記錄。用戶會先看到確認卡片，確認後才寫入。",
    parameters: schema(["type", "date"], {
      type: string("todo 待辦、event 日程、diary 日記、note 筆記", CREATABLE),
      title: string("標題；待辦和日程必填"),
      body: string("內容或備註；日記和筆記必填"),
      date: string("日期 YYYY-MM-DD"),
      time: string("時間 HH:MM（24 小時制），沒有固定時間就不填"),
      end_time: string("日程當天幾點結束 HH:MM；用戶說了才填，需要 time"),
      end_date: string("跨好幾天的日程（佛七、連續幾天的活動）的最後一天 YYYY-MM-DD；這種日程只算整天，不填 time 和 repeat"),
      undated: boolean("只用於待辦：用戶沒說哪天、也不急（「哪天要買香」「有空打給媽媽」）時填 true；它不放在哪一天，只在待辦清單裡，沒有 time、repeat、提醒；date 填今天"),
      repeat: string("重複", Object.keys(REPEATS)),
      repeat_until: string("重複到哪天為止 YYYY-MM-DD（含）；一直重複就不填"),
      remind_before_minutes: integer(`提前幾分鐘提醒，0 為準時，-1 為不提醒；不填時，有 time 的日程提前 ${EVENT_REMIND_MINUTES} 分鐘、待辦準時提醒`),
      tags: strings("用戶說了的，或用戶已有、正好合用的標籤；通常不填"),
      category: string("分類名稱，從用戶的分類中選一個；拿不準就不填"),
    }),
  },
  {
    name: UPDATE,
    description: "修改一條記錄，只填要改的欄位。重複的項目預設全部日子都改；填 from 就只從那天起改，之前的不變。不能只改其中一天。用戶會先看到確認卡片。",
    parameters: schema(["id"], {
      id: string("記錄 id，先用 query_records 或 list_agenda 查到"),
      title: string("新標題"),
      body: string("新內容"),
      date: string("新日期 YYYY-MM-DD"),
      time: string("新時間 HH:MM；空字串表示改為不定時"),
      end_time: string("日程當天幾點結束 HH:MM；空字串表示不設"),
      end_date: string("跨好幾天的日程的最後一天 YYYY-MM-DD；空字串表示不跨天"),
      undated: boolean("只用於待辦：true 改為不定日子；給了 date 就是放回那一天"),
      repeat: string("重複", Object.keys(REPEATS)),
      repeat_until: string("重複到哪天為止 YYYY-MM-DD（含）；空字串表示一直重複"),
      remind_before_minutes: integer("提前幾分鐘提醒；-1 表示不提醒"),
      tags: strings("新的全部標籤"),
      category: string("新的分類名稱；空字串表示改為未分類"),
      from: string("只用於重複的項目：從這天起（含）才改，YYYY-MM-DD；不填則全部日子都改"),
    }),
  },
  {
    name: DONE,
    description: "把某一天的待辦標記為完成或未完成。用戶會先看到確認卡片。",
    parameters: schema(["id", "date"], {
      id: string("待辦的 id"),
      date: string("哪一天 YYYY-MM-DD（重複待辦每天分開記）"),
      done: boolean("true 為完成，false 為未完成；預設 true"),
    }),
  },
  {
    name: DELETE,
    description: "刪除一條記錄。重複的項目預設刪除全部日子；填 from 就只刪那天起的，之前的保留；填 only 就只跳過那一天，其餘照舊。用戶會先看到確認卡片。",
    parameters: schema(["id"], {
      id: string("記錄 id"),
      from: string("只用於重複的項目：從這天起（含）都刪除，YYYY-MM-DD；不填則全部刪除"),
      only: string("只用於重複的項目：只跳過這一天，YYYY-MM-DD；例如這週共修停一次"),
    }),
  },
  {
    name: CHOICES,
    description: "請用戶從幾個明確的選項中選一個，例如提醒時間、記在哪一天、要不要每天重複。選項會顯示成按鈕，用戶點一下就是他的回答。" +
      "呼叫之後就停下，等用戶選，不要替用戶選；開放式的問題直接用文字問。",
    parameters: schema(["options"], {
      question: string("要問的話，一句"),
      options: strings("2–4 個選項，每個簡短，用用戶會說的話，例如「早上七點」「不用提醒」"),
    }),
  },
  {
    name: FORGET,
    description: "用戶要你忘記「關於我」裡的某件事時用：刪除 id 那一條，或內容含 text 的各條（最多 5 條）。立即生效。",
    parameters: schema([], { id: string("要刪的那一條的 id"), text: string("要刪的事裡的幾個字，例如「高血壓」") }),
  },
  {
    name: REMEMBER,
    description: "把一件關於用戶、長期有用的事記到「關於我」。用戶會先看到確認卡片。",
    parameters: schema(["text"], { text: string("要記住的事，一句話，用用戶的口吻，例如「早上六點做早課」") }),
  },
];

export const needsConfirmation = (name: string) => WRITES.has(name);
export const endsTurn = (name: string) => name === CHOICES;
export const restrained = (name: string) => name === REMEMBER;
/** Asked at most once a question, an error not counting: one master a question (the app's `oncePerQuestion`). */
export const oncePerQuestion = (name: string) => name === ASK;
export const ONE_BOOK = "這個問題已經請教過一位法師的書了：只依那一部的回答作答，不再請教另一部；那部書沒說到就如實說";
export const asksFor = (name: string, text: string) => name === REMEMBER && ASKS_TO_REMEMBER.test(text);
export const readsPrivate = (name: string) => name === QUERY || name === AGENDA;

/** Choices 蓮寶 offers as buttons: a question and two to four short answers, as the app's `Choices.of`. */
export function choicesOf(args: string): { question: string | null; options: string[] } | null {
  let o: any;
  try {
    o = JSON.parse(args);
  } catch {
    return null;
  }
  if (!o || typeof o !== "object") return null;
  const options = [...new Set((Array.isArray(o.options) ? o.options : [])
    .filter((x: unknown) => typeof x === "string" || typeof x === "number").map((x: unknown) => String(x).trim().slice(0, 24)).filter((x: string) => x))] as string[];
  if (options.length < 2 || options.length > 4) return null;
  const question = typeof o.question === "string" && o.question.trim() ? o.question.trim() : null;
  return { question, options };
}

// The model's arguments, read leniently: numbers may come as strings and blanks count as absent.

class Args {
  private readonly o: { [k: string]: unknown };

  constructor(json: string) {
    let o: unknown;
    try {
      o = JSON.parse(json.trim() || "{}");
    } catch {
      throw new ToolArgumentError("參數不是有效的 JSON 物件");
    }
    if (!o || typeof o !== "object" || Array.isArray(o)) throw new ToolArgumentError("參數不是有效的 JSON 物件");
    this.o = o as { [k: string]: unknown };
  }

  has(name: string): boolean {
    return name in this.o && this.o[name] !== null;
  }

  optional(name: string): string | null {
    const v = this.o[name];
    if (v === null || v === undefined || typeof v === "object") return null;
    const s = String(v).trim();
    return s ? s : null;
  }

  required(name: string): string {
    const v = this.optional(name);
    if (v === null) throw new ToolArgumentError(`需要 ${name}`);
    return v;
  }

  int(name: string): number | null {
    const v = this.o[name];
    if (typeof v === "number") return Number.isInteger(v) ? v : null;
    if (typeof v === "string" && /^\s*-?\d+\s*$/.test(v)) return Number(v.trim());
    return null;
  }

  bool(name: string): boolean | null {
    const v = this.o[name];
    if (typeof v === "boolean") return v;
    if (typeof v === "string") return v.trim() === "true" ? true : v.trim() === "false" ? false : null;
    return null;
  }

  strings(name: string): string[] | null {
    const v = this.o[name];
    if (Array.isArray(v)) return v.filter((x) => x !== null && typeof x !== "object").map(String);
    if (typeof v === "string") return v.split(/[,，、]/);
    return null;
  }

  date(name: string): Day | null {
    const v = this.optional(name);
    if (v === null) return null;
    if (!/^\d{4}-\d{2}-\d{2}$/.test(v) || isoOf(dayOf(v)) !== v) throw new ToolArgumentError(`${name} 要寫成 YYYY-MM-DD`);
    return dayOf(v);
  }

  time(name: string): number | null {
    const v = this.optional(name);
    if (v === null) return null;
    const m = v.match(/^(\d{1,2}):(\d{2})$/);
    if (!m) throw new ToolArgumentError(`${name} 要寫成 HH:MM`);
    const hh = Number(m[1]);
    const mm = Number(m[2]);
    if (hh > 23 || mm > 59) throw new ToolArgumentError(`${name} 不是有效的時間`);
    return hh * 60 + mm;
  }

  repeat(name: string): string | null {
    const v = this.optional(name);
    if (v === null) return null;
    const r = REPEATS[v.toLowerCase()];
    if (!r) throw new ToolArgumentError(`${name} 只能是 [${Object.keys(REPEATS).join(", ")}]`);
    return r;
  }
}

// Helpers.

const clip = (s: string, n: number) => [...s].slice(0, n).join("");
const clock = (minutes: number) => `${String(Math.floor(minutes / 60)).padStart(2, "0")}:${String(minutes % 60).padStart(2, "0")}`;
const repeatId = (r: string) => Object.entries(REPEATS).find(([, v]) => v === r)?.[0] ?? "none";

export function normalizeTags(tags: string[]): string[] {
  return [...new Set(tags.map((t) => clip(t.trim().replace(/^[#＃]/, "").trim(), 24)).filter((t) => t))];
}

export function tagsOf(j: Journal, id: string): string[] {
  return j.rows.filter((o) => o.table === "record_tag" && o.row && o.key.split(SEP)[0] === id).map((o) => String((o.row as any).tag));
}

function scheduleOf(r: Row): Schedule {
  return { start: dayOf(String(r.date)), repeat: String(r.repeat ?? "None") as Schedule["repeat"], until: r.repeatUntil ? dayOf(String(r.repeatUntil)) : null };
}

const occursOn = (r: Row, day: Day) => occurrences(scheduleOf(r), day, day).length > 0;

function raw(j: Journal, id: string): Row | null {
  const o = j.rows.find((x) => x.table === "record" && x.key === id);
  return o?.row ? (o.row as Row) : null;
}

/** A record the assistant may see; anything else is reported as not found. */
function readable(j: Journal, id: string): Row {
  const r = raw(j, id);
  if (!r || !(r.aiReadable === 1 || (r.aiReadable as unknown) === true) || !TYPES.includes(String(r.type))) {
    throw new ToolArgumentError(`找不到 id 為 ${id} 的記錄（或用戶沒有允許你讀取）`);
  }
  return r;
}

function categoryOf(j: Journal, a: Args): string | null {
  const wanted = a.optional("category")?.replace(/^#/, "").trim();
  if (!wanted) return null;
  const all = [...j.categories.values()];
  const hit = all.find((c) => c.name === wanted || c.id === wanted);
  if (!hit) throw new ToolArgumentError(`沒有「${wanted}」這個分類。用戶的分類有：${all.map((c) => c.name).join("、")}；拿不準就不填`);
  return hit.id;
}

function range(a: Args, maxDays: number): [Day, Day] {
  const from = a.date("from");
  if (from === null) throw new ToolArgumentError("需要 from");
  const to = a.date("to");
  if (to === null) throw new ToolArgumentError("需要 to");
  if (to < from) throw new ToolArgumentError("to 不能早於 from");
  if (to - from >= maxDays) throw new ToolArgumentError(`日期範圍最多 ${maxDays} 天`);
  return [from, to];
}

function until(a: Args, repeat: string, start: Day): string | null {
  const end = a.date("repeat_until");
  if (end === null) return null;
  if (repeat === "None") throw new ToolArgumentError("repeat_until 只用於重複的項目");
  if (end < start) throw new ToolArgumentError(`repeat_until 不能早於開始的日子 ${isoOf(start)}`);
  return isoOf(end);
}

/** An end has to come after its start, and only an event of whole days runs over several, with no hour and no repeat. */
function checkStretch(r: Row): void {
  const end = r.endDate as string | null;
  if (end) {
    if (r.type !== "event") throw new ToolArgumentError("只有日程可以跨天");
    if (end <= String(r.date)) throw new ToolArgumentError("end_date 要在 date 之後");
    if (r.time !== null || r.repeat !== "None") throw new ToolArgumentError("跨天的日程只算整天，不能有 time 或 repeat");
  }
  if (r.endTime !== null && r.endTime !== undefined) {
    if (r.type !== "event") throw new ToolArgumentError("只有日程有結束時間");
    if (r.time === null || r.time === undefined) throw new ToolArgumentError("要有 time 才能有 end_time");
    if (Number(r.endTime) <= Number(r.time)) throw new ToolArgumentError("end_time 要在 time 之後");
  }
}

function created(j: Journal, a: Args, now: number): { row: Row; tags: string[] } {
  const type = a.required("type");
  if (!CREATABLE.includes(type)) throw new ToolArgumentError(`type 只能是 ${CREATABLE.join(", ")}`);
  const scheduled = SCHEDULED.has(type);
  const date = a.date("date") ?? today();
  let title = clip(a.optional("title") ?? "", MAX_TITLE);
  let body = clip(a.optional("body") ?? "", MAX_BODY);
  if (scheduled && !title) throw new ToolArgumentError("待辦和日程需要 title");
  if (!scheduled && !body) {
    if (!title) throw new ToolArgumentError("日記和筆記需要 body");
    body = title;
    title = "";
  }
  const t = scheduled ? a.time("time") : null;
  const asked = scheduled ? a.int("remind_before_minutes") : null;
  if (asked !== null && asked >= 0 && t === null) throw new ToolArgumentError("要提醒需要先有 time；請問用戶幾點");
  if (asked !== null && (asked < -1 || asked > 10_080)) throw new ToolArgumentError("remind_before_minutes 要在 -1 到 10080 之間");
  const remind = t === null || asked === -1 ? null : asked !== null ? asked : type === "event" ? EVENT_REMIND_MINUTES : 0;
  const repeat = scheduled ? a.repeat("repeat") ?? "None" : "None";
  const tags = normalizeTags(a.strings("tags") ?? []).slice(0, MAX_TAGS);
  const category = categoryOf(j, a);
  if (a.bool("undated") === true && type === "todo") {
    return { row: newRecord(type, isoOf(date), now, { title, body, undated: 1, category }), tags };
  }
  const row = newRecord(type, isoOf(date), now, {
    title, body, time: t,
    endTime: type === "event" ? a.time("end_time") : null,
    endDate: type === "event" ? (a.date("end_date") === null ? null : isoOf(a.date("end_date")!)) : null,
    repeat, repeatUntil: until(a, repeat, date), remindBefore: remind, category,
  });
  checkStretch(row);
  return { row, tags };
}

function updated(j: Journal, before: Row, a: Args): { row: Row; tags: string[] | null } {
  const kind = String(before.type);
  if (LEDGER.has(kind)) throw new ToolArgumentError("功過格是用戶自己的，不能改");
  const scheduled = SCHEDULED.has(kind);
  const r: any = { ...before };
  const title = a.optional("title");
  if (title !== null) r.title = clip(title, MAX_TITLE);
  if (a.has("body")) r.body = clip(a.optional("body") ?? "", MAX_BODY);
  const d = a.date("date");
  if (d !== null) {
    const iso = isoOf(d);
    r.date = iso;
    if (r.repeatUntil && r.repeatUntil < iso) r.repeatUntil = null;
    r.undated = 0;
  }
  if (a.bool("undated") === true) {
    if (kind !== "todo") throw new ToolArgumentError("只有待辦可以不定日子");
    Object.assign(r, { undated: 1, time: null, endTime: null, repeat: "None", repeatUntil: null, remindBefore: null });
  }
  if (scheduled) {
    if (a.has("time")) r.time = a.time("time");
    const repeat = a.repeat("repeat");
    if (repeat !== null) Object.assign(r, { repeat, repeatUntil: null });
    if (a.has("repeat_until")) r.repeatUntil = until(a, r.repeat, dayOf(r.date));
    const m = a.int("remind_before_minutes");
    if (m !== null) r.remindBefore = m < 0 ? null : Math.min(m, 10_080);
    if (a.has("end_time")) r.endTime = a.time("end_time");
    if (a.has("end_date")) r.endDate = a.date("end_date") === null ? null : isoOf(a.date("end_date")!);
    // No hour, so nothing to remind before and no hour to end at.
    if (r.time === null || r.time === undefined) Object.assign(r, { remindBefore: null, endTime: null });
    if ((r.undated === 1 || r.undated === true) && (r.time !== null || r.repeat !== "None")) {
      throw new ToolArgumentError("不定日子的待辦沒有 time 和 repeat；要給它 date");
    }
    checkStretch(r);
  }
  if (a.has("category")) r.category = categoryOf(j, a);
  if (scheduled && !String(r.title ?? "").trim()) throw new ToolArgumentError("待辦和日程需要 title");
  const row = recordRow(r);
  if (JSON.stringify(row) === JSON.stringify(recordRow(before as any)) && !a.has("tags")) throw new ToolArgumentError("沒有要修改的欄位");
  const tags = a.strings("tags");
  return { row, tags: tags === null ? null : normalizeTags(tags).slice(0, MAX_TAGS) };
}

/** The day a change to a repeating record takes effect from, or null when it applies to every day. */
function splitDay(r: Row, a: Args): Day | null {
  const from = a.date("from");
  if (from === null) return null;
  if (r.repeat === "None" || from <= dayOf(String(r.date))) return null;
  if (nextOnOrAfter(scheduleOf(r), from) === null) throw new ToolArgumentError(`這個項目在 ${isoOf(from)} 之後沒有安排了`);
  return from;
}

/** The one day of a repeating record to skip, or null when the whole of it goes as asked. */
function onlyDay(r: Row, a: Args): Day | null {
  const only = a.date("only");
  if (only === null) return null;
  if (r.repeat === "None") return null;
  if (!occursOn(r, only)) throw new ToolArgumentError(`這個項目在 ${isoOf(only)} 沒有安排`);
  return only;
}

/** The record that carries a change from [from] on: from the first occurrence that day (or the new date asked for). */
function fresh(j: Journal, before: Row, a: Args, from: Day): { row: Row; tags: string[] | null } {
  const asked = a.date("date");
  const start = asked ?? nextOnOrAfter(scheduleOf(before), from)!;
  if (start < from) throw new ToolArgumentError("新的日期不能早於 from");
  const iso = isoOf(start);
  const base = recordRow({ ...(before as any), date: iso, repeatUntil: before.repeatUntil && String(before.repeatUntil) >= iso ? before.repeatUntil : null });
  try {
    return updated(j, base, a);
  } catch (e) {
    // A new date is already the new start: moving the days on from [from] is a change of its own.
    if (!(e instanceof ToolArgumentError) || !a.has("date")) throw e;
    return { row: base, tags: null };
  }
}

function completion(j: Journal, a: Args): { todo: Row; day: Day; done: boolean } {
  const todo = readable(j, a.required("id"));
  if (todo.type !== "todo") throw new ToolArgumentError("只有待辦可以標記完成");
  const day = a.date("date");
  if (day === null) throw new ToolArgumentError("需要 date");
  if (!occursOn(todo, day)) throw new ToolArgumentError(`這個待辦在 ${isoOf(day)} 沒有安排`);
  return { todo, day, done: a.bool("done") ?? true };
}

function preview(r: Row, tags: string[], action: Preview["action"]): Preview {
  const p: Preview = { action, type: String(r.type), title: String(r.title ?? ""), body: String(r.body ?? ""), date: String(r.date) };
  if (r.time !== null && r.time !== undefined) p.time = Number(r.time);
  if (r.repeat && r.repeat !== "None") p.repeat = String(r.repeat);
  if (r.repeatUntil) p.repeatUntil = String(r.repeatUntil);
  if (r.remindBefore !== null && r.remindBefore !== undefined) p.remindBefore = Number(r.remindBefore);
  if (tags.length) p.tags = tags;
  if (!(r.aiReadable === 1 || (r.aiReadable as unknown) === true)) p.aiReadable = false;
  if (r.category) p.category = String(r.category);
  if (r.endTime !== null && r.endTime !== undefined) p.endTime = Number(r.endTime);
  if (r.endDate) p.endDate = String(r.endDate);
  if (r.undated === 1 || (r.undated as unknown) === true) p.undated = true;
  return p;
}

/** To-dos and events already on that day whose titles look like this one, so the user can avoid a duplicate. */
function similarTo(j: Journal, r: Row): string[] {
  if (!SCHEDULED.has(String(r.type))) return [];
  const day = dayOf(String(r.date));
  const want = String(r.title ?? "").replace(/\s/g, "");
  if ([...want].length < 2) return [];
  return j.occurrences(day, day).map((o) => o.item).filter((o) => {
    const have = o.title.replace(/\s/g, "");
    return [...have].length >= 2 && (have.includes(want) || want.includes(have));
  }).map((o) => o.title + (o.time !== null ? ` ${clock(o.time)}` : ""));
}

function memoryText(a: Args): string {
  const t = clip(a.required("text").trim(), 200);
  if (!t) throw new ToolArgumentError("需要 text");
  return t;
}

function tagChanges(j: Journal, id: string, tags: string[]): Change[] {
  const had = tagsOf(j, id);
  const out: Change[] = [];
  for (const t of had) if (!tags.includes(t)) out.push({ table: "record_tag", key: `${id}${SEP}${t}`, row: null });
  for (const t of tags) if (!had.includes(t)) out.push({ table: "record_tag", key: `${id}${SEP}${t}`, row: { recordId: id, tag: t } });
  return out;
}

const done = (fields: { [k: string]: string } = {}) => JSON.stringify({ status: "done", ...fields });
export const failed = (reason: string) => JSON.stringify({ status: "error", reason });
export const declined = (reason: string) => JSON.stringify({ status: "declined", reason });
export const CONFIRMED = "用戶已在卡片上按了確認，已經寫好；不要再請用戶確認";

/** A card's outcome after the user's yes, saying so in words, as the app's `Outcome.confirmed`. */
export function confirmed(result: string): string {
  try {
    const o = JSON.parse(result);
    return o?.status === "done" ? JSON.stringify({ ...o, confirmed: CONFIRMED }) : result;
  } catch {
    return result;
  }
}

/** The card a changing call shows, worked out as it would be written. */
export function propose(call: ToolCall, j: Journal): Preview {
  const a = new Args(call.arguments);
  const now = Date.now();
  switch (call.name) {
    case CREATE: {
      const { row, tags } = created(j, a, now);
      const p = preview(row, tags, "Create");
      const similar = similarTo(j, row);
      return similar.length ? { ...p, similar } : p;
    }
    case UPDATE: {
      const before = readable(j, a.required("id"));
      const beforeTags = tagsOf(j, String(before.id));
      const from = splitDay(before, a);
      const { row, tags } = from !== null ? fresh(j, before, a, from) : updated(j, before, a);
      return { ...preview(row, tags ?? beforeTags, "Update"), id: String(before.id), before: preview(before, beforeTags, "Update"),
        ...(from !== null ? { from: isoOf(from) } : {}) };
    }
    case DONE: {
      const { todo, day, done: d } = completion(j, a);
      return { ...preview(todo, tagsOf(j, String(todo.id)), d ? "MarkDone" : "MarkUndone"), id: String(todo.id), date: isoOf(day) };
    }
    case DELETE: {
      const r = readable(j, a.required("id"));
      const from = splitDay(r, a);
      const only = onlyDay(r, a);
      return { ...preview(r, tagsOf(j, String(r.id)), "Delete"), id: String(r.id), ...(from !== null ? { from: isoOf(from) } : {}), ...(only !== null ? { only: isoOf(only) } : {}) };
    }
    case REMEMBER:
      return { action: "Create", type: MEMORY, title: memoryText(a) };
    default:
      throw new ToolArgumentError(`${call.name} 不需要確認`);
  }
}

export type ToolHost = {
  journal: Journal;
  talk: Talk;
  threadId: string;
  ask(source: string, question: string): Promise<BookAnswer>;
  /** The books, for checking a source against its text and reading a passage whole; null where there are none. */
  library: Library | null;
};

/** Carries [call] out on the rows as they stand: what to tell the model, and what to write with it. */
export async function execute(call: ToolCall, host: ToolHost): Promise<Done> {
  const j = host.journal;
  const now = Date.now();
  try {
    const a = new Args(call.arguments);
    switch (call.name) {
      case QUERY: return { outcome: query(j, a), changes: [] };
      case AGENDA: return { outcome: agendaOf(j, a), changes: [] };
      case LUNAR: return { outcome: lunarDays(a), changes: [] };
      case ASK: return { outcome: await ask(a, host), changes: [] };
      case READ_PASSAGE: return { outcome: await readPassage(a, host.library), changes: [] };
      case CHOICES: {
        const c = choicesOf(call.arguments);
        if (!c) throw new ToolArgumentError("options 需要 2–4 個不同的簡短選項");
        return { outcome: done({ note: "選項已顯示給用戶：" + c.options.join("／") + "。等用戶點選，這一輪不要再說話。" }), changes: [] };
      }
      case REMEMBER: {
        const id = crypto.randomUUID();
        const row = memoryRow(id, memoryText(a), "assistant", now, now, host.threadId);
        return { outcome: done({ id, text: String(row.text) }), changes: [{ table: "memory", key: id, row }] };
      }
      case FORGET: return forget(host.talk.memories, a);
      case CREATE: {
        const { row, tags } = created(j, a, now);
        const id = String(row.id);
        const changes: Change[] = [{ table: "record", key: id, row }, ...tags.map((t) => ({ table: "record_tag", key: `${id}${SEP}${t}`, row: { recordId: id, tag: t } }))];
        return { outcome: done({ id, date: String(row.date) }), changes };
      }
      case UPDATE: {
        const before = readable(j, a.required("id"));
        const id = String(before.id);
        const from = splitDay(before, a);
        if (from !== null) {
          const { row, tags } = fresh(j, before, a, from);
          const changes = split(j, before, row, from, now);
          const freshId = String(changes[1].key);
          if (tags) {
            // The new one's tags as asked, in place of the old one's that the split carried over.
            const carried = changes.filter((c) => c.table === "record_tag" && c.key.startsWith(freshId + SEP));
            const keep = changes.filter((c) => !carried.includes(c));
            keep.push(...tags.map((t) => ({ table: "record_tag", key: `${freshId}${SEP}${t}`, row: { recordId: freshId, tag: t } })));
            return { outcome: done({ id: freshId, date: String(changes[1].row!.date), note: `原來的記錄 ${id} 到 ${isoOf(from - 1)} 為止；從 ${changes[1].row!.date} 起是新的這條` }), changes: keep };
          }
          return { outcome: done({ id: freshId, date: String(changes[1].row!.date), note: `原來的記錄 ${id} 到 ${isoOf(from - 1)} 為止；從 ${changes[1].row!.date} 起是新的這條` }), changes };
        }
        const { row, tags } = updated(j, before, a);
        return { outcome: done({ id, date: String(row.date) }), changes: [...saved(j, row, now), ...(tags ? tagChanges(j, id, tags) : [])] };
      }
      case DONE: {
        const { todo, day, done: d } = completion(j, a);
        const id = String(todo.id);
        const iso = isoOf(day);
        let changes: Change[];
        if (d) changes = [{ table: "record_done", key: `${id}${SEP}${iso}`, row: doneRow(id, iso, now) }];
        // A one-off's mark goes whatever day it was left on; a repeating one's only that day's.
        else if (todo.repeat === "None") changes = j.rows.filter((o) => o.table === "record_done" && o.row && o.key.split(SEP)[0] === id).map((o) => ({ table: "record_done", key: o.key, row: null }));
        else changes = [{ table: "record_done", key: `${id}${SEP}${iso}`, row: null }];
        return { outcome: done({ id, date: iso }), changes };
      }
      case DELETE: {
        const r = readable(j, a.required("id"));
        const id = String(r.id);
        const only = onlyDay(r, a);
        const from = splitDay(r, a);
        if (only !== null) {
          return { outcome: done({ id, skipped: isoOf(only) }), changes: [{ table: "record_skip", key: `${id}${SEP}${isoOf(only)}`, row: skipRow(id, isoOf(only)) }] };
        }
        if (from !== null) {
          return { outcome: done({ id, kept_until: isoOf(from - 1) }), changes: [{ table: "record", key: id, row: recordRow({ ...(r as any), repeatUntil: isoOf(from - 1), updatedAt: now }) }] };
        }
        return { outcome: done({ id }), changes: deletionOf(id, j.rows) };
      }
      default:
        return { outcome: failed(`沒有這個工具：${call.name}`), changes: [] };
    }
  } catch (e) {
    if (e instanceof ToolArgumentError) return { outcome: failed(e.message), changes: [] };
    throw e;
  }
}

// Reading.

function recordJson(r: Record, tags: string[], categoryName: string | undefined): object {
  const o: { [k: string]: unknown } = { id: r.id, type: r.type };
  if (r.title.trim()) o.title = r.title;
  if (r.body.trim()) o.body = clip(r.body, 300);
  if (r.undated) o.undated = true;
  else o.date = r.date;
  if (r.time !== null) o.time = clock(r.time);
  if (r.endTime !== null) o.end_time = clock(r.endTime);
  if (r.endDate) o.end_date = r.endDate;
  if (r.repeat !== "None") o.repeat = repeatId(r.repeat);
  if (r.repeatUntil) o.repeat_until = r.repeatUntil;
  if (tags.length) o.tags = tags;
  if (categoryName) o.category = categoryName;
  if (r.refTitle) o.passage = { title: r.refTitle, ...(r.refQuote ? { quote: clip(r.refQuote, 80) } : {}) };
  return o;
}

function query(j: Journal, a: Args): string {
  const type = a.optional("type");
  if (type !== null && !TYPES.includes(type)) throw new ToolArgumentError(`type 只能是 ${TYPES.join(", ")}`);
  const from = a.date("from");
  const to = a.date("to");
  const text = a.optional("text")?.toLowerCase() ?? null;
  const limit = Math.min(50, Math.max(1, a.int("limit") ?? 20));
  const names = new Map([...j.categories.values()].map((c) => [c.id, c.name]));
  const out = [...j.records.values()]
    .filter((r) => r.aiReadable && TYPES.includes(r.type))
    .filter((r) => type === null || r.type === type)
    .filter((r) => from === null || r.date >= isoOf(from))
    .filter((r) => to === null || r.date <= isoOf(to))
    .filter((r) => text === null || `${r.title}\n${r.body}\n${tagsOf(j, r.id).join(" ")}`.toLowerCase().includes(text))
    .sort((x, y) => (x.date < y.date ? 1 : x.date > y.date ? -1 : y.createdAt - x.createdAt))
    .slice(0, limit);
  return JSON.stringify(out.map((r) => recordJson(r, tagsOf(j, r.id), r.category ? names.get(r.category) : undefined)));
}

function agendaOf(j: Journal, a: Args): string {
  const [from, to] = range(a, 62);
  const names = new Map([...j.categories.values()].map((c) => [c.id, c.name]));
  const occ = j.occurrences(from, to).filter((o) => o.item.aiReadable).sort((x, y) => x.day - y.day || (x.item.time ?? -1) - (y.item.time ?? -1));
  return JSON.stringify(occ.map((o) => {
    const r = o.item;
    const out: { [k: string]: unknown } = { id: r.id, type: r.type, title: r.title, date: isoOf(o.day) };
    if (r.time !== null) out.time = clock(r.time);
    if (r.endTime !== null) out.end_time = clock(r.endTime);
    if (r.endDate) out.end_date = r.endDate;
    if (r.type === "todo") out.done = o.done;
    if (r.repeat !== "None") out.repeat = repeatId(r.repeat);
    if (r.repeatUntil) out.repeat_until = r.repeatUntil;
    if (r.body.trim()) out.note = clip(r.body, 120);
    const c = r.category ? names.get(r.category) : undefined;
    if (c) out.category = c;
    return out;
  }));
}

function lunarDays(a: Args): string {
  const want = a.int("lunar_day");
  if (want !== null && (want < 1 || want > 30)) throw new ToolArgumentError("lunar_day 需要 1–30");
  const holyOnly = a.bool("holy_only") === true;
  const [from, to] = range(a, want !== null || holyOnly ? 400 : 62);
  const out: object[] = [];
  for (let d = from; d <= to; d++) {
    const l = lunarOf(d);
    if (!l) continue;
    const holy = holyDayOn(d);
    if (want !== null && l.day !== want) continue;
    if (holyOnly && !holy) continue;
    const o: { [k: string]: string } = { date: isoOf(d), lunar: lunarMonthName(l) + lunarDayName(l) };
    if (holy) o.holy_day = holy.name;
    if (isFastDay(d, "Six")) o.fast_day = "六齋日、十齋日";
    else if (isFastDay(d, "Ten")) o.fast_day = "十齋日";
    out.push(o);
  }
  return JSON.stringify(out);
}

async function ask(a: Args, host: ToolHost): Promise<string> {
  const source = a.required("source");
  if (!BOOKS.some((b) => b.id === source)) throw new ToolArgumentError("source 只能是 " + BOOKS.map((b) => b.id).join(" 或 "));
  let got: BookAnswer;
  try {
    got = await host.ask(source, a.required("question"));
  } catch (e) {
    return failed((e as Error).message || "這個來源暫時不能用");
  }
  const o: { [k: string]: unknown } = { source, answer: got.answer };
  if (got.faithful !== null) {
    o.faithful = got.faithful;
    if (!got.faithful) o.faithful_note = "這個來源說有引文未能與原文逐字核對；轉述時不要當成逐字原文";
  }
  // Each source checked against the book's own text: verified only where its words are found in a paragraph.
  o.sources = await Promise.all(got.sources.map(async (s) => {
    const out: { [k: string]: unknown } = { n: s.n, title: s.title, book: s.book, excerpt: clip(original(s.excerpt), EXCERPT_CHARS) };
    let paragraph: number | null = null;
    try {
      const id = host.library ? await host.library.articleIdForSource(s.ref) : null;
      const found = id ? await host.library!.article(id) : null;
      if (found) {
        out.articleId = found.article.id;
        paragraph = locate(found.article.paras, s.excerpt);
        if (paragraph !== null) out.paragraph = paragraph;
      }
    } catch {
      // A book that did not come is left unchecked, as a book not on the phone is.
    }
    if (s.ref) out.ref = s.ref;
    out.verified = paragraph !== null;
    return out;
  }));
  return JSON.stringify(o);
}

async function readPassage(a: Args, library: Library | null): Promise<string> {
  const id = a.required("article_id");
  const got = library ? await library.article(id).catch(() => null) : null;
  if (!got) return failed("書裡沒有這一篇");
  const { book, article } = got;
  const from = Math.max(0, a.int("paragraph") ?? 0);
  const count = Math.min(MAX_PASSAGES, Math.max(1, a.int("count") ?? 1));
  const wanted = article.paras.map((p, i) => ({ i, orig: p[1], trans: p[2] ?? null })).filter((p) => p.i >= from).slice(0, count);
  if (!wanted.length) return failed(`這一篇沒有第 ${from} 段`);
  let room = PASSAGE_CHARS;
  const read: { i: number; orig: string; trans: string | null; text: string }[] = [];
  for (const p of wanted) {
    if (room <= 0) break;
    const text = clip(p.orig, room);
    room -= [...text].length;
    read.push({ ...p, text });
  }
  const cut = read.length < wanted.length || read.some((p) => p.text.length < p.orig.length);
  const o: { [k: string]: unknown } = {
    articleId: article.id, article: article.title, book: book.title,
    paragraphs: read.map((p) => ({ paragraph: p.i, text: p.text, ...(p.trans?.trim() ? { vernacular: clip(p.trans, PASSAGE_CHARS) } : {}) })),
  };
  if (cut) o.cut = true;
  if (article.paras.length - 1 > read[read.length - 1].i) o.more = true;
  o.note = "書裡的原文，可以逐字引用並標 [n]；白話是書裡的白話，不是原文。";
  o.sources = read.map((p, n) => ({ n: n + 1, title: article.title, book: book.title, excerpt: clip(p.text, EXCERPT_CHARS), articleId: article.id, paragraph: p.i, verified: true }));
  return JSON.stringify(o);
}

function forget(memories: Memory[], a: Args): Done {
  const id = a.optional("id");
  const text = a.optional("text");
  let gone: Memory[];
  if (id !== null) gone = memories.filter((m) => m.id === id);
  else if (text !== null) gone = memories.filter((m) => m.text.includes(text)).slice(0, 5);
  else throw new ToolArgumentError("需要 id 或 text");
  if (!gone.length) return { outcome: failed("「關於我」裡沒有這件事" + (text ? `：${text}` : "")), changes: [] };
  return { outcome: done({ forgotten: gone.map((m) => m.text).join("；"), note: "已刪除" }), changes: gone.map((m) => ({ table: "memory", key: m.id, row: null })) };
}

// The sources of one turn, numbered on through its tool calls (the app's TurnSources).

function sourcesOf(o: any): any[] {
  return Array.isArray(o?.sources) ? o.sources.filter((s: unknown) => s && typeof s === "object") : [];
}

export function sourceCount(outcome: string): number {
  try {
    return sourcesOf(JSON.parse(outcome)).length;
  } catch {
    return 0;
  }
}

/** [outcome] with its sources, and the marks in its relayed answer, numbered on from [from]. */
export function renumber(outcome: string, from: number): string {
  if (from <= 0) return outcome;
  let o: any;
  try {
    o = JSON.parse(outcome);
  } catch {
    return outcome;
  }
  const sources = sourcesOf(o);
  if (!sources.length) return outcome;
  const known = new Set(sources.map((s) => s.n).filter((n) => Number.isInteger(n)));
  const out = { ...o, sources: sources.map((s) => (Number.isInteger(s.n) ? { ...s, n: s.n + from } : s)) };
  if (typeof o.answer === "string") out.answer = o.answer.replace(/\[(\d{1,2})]/g, (m: string, n: string) => (known.has(Number(n)) ? `[${Number(n) + from}]` : m));
  return JSON.stringify(out);
}
