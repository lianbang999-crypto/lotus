// The journal as the rows the vault holds tell it: what each day holds and what is left to do, worked out as the
// app's Agenda works it out (feature/journal/Agenda.kt), read only for now.

import { type SittingRow, sittingsOf } from "./practice.ts";
import type { Position } from "./marks.ts";
import type { Opened } from "./vault.ts";
import {
  type Day, type FastDays, type Repeat, dayOf, holyDayOn, isFastDay, lunarDayName, lunarMonthName, lunarOf, nextOnOrAfter, occurrences, solarTermOn,
} from "./days.ts";

export type Record = {
  id: string;
  type: string;
  title: string;
  body: string;
  date: string;
  time: number | null;
  repeat: Repeat;
  repeatUntil: string | null;
  remindBefore: number | null;
  category: string | null;
  createdAt: number;
  updatedAt: number;
  endTime: number | null;
  endDate: string | null;
  undated: boolean;
  aiReadable: boolean;
  refTitle: string | null;
  refQuote: string | null;
  /** A reading note's article and paragraph, the run it marks (`PassageMark`) and the text's version. */
  refArticle: string | null;
  refParagraph: number | null;
  data: string | null;
  refHash: string | null;
};

export type Category = { id: string; name: string; color: string; sortOrder: number };

export type Occurrence = { item: Record; day: Day; done: boolean };

export type Sticker = { id: string; day: Day; key: string; x: number; y: number; createdAt: number };

const REPEATS: Repeat[] = ["None", "Daily", "Weekly", "Monthly", "Yearly", "LunarMonthly", "LunarYearly"];

function recordOf(r: any): Record | null {
  if (typeof r?.id !== "string" || typeof r.type !== "string" || typeof r.date !== "string") return null;
  return {
    id: r.id,
    type: r.type,
    title: r.title ?? "",
    body: r.body ?? "",
    date: r.date,
    time: typeof r.time === "number" ? r.time : null,
    repeat: REPEATS.includes(r.repeat) ? r.repeat : "None",
    repeatUntil: r.repeatUntil ?? null,
    remindBefore: typeof r.remindBefore === "number" ? r.remindBefore : null,
    category: r.category ?? null,
    createdAt: Number(r.createdAt ?? 0),
    updatedAt: Number(r.updatedAt ?? 0),
    endTime: typeof r.endTime === "number" ? r.endTime : null,
    endDate: r.endDate ?? null,
    undated: r.undated === 1 || r.undated === true,
    aiReadable: r.aiReadable === 1 || r.aiReadable === true,
    refTitle: r.refTitle ?? null,
    refQuote: r.refQuote ?? null,
    refArticle: typeof r.refArticle === "string" ? r.refArticle : null,
    refParagraph: typeof r.refParagraph === "number" ? r.refParagraph : null,
    data: typeof r.data === "string" ? r.data : null,
    refHash: typeof r.refHash === "string" ? r.refHash : null,
  };
}

/** A setting a device shares, unwrapped from its tagged value ({"s": …}, {"b": …}…). */
function settingOf(v: any): unknown {
  if (!v || typeof v !== "object") return undefined;
  for (const k of ["s", "b", "i", "l", "f"]) if (k in v) return v[k];
  return undefined;
}

export class Journal {
  readonly records = new Map<string, Record>();
  readonly categories = new Map<string, Category>();
  /** Done marks, as `recordId U+001F day`. */
  private done = new Set<string>();
  private skipped = new Set<string>();
  readonly settings = new Map<string, unknown>();
  readonly stickers: Sticker[] = [];
  /** Where the reader left each article (`reading_position`). */
  readonly positions = new Map<string, Position>();
  /** The articles opened on each day, as `day U+001F articleId` → when first opened (`reading_day`). */
  readonly readDays = new Map<string, number>();
  /** Every sitting with its devices' parts (`recitation_session`, `recitation_part`). */
  readonly sittings: Map<string, SittingRow>;

  readonly rows: Opened[];

