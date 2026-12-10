// What the app tells the project about how it is used, and how the admin page reads it (docs/INSIGHT.md).
// Counts of what was opened and used, the phone and its settings, and crashes: never what anyone wrote, said, read
// out or kept (no journal, diary, photo, conversation, 功過格 bean or word, 關於我, place). Pure, so it is tested.

/** A day's counts, as the app sends them: its whole totals for that day, so sending again replaces, never adds. */
export interface UsageDay { day: string; counts: Record<string, number>; recited: number }
export interface Usage { days: UsageDay[]; props: Record<string, string> }

/** The days one report may carry, and how long the service keeps them. */
export const USAGE_DAYS = 14;
export const USAGE_KEEP_DAYS = 180;
export const USAGE_KEYS = 300;
export const PROPS_MAX = 60;
const COUNT_MAX = 1_000_000;
/** A name for something counted: `open:journal`, `tab:nianfo.minutes`, `listen:series-12`. */
const KEY = /^[a-z0-9][a-z0-9_.:-]{0,63}$/;
const DAY = /^\d{4}-\d{2}-\d{2}$/;
/** A property of the phone or a setting: `model`, `fontScale`, `reader.font`. */
const PROP = /^[A-Za-z][A-Za-z0-9_.:-]{0,63}$/;

const dayAt = (ms: number) => new Date(ms + 8 * 3600_000).toISOString().slice(0, 10);

/** What a report may be kept as: known shapes, days near now, counts in range; anything else is left out. */
export function usageReportOf(raw: unknown, now: number): Usage | null {
  if (!raw || typeof raw !== "object") return null;
  const o = raw as Record<string, unknown>;
  const earliest = dayAt(now - USAGE_DAYS * 86400_000);
  const latest = dayAt(now + 86400_000);
  const days: UsageDay[] = [];
  const seen = new Set<string>();
  for (const d of Array.isArray(o.days) ? o.days.slice(0, USAGE_DAYS) : []) {
    const r = d as Record<string, unknown> | null;
    const day = typeof r?.day === "string" && DAY.test(r.day) ? r.day : null;
    if (!day || day < earliest || day > latest || seen.has(day)) continue;
    seen.add(day);
    const counts: Record<string, number> = {};
    const given = r?.counts && typeof r.counts === "object" ? Object.entries(r.counts as Record<string, unknown>) : [];
    for (const [k, v] of given.slice(0, USAGE_KEYS)) {
      if (KEY.test(k) && typeof v === "number" && Number.isFinite(v) && v > 0) counts[k] = Math.min(Math.round(v), COUNT_MAX);
    }
    const recited = typeof r?.recited === "number" && Number.isFinite(r.recited) && r.recited > 0 ? Math.min(Math.round(r.recited), COUNT_MAX) : 0;
    days.push({ day, counts, recited });
  }
  const props: Record<string, string> = {};
  const given = o.props && typeof o.props === "object" ? Object.entries(o.props as Record<string, unknown>) : [];
  for (const [k, v] of given.slice(0, PROPS_MAX)) {
    if (PROP.test(k) && (typeof v === "string" || typeof v === "number" || typeof v === "boolean")) props[k] = String(v).slice(0, 80);
  }
  return days.length || Object.keys(props).length ? { days, props } : null;
}

/** One crash as the app sends it by itself. */
export interface Crash { at: number; version: string; os: string; model: string; thread: string; trace: string; title: string; signature: string }
export const CRASH_TRACE_MAX = 16_000;
/** Crashes one install may send in a day; past it they are dropped, as one loop should not fill the table. */
export const CRASHES_PER_DAY = 20;

const clip = (v: unknown, max: number): string => (typeof v === "string" ? v.trim().slice(0, max) : "");

export function crashOf(raw: unknown, now: number): Crash | null {
  if (!raw || typeof raw !== "object") return null;
  const o = raw as Record<string, unknown>;
  const trace = clip(o.trace, CRASH_TRACE_MAX);
  if (!trace) return null;
  const at = typeof o.at === "number" && o.at > now - 30 * 86400_000 && o.at <= now + 60_000 ? o.at : now;
  const { title, signature } = crashKey(trace);
  return { at, version: clip(o.version, 40), os: clip(o.os, 40), model: clip(o.model, 60), thread: clip(o.thread, 60), trace, title, signature };
}

