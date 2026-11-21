// 聽 on the web, what the app's feature/listen works out, held to the same cases (web/test/listen.test.ts): foyue.org's
// catalog (read through the service, as foyue.org sends no CORS headers; the recordings are played from foyue.org
// itself), each series' record and the painting on its label, 晝夜六時 laid out on China's clock as the app's
// `LiveSchedule` lays it out (so a phone and a browser tuned in at one moment hear the same), and what 聽 remembers,
// `listen.memory`, the setting every device of the account shares: where each series was left, the speed, and which
// recordings were heard to their end. No totals, no time listened, nothing counted, and never counted as recitation.

export type Episode = { title: string; key: string; dur: number; size: number };
export type Series = { id: string; title: string; cat: string; totalDur: number; bucket: string; episodes: Episode[] };

const AUDIO_BASE = "https://foyue.org/audio/";

/** Where a recording is, each part of its name encoded on its own (the app's `audioUrl`). */
export function audioUrl(bucket: string, key: string): string {
  return AUDIO_BASE + encodeURIComponent(bucket) + "/" + key.split("/").map(encodeURIComponent).join("/");
}

/** The series that can be played, as the catalog lists them (the app's `parseCatalog`). */
export function parseCatalog(text: string): Series[] {
  const o = JSON.parse(text) as { series?: unknown };
  if (!Array.isArray(o.series)) return [];
  const str = (x: unknown) => (typeof x === "string" ? x : "");
  const num = (x: unknown) => (typeof x === "number" && Number.isFinite(x) ? x : 0);
  return o.series.flatMap((raw): Series[] => {
    const s = raw as Record<string, unknown>;
    const episodes = (Array.isArray(s.episodes) ? s.episodes : []).flatMap((e): Episode[] => {
      const r = e as Record<string, unknown>;
      return typeof r.key === "string" && r.key ? [{ title: str(r.title), key: r.key, dur: num(r.dur), size: num(r.size) }] : [];
    });
    const id = str(s.id);
    const bucket = str(s.bucket);
    if (!id.trim() || !bucket.trim() || !episodes.length) return [];
    return [{ id, title: str(s.title), cat: str(s.cat), totalDur: num(s.totalDur), bucket, episodes }];
  });
}

// Places (the app's ListenPlayer).

const NEAR_END_MS = 5_000;
const RESUME_BACK_MS = 3_000;
export const LISTEN_SPEEDS = [0.75, 1, 1.25, 1.5, 2];

export const nearEnd = (positionMs: number, durationMs: number) => durationMs > 0 && positionMs >= durationMs - NEAR_END_MS;

/** A place at the very end is the start next time; before the length is known, it is kept as it is. */
export const placeToKeep = (positionMs: number, durationMs: number) => (nearEnd(positionMs, durationMs) ? 0 : Math.max(0, positionMs));

/** Going back to a place starts a few seconds before it. */
export const resumeFrom = (placeMs: number) => Math.max(0, placeMs - RESUME_BACK_MS);

/** 0:05, 12:30, 1:02:05 */
export function clock(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1_000));
  const hours = Math.floor(total / 3_600);
  const two = (n: number) => String(n).padStart(2, "0");
  const minutes = Math.floor((total % 3_600) / 60);
  return hours > 0 ? `${hours}:${two(minutes)}:${two(total % 60)}` : `${minutes}:${two(total % 60)}`;
}

/** How long, in round words: 89 小時, or 12 分鐘 under an hour and a half. */
export const length = (seconds: number) =>
  seconds >= 5_400 ? `${Math.round(seconds / 3_600)} 小時` : `${Math.max(1, Math.ceil(seconds / 60))} 分鐘`;

/** 1×, 1.25× */
export const speedWords = (speed: number) => `${speed}×`;

// What 聽 remembers, in the app's own JSON (`ListenMemory`), so a phone reads what the web wrote and the other way.

export type ListenPlace = { key: string; at: number };
export type Memory = { last: string | null; speed: number; places: { [series: string]: ListenPlace }; heard: { [series: string]: string[] } };

export const LISTEN_MEMORY = "listen.memory";

/** A copy that cannot be read is no memory, not a fault: the next place starts it again. */
export function readMemory(text: unknown): Memory {
  const empty: Memory = { last: null, speed: 1, places: {}, heard: {} };
  if (typeof text !== "string") return empty;
  try {
    const o = JSON.parse(text) as Record<string, unknown>;
    const places: Memory["places"] = {};
    for (const [id, p] of Object.entries((o.places as object) ?? {})) {
      const r = p as Record<string, unknown>;
      if (typeof r?.key === "string") places[id] = { key: r.key, at: typeof r.at === "number" ? r.at : 0 };
    }
    const heard: Memory["heard"] = {};
    for (const [id, keys] of Object.entries((o.heard as object) ?? {})) {
      if (Array.isArray(keys)) heard[id] = keys.filter((k): k is string => typeof k === "string");
    }
    const speed = typeof o.speed === "number" && LISTEN_SPEEDS.includes(o.speed) ? o.speed : 1;
    return { last: typeof o.last === "string" ? o.last : null, speed, places, heard };
  } catch {
    return empty;
  }
}