  constructor(rows: Opened[]) {
    this.rows = rows;
    this.sittings = sittingsOf(rows);
    for (const o of rows) {
      if (o.row === null) continue;
      switch (o.table) {
        case "record": {
          const r = recordOf(o.row);
          if (r) this.records.set(r.id, r);
          break;
        }
        case "category":
          if (typeof o.row.id === "string") {
            this.categories.set(o.row.id, { id: o.row.id, name: o.row.name ?? "", color: o.row.color ?? "", sortOrder: Number(o.row.sortOrder ?? 0) });
          }
          break;
        case "record_done":
          this.done.add(`${o.row.recordId}\u001f${o.row.day}`);
          break;
        case "record_skip":
          this.skipped.add(`${o.row.recordId}\u001f${o.row.day}`);
          break;
        case "sticker":
          if (typeof o.row.id === "string" && typeof o.row.date === "string" && typeof o.row.key === "string") {
            const clamp = (v: unknown) => Math.min(1, Math.max(0, Number(v) || 0));
            this.stickers.push({ id: o.row.id, day: dayOf(o.row.date), key: o.row.key, x: clamp(o.row.x), y: clamp(o.row.y), createdAt: Number(o.row.createdAt ?? 0) });
          }
          break;
        case "setting":
          this.settings.set(o.key, settingOf(o.row.v));
          break;
        case "reading_position":
          if (typeof o.row.articleId === "string") {
            this.positions.set(o.row.articleId, {
              articleId: o.row.articleId, paragraph: Number(o.row.paragraph ?? 0), offset: Number(o.row.offset ?? 0),
              contentHash: String(o.row.contentHash ?? ""), updatedAt: Number(o.row.updatedAt ?? 0),
            });
          }
          break;
        case "reading_day":
          if (typeof o.row.day === "string" && typeof o.row.articleId === "string") this.readDays.set(`${o.row.day}\u001f${o.row.articleId}`, Number(o.row.firstAt ?? 0));
          break;
      }
    }
  }

  /** The stickers put on days from [from] to [to], by day, in the order they were put down. */
  stickersBetween(from: Day, to: Day): Map<Day, Sticker[]> {
    const out = new Map<Day, Sticker[]>();
    for (const s of [...this.stickers].sort((a, b) => a.createdAt - b.createdAt)) {
      if (s.day < from || s.day > to) continue;
      out.set(s.day, [...(out.get(s.day) ?? []), s]);
    }
    return out;
  }

  /** The days record [id] is marked done on, as the keys of their `record_done` rows. */
  doneKeysOf(id: string): string[] {
    return [...this.done].filter((k) => k.split("\u001f")[0] === id);
  }

  /** Whether [id] is marked done on [day] (a one-off on its own day). */
  isDone(id: string, day: string): boolean {
    return this.done.has(`${id}\u001f${day}`);
  }

  /** The rows of record [id] and of what goes with it, as they stand, to put back what a deletion took. */
  rowsOf(id: string): { table: string; key: string; row: any }[] {
    return this.rows.filter((o) => o.row !== null && (o.table === "record" ? o.key === id : ["record_tag", "record_done", "record_skip", "file"].includes(o.table) &&
      (o.table === "file" ? o.key.startsWith(`photo/${id}/`) : o.key.split("\u001f")[0] === id)));
  }

  get fastDays(): FastDays {
    const v = this.settings.get("journal.fastDays");
    return v === "None" || v === "Six" || v === "Ten" ? v : "Ten";
  }

  get lunarShown(): boolean {
    return this.settings.get("journal.lunar") !== false;
  }

  /** 每天都標農曆 (`journal.lunarDaily`, shared): every day its lunar day, not only 初一 and 十五. */
  get lunarEveryDay(): boolean {
    return this.settings.get("journal.lunarDaily") === true;
  }

