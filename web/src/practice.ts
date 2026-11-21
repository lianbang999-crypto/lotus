// 功課 on the web, as the app keeps it (data/Practices.kt, data/Settings.kt, feature/nianfo/RecitationCounter.kt), so a
// count made here is the same count on the phone:
//   a 功課's counts hang on its id, worked out from the name it was first written under (`PracticeId`), never on the
//   name, so the same 功課 written on two devices is one;
//   the 功課 of one's own, their names, units and goals are the shared settings `counter.phrases`, `counter.names`,
//   `counter.units` and `counter.goals`; which one is being counted and how much a tap counts are this browser's;
//   a sitting (`recitation_session`) counts the sum of its devices' parts (`recitation_part`), and this browser only
//   ever writes its own part, so two devices counting at once lose nothing when they meet;
//   counts go one at a time and in order, each written before the next, and the number shown is the number kept.
// Nothing is compared, ranked or counted in a row; listening or a scheduled practice is never recitation.

import type { Opened } from "./vault.ts";
import { type Change, SEP } from "./rows.ts";

/** The three every practitioner knows, whose ids are written out so they read plainly in the data. */
const BUILT_IN: [string, string][] = [["阿彌陀佛", "amituofo"], ["南無阿彌陀佛", "namo-amituofo"], ["南無觀世音菩薩", "namo-guanyin"]];
/** Two the app once offered, kept so a 功課 counted under one still reads by its name (ids held by web/test/practice.test.ts). */
const ONCE_OFFERED: [string, string][] = [["南無大勢至菩薩", "own-674043cc47d982da"], ["南無地藏王菩薩", "own-1c6b4c5dfdeb68b5"]];

export const PRACTICES = BUILT_IN.map(([, id]) => id);
export const DEFAULT_PRACTICE = "namo-amituofo";
const OWN = "own-";
const DIGITS = 16;
/** A name's longest, and how many of one's own are kept (`CounterSettings.MAX_LENGTH`, `MAX_OWN`). */
export const MAX_NAME = 24;
export const MAX_OWN = 12;
export const MAX_UNIT_WORD = 4;
/** How many days, today among them, a count can still be set right. */
export const EDIT_DAYS = 7;
/** A pause longer than this starts a new sitting. */
export const IDLE_MS = 10 * 60_000;
const MAX_ENTRIES = 2_000;

export const isId = (text: string) => PRACTICES.includes(text) || (text.startsWith(OWN) && text.length === OWN.length + DIGITS);

/** The id of a 功課 first written down as [name]. */
export async function practiceIdOf(name: string): Promise<string> {
  const known = BUILT_IN.find(([n]) => n === name);
  if (known) return known[1];
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(name)));
  return OWN + Array.from(digest, (b) => b.toString(16).padStart(2, "0")).join("").slice(0, DIGITS);
}

const KNOWN = new Map([...BUILT_IN, ...ONCE_OFFERED].map(([name, id]) => [id, name]));

/** A name as typed, made ready to keep: one line, trimmed, not too long; null if nothing is left. */
export function cleanName(text: string): string | null {
  const t = [...text.replace(/\s+/g, " ").trim()].slice(0, MAX_NAME).join("");
  return t || null;
}

// Units.

export type Unit = { kind: "sheng" | "bian" | "bai" | "own"; word: string | null };

/** A unit as kept (`sheng`, `bian`, `bai`, or `own:<word>`); anything else is 聲. */
export function unitOf(key: string | undefined): Unit {
  if (key?.startsWith("own:")) return { kind: "own", word: key.slice(4) || null };
  return { kind: key === "bian" || key === "bai" ? key : "sheng", word: null };
}

export const unitKey = (u: Unit) => (u.kind === "own" ? `own:${u.word ?? ""}` : u.kind);

/** What a unit is said as: 聲, 遍, 拜, or the user's own word. */
export const unitWord = (u: Unit) => (u.kind === "sheng" ? "聲" : u.kind === "bian" ? "遍" : u.kind === "bai" ? "拜" : u.word ?? "次");

/** A word typed for a unit, made ready to keep: no spaces or marks, at most four characters. */
export function cleanUnitWord(text: string): string | null {
  const t = [...text].filter((c) => !/\s|\p{Cc}/u.test(c)).slice(0, MAX_UNIT_WORD).join("");
  return t || null;
}