export const writeMemory = (m: Memory) => JSON.stringify(m);

export const withPlace = (m: Memory, series: string, key: string, at: number): Memory =>
  ({ ...m, last: series, places: { ...m.places, [series]: { key, at: Math.round(at) } } });

export const withHeard = (m: Memory, series: string, key: string): Memory =>
  m.heard[series]?.includes(key) ? m : { ...m, heard: { ...m.heard, [series]: [...(m.heard[series] ?? []), key] } };

export const heard = (m: Memory, series: string, key: string) => m.heard[series]?.includes(key) === true;

// Each series' record: the painting on its label (the app's `recordDesign`, `labelOf`, `paintingName`).

export type Label = "pond" | "trees" | "music" | "flowers" | "bridge" | "tower" | "scrolls" | "incense" | "birds" | "mala" | "sunset" |
  "lamps" | "basket" | "elephant" | "buds" | "seeds" | "boat" | "path" | "letter" | "lamp";

export const LABELS: Label[] = ["pond", "trees", "music", "flowers", "bridge", "tower", "scrolls", "incense", "birds", "mala", "sunset",
  "lamps", "basket", "elephant", "buds", "seeds", "boat", "path", "letter", "lamp"];

/** The sutra lectures each have a painting of their own, after what they teach; a series added later takes its kind's. */
const OWN_LABEL: { [id: string]: Label } = {
  wlsjy: "pond", gjszs: "sunset", ssbdy: "lamps", amtj: "basket", pxxyp: "elephant", yttz: "incense",
  xyxz: "buds", xyxx: "seeds", xffyw: "boat", xgzz: "path", yhbf: "letter", lzsdy: "lamp",
};

export function labelOf(cat: string): Label {
  switch (cat) {
    case "讲经": case "講經": return "pond";
    case "问答": case "問答": return "trees";
    case "诗偈": case "詩偈": return "flowers";
    case "故事": return "bridge";
    case "传记": case "傳記": return "tower";
    case "有声书": case "有聲書": return "scrolls";
    case "课诵": case "課誦": return "mala";
    default: return "music";
  }
}

const PAINTINGS: { [l in Label]: string } = {
  pond: "七寶池", trees: "七重行樹", music: "天樂", flowers: "天雨曼陀羅華", bridge: "福田橋", tower: "寶樓閣", scrolls: "經卷",
  incense: "香光莊嚴", birds: "眾鳥和鳴", mala: "念珠", sunset: "日想觀", lamps: "四十八願燈", basket: "衣裓盛華", elephant: "白象",
  buds: "三蓮", seeds: "蓮房", boat: "發願舟", path: "西歸路", letter: "一函", lamp: "一燈",
};

/** The painting's own name, for its caption: our paintings, never a cave's. */
export const paintingName = (l: Label) => PAINTINGS[l];

export type Record_ = { label: Label; turn: number };

/** The record of a series: its label, and how the label lies, in degrees; always the same for the same id. */
export function recordOf(id: string, cat: string): Record_ {
  let h = 0x811c9dc5 | 0;
  for (const ch of id) {
    // The app hashes UTF-16 units, as Kotlin's Char is one.
    for (let i = 0; i < ch.length; i++) {
      h ^= ch.charCodeAt(i);
      h = Math.imul(h, 0x01000193);
    }
  }
  return { label: OWN_LABEL[id] ?? labelOf(cat), turn: ((h % 360) + 360) % 360 };
}

export const LIVE_RECORD: Record_ = { label: "birds", turn: 0 };

export const labelUrl = (l: Label) => `labels/${l}.jpg`;

// 晝夜六時 (the app's ListenLive): the catalog's recordings end to end on a timetable that follows China's clock.

export const WATCHES = ["晨朝", "日中", "日沒", "初夜", "中夜", "後夜"];

export type LiveSpot = { watch: number; series: Series; index: number; offsetMs: number };
export type Timed = { from: number; spot: LiveSpot };

const HOUR = 3_600_000;
const DAY = 24 * HOUR;
const CHINA = 8 * HOUR;
const WATCH = 4 * HOUR;

const floorMod = (a: number, b: number) => ((a % b) + b) % b;

/** The watch an hour of the day (0–23) falls in: 0 晨朝 from six, then every four hours, to 5 後夜 from two. */
export const watchOf = (hour: number) => Math.floor(((hour + 18) % 24) / 4);

/** The hour of China's day at [epochMs]. */
export const chinaHour = (epochMs: number) => Math.floor(floorMod(epochMs + CHINA, DAY) / HOUR);

type Lane = { name: string; hours: [number, number][]; daily: number };

const lane = (name: string, hours: [number, number][]): Lane => ({ name, hours, daily: hours.reduce((n, [a, b]) => n + (b - a) * HOUR, 0) });

/** In the app's order: the first lane whose hours hold a moment is the one on. */
const LANES: Lane[] = [
  lane("sutra", [[6, 10], [18, 22]]),
  lane("tales", [[10, 14]]),
  lane("talks", [[14, 18]]),
  lane("chant", [[0, 6], [22, 24]]),
];