  /** To-dos and events from [from] to [to], each on the days it occurs, a stretch on each of its days. */
  occurrences(from: Day, to: Day): Occurrence[] {
    const out: Occurrence[] = [];
    for (const r of this.records.values()) {
      if ((r.type !== "todo" && r.type !== "event") || r.undated) continue;
      const start = dayOf(r.date);
      if (r.endDate) {
        const end = dayOf(r.endDate);
        for (let d = Math.max(start, from); d <= Math.min(end, to); d++) out.push({ item: r, day: d, done: false });
        continue;
      }
      const days = occurrences({ start, repeat: r.repeat, until: r.repeatUntil ? dayOf(r.repeatUntil) : null }, from, to);
      for (const d of days) {
        if (this.skipped.has(`${r.id}\u001f${isoDay(d)}`)) continue;
        out.push({ item: r, day: d, done: r.type === "todo" && this.done.has(`${r.id}\u001f${isoDay(d)}`) });
      }
    }
    return out.sort(byTime);
  }

  /** Diaries, notes and the like dated [day]. The 功過格's beans are not among them: a day says only that it has some. */
  writtenOn(day: Day): Record[] {
    const iso = isoDay(day);
    return [...this.records.values()]
      .filter((r) => r.date === iso && r.type !== "todo" && r.type !== "event" && !isLedger(r))
      .sort((a, b) => a.createdAt - b.createdAt);
  }

  hasLedger(day: Day): boolean {
    const iso = isoDay(day);
    for (const r of this.records.values()) if (r.date === iso && isLedger(r)) return true;
    return false;
  }

  /** Days from [from] to [to] that hold a diary or note, for the month's marks. */
  writtenDays(from: Day, to: Day): Map<Day, Record[]> {
    const out = new Map<Day, Record[]>();
    for (const r of this.records.values()) {
      if (r.type === "todo" || r.type === "event" || isLedger(r)) continue;
      const d = dayOf(r.date);
      if (d < from || d > to) continue;
      out.set(d, [...(out.get(d) ?? []), r]);
    }
    return out;
  }

  /**
   * Every one-off to-do not done: what is coming, then those on no day (the latest written first), then what has
   * passed, the latest first. What repeats has no one day to be left undone, so it is not here.
   */
  undoneTodos(today: Day): Occurrence[] {
    const list = [...this.records.values()].filter((r) => r.type === "todo" && r.repeat === "None" && !this.done.has(`${r.id}\u001f${r.date}`));
    const occ = list.map((r) => ({ item: r, day: dayOf(r.date), done: false }));
    const undated = occ.filter((o) => o.item.undated).sort((a, b) => b.item.createdAt - a.item.createdAt);
    const dated = occ.filter((o) => !o.item.undated);
    const coming = dated.filter((o) => o.day >= today).sort((a, b) => a.day - b.day || byTime(a, b));
    const past = dated.filter((o) => o.day < today).sort((a, b) => b.day - a.day || byTime(a, b));
    return [...coming, ...undated, ...past];
  }

  /** The one-off to-dos done, the latest first. */
  doneTodos(): Occurrence[] {
    return [...this.records.values()]
      .filter((r) => r.type === "todo" && r.repeat === "None" && this.done.has(`${r.id}\u001f${r.date}`))
      .map((r) => ({ item: r, day: dayOf(r.date), done: true }))
      .sort((a, b) => b.day - a.day || b.item.updatedAt - a.item.updatedAt);
  }

  /** The next day a repeating item comes on or after [day], for saying when it comes again. */
  nextOf(r: Record, day: Day): Day | null {
    return nextOnOrAfter({ start: dayOf(r.date), repeat: r.repeat, until: r.repeatUntil ? dayOf(r.repeatUntil) : null }, day);
  }
}

function isLedger(r: Record): boolean {
  return r.type === "merit" || r.type === "fault" || r.type === "reflection";
}

/** As the app orders a day: what has no hour first, then by the hour, then as written. */
function byTime(a: Occurrence, b: Occurrence): number {
  const ta = a.item.time;
  const tb = b.item.time;
  if ((ta === null) !== (tb === null)) return ta === null ? -1 : 1;
  return (ta ?? 0) - (tb ?? 0) || a.item.createdAt - b.item.createdAt;
}