/** A first guess from the name, which the user can change as they add it. */
export function guessUnit(name: string): Unit["kind"] {
  if (/拜|禮/.test(name)) return "bai";
  if (/經|经|咒|懺|忏|文|偈|論|论|讚|赞|疏|鈔|钞|品/.test(name)) return "bian";
  return "sheng";
}

/** A goal until the user sets one: a string of beads for a name or a bow, one reading of a sutra, none for one's own unit. */
export const defaultGoal = (u: Unit) => (u.kind === "sheng" || u.kind === "bai" ? 108 : u.kind === "bian" ? 1 : 0);

// The shared settings.

export const OWN_KEY = "counter.phrases";
export const NAMES_KEY = "counter.names";
export const UNITS_KEY = "counter.units";
export const GOALS_KEY = "counter.goals";

export function pairs(text: unknown): Map<string, string> {
  const out = new Map<string, string>();
  if (typeof text !== "string") return out;
  for (const line of text.split("\n")) {
    const p = line.split("\t");
    if (p.length === 2) out.set(p[0], p[1]);
  }
  return out;
}

export const joinPairs = (map: Map<string, string | number>) => [...map].map(([k, v]) => `${k}\t${v}`).join("\n");

export type Practices = {
  own: string[];
  names: Map<string, string>;
  units: Map<string, string>;
  /** Null until goals were first kept per 功課 on a phone. */
  goals: Map<string, number> | null;
};

/** The shared settings read as the app reads them, a name kept where an id belongs taken as that name's id. */
export async function practicesOf(settings: Map<string, unknown>): Promise<Practices> {
  const names = pairs(settings.get(NAMES_KEY));
  const idOf = async (text: string) => {
    if (isId(text)) return text;
    const id = await practiceIdOf(text);
    if (!names.has(id)) names.set(id, text);
    return id;
  };
  const rekey = async <T>(m: Map<string, T>) => new Map(await Promise.all([...m].map(async ([k, v]) => [await idOf(k), v] as [string, T])));
  const ownText = settings.get(OWN_KEY);
  const own = typeof ownText === "string" ? [...new Set(await Promise.all(ownText.split("\n").filter((x) => x.trim()).map(idOf)))] : [];
  const units = await rekey(pairs(settings.get(UNITS_KEY)));
  const goalText = settings.get(GOALS_KEY);
  const goals = typeof goalText === "string" ? new Map([...(await rekey(pairs(goalText)))].map(([k, v]) => [k, Number.parseInt(v, 10) || 0])) : null;
  return { own, names, units, goals };
}

export const nameOf = (p: Practices, id: string) => p.names.get(id) ?? KNOWN.get(id) ?? id;
export const practiceUnit = (p: Practices, id: string) => unitOf(p.units.get(id));
export const goalOf = (p: Practices, id: string) => p.goals?.get(id) ?? defaultGoal(practiceUnit(p, id));
/** What the picker offers: the three, then the user's own, and the one being counted if it is neither. */
export const choicesOf = (p: Practices, current: string) => [...new Set([...PRACTICES, ...p.own, current])];

/**
 * A 功課 of one's own added as the app's `Settings.addPractice` adds it: its id put among one's own (the latest
 * twelve), its unit kept only where it has none (16 聲 counted before must not be read as 16 遍 after), its name
 * written. Returns the changes and the unit it keeps, which may be the one it was counted in before.
 */
export function addPractice(p: Practices, id: string, name: string, unit: Unit): { changes: Change[]; unit: Unit } {
  const changes: Change[] = [];
  const setting = (key: string, s: string): Change => ({ table: "setting", key, row: { v: { s } } as never });
  let kept = practiceUnit(p, id);
  if (!PRACTICES.includes(id)) {
    if (!p.own.includes(id)) {
      changes.push(setting(OWN_KEY, [...p.own, id].slice(-MAX_OWN).join("\n")));
      if (!p.units.has(id)) {
        const key = unit.kind === "own" && unit.word ? unitKey(unit) : unit.kind === "own" ? "sheng" : unit.kind;
        changes.push(setting(UNITS_KEY, joinPairs(new Map([...p.units, [id, key]]))));
        kept = unitOf(key);
      }
    }
    changes.push(setting(NAMES_KEY, joinPairs(new Map([...p.names, [id, name]]))));
  }
  return { changes, unit: kept };
}

// Sittings.

export type SittingRow = { id: string; day: string; practice: string; startedAt: number; updatedAt: number; parts: Map<string, number> };