/**
 * Where a crash happened, the same for the same fault: the exception's class (its message left out, as it names
 * numbers and ids that differ every time) and the first frame of the app's own code, or the first frame at all.
 */
export function crashKey(trace: string): { title: string; signature: string } {
  const lines = trace.split("\n").map((l) => l.trim());
  // The deepest cause is where it began; a "Caused by:" line names it.
  const causes = lines.filter((l) => l.startsWith("Caused by:"));
  const head = (causes.at(-1)?.slice("Caused by:".length).trim() ?? lines.find((l) => /^[\w$.]+(Exception|Error|Throwable)\b/.test(l)) ?? lines[0] ?? "").trim();
  const kind = head.split(":")[0].trim();
  const start = causes.length ? lines.lastIndexOf(causes.at(-1)!) : 0;
  const frames = lines.slice(start).filter((l) => l.startsWith("at "));
  const frame = (frames.find((l) => l.includes("org.foyue.lotus")) ?? frames[0] ?? "").replace(/^at /, "").replace(/\(.*\)$/, "");
  return { title: `${kind}${frame ? " @ " + frame : ""}`.slice(0, 200), signature: `${kind}|${frame}`.slice(0, 300) };
}

/** The keys that name a place the phone went or a thing it made, as against time, hours and timings. */
const PLACE = /^(open|book|article|series|agent|made|asked):/;

/**
 * What one phone did in one day, read out of the counts it sent: how often the app was opened, how
 * long it was in sight, and the few places it went most. Never a word of what was written, read or
 * asked — the app sends none (docs/INSIGHT.md 「Never sent」).
 */
export function doingOf(counts: string): { opens: number; secs: number; top: { key: string; n: number }[] } {
  let c: Record<string, unknown>;
  try { c = JSON.parse(counts); } catch { return { opens: 0, secs: 0, top: [] }; }
  let secs = 0;
  const places: { key: string; n: number }[] = [];
  for (const [k, v] of Object.entries(c)) {
    if (typeof v !== "number") continue;
    if (k.startsWith("secs:")) secs += v;
    else if (PLACE.test(k)) places.push({ key: k, n: v });
  }
  places.sort((a, b) => b.n - a.n || (a.key < b.key ? -1 : 1));
  return { opens: typeof c["app.open"] === "number" ? c["app.open"] : 0, secs, top: places.slice(0, 3) };
}

/** Each key's sum over [rows] and how many phones used it, most used first. */
export function featureTotals(rows: { device: string; counts: string }[]): { key: string; n: number; phones: number }[] {
  const sums = new Map<string, { n: number; phones: Set<string> }>();
  for (const r of rows) {
    let counts: Record<string, number>;
    try { counts = JSON.parse(r.counts); } catch { continue; }
    for (const [k, v] of Object.entries(counts)) {
      if (typeof v !== "number") continue;
      const s = sums.get(k) ?? { n: 0, phones: new Set<string>() };
      s.n += v;
      s.phones.add(r.device);
      sums.set(k, s);
    }
  }
  return [...sums.entries()].map(([key, s]) => ({ key, n: s.n, phones: s.phones.size })).sort((a, b) => b.phones - a.phones || b.n - a.n);
}

/** How many of the phones first seen at least [n] days before [today] came back on or after their n-th day. */
export function retention(rows: { device: string; day: string }[], today: string, ns: number[] = [1, 7, 30]): { days: number; of: number; back: number }[] {
  const byDevice = new Map<string, string[]>();
  for (const r of rows) (byDevice.get(r.device) ?? byDevice.set(r.device, []).get(r.device)!).push(r.day);
  const t = Date.parse(`${today}T00:00:00Z`);
  return ns.map((n) => {
    let of = 0, back = 0;
    for (const days of byDevice.values()) {
      days.sort();
      const first = Date.parse(`${days[0]}T00:00:00Z`);
      if (t - first < n * 86400_000) continue;
      of++;
      const due = new Date(first + n * 86400_000).toISOString().slice(0, 10);
      if (days.some((d) => d >= due)) back++;
    }
    return { days: n, of, back };
  });
}

