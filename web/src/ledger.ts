// 功過格 as 大安法師 tells of it: a white bean for each good thought or deed, a black one for each fault, so that the good
// grows and the faults lessen. The user's own, for themselves, as 印光大師 says it must be: off until put on the 功課
// page, never read by 蓮寶 (a bean is a private `merit` or `fault` record), and nothing adds the beans up across days,
// scores them or counts days in a row. These are the app's rules (feature/nianfo/Ledger.kt, LedgerJar.kt, LedgerShelf.kt,
// Agenda's bean writes and the shared settings), held to its LedgerJarTest and LedgerShelfTest by web/test/ledger.test.ts,
// so that the phone and the web keep one 功過格.

import { mix } from "./counterStage.ts";
import { type Journal, type Record } from "./journal.ts";
import { type Change, type Row, deletionOf, recordRow, settingChange } from "./rows.ts";

export const isBean = (r: Record) => r.type === "merit" || r.type === "fault";
export const isWhite = (r: Record) => r.type === "merit";

/** Every bean there is, oldest first: by its day, then as it was put down. */
export function beansOf(j: Journal): Record[] {
  return [...j.records.values()].filter(isBean).sort((a, b) => (a.date < b.date ? -1 : a.date > b.date ? 1 : a.createdAt - b.createdAt || (a.id < b.id ? -1 : 1)));
}

/** Whether this bean was put down on another day than the one it belongs to (補記). */
export function backfilled(r: Record): boolean {
  return localIso(r.createdAt) !== r.date;
}