/** The sittings the rows hold, each with its parts; a part whose sitting has not come is held back. */
export function sittingsOf(rows: Opened[]): Map<string, SittingRow> {
  const out = new Map<string, SittingRow>();
  const parts: [string, string, number][] = [];
  for (const o of rows) {
    const r = o.row as { [k: string]: unknown } | null;
    if (!r) continue;
    if (o.table === "recitation_session" && typeof r.id === "string" && typeof r.day === "string" && typeof r.practice === "string") {
      out.set(r.id, { id: r.id, day: r.day, practice: r.practice, startedAt: Number(r.startedAt ?? 0), updatedAt: Number(r.updatedAt ?? 0), parts: new Map() });
    } else if (o.table === "recitation_part" && typeof r.session === "string" && typeof r.device === "string") {
      parts.push([r.session, r.device, Number(r.count ?? 0)]);
    }
  }
  for (const [session, device, count] of parts) out.get(session)?.parts.set(device, count);
  return out;
}

export const countOf = (s: SittingRow) => [...s.parts.values()].reduce((a, b) => a + b, 0);

/** Each day's count of each 功課 between two days (both included), as `day → practice → count`, nothing below one. */
export function totalsBetween(sittings: Map<string, SittingRow>, from: string, to: string): Map<string, Map<string, number>> {
  const out = new Map<string, Map<string, number>>();
  for (const s of sittings.values()) {
    if (s.day < from || s.day > to) continue;
    const day = out.get(s.day) ?? new Map<string, number>();
    day.set(s.practice, (day.get(s.practice) ?? 0) + countOf(s));
    out.set(s.day, day);
  }
  for (const [d, m] of out) {
    for (const [p, n] of m) if (n <= 0) m.delete(p);
    if (!m.size) out.delete(d);
  }
  return out;
}

/** A plain local date (yyyy-mm-dd) of an instant on this computer. */
export function localDay(ms: number): string {
  const t = new Date(ms);
  return `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, "0")}-${String(t.getDate()).padStart(2, "0")}`;
}

// The one writer of counts.

/** One sitting as it ended: what it counted, from its first count to its last. */
export type Sitting = { practice: string; count: number; startedAt: number; lastAt: number };
export const minutesOf = (s: Sitting) => Math.floor((s.lastAt - s.startedAt) / 60_000);

export type CounterHost = {
  /** This browser's device id, the one its changes are stamped with. */
  device(): Promise<string>;
  /** The sittings as the rows stand now, read when an op needs them. */
  sittings(): Promise<Map<string, SittingRow>>;
  /** Keeps [changes] here, all together or none; throws if they were not kept. */
  write(changes: Change[]): Promise<void>;
  now(): number;
  newId(): string;
};

/** A sitting as this browser sees it: its own part [count] and the other devices' [others]. */
export type Mine = { day: string; practice: string; startedAt: number; updatedAt: number; count: number; others: number };
type Entry = { practice: string; changes: [string, number][]; madeOn: string };

/**
 * The web's RecitationCounter: ops queued and applied strictly in order, each written before the next, so a burst of
 * taps and an undo can never be reordered. Undo takes back the given 功課's last entry whole (one tap, a whole
 * correction), never another's; after a reload it falls back to one tap off that 功課's latest sitting today.
 */
export class Counter {
  private readonly host: CounterHost;
  private queue: Promise<unknown> = Promise.resolve();
  private open: string | null = null;
  /** This browser's part of each sitting it wrote to, as last written: shown over what the rows said when last read. */
  private readonly mine = new Map<string, Mine>();
  private entries: Entry[] = [];
  /** True after a write failed, until seen: the count is short by what failed. */
  failed = false;
  /** When something was last done, for 撤銷 shown only a little while after. */
  lastDone = 0;

  constructor(host: CounterHost) {
    this.host = host;
  }

  private run<T>(op: () => Promise<T>, failed: T): Promise<T> {
    const next = this.queue.then(op).catch(() => {
      this.open = null;
      this.failed = true;
      return failed;
    });
    this.queue = next;
    return next;
  }

  /** Counts [amount] of [practice]; answers whether it was kept. */
  recite(practice: string, amount: number): Promise<boolean> {
    if (!(amount > 0)) return Promise.resolve(false);
    return this.run(async () => {
      const at = this.host.now();
      const day = localDay(at);
      const device = await this.host.device();
      const current = this.open ? this.mine.get(this.open) : undefined;
      if (this.open && current && current.day === day && current.practice === practice && at - current.updatedAt < IDLE_MS) {
        await this.put(this.open, device, { ...current, count: current.count + amount, updatedAt: at });
        this.remember({ practice, changes: [[this.open, amount]], madeOn: day });
      } else {
        const id = this.host.newId();
        await this.put(id, device, { day, practice, startedAt: at, updatedAt: at, count: amount, others: 0 });
        this.open = id;
        this.remember({ practice, changes: [[id, amount]], madeOn: day });
      }
      this.lastDone = at;
      return true;
    }, false);
  }