/** How much of today's share has gone by [msOfDay], or null while another lane is on. */
function gone(l: Lane, msOfDay: number): number | null {
  let before = 0;
  for (const [a, b] of l.hours) {
    const from = a * HOUR;
    const to = b * HOUR;
    if (msOfDay >= from && msOfDay < to) return before + (msOfDay - from);
    before += to - from;
  }
  return null;
}

const laneOfWatch = (watch: number) => LANES.find((l) => l.hours.some(([a, b]) => Array.from({ length: b - a }, (_, k) => a + k).some((h) => watchOf(h) === watch)))!;

/** Whether two watches play from the same tape, as 中夜 and 後夜 do. */
export const sameLane = (a: number, b: number) => laneOfWatch(a) === laneOfWatch(b);

function laneOf(cat: string): Lane {
  switch (cat) {
    case "讲经": case "講經": return LANES[0];
    case "故事": case "传记": case "傳記": case "有声书": case "有聲書": return LANES[1];
    case "课诵": case "課誦": return LANES[3];
    default: return LANES[2];
  }
}

class Tape {
  readonly items: [Series, number][];
  readonly starts: number[];

  constructor(items: [Series, number][]) {
    this.items = items;
    this.starts = [0];
    for (const [s, i] of items) this.starts.push(this.starts[this.starts.length - 1] + s.episodes[i].dur * 1_000);
  }

  get total(): number {
    return this.starts[this.items.length];
  }

  /** The recording playing at [at] along the tape. */
  find(at: number): number {
    let low = 0;
    let high = this.items.length - 1;
    while (low < high) {
      const mid = Math.floor((low + high + 1) / 2);
      if (this.starts[mid] <= at) low = mid;
      else high = mid - 1;
    }
    return low;
  }
}

const tapeOf = (series: Series[]) =>
  new Tape(series.flatMap((s) => s.episodes.flatMap((e, i): [Series, number][] => (e.dur > 0 ? [[s, i]] : []))));

/** The timetable over a catalog. The same catalog gives the same timetable on every phone and browser. */
export class LiveSchedule {
  private readonly everything: Tape;
  private readonly tapes: Map<Lane, Tape>;

  constructor(series: Series[]) {
    this.everything = tapeOf(series);
    this.tapes = new Map(LANES.map((l) => {
      // A lane the catalog has nothing for plays from everything, rather than fall silent.
      const own = tapeOf(series.filter((s) => laneOf(s.cat) === l));
      return [l, own.total > 0 ? own : this.everything];
    }));
  }

  get empty(): boolean {
    return this.everything.total <= 0;
  }

  private place(epochMs: number): { tape: Tape; i: number; into: number } | null {
    if (this.empty) return null;
    const local = epochMs + CHINA;
    const msOfDay = floorMod(local, DAY);
    const l = LANES.find((x) => gone(x, msOfDay) !== null)!;
    const tape = this.tapes.get(l)!;
    // The lane's tape runs only while the lane is on, so each day takes it up where the last left it.
    const along = floorMod(Math.floor(local / DAY) * l.daily + gone(l, msOfDay)!, tape.total);
    const i = tape.find(along);
    return { tape, i, into: along - tape.starts[i] };
  }

  /** What is on at [epochMs], or null when the catalog holds nothing that can be played. */
  at(epochMs: number): LiveSpot | null {
    const p = this.place(epochMs);
    if (!p) return null;
    const [series, index] = p.tape.items[p.i];
    return { watch: watchOf(chinaHour(epochMs)), series, index, offsetMs: p.into };
  }

  /** What is on at [epochMs] and the [more] recordings that follow it in that watch's lane. */
  from(epochMs: number, more: number): LiveSpot[] {
    const p = this.place(epochMs);
    const first = this.at(epochMs);
    if (!p || !first) return [];
    return [first, ...this.following(p.tape, p.i, first.watch, more)];
  }

  /** The [more] recordings that come after [spot] in its watch's lane, each from its start. */
  after(spot: LiveSpot, more: number): LiveSpot[] {
    const tape = this.tapes.get(laneOfWatch(spot.watch))!;
    const i = tape.items.findIndex(([s, index]) => s.id === spot.series.id && index === spot.index);
    return i < 0 ? [] : this.following(tape, i, spot.watch, more);
  }

  /** The watch that is on, with what is on now, then the five that follow, each with when it begins. */
  ahead(epochMs: number): Timed[] {
    const now = this.at(epochMs);
    if (!now) return [];
    // Every watch begins two hours past a multiple of four, on China's clock.
    const begun = epochMs - floorMod(epochMs + CHINA - 2 * HOUR, WATCH);
    const out: Timed[] = [{ from: begun, spot: now }];
    for (let k = 1; k <= 5; k++) {
      const from = begun + k * WATCH;
      const spot = this.at(from);
      if (spot) out.push({ from, spot });
    }
    return out;
  }

  private following(tape: Tape, i: number, watch: number, more: number): LiveSpot[] {
    return Array.from({ length: more }, (_, k) => {
      const [series, index] = tape.items[(i + k + 1) % tape.items.length];
      return { watch, series, index, offsetMs: 0 };
    });
  }
}
