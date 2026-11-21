// 經文繁簡 on the web, as the app's `core/ChineseScript`: scripture shown 照原書 (as each book was published, converting
// nothing), 繁體 or 簡體, by longest match over OpenCC's phrase dictionaries with the app's own corrections for classical
// text (云 "says", 回向, 布施, 咸), traditional in Taiwan's standard characters (為, 裡, 眾). For display only: quotes
// handed to 蓮寶, the words a note keeps and every offset of a mark stay in the source text, so a 劃線 drawn here in
// 簡體 is the same 劃線 on a phone reading 繁體.
//
// The tables are the app's (`assets/script/`), merged at build time (web/build.mjs) and fetched only once a converting
// mode is chosen. Which mode is this browser's own, as each phone keeps its own.

export type ScriptMode = "source" | "traditional" | "simplified";

export const SCRIPT_MODES: [ScriptMode, string][] = [["source", "照原書"], ["traditional", "繁體"], ["simplified", "簡體"]];

const isHigh = (c: number) => c >= 0xd800 && c <= 0xdbff;

/**
 * Converts by longest match over a phrase dictionary, falling back to single characters (the app's `ScriptTable`).
 * Phrases decide the one-to-many cases (发 → 發/髮, 后 → 後/后) by context. [keepBefore] lists characters left as they
 * are when followed by one of the given characters, [keepAfter] those left as they are when preceded by one.
 */
export class ScriptTable {
  private readonly entries: Map<string, string>;
  private readonly keepBefore: Map<string, string>;
  private readonly keepAfter: Map<string, string>;
  private readonly then: ScriptTable | null;
  /** For each first UTF-16 unit, the longest key starting with it. */
  private readonly longest = new Map<string, number>();

  constructor(entries: Map<string, string>, keepBefore: Map<string, string> = new Map(), keepAfter: Map<string, string> = new Map(), then: ScriptTable | null = null) {
    this.entries = entries;
    this.keepBefore = keepBefore;
    this.keepAfter = keepAfter;
    this.then = then;
    for (const k of entries.keys()) this.longest.set(k[0], Math.max(this.longest.get(k[0]) ?? 0, k.length));
  }

  convert(text: string): string {
    if (!text) return text;
    const once = this.once(text, null);
    return this.then ? this.then.convert(once) : once;
  }

  /** [text] converted, with where each source offset lands in it (an array one longer than [text]). */
  mapped(text: string): { text: string; at: Int32Array } {
    const at = new Int32Array(text.length + 1);
    const once = this.once(text, at);
    if (!this.then) return { text: once, at };
    const next = this.then.mapped(once);
    for (let i = 0; i < at.length; i++) at[i] = next.at[at[i]];
    return { text: next.text, at };
  }

  private once(text: string, at: Int32Array | null): string {
    const parts: string[] = [];
    let o = 0;
    let i = 0;
    while (i < text.length) {
      const c = text[i];
      const keep = this.keepBefore.get(c);
      const kept = this.keepAfter.get(c);
      let value: string | undefined;
      let step = 1;
      if ((keep !== undefined && i + 1 < text.length && keep.includes(text[i + 1])) || (kept !== undefined && i > 0 && kept.includes(text[i - 1]))) {
        value = c;
      } else {
        let len = Math.min(this.longest.get(c) ?? 0, text.length - i);
        while (len > 0) {
          // Never split a surrogate pair.
          if (!isHigh(text.charCodeAt(i + len - 1))) {
            value = this.entries.get(text.substr(i, len));
            if (value !== undefined) break;
          }
          len--;
        }
        if (value !== undefined) step = len;
        else {
          step = isHigh(text.charCodeAt(i)) && i + 1 < text.length ? 2 : 1;
          value = text.substr(i, step);
        }
      }
      if (at) for (let k = 0; k < step; k++) at[i + k] = o + Math.min(k, value.length);
      parts.push(value);
      o += value.length;
      i += step;
    }
    if (at) at[text.length] = o;
    return parts.join("");
  }
}

/**
 * A table from OpenCC-format dictionaries (`key<TAB>first second…`), later ones overriding earlier ones; only the first
 * candidate is used (the app's `ScriptTable.read`).
 */
export function readEntries(texts: string[]): Map<string, string> {
  const map = new Map<string, string>();
  for (const text of texts) {
    for (const line of text.split("\n")) {
      if (!line.trim() || line.startsWith("#")) continue;
      const tab = line.indexOf("\t");
      if (tab <= 0) continue;
      const value = line.slice(tab + 1).split(" ")[0].trim();
      if (value) map.set(line.slice(0, tab), value);
    }
  }
  return map;
}

/**
 * In classical text 云 before a comma, colon or opening quote almost always introduces a quotation ("經云：…"), not a
 * cloud; cloud words such as 烏雲 and 浮雲 are matched as phrases first, so they are unaffected.
 */
export const S2T_KEEP = new Map([["云", "，：:,“\"「『‘"]]);
/** 云 "says" after the one who says it, wherever the quotation runs on ("汝云大千", "彼云法界", "佛經云"). */
export const S2T_KEEP_AFTER = new Map([["云", "汝彼經经論论偈書书傳传記记諺谚疏鈔钞師师祖佛或皆乃即常每嘗尝"]]);

/** The app's files in the order it reads them; the build merges each list into one file. */
export const S2T_FILES = ["STCharacters.txt", "STPhrases.txt", "LotusSTPhrases.txt"];
export const TW_FILES = ["TWVariants.txt", "LotusTWVariants.txt"];
export const T2S_FILES = ["TSCharacters.txt", "TSPhrases.txt"];