  /** Takes back the last thing done to [practice] today; with nothing remembered, [fallback] off its latest sitting today. */
  undo(practice: string, fallback: number): Promise<void> {
    return this.run(async () => {
      const at = this.host.now();
      const day = localDay(at);
      const device = await this.host.device();
      this.entries = this.entries.filter((e) => e.madeOn === day);
      const k = this.entries.map((e) => e.practice).lastIndexOf(practice);
      const rows = await this.host.sittings();
      if (k >= 0) {
        const last = this.entries[k];
        const shifts: [string, Mine][] = [];
        for (const [session, amount] of last.changes) {
          const m = this.state(session, rows, device);
          if (!m) continue;
          // One tap is never taken below nothing; a correction comes back whole.
          if (last.changes.length === 1 && m.count + m.others - amount < 0) continue;
          shifts.push([session, { ...m, count: m.count - amount, updatedAt: at }]);
        }
        await this.putAll(shifts, device);
        if (last.changes.length > 1 && last.changes.some(([s]) => s === this.open)) this.open = null;
        this.entries.splice(k, 1);
        this.lastDone = at;
        return;
      }
      const latest = [...new Set([...rows.keys(), ...this.mine.keys()])]
        .map((id) => [id, this.state(id, rows, device)] as [string, Mine | null])
        .filter((x): x is [string, Mine] => !!x[1] && x[1].day === day && x[1].practice === practice && x[1].count + x[1].others > 0)
        .sort((a, b) => b[1].updatedAt - a[1].updatedAt);
      const open = this.open ? this.mine.get(this.open) : undefined;
      const target = this.open && open && open.day === day && open.practice === practice && open.count + open.others > 0
        ? [this.open, open] as [string, Mine] : latest[0];
      if (!target) return;
      const off = Math.min(fallback, target[1].count + target[1].others);
      await this.putAll([[target[0], { ...target[1], count: target[1].count - off, updatedAt: at }]], device);
      this.lastDone = at;
    }, undefined);
  }

  /** Sets [practice]'s count on [day] (today or one of the six before) to [total]: more is a sitting of its own, fewer comes off the latest. */
  correct(practice: string, day: string, total: number): Promise<boolean> {
    if (!(total >= 0) || !this.editableDays().includes(day)) return Promise.resolve(false);
    return this.run(async () => {
      const at = this.host.now();
      const device = await this.host.device();
      const rows = await this.host.sittings();
      const sittings = [...new Set([...rows.keys(), ...this.mine.keys()])]
        .map((id) => [id, this.state(id, rows, device)] as [string, Mine | null])
        .filter((x): x is [string, Mine] => !!x[1] && x[1].day === day && x[1].practice === practice && x[1].count + x[1].others > 0)
        .sort((a, b) => b[1].updatedAt - a[1].updatedAt);
      const delta = total - sittings.reduce((n, [, m]) => n + m.count + m.others, 0);
      const changes: [string, number][] = [];
      const shifts: [string, Mine][] = [];
      if (delta > 0) {
        const id = this.host.newId();
        shifts.push([id, { day, practice, startedAt: at, updatedAt: at, count: delta, others: 0 }]);
        changes.push([id, delta]);
      } else {
        let left = -delta;
        for (const [id, m] of sittings) {
          if (left === 0) break;
          const take = Math.min(m.count + m.others, left);
          shifts.push([id, { ...m, count: m.count - take, updatedAt: at }]);
          changes.push([id, -take]);
          left -= take;
        }
      }
      if (!shifts.length) return true;
      await this.putAll(shifts, device);
      if (changes.some(([id]) => id === this.open)) this.open = null;
      this.remember({ practice, changes, madeOn: localDay(at) });
      this.lastDone = at;
      return true;
    }, false);
  }

  /** Ends the sitting; once every count before it is written, says what it held. */
  end(): Promise<Sitting | null> {
    return this.run(async () => {
      const m = this.open ? this.mine.get(this.open) : undefined;
      this.open = null;
      return m && m.count + m.others > 0 ? { practice: m.practice, count: m.count + m.others, startedAt: m.startedAt, lastAt: m.updatedAt } : null;
    }, null);
  }