/** For each setting or property, how many phones have each value, from each phone's latest [props]. */
export function propShares(rows: { device: string; props: string }[]): Record<string, { value: string; n: number }[]> {
  const out = new Map<string, Map<string, number>>();
  for (const r of rows) {
    let props: Record<string, string>;
    try { props = JSON.parse(r.props); } catch { continue; }
    for (const [k, v] of Object.entries(props)) {
      const m = out.get(k) ?? out.set(k, new Map()).get(k)!;
      m.set(v, (m.get(v) ?? 0) + 1);
    }
  }
  return Object.fromEntries([...out.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([k, m]) =>
    [k, [...m.entries()].map(([value, n]) => ({ value, n })).sort((a, b) => b.n - a.n).slice(0, 20)]));
}

// The admin page's lists.

/** Where a message stands with the project; the same words 蓮友園地 uses, so a post and its message move together. */
export const FEEDBACK_STATUS = ["", "heard", "doing", "done", "later"] as const;
export type FeedbackStatus = (typeof FEEDBACK_STATUS)[number];
export const NOTE_MAX = 2000;

export interface FeedbackQuery { kind?: string; source?: string; version?: string; q?: string; state: "open" | "done" | "all"; withLog: boolean; from: number; limit: number }

export function feedbackQueryOf(params: URLSearchParams): FeedbackQuery {
  const state = params.get("state");
  return {
    kind: ["bug", "idea", "wish", "other"].find((k) => k === params.get("kind")),
    source: ["app", "site"].find((k) => k === params.get("source")),
    version: params.get("version")?.trim().slice(0, 20) || undefined,
    q: params.get("q")?.trim().slice(0, 100) || undefined,
    // ?all=1 is how the page asked before.
    state: state === "done" || state === "all" ? state : params.get("all") === "1" ? "all" : "open",
    withLog: params.get("log") === "1",
    from: Math.max(0, Math.min(100_000, Number(params.get("from") ?? "0") || 0)),
    limit: Math.min(500, Math.max(1, Number(params.get("limit") ?? "100") || 100)),
  };
}

/** The WHERE clause and its arguments for [q] over the feedback table. */
export function feedbackWhere(q: FeedbackQuery): { where: string; args: unknown[] } {
  const parts: string[] = [];
  const args: unknown[] = [];
  if (q.state === "open") parts.push("done = 0");
  if (q.state === "done") parts.push("done = 1");
  if (q.kind) { parts.push("kind = ?"); args.push(q.kind); }
  if (q.source) { parts.push("source = ?"); args.push(q.source); }
  if (q.version) { parts.push("version = ?"); args.push(q.version); }
  if (q.withLog) parts.push("log != ''");
  if (q.q) {
    parts.push("(text LIKE ? ESCAPE '\\' OR contact LIKE ? ESCAPE '\\' OR note LIKE ? ESCAPE '\\' OR log LIKE ? ESCAPE '\\')");
    const like = `%${q.q.replace(/[\\%_]/g, (c) => "\\" + c)}%`;
    args.push(like, like, like, like);
  }
  return { where: parts.length ? `WHERE ${parts.join(" AND ")}` : "", args };
}

/** A search over accounts and phones: an email or phone in part, an account id, or the start of a phone's id. */
export function likeOf(q: string): string {
  return `%${q.trim().slice(0, 100).replace(/[\\%_]/g, (c) => "\\" + c)}%`;
}

/** Credits the project gives or takes by hand, with the reason it gives; null when either will not do. */
export function grantOf(raw: unknown): { owner: string; delta: number; reason: string } | null {
  if (!raw || typeof raw !== "object") return null;
  const o = raw as Record<string, unknown>;
  const owner = typeof o.owner === "string" && /^(u:[0-9a-f-]{36}|[0-9a-f]{32})$/.test(o.owner) ? o.owner : null;
  const delta = Number(o.delta);
  const reason = clip(o.reason, 200);
  if (!owner || !Number.isInteger(delta) || delta === 0 || Math.abs(delta) > 100_000 || !reason) return null;
  return { owner, delta, reason };
}

/** The words of a reply the project mails to the writer of a message. */
export function replyMail(id: number, said: string, reply: string): { subject: string; text: string } {
  const head = said.replace(/\s+/g, " ").slice(0, 30);
  return {
    subject: `蓮寶回覆你的意見${head ? "：" + head : ""}`,
    text: [reply.trim(), "", "——", `你在 #${id} 寫的：`, said.trim().slice(0, 1000) || "（只附了記錄）", "", "蓮寶 · lotus.foyue.org"].join("\n"),
  };
}