/** yyyy-mm-dd of [ms] on this computer's clock, as the phone keeps its days. */
export function localIso(ms: number): string {
  const d = new Date(ms);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

// Where a day's beans lie: in the bowl, in the month's jar, or in the bowl still, yesterday's, about to be poured in.

export type LedgerView = { bowl: Record[]; jar: Record[]; toPour: Record[] };

/**
 * Today's bowl holds what has been put down since it was last poured ([pouredAt]). The first time the page is opened on a
 * new day, the most recent day's beans not yet poured wait in the bowl to go in. An [earlier] day being added to is its
 * own bowl, and has no jar. Everything else of [month] (yyyy-mm) is in the jar. [all] oldest first.
 */
export function ledgerView(all: Record[], today: string, pouredAt: number, seen: string | null, earlier: string | null, month: string): LedgerView {
  if (earlier !== null) return { bowl: all.filter((r) => r.date === earlier), jar: [], toPour: [] };
  let lastDay: string | null = null;
  if (seen !== null && seen < today) {
    for (const r of all) if (r.date < today && r.date >= seen && r.createdAt > pouredAt && (lastDay === null || r.date > lastDay)) lastDay = r.date;
  }
  const toPour = lastDay === null ? [] : all.filter((r) => r.date === lastDay && r.createdAt > pouredAt);
  const pending = new Set(toPour.map((r) => r.id));
  return {
    bowl: all.filter((r) => r.date === today && r.createdAt > pouredAt),
    jar: all.filter((r) => r.date.startsWith(month) && !pending.has(r.id) && (r.date < today || (r.date === today && r.createdAt <= pouredAt))),
    toPour,
  };
}

// The 琉璃甕: one see-through jar a month, the oldest at its foot. There is no number anywhere: a jar is as full as its
// beans make it, and a month ends whether or not it is. Full says nothing.

export type JarBean = { id: string; white: boolean; date: string; words: string };
export type JarSlot = { x: number; y: number; rot: number; bean: JarBean };

export const jarBeanOf = (r: Record): JarBean => ({ id: r.id, white: isWhite(r), date: r.date, words: r.title });

const OUTLINE: [number, number][] = [
  [-52, 15.5], [-48, 12.5], [-41, 12], [-32, 17], [-20, 31], [-6, 41], [10, 44.5], [26, 40], [42, 30], [52, 25.5],
];

/** The jar's shape in its own units, about 104 high and centred; and the places beans lie in it, foot first. */
export const JarShape = (() => {
  const TOP = -52;
  const BOTTOM = 52;
  const BEAN = 4.1;
  /** Half the jar's width at [y]: a curve through the outline's points, with no flats at them. */
  const halfWidth = (y: number): number => {
    const t = OUTLINE;
    if (y <= t[0][0]) return t[0][1];
    if (y >= t[t.length - 1][0]) return t[t.length - 1][1];
    let i = 1;
    while (y > t[i][0]) i++;
    const [y1, w1] = t[i - 1];
    const [y2, w2] = t[i];
    const [y0, w0] = t[Math.max(0, i - 2)];
    const [y3, w3] = t[Math.min(t.length - 1, i + 1)];
    const h = y2 - y1;
    const u = (y - y1) / h;
    const m1 = ((w2 - w0) / (y2 - y0)) * h;
    const m2 = ((w3 - w1) / (y3 - y1)) * h;
    const u2 = u * u;
    const u3 = u2 * u;
    return (2 * u3 - 3 * u2 + 1) * w1 + (u3 - 2 * u2 + u) * m1 + (-2 * u3 + 3 * u2) * w2 + (u3 - u2) * m2;
  };
  // Foot first, and each layer from its middle out, one side then the other, as beans dropped into a jar gather.
  const places: [number, number][] = [];
  let y = 47;
  let row = 0;
  while (y > -20) {
    const half = halfWidth(y) - 6.4;
    const xs: number[] = [];
    let x = -half + (row % 2 === 1 ? 3.8 : 0);
    while (x <= half) {
      xs.push(x);
      x += 7.6;
    }
    const flip = row % 2 === 0 ? 1 : -1;
    xs.sort((a, b) => Math.abs(a) - Math.abs(b) || a * flip - b * flip);
    for (const at of xs) places.push([at, y + (mix(places.length) - 0.5) * 1.1]);
    y -= 5.1;
    row++;
  }
  const POURED = 58;
  return {
    TOP, BOTTOM, BEAN, halfWidth,
    capacity: places.length,
    /**
     * One place to a bean until the jar is full, so that what is seen is what is there; past that, a month of very many
     * beans stays full, and each place shows one of them in its turn, oldest at the foot.
     */
    slots(beans: JarBean[]): JarSlot[] {
      const n = beans.length;
      const k = Math.min(n, places.length);
      return Array.from({ length: k }, (_, i) => ({
        x: places[i][0],
        y: places[i][1],
        rot: mix(i + 40) * 6.283,
        bean: beans[Math.min(n - 1, Math.floor(((i + 0.5) / k) * n))],
      }));
    },
    /** How many of each colour a look into the bowl shows: all of them while they fit, else in their true proportion. */
    shares(beans: JarBean[]): [number, number] {
      const n = beans.length;
      const white = beans.filter((b) => b.white).length;
      if (n <= POURED) return [white, n - white];
      const shown = Math.round((POURED * white) / n);
      return [shown, POURED - shown];
    },
  };
})();

const HEAP_MOST = 66;

/** How many of each colour a month's two heaps show: all while they fit, else in their true proportion. */
export function heapShares(white: number, black: number): [number, number] {
  const n = white + black;
  if (n <= HEAP_MOST) return [white, black];
  const w = Math.min(HEAP_MOST - (black > 0 ? 1 : 0), Math.max(white > 0 ? 1 : 0, Math.round((HEAP_MOST * white) / n)));
  return [w, HEAP_MOST - w];
}

// What is kept in the account's shared settings.

const MODULES = "practice.modules";
const LEDGER = "practice.ledger";
export const POURED = "practice.ledger.pouredAt";
export const SEEN = "practice.ledger.seen";
export const VOW = "practice.ledger.vow";
const VOW_MOST = 60;
const WORDS_MOST = 200;

/** The 功課 page's modules in sight: until chosen, the counter and the 放生池, and the 功過格 if it was turned on before. */
function modulesOf(settings: Map<string, unknown>): string[] {
  const kept = settings.get(MODULES);
  if (typeof kept === "string") return kept.split(",").filter((k) => k.trim() !== "");
  return ["counter", "pond", ...(settings.get(LEDGER) === true ? ["ledger"] : [])];
}

export const ledgerOn = (settings: Map<string, unknown>) => modulesOf(settings).includes("ledger");

/** The 功過格 put on the 功課 page (at its end) or away, as `Settings.setPracticeModule`; its own switch follows. */
export function moduleChanges(settings: Map<string, unknown>, on: boolean): Change[] {
  const now = modulesOf(settings).filter((k) => k !== "ledger");
  return [settingChange(MODULES, (on ? [...now, "ledger"] : now).join(",")), settingChange(LEDGER, on)];
}

export const pouredAtOf = (settings: Map<string, unknown>) => {
  const v = Number(settings.get(POURED) ?? 0);
  return Number.isFinite(v) ? v : 0;
};
export const seenOf = (settings: Map<string, unknown>) => {
  const v = settings.get(SEEN);
  return typeof v === "string" && /^\d{4}-\d\d-\d\d$/.test(v) ? v : null;
};
export const vowOf = (settings: Map<string, unknown>) => {
  const v = settings.get(VOW);
  return typeof v === "string" ? v : "";
};

/** The bowl was poured at [at], on [day]: what was put down before that lies in the jar. */
export const pourChanges = (at: number, day: string): Change[] => [settingChange(POURED, Math.round(at)), settingChange(SEEN, day)];
export const seenChange = (day: string): Change => settingChange(SEEN, day);

/** Words cut to [most] characters, never through the middle of one. */
export const clip = (s: string, most: number) => [...s].slice(0, most).join("");

/** The one line of the user's own vow; empty takes it away. */
export function vowChange(line: string): Change {
  const v = clip(line.trim(), VOW_MOST);
  return settingChange(VOW, v === "" ? null : v);
}

// The beans' writes, as Agenda's.

/** A bean of the day [day], put down [now]: private, as every bean is. */
export function beanRow(id: string, white: boolean, day: string, now: number): Change {
  return { table: "record", key: id, row: recordRow({ id, type: white ? "merit" : "fault", date: day, title: "", aiReadable: 0, createdAt: now, updatedAt: now }) };
}

function rowOf(j: Journal, id: string): Row | null {
  const o = j.rows.find((x) => x.table === "record" && x.key === id);
  return o?.row ? (o.row as Row) : null;
}

const write = (row: Row, now: number): Change => ({ table: "record", key: String(row.id), row: recordRow({ ...(row as any), updatedAt: now }) });

/** White to black or black to white, where it lies; its line and its hour stay. */
export function turnChange(j: Journal, id: string, now: number): Change | null {
  const row = rowOf(j, id);
  if (!row || (row.type !== "merit" && row.type !== "fault")) return null;
  return write({ ...row, type: row.type === "merit" ? "fault" : "merit" }, now);
}

/** A bean's one line, at most 200 characters; an empty one takes the line away. Null if nothing changes. */
export function wordsChange(j: Journal, id: string, words: string, now: number): Change | null {
  const row = rowOf(j, id);
  if (!row) return null;
  const line = clip(words.trim(), WORDS_MOST);
  return String(row.title ?? "") === line ? null : write({ ...row, title: line }, now);
}

/**
 * A bean put down on the wrong day goes to [to], with [words] if given in the same write. Its colour and hour stay, unless
 * it is brought to [today]: it is then put down [now], so that it lies in today's bowl. Returns the change and the way
 * back, or null if it was already there or is gone.
 */
export function moveChange(j: Journal, id: string, to: string, today: string, now: number, words?: string): { change: Change; back: Change } | null {
  const was = rowOf(j, id);
  if (!was || was.date === to) return null;
  const line = words === undefined ? String(was.title ?? "") : clip(words.trim(), WORDS_MOST);
  return {
    change: write({ ...was, date: to, title: line, createdAt: to === today ? now : Number(was.createdAt) }, now),
    back: write({ ...was, title: line }, now),
  };
}

/** Beans taken out together, all or nothing; [before] puts every row back as it was. */
export function removal(j: Journal, ids: string[]): { changes: Change[]; before: Change[] } {
  const changes = ids.flatMap((id) => deletionOf(id, j.rows));
  const now = new Map(j.rows.map((o) => [`${o.table}|${o.key}`, o.row]));
  const before = changes.map((c) => ({ table: c.table, key: c.key, row: (now.get(`${c.table}|${c.key}`) as Row | null | undefined) ?? null }));
  return { changes, before };
}

/** The masters' words on the 功過格 itself, and nothing beside them, as the app's `LEDGER_TALKS`. */
export const LEDGER_TALKS = ["jy-012", "xb2-027", "jx-007", "q600-130", "q600-562", "jy-020", "jx-070", "da-s10-02", "da-s31-21"];