  /** The days whose counts may still be set right, today first. */
  editableDays(): string[] {
    const t = new Date(this.host.now());
    return Array.from({ length: EDIT_DAYS }, (_, k) => localDay(new Date(t.getFullYear(), t.getMonth(), t.getDate() - k, 12).getTime()));
  }

  /** Whether something done today to [practice] can be taken back whole. */
  undoable(practice: string): boolean {
    const day = localDay(this.host.now());
    return this.entries.some((e) => e.practice === practice && e.madeOn === day);
  }

  /** [practice]'s count on [day]: the rows' parts, this browser's own as it last wrote them. */
  dayOf(practice: string, day: string, rows: Map<string, SittingRow>, device: string | null): number {
    let n = 0;
    for (const id of new Set([...rows.keys(), ...this.mine.keys()])) {
      const m = this.state(id, rows, device);
      if (m && m.day === day && m.practice === practice) n += m.count + m.others;
    }
    return n;
  }

  /** The sitting going on, if any: what it counts so far. */
  sitting(): Sitting | null {
    const m = this.open ? this.mine.get(this.open) : undefined;
    return m ? { practice: m.practice, count: m.count + m.others, startedAt: m.startedAt, lastAt: m.updatedAt } : null;
  }

  private state(id: string, rows: Map<string, SittingRow>, device: string | null): Mine | null {
    const r = rows.get(id);
    const mine = this.mine.get(id);
    if (!r) return mine ?? null;
    const others = [...r.parts].reduce((n, [d, c]) => (d === device ? n : n + c), 0);
    return { day: r.day, practice: r.practice, startedAt: r.startedAt, updatedAt: Math.max(r.updatedAt, mine?.updatedAt ?? 0), count: mine?.count ?? (device ? r.parts.get(device) ?? 0 : 0), others };
  }

  private put(id: string, device: string, m: Mine): Promise<void> {
    return this.putAll([[id, m]], device);
  }

  private async putAll(list: [string, Mine][], device: string): Promise<void> {
    if (!list.length) return;
    await this.host.write(list.flatMap(([id, m]) => sittingChanges(id, device, m)));
    for (const [id, m] of list) this.mine.set(id, m);
  }

  private remember(e: Entry): void {
    this.entries.push(e);
    if (this.entries.length > MAX_ENTRIES) this.entries.shift();
  }

  /** The user has read that a write failed. */
  failureSeen(): void {
    this.failed = false;
  }
}

/** A sitting's row and this device's part of it, as the phone keeps them: its count the sum, which the phone works out again. */
export function sittingChanges(id: string, device: string, m: Mine): Change[] {
  return [
    { table: "recitation_session", key: id, row: { id, day: m.day, practice: m.practice, count: m.count + m.others, startedAt: m.startedAt, updatedAt: m.updatedAt } },
    { table: "recitation_part", key: `${id}${SEP}${device}`, row: { session: id, device, count: m.count } },
  ];
}

// What is said when a sitting ends, read from the books word for word (the app's Dedication.kt).

/** 《嘉言錄》's 回向偈, and 《印光法師答念佛600問》252, which gives 蓮池大師's 發願文 after its answer. */
export const DEDICATION_ARTICLE = "jy-034";
export const VOW_ARTICLE = "q600-252";

/** The 回向偈 as the book prints it, without stops, two phrases of five to a line; null where the text is not so. */
export function verseOf(text: string, lines = 8, width = 5): string[] | null {
  const head = [...text].slice(0, lines * width);
  if (head.length < lines * width || head.some((c) => !/\p{Ideographic}/u.test(c))) return null;
  const rows: string[] = [];
  for (let i = 0; i < head.length; i += width * 2) {
    const row = head.slice(i, i + width * 2);
    rows.push(row.slice(0, width).join("") + "，" + row.slice(width).join("") + (i + width * 2 >= head.length ? "。" : "，"));
  }
  return rows;
}

/** The 發願文 after the paragraph that names it ("附：蓮池大師發願文"); null when there is none. */
export function vowOf(paragraphs: string[]): string[] | null {
  const at = paragraphs.findIndex((p) => p.startsWith("附") && (p.includes("发愿文") || p.includes("發願文")));
  if (at < 0) return null;
  const rest = paragraphs.slice(at + 1).map((p) => p.trim()).filter((p) => p);
  return rest.length ? rest : null;
}