// The admin page's numbers by day, week, month or year (docs/INSIGHT.md 數據).

export type Unit = "day" | "week" | "month" | "year";
export const UNITS: readonly Unit[] = ["day", "week", "month", "year"];
/** How many of each are shown: a month of days, half a year of weeks, a year of months, and years. */
export const SPAN: Record<Unit, number> = { day: 30, week: 26, month: 12, year: 5 };

const DAY_MS = 86400_000;
const utc = (day: string) => Date.parse(`${day}T00:00:00Z`);
const dayOfUtc = (ms: number) => new Date(ms).toISOString().slice(0, 10);
const addDays = (day: string, n: number) => dayOfUtc(utc(day) + n * DAY_MS);

/** How far back the admin page looks: a week, a month, a quarter or a year of days. */
export const RANGES = [7, 30, 90, 365] as const;
export function rangeOf(v: string | null): number {
  const n = Number(v);
  return (RANGES as readonly number[]).includes(n) ? n : 30;
}

/** The periods of [unit] from the one holding the first of the last [days] days up to [today]'s, oldest first. */
export function periodsWithin(today: string, unit: Unit, days: number): string[] {
  const first = periodOf(addDays(today, -(days - 1)), unit);
  return periodsTo(today, unit, days).filter((p) => p >= first);
}

export function unitOf(v: string | null): Unit {
  return (UNITS as readonly string[]).includes(v ?? "") ? (v as Unit) : "day";
}

/** The period [day] lies in: the day itself, its week's Monday, `YYYY-MM` or `YYYY`. */
export function periodOf(day: string, unit: Unit): string {
  if (unit === "day") return day;
  if (unit === "month") return day.slice(0, 7);
  if (unit === "year") return day.slice(0, 4);
  const monday = (new Date(utc(day)).getUTCDay() + 6) % 7;
  return addDays(day, -monday);
}

/** The first day of [period]. */
export function startOf(period: string, unit: Unit): string {
  return unit === "month" ? `${period}-01` : unit === "year" ? `${period}-01-01` : period;
}

function before(period: string, unit: Unit): string {
  if (unit === "day") return addDays(period, -1);
  if (unit === "week") return addDays(period, -7);
  if (unit === "year") return String(Number(period) - 1);
  const [y, m] = period.split("-").map(Number);
  return m === 1 ? `${y - 1}-12` : `${y}-${String(m - 1).padStart(2, "0")}`;
}

/** The [n] periods that end with the one [today] lies in, oldest first. */
export function periodsTo(today: string, unit: Unit, n: number): string[] {
  const out: string[] = [];
  for (let p = periodOf(today, unit); out.length < n; p = before(p, unit)) out.unshift(p);
  return out;
}

/** Each period's sum of [rows]' n, in the order of [periods]. */
export function sumBy(rows: { day: string; n: number }[], unit: Unit, periods: string[]): number[] {
  const at = new Map(periods.map((p, i) => [p, i]));
  const out = periods.map(() => 0);
  for (const r of rows) {
    const i = at.get(periodOf(r.day, unit));
    if (i !== undefined) out[i] += Number(r.n) || 0;
  }
  return out;
}

/** Each period's count of phones seen in it at least once: never a sum of days, as one phone on three days is one. */
export function phonesBy(rows: { device: string; day: string }[], unit: Unit): Map<string, number> {
  const sets = new Map<string, Set<string>>();
  for (const r of rows) {
    const p = periodOf(r.day, unit);
    (sets.get(p) ?? sets.set(p, new Set()).get(p)!).add(r.device);
  }
  return new Map([...sets].map(([p, s]) => [p, s.size]));
}

/** How many days in [from, to] each phone seen there was used on, gathered into a few steps. */
export const FREQUENCY_STEPS: [number, number][] = [[1, 1], [2, 3], [4, 7], [8, 14], [15, 21], [22, 31], [32, 62], [63, 93], [94, 183], [184, 366]];
export function frequency(rows: { device: string; day: string }[], from: string, to: string): { from: number; to: number; n: number }[] {
  const days = new Map<string, Set<string>>();
  for (const r of rows) if (r.day >= from && r.day <= to) (days.get(r.device) ?? days.set(r.device, new Set()).get(r.device)!).add(r.day);
  return FREQUENCY_STEPS.map(([a, b]) => ({ from: a, to: b, n: [...days.values()].filter((s) => s.size >= a && s.size <= b).length }));
}