export function isoDay(day: Day): string {
  return new Date(day * 86_400_000).toISOString().slice(0, 10);
}

/** What a month cell shows by its number, as the app's `lunarLabel`: unless [everyDay], quiet months mark only what is looked for. */
export function lunarLabel(day: Day, fast: FastDays, everyDay = false): { text: string | null; holy: boolean; fast: boolean } | null {
  const l = lunarOf(day);
  if (!l) return null;
  const isFast = isFastDay(day, fast);
  const holy = holyDayOn(day);
  const term = solarTermOn(day);
  if (holy) return { text: holy.short, holy: true, fast: isFast };
  if (term) return { text: term, holy: false, fast: isFast };
  if (l.day === 1) return { text: lunarMonthName(l), holy: false, fast: isFast };
  if (everyDay || l.day === 15) return { text: lunarDayName(l), holy: false, fast: isFast };
  return isFast ? { text: null, holy: false, fast: true } : null;
}

const STEMS = "甲乙丙丁戊己庚辛壬癸";
const BRANCHES = "子丑寅卯辰巳午未申酉戌亥";

/** 丙午年 九月十九 · 霜降 · 觀世音菩薩出家日 · 齋日 */
export function lunarLine(day: Day, fast: FastDays): string | null {
  const l = lunarOf(day);
  if (!l) return null;
  const n = (((l.year - 4) % 60) + 60) % 60;
  const parts = [`${STEMS[n % 10]}${BRANCHES[n % 12]}年 ${lunarMonthName(l)}${lunarDayName(l)}`];
  const term = solarTermOn(day);
  if (term) parts.push(term);
  const holy = holyDayOn(day);
  if (holy) parts.push(holy.name);
  if (isFastDay(day, fast)) parts.push("齋日");
  return parts.join(" · ");
}

/** Lifebear's 48, in the app's order, by key (c01…c48), and the colours from before them. */
const PALETTE = [
  "#000000", "#86939D", "#81665C", "#AE968B", "#F6B7A1", "#F79D8E",
  "#F0808D", "#ED4E60", "#E60922", "#9F0012", "#6C000C", "#B04B00",
  "#EC6F00", "#F7941F", "#FFBD0C", "#FFD52D", "#E2E033", "#C2D307",
  "#9AA615", "#2A772D", "#50A954", "#53CD87", "#0EAE95", "#009570",
  "#005E66", "#06869E", "#09A4C1", "#58C8DF", "#8AD8F9", "#4CBFEF",
  "#1780C9", "#032891", "#234CAD", "#425FC9", "#6883E5", "#81A6F1",
  "#B0A7F2", "#877BDE", "#6E4EE3", "#5426BC", "#9017C9", "#C863EE",
  "#ED65EC", "#E015DE", "#AF005E", "#D41485", "#FE74C3", "#FF97D1",
];
const EARLIER: { [k: string]: number } = {
  rose: 46, purple: 39, blue: 34, green: 20, brown: 3, slate: 2, orange: 12, teal: 25, indigo: 33, pink: 47, olive: 19, gold: 15,
};

export function colorOf(key: string | null | undefined): string {
  const m = key?.match(/^c(\d\d)$/);
  if (m) {
    const n = Number(m[1]);
    if (n >= 1 && n <= 48) return PALETTE[n - 1];
  }
  const e = key ? EARLIER[key] : undefined;
  return e ? PALETTE[e - 1] : PALETTE[1];
}

function luminance(hex: string): number {
  const c = [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16) / 255).map((v) => (v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4));
  return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2];
}

/** Words on a bar of [hex]: white where they read at 4.5:1, else black, as the app's `onShade`. */
export function onShade(hex: string): string {
  return (1.05 / (luminance(hex) + 0.05)) >= 4.5 ? "#FFFFFF" : "#000000";
}

/** 9:30, 14:05 */
export function clock(minutes: number): string {
  return `${Math.floor(minutes / 60)}:${String(minutes % 60).padStart(2, "0")}`;
}