export const toTraditional = (s2t: string[], tw: string[]) =>
  new ScriptTable(readEntries(s2t), S2T_KEEP, S2T_KEEP_AFTER, new ScriptTable(readEntries(tw)));
export const toSimplified = (t2s: string[]) => new ScriptTable(readEntries(t2s));

/** Text as it is shown, and the way between its offsets and the source's. */
export type Mapped = { text: string; toDisplay(source: number): number; toSource(display: number): number };

const CACHE = 2048;

/** Scripture as the reader chose to see it; [text] for display only. */
export class Lettering {
  readonly mode: ScriptMode;
  private readonly table: ScriptTable | null;
  private readonly cache = new Map<string, string>();

  constructor(mode: ScriptMode, table: ScriptTable | null) {
    this.mode = mode;
    this.table = table;
  }

  text(source: string): string {
    if (!this.table || !source) return source;
    const hit = this.cache.get(source);
    if (hit !== undefined) return hit;
    const out = this.table.convert(source);
    if (this.cache.size >= CACHE) this.cache.delete(this.cache.keys().next().value!);
    this.cache.set(source, out);
    return out;
  }

  /** [source] as shown, and its offsets both ways (the app's `ScriptOffsets`). */
  mapped(source: string): Mapped {
    const clamp = (n: number, most: number) => Math.max(0, Math.min(most, n));
    if (!this.table) return { text: source, toDisplay: (s) => clamp(s, source.length), toSource: (d) => clamp(d, source.length) };
    const { text, at } = this.table.mapped(source);
    if (text.length === source.length) return { text, toDisplay: (s) => clamp(s, text.length), toSource: (d) => clamp(d, source.length) };
    return {
      text,
      toDisplay: (s) => at[clamp(s, source.length)],
      // The first source offset that reaches [d] when shown.
      toSource: (d) => {
        let lo = 0;
        let hi = source.length;
        while (lo < hi) {
          const mid = (lo + hi) >> 1;
          if (at[mid] < d) lo = mid + 1;
          else hi = mid;
        }
        return lo;
      },
    };
  }
}

export const AS_PUBLISHED = new Lettering("source", null);

/** Until the reader chooses, what the browser reads in, as the app follows the phone (`ScriptMode.defaultFor`). */
export function defaultFor(language: string): ScriptMode {
  const l = language.toLowerCase();
  if (!l.startsWith("zh")) return "traditional";
  return /hant|-tw|-hk|-mo/.test(l) ? "traditional" : "simplified";
}

// This browser's choice and the tables it needs, loaded once.

declare const LOTUS_SCRIPT: { s2t: string; tw: string; t2s: string };

const KEY = "lotus.script";

export function chosenMode(): ScriptMode {
  try {
    const m = localStorage.getItem(KEY);
    if (m === "source" || m === "traditional" || m === "simplified") return m;
  } catch {
    // A browser that keeps nothing follows its language.
  }
  return defaultFor(typeof navigator === "object" ? navigator.language ?? "" : "");
}

let shown: Lettering = AS_PUBLISHED;
let loading: Promise<Lettering | null> | null = null;
const loaded = new Map<ScriptMode, Lettering>();
/** A table that could not be fetched is not asked for again this visit, unless the reader chooses again. */
const failed = new Set<ScriptMode>();

/** How scripture is lettered now: as published until the chosen table has come. */
export const lettering = (): Lettering => shown;

async function load(mode: ScriptMode): Promise<Lettering | null> {
  const files = typeof LOTUS_SCRIPT === "object" ? LOTUS_SCRIPT : null;
  if (!files) return null;
  const get = async (name: string) => {
    const r = await fetch(name);
    if (!r.ok) throw new Error(`script ${r.status}`);
    return r.text();
  };
  try {
    const table = mode === "traditional" ? toTraditional([await get(files.s2t)], [await get(files.tw)]) : toSimplified([await get(files.t2s)]);
    const l = new Lettering(mode, table);
    loaded.set(mode, l);
    return l;
  } catch {
    failed.add(mode);
    return null;
  }
}

/** The chosen lettering, its table fetched if need be; while it cannot be, the books are shown as published. */
export function ready(): Promise<Lettering> {
  const mode = chosenMode();
  if (shown.mode === mode) return Promise.resolve(shown);
  if (mode === "source" || failed.has(mode)) return Promise.resolve((shown = AS_PUBLISHED));
  const have = loaded.get(mode);
  if (have) return Promise.resolve((shown = have));
  loading ??= load(mode).finally(() => { loading = null; });
  return loading.then((l) => {
    if (l && l.mode === chosenMode()) return (shown = l);
    return l ? ready() : (shown = AS_PUBLISHED);
  });
}

let redrawing = false;

/**
 * The lettering for something drawn now (聽's titles, a source under an answer): as published until the chosen table
 * has come, and then [redraw] is called once, so nothing waits on it and nothing is fetched until it is needed.
 */
export function letteringFor(redraw: () => void): Lettering {
  const mode = chosenMode();
  if (shown.mode !== mode && !redrawing && !(mode !== "source" && failed.has(mode) && shown === AS_PUBLISHED)) {
    redrawing = true;
    void ready().then(() => {
      redrawing = false;
      redraw();
    });
  }
  return shown;
}

/** The reader chose; [ready] brings the table if it is not here yet. */
export function chooseMode(mode: ScriptMode): Promise<Lettering> {
  failed.delete(mode);
  try {
    localStorage.setItem(KEY, mode);
  } catch {
    // Kept for this visit only.
  }
  return ready();
}