/**
 * Phones by the week they first reported (a Monday), and how many of each were seen again in each week after:
 * [back][0] is the first week itself, so all of them; a week not yet begun is left off.
 */
export function cohorts(rows: { device: string; day: string }[], today: string, weeks = 12): { week: string; size: number; back: number[] }[] {
  const byDevice = new Map<string, Set<string>>();
  for (const r of rows) (byDevice.get(r.device) ?? byDevice.set(r.device, new Set()).get(r.device)!).add(periodOf(r.day, "week"));
  const starts = periodsTo(today, "week", weeks);
  const out = starts.map((week) => ({ week, size: 0, back: [] as number[] }));
  const at = new Map(starts.map((w, i) => [w, i]));
  for (const ws of byDevice.values()) {
    const first = [...ws].sort()[0];
    const i = at.get(first);
    if (i === undefined) continue;
    const c = out[i];
    c.size++;
    for (let k = 0; i + k < starts.length; k++) {
      c.back[k] = (c.back[k] ?? 0) + (ws.has(starts[i + k]) ? 1 : 0);
    }
  }
  for (const [i, c] of out.entries()) c.back = Array.from({ length: starts.length - i }, (_, k) => c.back[k] ?? 0);
  return out;
}

/** Keys that name one thing among many (a book, an article, a series) are gathered by their kind. */
function featureKind(key: string): string {
  const i = key.indexOf(":");
  const kind = i < 0 ? key : key.slice(0, i);
  return ["book", "article", "series", "agent"].includes(kind) ? `${kind}:*` : key;
}

/**
 * What the phones that stayed did in their first week, against those that did not: of the phones first seen at
 * least 14 days before [today], those seen again from their 8th day on, and the share of each group that used a
 * thing in days 1 to 7. Only things at least [least] phones used; the widest gap first.
 */
export function stayedFeatures(rows: { device: string; day: string; counts: string }[], today: string, least = 3):
  { stayed: number; left: number; items: { key: string; stayed: number; left: number }[] } {
  const byDevice = new Map<string, { day: string; counts: string }[]>();
  for (const r of rows) (byDevice.get(r.device) ?? byDevice.set(r.device, []).get(r.device)!).push(r);
  const last = addDays(today, -14);
  const used = new Map<string, { stayed: number; left: number }>();
  let stayed = 0, left = 0;
  for (const days of byDevice.values()) {
    days.sort((a, b) => a.day.localeCompare(b.day));
    const first = days[0].day;
    if (first > last) continue;
    const kept = days.some((d) => d.day >= addDays(first, 7));
    kept ? stayed++ : left++;
    const keys = new Set<string>();
    for (const d of days) {
      if (d.day > addDays(first, 6)) break;
      let counts: Record<string, number>;
      try { counts = JSON.parse(d.counts); } catch { continue; }
      // Opening the app and the hour say nothing of what was used.
      for (const [k, v] of Object.entries(counts)) if (typeof v === "number" && v > 0 && k !== "app.open" && !k.startsWith("hour:")) keys.add(featureKind(k));
    }
    for (const k of keys) {
      const u = used.get(k) ?? used.set(k, { stayed: 0, left: 0 }).get(k)!;
      kept ? u.stayed++ : u.left++;
    }
  }
  const share = (n: number, of: number) => (of ? n / of : 0);
  const items = [...used.entries()].filter(([, u]) => u.stayed + u.left >= least)
    .map(([key, u]) => ({ key, stayed: u.stayed, left: u.left }))
    .sort((a, b) => (share(b.stayed, stayed) - share(b.left, left)) - (share(a.stayed, stayed) - share(a.left, left)) || b.stayed - a.stayed)
    .slice(0, 40);
  return { stayed, left, items };
}

/**
 * Where an APK download came from, as the site's button says (`?from=`): a word the project put in a link it shared,
 * a referring site's host, an app's own browser (wechat) or `direct`. Kept to a plain name; anything else is `other`.
 */
export const SOURCES_MAX = 200;
export function sourceOf(v: string | null): string {
  const s = (v ?? "").trim().toLowerCase().replace(/^(www|m)\./, "");
  if (!s) return "unknown";
  return /^[a-z0-9][a-z0-9._-]{0,39}$/.test(s) ? s : "other";
}
