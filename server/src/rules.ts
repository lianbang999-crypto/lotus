// Pure rules of the proxy: tokens, days, turns and what a request may ask for.
// No Cloudflare bindings here, so they run under `node --test` as well.

export const DEFAULT_MODEL = "deepseek-ai/DeepSeek-V3";
/**
 * The ceiling on one answer. 蓮寶 is told to answer as a friend talks (80 characters for a chat, 150 for a question,
 * 400 at most when asked for detail), so this only stops a model that forgets; it still holds several cards' calls.
 */
export const MAX_TOKENS = 1024;

/** The models the project pays for. Anything else is answered by the default. */
export const MODELS = [DEFAULT_MODEL, "Qwen/Qwen3-32B"];

/**
 * The model for a question that is not a 請教: keeping a note, looking in the journal, a word about
 * the day. Those answers are short and mostly a tool call, and this one is quicker to its first
 * word and a quarter of the price, so the common question is answered faster and costs the project
 * less. A 請教 — doctrine, a master, a book, a difficulty in practice — stays on [DEFAULT_MODEL],
 * where care matters more than speed (docs/PERFORMANCE.md, 聊天的延遲).
 */
export const QUICK_MODEL = "Qwen/Qwen3-32B";

/**
 * Which of [MODELS] answers: the careful one for a 請教, the quick one for everything else. Only an
 * asker that knows the field is routed by it ([FIRST_ROUTED_VERSION]); an older app or the web, which
 * says nothing either way, keeps the careful model rather than being quietly moved to the quick one.
 */
export function modelFor(v: number, asking: boolean): string {
  return v >= FIRST_ROUTED_VERSION && !asking ? QUICK_MODEL : DEFAULT_MODEL;
}

/** The first brief version whose asker says whether a question is a 請教. */
export const FIRST_ROUTED_VERSION = 6;

/** The model that sees: a question that brings a picture is answered by it, whatever was asked for. */
export const VISION_MODEL = "Qwen/Qwen3-VL-32B-Instruct";

/** Pictures in one request, at most; a picture beyond them is left out. */
export const MAX_IMAGES = 6;

/** True when any message carries a picture (OpenAI-style `image_url` parts). */
export function hasImages(messages: unknown): boolean {
  return Array.isArray(messages) && messages.some((m) =>
    Array.isArray((m as Message)?.content) && ((m as Message).content as { type?: unknown }[]).some((p) => p?.type === "image_url"));
}

/** The messages with the pictures past the last [MAX_IMAGES] left out, newest kept. */
export function capImages(messages: unknown): unknown {
  if (!Array.isArray(messages)) return messages;
  let left = MAX_IMAGES;
  return [...messages].reverse().map((m) => {
    const content = (m as Message)?.content;
    if (!Array.isArray(content)) return m;
    const kept = [...content].reverse().filter((p) => (p as { type?: unknown })?.type !== "image_url" || left-- > 0).reverse();
    return { ...(m as object), content: kept };
  }).reverse();
}

/** The messages as text only, for a model that cannot see: a picture's part is dropped. */
export function textOnly(messages: unknown): unknown {
  if (!Array.isArray(messages)) return messages;
  return messages.map((m) => {
    const content = (m as Message)?.content;
    if (!Array.isArray(content)) return m;
    const text = content.filter((p) => (p as { type?: unknown })?.type === "text").map((p) => String((p as { text?: unknown }).text ?? "")).join("\n");
    return { ...(m as object), content: text };
  });
}

const encoder = new TextEncoder();

function base64url(bytes: ArrayBuffer): string {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function hmac(secret: string, text: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return base64url(await crypto.subtle.sign("HMAC", key, encoder.encode(text)));
}

export async function sha256(text: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** A new install's id and the token it sends from then on: `<id>.<signature>`. */
export async function newDevice(secret: string): Promise<{ device: string; token: string }> {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  const device = [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
  return { device, token: `${device}.${await hmac(secret, device)}` };
}

/** The install a token belongs to, or null when it was not signed here. */
export async function deviceOf(token: string | null, secret: string): Promise<string | null> {
  if (!token) return null;
  const [device, sig] = token.split(".");
  if (!device || !sig || !/^[0-9a-f]{32}$/.test(device)) return null;
  const expected = await hmac(secret, device);
  if (expected.length !== sig.length) return null;
  let diff = 0;
  for (let i = 0; i < sig.length; i++) diff |= expected.charCodeAt(i) ^ sig.charCodeAt(i);
  return diff === 0 ? device : null;
}

/** The day a request counts against, in UTC+8, where most users live. */
export function dayOf(now: number): string {
  return new Date(now + 8 * 3600_000).toISOString().slice(0, 10);
}

type Message = { role?: unknown; content?: unknown };

/**
 * One question from the user, however many tool rounds it takes. Every round
 * resends the conversation, so the turn is known by what the last user message
 * says, together with the id the app gives that message (`X-Lotus-Turn`), or
 * without one by how many user messages there are. The app sends only the recent
 * part of a long conversation, so the count alone stops changing; and a reused id
 * still names one question, since the words are part of it.
 */
export async function turnOf(messages: Message[], id: string | null = null): Promise<string | null> {
  const users = messages.filter((m) => m?.role === "user");
  const last = users[users.length - 1];
  if (!last) return null;
  const text = typeof last.content === "string" ? last.content : JSON.stringify(last.content ?? "");
  const named = id && /^[\w-]{1,64}$/.test(id) ? `id:${id}` : `${users.length}`;
  return (await sha256(`${named}\n${text}`)).slice(0, 32);
}

/**
 * The request sent on to the model service: only the fields a chat needs, the
 * model narrowed to [MODELS] and the answer's length capped.
 */
export function upstreamBody(body: Record<string, unknown>, deployed?: string): Record<string, unknown> {
  // A picture goes to the model that sees. Otherwise a deployment that names its model answers
  // with it: the app's names are SiliconFlow's.
  const seeing = hasImages(body.messages);
  const model = seeing ? VISION_MODEL : deployed || (typeof body.model === "string" && MODELS.includes(body.model) ? body.model : DEFAULT_MODEL);
  const asked = typeof body.max_tokens === "number" ? body.max_tokens : MAX_TOKENS;
  const out: Record<string, unknown> = {
    model,
    messages: seeing ? capImages(body.messages) : body.messages,
    stream: body.stream === true,
    max_tokens: Math.max(1, Math.min(asked, MAX_TOKENS)),
  };
  // The last streamed event carries what the answer used, for the cost record.
  if (out.stream) out.stream_options = { include_usage: true };
  if (typeof body.temperature === "number") out.temperature = Math.max(0, Math.min(body.temperature, 1.5));
  if (Array.isArray(body.tools) && body.tools.length > 0) out.tools = body.tools;
  return { ...out, ...noThinking(model) };
}

/**
 * Answers straight away, without a thinking pass first: quicker, and the length cap goes to
 * the answer. SiliconFlow's models that can think (DeepSeek from V3.1, Qwen3) take `enable_thinking`.
 */
export function noThinking(model: string): Record<string, unknown> {
  return /deepseek-v(3\.[1-9]|[4-9])|qwen3/i.test(model) ? { enable_thinking: false } : {};
}

/**
 * The small model that keeps 關於我, and answers small talk, when the deployment names none. A paid
 * one: the free models' per-minute limit is fixed however much the account holds, and nothing the
 * user says is answered by a free model any more (the user, 2026-12-08).
 */
export const MEMORY_MODEL = "Qwen/Qwen3-32B";
export const MEMORY_MAX_TOKENS = 800;

/**
 * A request to keep 關於我 (`X-Lotus-Purpose: memory`): the conversation only, on the
 * small model, short, with no tools and no thinking, whatever the app asked for.
 */
export function memoryBody(body: Record<string, unknown>, model: string = MEMORY_MODEL): Record<string, unknown> {
  return {
    model,
    messages: textOnly(body.messages),
    stream: body.stream === true,
    max_tokens: MEMORY_MAX_TOKENS,
    temperature: 0.2,
    ...noThinking(model),
    ...(body.stream === true ? { stream_options: { include_usage: true } } : {}),
  };
}

export const SMALL_TALK_MAX_TOKENS = 300;

/**
 * A greeting or thanks (`X-Lotus-Purpose: chat`): on the small model, a few sentences,
 * no tools, whatever the app asked for. The app hands it on to 蓮寶 proper if it is more.
 */
export function smallTalkBody(body: Record<string, unknown>, model: string = MEMORY_MODEL): Record<string, unknown> {
  return {
    model,
    messages: textOnly(body.messages),
    stream: body.stream === true,
    max_tokens: SMALL_TALK_MAX_TOKENS,
    temperature: 0.7,
    ...noThinking(model),
    ...(body.stream === true ? { stream_options: { include_usage: true } } : {}),
  };
}

/** Where a scripture question goes, by agent; only these are answered through here. */
export const SCRIPTURE: Record<string, string> = {
  wenchao: "https://wenchao.foyue.org/api/ai",
  daan: "https://foyue.org/api/ask",
};

/**
 * The history kept, beginning at a question: both books keep only the last six messages they are
 * sent, so one spent on an answer whose question they cannot see is both wasted and read out of
 * context. The app sends whole exchanges (`AskHistory`); an older one, or anything else, is cut
 * here to the same shape — never more than it sent, only without the half it began on.
 */
function fromAQuestion(list: Message[]): Message[] {
  let i = 0;
  while (i < list.length && list[i].role !== "user") i += 1;
  return list.slice(i);
}

/** What may go on to foyue.org's 問法: one question of at most 300 characters and the last six turns from a question, each cut to 800. */
export function daanBody(body: Record<string, unknown> | null): { q: string; history: { role: string; content: string }[] } | null {
  const q = typeof body?.q === "string" ? body.q.trim().slice(0, 300) : "";
  if (!q) return null;
  const history = (Array.isArray(body?.history) ? body!.history as Message[] : [])
    .filter((m) => (m?.role === "user" || m?.role === "assistant") && typeof m.content === "string")
    .slice(-6);
  return { q, history: fromAQuestion(history).map((m) => ({ role: m.role as string, content: (m.content as string).slice(0, 800) })) };
}

/**
 * The scripture request sent on: the last six messages as plain role and text, from a question
 * (see [fromAQuestion]), and the article a passage came from; null when there is no question.
 * Nothing else is passed.
 */
export function scriptureBody(body: Record<string, unknown> | null): Record<string, unknown> | null {
  if (!body || !Array.isArray(body.messages)) return null;
  const kept = (body.messages as Message[])
    .filter((m) => (m?.role === "user" || m?.role === "assistant") && typeof m.content === "string")
    .slice(-6);
  const messages = fromAQuestion(kept).map((m) => ({ role: m.role as string, content: (m.content as string).slice(0, 4000) }));
  if (!messages.some((m) => m.role === "user" && m.content.trim())) return null;
  const out: Record<string, unknown> = { messages };
  if (typeof body.articleId === "string" && /^[\w.-]{1,120}$/.test(body.articleId)) out.articleId = body.articleId;
  return out;
}

// Credits. One currency for everything that costs the project money: a question to 蓮寶, a
// question to a book agent, later read-aloud and more. Today's free credits are topped up to the
// day's amount (never added up, nothing for coming back day after day); bought credits never run out
// by time; a membership pays a month's credits in each month. Free credits are spent first.

export type Wallet = {
  /** Today's free credits left, for [freeDay]. */
  free: number;
  freeDay: string;
  /** Bought or redeemed: kept until used. */
  paid: number;
  /** Membership months still to pay in, and when the next one comes due (ms). */
  memberLeft: number;
  memberNext: number;
};

export type CreditRules = { dailyFree: number; memberMonthly: number };

export type Grant = { kind: "daily" | "member"; delta: number };

export const MONTH_MS = 30 * 86400_000;

export function emptyWallet(): Wallet {
  return { free: 0, freeDay: "", paid: 0, memberLeft: 0, memberNext: 0 };
}

/** The wallet as of [day] and [now]: the free credits topped up for a new day, membership months come due paid in. */
export function settle(w: Wallet, day: string, now: number, rules: CreditRules): { wallet: Wallet; grants: Grant[] } {
  const out = { ...w };
  const grants: Grant[] = [];
  if (out.freeDay !== day) {
    grants.push({ kind: "daily", delta: rules.dailyFree });
    out.free = rules.dailyFree;
    out.freeDay = day;
  }
  while (out.memberLeft > 0 && now >= out.memberNext) {
    out.paid += rules.memberMonthly;
    out.memberLeft -= 1;
    out.memberNext += MONTH_MS;
    grants.push({ kind: "member", delta: rules.memberMonthly });
  }
  return { wallet: out, grants };
}

/** [price] taken, free credits first; null when there is not enough. */
export function spend(w: Wallet, price: number): { wallet: Wallet; fromFree: number; fromPaid: number } | null {
  if (price <= 0) return { wallet: w, fromFree: 0, fromPaid: 0 };
  if (w.free + w.paid < price) return null;
  const fromFree = Math.min(w.free, price);
  const fromPaid = price - fromFree;
  return { wallet: { ...w, free: w.free - fromFree, paid: w.paid - fromPaid }, fromFree, fromPaid };
}

/**
 * The 放生池's sets of fish, once exchanged for credits (11-12 to 11-13); since the user's word of 11-13 each creature
 * is chosen and bought at the pond's market on its own, so a set is sold no more and what was paid for one is given
 * back once (`refundSets`). Its places come of themselves as fish are let go, and are never sold.
 */
export const POND_GOODS = ["fish_gold", "fish_koi", "fish_stream"];

/** What can be unlocked with credits, each once and then for good. */
export const UNLOCKABLE = ["lotus", "lotus_bibs"];

/**
 * Paying to unlock something: only from credits bought or redeemed, as the free ones are given for questions and
 * the gifts that pay for them go to nothing else. Already unlocked costs nothing, so a retry never charges twice;
 * null when there is not enough.
 */
export function payUnlock(w: Wallet, price: number, already: boolean): { wallet: Wallet; charged: number } | null {
  if (already) return { wallet: w, charged: 0 };
  // Credits are one kind, given or bought (the user, 2026-11-13): today's free ones first, as for a question.
  const paid = spend(w, price);
  if (!paid) return null;
  return { wallet: paid.wallet, charged: price };
}

/**
 * The 放生池 as the service keeps it for one owner (an install, or the account it is linked to), so that what was
 * bought and how far the places have opened follow the person to another phone, and the day is the service's own.
 * [pails] and [feeds] are what was used of [day]'s free ones.
 */
export type PondState = {
  day: string; pails: number; feeds: number; boughtPails: number; boughtFood: number; released: number; waiting: string[];
  /** Today's: let go and counted toward the places (at most `POND_COUNTS_DAY`), and creatures and handfuls bought. */
  countedToday?: number; fishToday?: number; foodToday?: number;
  /**
   * The days on which a whole pail (`POND_DAY_PAIL`) was let go, each counted once, never in a row (11-21): what opens
   * the places further off. [opened] is how many places are open, the small pond the first; it only ever grows, so a
   * place opened under the earlier rule (by creatures let go) stays open.
   */
  days?: number; opened?: number;
};
export type PondOp = { id: string; kind: string; n?: number; look?: string };
export type PondResult = "ok" | "none" | "not_enough" | "full" | "enough" | "bad";

/**
 * What one creature costs at the pond's market, by its look's key (the app's `FishLook.key`, which never changes), in
 * credits: each kind its own, as the user asked (11-13). One not listed is not sold (an invasive kind never is).
 */
export const POND_FISH_PRICES: Record<string, number> = {
  // 田螺, 泥鰍, 麥穗魚, 鯽魚
  sn: 1, lo: 1, sm: 1, sc: 1,
  // 鯉魚 in all its colours, 鯿魚, 鱤魚
  r: 2, k: 2, i: 2, g: 2, a: 2, w: 2, t: 2, kt: 2, ks: 2, kp: 2, ka: 2, sb: 2, ss: 2,
  // 金魚, 中華草龜, the sea's fish
  gr: 3, go: 3, gb: 3, gc: 3, tu: 3, sg: 3, sk: 3, sr: 3,
  // 綠蠵龜
  st: 5,
};

/** Creatures bought and not yet in the pail: no more than a pail holds. */
export const POND_WAITING_MAX = 5;

/** Pails and handfuls given each day. */
export const POND_FREE = 3;
/**
 * A day's free three pails, five each: what a pond kept before the days were counted was given a day for (`withDays`).
 * Since 11-28 every creature let go counts toward the places, bought or given alike (the user: 「買的魚算升級」).
 */
export const POND_COUNTS_DAY = 15;
/** The most creatures one op may say were let go: more than a pail's worth at once is not believed. */
export const POND_MAX_RELEASED = 20;

/** A day counts toward the places once a whole pail of it is let go. */
export const POND_DAY_PAIL = 5;
/** The days of letting go each place opens at, the small pond first, in the app's `Place` order: 河, 湖, 江, 海, 七寶池 (四十八願). */
export const POND_PLACE_DAYS = [0, 3, 8, 15, 24, 48];
/** What opened each place before 11-21, by creatures let go: only to keep open what was open then. */
export const POND_PLACE_LEGACY = [0, 30, 80, 150, 250, 400];

/** How many places [days] of letting go opened, as they did from 11-21 to 11-28. */
export function placesOpenBy(days: number): number {
  return POND_PLACE_DAYS.filter((d) => days >= d).length;
}

/**
 * How many each water holds, in the app's `Place` order (小池, 河, 湖, 江, 海, 七寶池, which keeps none): a place opens
 * as the water before it is full (the user, 11-28: 「魚池的升級按放魚的數量…放滿後再升級」), so at the room of every
 * water before it, let go all told (`Place.at`).
 */
export const POND_PLACE_ROOM = [360, 600, 900, 1200, 1800, 0];

/** How many places [released], all told, open. */
export function placesOpenByFish(released: number): number {
  let at = 0;
  let n = 0;
  for (const room of POND_PLACE_ROOM) {
    if (released >= at) n++;
    at += room;
  }
  return n;
}

/**
 * A pond kept before the days were counted is given them: a day for every fifteen let go (a day's free three pails),
 * and the places it had opened by creatures let go stay open.
 */
export function withDays(s: PondState): PondState {
  if (s.days !== undefined && s.opened !== undefined) return s;
  const days = s.days ?? Math.ceil(s.released / POND_COUNTS_DAY);
  const legacy = POND_PLACE_LEGACY.filter((at) => s.released >= at).length;
  return { ...s, days, opened: Math.max(s.opened ?? 1, legacy, placesOpenBy(days)) };
}

export function emptyPond(day: string): PondState {
  return { day, pails: 0, feeds: 0, boughtPails: 0, boughtFood: 0, released: 0, waiting: [], countedToday: 0, fishToday: 0, foodToday: 0 };
}

/** As it stands on [day]: a new day's free ones are all there again; what was bought stays. */
export function pondOn(s: PondState, day: string): PondState {
  const kept = withDays(s);
  return kept.day === day ? kept : { ...kept, day, pails: 0, feeds: 0, countedToday: 0, fishToday: 0, foodToday: 0 };
}

/**
 * One thing done at the pond. "pail" and "feed" take one of the day's free ones, then one bought; "buy_pail" and
 * "buy_food" pay [prices] from the wallet, free credits first, and keep one until used; "buy_fish" buys one creature
 * of [look] at its own price (`POND_FISH_PRICES`), kept waiting until "take_fish" puts it in the pail; "released"
 * counts [n] let go toward the places, up to `POND_COUNTS_DAY` a day. What is bought has no daily ceiling (the user,
 * 11-14: 「積分兌換不要有限額」); the pail holds five, waiting ones included ("full"). "enough" is no longer answered,
 * though an older app still understands it.
 */
export function pondStep(s: PondState, op: PondOp, w: Wallet, prices: { pail: number; food: number }): { state: PondState; wallet: Wallet; result: PondResult; charged: number } {
  const same = (result: PondResult) => ({ state: s, wallet: w, result, charged: 0 });
  switch (op.kind) {
    case "pail":
      if (s.pails < POND_FREE) return { state: { ...s, pails: s.pails + 1 }, wallet: w, result: "ok", charged: 0 };
      if (s.boughtPails > 0) return { state: { ...s, boughtPails: s.boughtPails - 1 }, wallet: w, result: "ok", charged: 0 };
      return same("none");
    case "feed":
      if (s.feeds < POND_FREE) return { state: { ...s, feeds: s.feeds + 1 }, wallet: w, result: "ok", charged: 0 };
      if (s.boughtFood > 0) return { state: { ...s, boughtFood: s.boughtFood - 1 }, wallet: w, result: "ok", charged: 0 };
      return same("none");
    case "buy_pail":
    case "buy_food": {
      const price = op.kind === "buy_pail" ? prices.pail : prices.food;
      const paid = spend(w, price);
      if (!paid) return same("not_enough");
      const state = op.kind === "buy_pail"
        ? { ...s, boughtPails: s.boughtPails + 1, fishToday: (s.fishToday ?? 0) + 5 }
        : { ...s, boughtFood: s.boughtFood + 1, foodToday: (s.foodToday ?? 0) + 1 };
      return { state, wallet: paid.wallet, result: "ok", charged: price };
    }
    case "buy_fish": {
      const price = POND_FISH_PRICES[op.look ?? ""];
      if (price === undefined) return same("bad");
      const waiting = s.waiting ?? [];
      if (waiting.length >= POND_WAITING_MAX) return same("full");
      const paid = spend(w, price);
      if (!paid) return same("not_enough");
      return { state: { ...s, waiting: [...waiting, op.look!], fishToday: (s.fishToday ?? 0) + 1 }, wallet: paid.wallet, result: "ok", charged: price };
    }
    case "take_fish": {
      const waiting = s.waiting ?? [];
      const at = waiting.indexOf(op.look ?? "");
      if (at < 0) return same("none");
      return { state: { ...s, waiting: waiting.filter((_, i) => i !== at) }, wallet: w, result: "ok", charged: 0 };
    }
    case "released": {
      const n = Math.floor(Number(op.n));
      if (!(n >= 1 && n <= POND_MAX_RELEASED)) return same("bad");
      // Every one counted toward the places; the days are still kept, as an older app reads them.
      const before = s.countedToday ?? 0;
      const counted = n;
      // The day's first whole pail makes it a day of letting go.
      const k = withDays(s);
      const days = (k.days ?? 0) + (before < POND_DAY_PAIL && before + counted >= POND_DAY_PAIL ? 1 : 0);
      const opened = Math.max(k.opened ?? 1, placesOpenByFish(s.released + counted));
      return { state: { ...k, released: s.released + counted, countedToday: before + counted, days, opened }, wallet: w, result: "ok", charged: 0 };
    }
    default:
      return same("bad");
  }
}

/** A membership of [months] starts now, or follows the months already bought. */
export function addMembership(w: Wallet, months: number, now: number): Wallet {
  return { ...w, memberLeft: w.memberLeft + months, memberNext: w.memberLeft > 0 ? w.memberNext : now };
}

/** Redeem codes: no 0/O or 1/I to misread; written in fours. */
const CODE_LETTERS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
export const CODE_LENGTH = 16;

export function newCode(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(CODE_LENGTH));
  const raw = Array.from(bytes, (b) => CODE_LETTERS[b % CODE_LETTERS.length]).join("");
  return raw.match(/.{4}/g)!.join("-");
}

/** A code as typed, made comparable; null when it cannot be one. */
export function normalizeCode(input: unknown): string | null {
  if (typeof input !== "string") return null;
  const c = input.toUpperCase().replace(/[\s-]/g, "");
  if (c.length !== CODE_LENGTH || [...c].some((ch) => !CODE_LETTERS.includes(ch))) return null;
  return c;
}

// What answers really cost, so each feature's price in credits can be kept well above it.
// Prices are 元 per million tokens, as SiliconFlow bills them; check them against the bill.

export const MODEL_PRICES: Record<string, { input: number; output: number }> = {
  "deepseek-ai/DeepSeek-V3": { input: 2, output: 8 },
  "Qwen/Qwen3-32B": { input: 1, output: 4 },
  "Qwen/Qwen3-8B": { input: 0, output: 0 },
  // Not yet read off SiliconFlow's own price list: about $0.2 / $0.6 a million elsewhere. Check the bill.
  "Qwen/Qwen3-VL-32B-Instruct": { input: 1.5, output: 4.5 },
  // SiliconFlow, 2026-10-30, the peak of its time-of-day prices.
  "deepseek-ai/DeepSeek-V4.1-Flash": { input: 2, output: 8 },
};

export type Usage = { prompt: number; completion: number };

/** The last `usage` in an OpenAI-style answer, streamed or not; null when it gave none. */
export function usageOf(text: string): Usage | null {
  let found: Usage | null = null;
  const bodies = text.includes("data:")
    ? text.split("\n").filter((l) => l.startsWith("data:")).map((l) => l.slice(5).trim())
    : [text];
  for (const b of bodies) {
    if (!b.startsWith("{")) continue;
    try {
      const u = (JSON.parse(b) as { usage?: { prompt_tokens?: number; completion_tokens?: number } }).usage;
      if (u && typeof u.prompt_tokens === "number") found = { prompt: u.prompt_tokens, completion: u.completion_tokens ?? 0 };
    } catch {
      // A partial line is no usage.
    }
  }
  return found;
}

/** What [usage] on [model] cost, in millionths of a 元; an unknown model costs as the default. */
export function costMicro(model: string, usage: Usage): number {
  const p = MODEL_PRICES[model] ?? MODEL_PRICES[DEFAULT_MODEL];
  return Math.round(p.input * usage.prompt + p.output * usage.completion);
}

// The web: a search through Bocha, and the text of one public page.

export const FRESHNESS = ["noLimit", "oneDay", "oneWeek", "oneMonth", "oneYear"];
export const MAX_QUERY = 100;
export const MAX_RESULTS = 8;

/** What may be sent to the search service: the words, how recent, how many. Null when there is nothing to search. */
export function searchBody(body: Record<string, unknown> | null): { query: string; freshness: string; count: number; summary: boolean } | null {
  const query = typeof body?.query === "string" ? body.query.replace(/\s+/g, " ").trim().slice(0, MAX_QUERY) : "";
  if (!query) return null;
  const freshness = FRESHNESS.includes(String(body?.freshness)) ? String(body!.freshness) : "noLimit";
  const n = Math.floor(Number(body?.count ?? 6));
  return { query, freshness, count: Number.isFinite(n) ? Math.min(MAX_RESULTS, Math.max(1, n)) : 6, summary: true };
}

export type WebResult = { title: string; url: string; snippet: string; site: string; date: string | null };

/** Bocha's answer as numbered-ready results: only http(s) pages, each snippet a few hundred characters. */
export function bochaResults(answer: unknown): WebResult[] {
  const pages = (answer as { data?: { webPages?: { value?: unknown[] } } })?.data?.webPages?.value;
  if (!Array.isArray(pages)) return [];
  return pages.flatMap((p) => {
    const o = p as Record<string, unknown>;
    const url = typeof o.url === "string" ? o.url : "";
    if (!/^https?:\/\//i.test(url)) return [];
    const text = (v: unknown) => (typeof v === "string" ? v.replace(/\s+/g, " ").trim() : "");
    const snippet = text(o.summary) || text(o.snippet);
    const date = text(o.datePublished) || text(o.dateLastCrawled);
    return [{ title: text(o.name).slice(0, 120), url, snippet: snippet.slice(0, 300), site: text(o.siteName).slice(0, 40), date: date ? date.slice(0, 10) : null }];
  });
}

/**
 * A page that may be read: http(s) on the usual ports, no name or password in it, and not
 * this machine, a private network, or a cloud's own addresses. Checked again on every redirect.
 */
export function publicUrl(raw: unknown): URL | null {
  if (typeof raw !== "string" || raw.length > 2000) return null;
  let url: URL;
  try {
    url = new URL(raw.trim());
  } catch {
    return null;
  }
  if (url.protocol !== "http:" && url.protocol !== "https:") return null;
  if (url.username || url.password || (url.port && url.port !== "80" && url.port !== "443")) return null;
  const host = url.hostname.toLowerCase().replace(/\.$/, "");
  if (!host.includes(".") || host.startsWith("[")) return null;
  if (/(^|\.)(localhost|local|internal|intranet|lan|home|corp|arpa)$/.test(host)) return null;
  const ip = host.match(/^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$/);
  if (ip) {
    const [a, b] = [Number(ip[1]), Number(ip[2])];
    if (a === 0 || a === 10 || a === 127 || a >= 224 || (a === 169 && b === 254) || (a === 172 && b >= 16 && b <= 31) ||
      (a === 192 && b === 168) || (a === 100 && b >= 64 && b <= 127) || (a === 198 && (b === 18 || b === 19))) return null;
  } else if (/^[\d.]+$/.test(host) || /^0x/i.test(host)) {
    return null; // A number written some other way, such as 2130706433.
  }
  return url;
}

/** The charset a page says it is in, from its header or its first bytes; utf-8 when it does not say. */
export function charsetOf(contentType: string | null, head: string): string {
  const said = contentType?.match(/charset=["']?([\w-]+)/i)?.[1] ?? head.match(/<meta[^>]+charset=["']?([\w-]+)/i)?.[1];
  return (said ?? "utf-8").toLowerCase();
}

export const MAX_PAGE_TEXT = 6000;

const ENTITIES: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " ", middot: "·", hellip: "…", mdash: "—", ldquo: "“", rdquo: "”", lsquo: "‘", rsquo: "’" };

function decodeEntities(s: string): string {
  return s.replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi, (m, e: string) => {
    if (e[0] === "#") {
      const code = e[1] === "x" || e[1] === "X" ? parseInt(e.slice(2), 16) : parseInt(e.slice(1), 10);
      return code > 0 && code < 0x110000 ? String.fromCodePoint(code) : m;
    }
    return ENTITIES[e.toLowerCase()] ?? m;
  });
}

/**
 * A page's title and readable words: scripts, styles, menus, headers and footers left out,
 * the article or main part when it has one, a line per block, at most [MAX_PAGE_TEXT] characters.
 */
export function pageText(html: string, max = MAX_PAGE_TEXT): { title: string; text: string; cut: boolean } {
  const title = decodeEntities(html.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1] ?? "").replace(/\s+/g, " ").trim().slice(0, 200);
  let body = html
    .replace(/<!--[\s\S]*?-->/g, " ")
    .replace(/<(script|style|noscript|svg|template|iframe|head|nav|header|footer|aside|form|button|select)\b[\s\S]*?<\/\1\s*>/gi, " ");
  const main = body.match(/<article\b[\s\S]*<\/article>/i)?.[0] ?? body.match(/<main\b[\s\S]*<\/main>/i)?.[0];
  if (main && main.replace(/<[^>]+>/g, "").trim().length > 200) body = main;
  const text = decodeEntities(
    body
      .replace(/<br\s*\/?>/gi, "\n")
      .replace(/<\/?(p|div|section|article|main|li|ul|ol|h[1-6]|tr|table|blockquote|pre|dd|dt|figcaption)\b[^>]*>/gi, "\n")
      .replace(/<[^>]+>/g, " "),
  )
    .split("\n")
    .map((l) => l.replace(/[ \t\f\v 　]+/g, " ").trim())
    .filter((l) => l.length > 0)
    .join("\n");
  return { title, text: text.slice(0, max), cut: text.length > max };
}


// Speech to words, for a phone with no recognizer of its own.

/** SiliconFlow's speech recognizer: free, and good with Chinese. */
export const LISTEN_MODEL = "FunAudioLLM/SenseVoiceSmall";

/** A minute of 16 kHz mono WAV, with room to spare. */
export const MAX_AUDIO_BYTES = 2_500_000;

// The shop: credit packs bought through Stripe Checkout. Every pack is the fixed rate (CREDITS_PER_YUAN),
// so none is "better value" than another and nothing nudges toward a bigger one.

/**
 * One credit pack: its id, the credits it adds, its price in the smallest unit of [currency] (分), and, when it
 * may be paid only some ways, which (Waffo's names).
 */
export type Product = { id: string; credits: number; amount: number; currency: string; methods?: string[] };

/**
 * Below this (分) a pack is paid by WeChat Pay alone: a card's or Alipay's fixed fee on Waffo (US$0.50, about 3.6 元)
 * would take more than the credits cost, and WeChat Pay has none.
 */
export const WECHAT_ONLY_BELOW = 1000;

/** The packs on sale, from a list of 元 amounts ("6,30,100,300"); anything not a whole 1–2000 is left out. */
export function shopProducts(perYuan: number, yuan: string | undefined): Product[] {
  if (!(perYuan > 0)) return [];
  const amounts = (yuan ?? "6,30,100,300").split(",").map((s) => Number(s.trim())).filter((n) => Number.isInteger(n) && n >= 1 && n <= 2000);
  return [...new Set(amounts)].sort((a, b) => a - b).map((y) => {
    const p: Product = { id: `credits-${y * perYuan}`, credits: y * perYuan, amount: y * 100, currency: "cny" };
    return p.amount < WECHAT_ONLY_BELOW ? { ...p, methods: ["wechat"] } : p;
  });
}

/**
 * The payment page's language, from the phone's languages for the app in their order (`language` in the checkout
 * request, BCP 47 tags joined by commas as Android's LocaleList writes them: "zh-Hans-CN", "zh-TW,en-US", "fr-FR,ja-JP";
 * docs/LANGUAGE.md): Waffo's tag and Stripe's locale. A page written by others speaks the phone's language as far as
 * it has it, the first of them it has. Chinese is told apart as the app's interface is: Simplified where it is
 * written Hans; else Traditional where it is written Hant or is Taiwan's, Hong Kong's or Macau's; else Simplified.
 * Where the page has none of them it is given the app's own, Traditional, so it reads as the app did.
 * Waffo refuses a tag outside its list, so only its own words are ever sent. An app from before says nothing, and
 * then nothing is said: each page follows the browser, as it did.
 */
export function payPageLanguage(said: unknown): { waffo: string; stripe: string } | null {
  const tags = (typeof said === "string" ? said : "").split(",").slice(0, 8)
    .map((t) => t.trim().toLowerCase().replace(/_/g, "-"))
    .filter((t) => /^[a-z]{2,3}(-[a-z0-9]{1,8})*$/.test(t));
  if (tags.length === 0) return null;
  for (const t of tags) {
    const lang = t.split("-")[0];
    if (lang === "zh") {
      // A script said outright wins, as the phone shows the app's interface in it; else the place decides.
      if (!/-hans\b/.test(t) && /-(hant|tw|hk|mo)\b/.test(t)) return /-(hk|mo)\b/.test(t) ? { waffo: "zh-Hant-HK", stripe: "zh-HK" } : { waffo: "zh-Hant-TW", stripe: "zh-TW" };
      return { waffo: "zh-Hans", stripe: "zh" };
    }
    const other = PAY_PAGE_LANGUAGES[lang];
    if (other) return { waffo: other, stripe: other === "pt-BR" ? "pt-BR" : lang };
  }
  return { waffo: "zh-Hant-TW", stripe: "zh-TW" };
}

/** Waffo's payment-page languages other than Chinese, by the phone's language (its create-session `language` list). */
const PAY_PAGE_LANGUAGES: Record<string, string> = {
  en: "en", ja: "ja-JP", ko: "ko-KR", th: "th-TH", vi: "vi-VN", id: "id-ID", ms: "ms-MY",
  ru: "ru-RU", pl: "pl-PL", tr: "tr-TR", pt: "pt-BR", es: "es-MX",
};

/** The form Stripe's Checkout Sessions API takes for one [product], bought by [owner]; [site] is where it returns. */
export function checkoutForm(product: Product, owner: string, site: string, language?: unknown): string {
  const f = new URLSearchParams();
  f.set("mode", "payment");
  f.set("locale", payPageLanguage(language)?.stripe ?? "auto");
  f.set("line_items[0][quantity]", "1");
  f.set("line_items[0][price_data][currency]", product.currency);
  f.set("line_items[0][price_data][unit_amount]", String(product.amount));
  f.set("line_items[0][price_data][product_data][name]", `蓮寶積分 ${product.credits}`);
  f.set("client_reference_id", owner);
  f.set("metadata[owner]", owner);
  f.set("metadata[product]", product.id);
  f.set("metadata[credits]", String(product.credits));
  f.set("success_url", `${site.replace(/\/$/, "")}/paid`);
  f.set("cancel_url", `${site.replace(/\/$/, "")}/paid?cancelled=1`);
  return f.toString();
}

/**
 * Whether [header] (Stripe-Signature) signs [payload] with [secret]: an HMAC-SHA256 of "t.payload" matching one
 * of its v1 values, made within [tolerance] seconds of [now] (ms), so an old message cannot be sent again.
 */
export async function stripeSigned(header: string | null, payload: string, secret: string, now: number, tolerance = 300): Promise<boolean> {
  if (!header || !secret) return false;
  const parts = header.split(",").map((p) => p.trim().split("="));
  const t = Number(parts.find(([k]) => k === "t")?.[1]);
  const sigs = parts.filter(([k]) => k === "v1").map(([, v]) => v ?? "");
  if (!Number.isFinite(t) || sigs.length === 0 || Math.abs(now / 1000 - t) > tolerance) return false;
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const mac = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(`${t}.${payload}`)));
  const hex = [...mac].map((b) => b.toString(16).padStart(2, "0")).join("");
  return sigs.some((s) => s.length === hex.length && [...s].reduce((d, c, i) => d | (c.charCodeAt(0) ^ hex.charCodeAt(i)), 0) === 0);
}

/** The items on sale for credits, from a list of ids ("lotus,fish_gold"); only what can be unlocked, each once. */
export function shopItems(list: string | undefined): string[] {
  return [...new Set((list ?? "lotus").split(",").map((s) => s.trim()).filter((id) => UNLOCKABLE.includes(id)))];
}

/**
 * How many of a pack's [credits] a refund takes back now: the share [refunded] is of what was paid ([amount]),
 * less what earlier refunds of it [taken] already.
 */
export function refundTakes(credits: number, amount: number, refunded: number, taken: number): number {
  if (!(amount > 0) || !(refunded > 0)) return 0;
  const share = Math.floor((credits * Math.min(refunded, amount)) / amount);
  return Math.max(0, share - taken);
}

// Feedback: what users write to the project, from the app or the site. Kept as written, read by the project only.

export const FEEDBACK_KINDS = ["bug", "idea", "wish", "other"] as const;
export type FeedbackKind = (typeof FEEDBACK_KINDS)[number];
/** [open]: the writer asked for the words (only the words) to stand in 蓮友園地 once the project has read them. */
export type Feedback = {
  kind: FeedbackKind; text: string; contact: string; version: string; os: string; device: string; log: string; source: "app" | "site";
  open: boolean;
};
export const FEEDBACK_MAX = 4000;
export const FEEDBACK_LOG_MAX = 16000;

const clip = (v: unknown, max: number): string => (typeof v === "string" ? v.trim().slice(0, max) : "");

/** A message as it may be kept: a known kind and some words; the rest cut to size, and a log only with a problem. */
export function feedbackOf(body: unknown, source: "app" | "site"): Feedback | null {
  if (!body || typeof body !== "object") return null;
  const b = body as Record<string, unknown>;
  const kind = FEEDBACK_KINDS.find((k) => k === b.kind);
  const text = clip(b.text, FEEDBACK_MAX);
  const log = kind === "bug" ? clip(b.log, FEEDBACK_LOG_MAX) : "";
  if (!kind || (!text && !log)) return null;
  return {
    kind, text, contact: clip(b.contact, 200), version: clip(b.version, 40), os: clip(b.os, 40), device: clip(b.device, 60), log, source,
    // Only words can be shown, so a message of a log alone is never opened.
    open: b.open === true && text.length > 0,
  };
}

/** Whether [contact] can be answered by mail. */
export function isMail(contact: string): boolean {
  return /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(contact);
}

// 蓮友園地: what writers chose to show, once the project has read it, with the project's answer. Only the words and
// the kind are ever shown; a contact, a device or a log never leaves the project.

/** Where a post stands with the project; "" until it has said anything. */
export const POST_STATUS = ["", "heard", "doing", "done", "later"] as const;
export type PostStatus = (typeof POST_STATUS)[number];
/** pending: not yet read; shown: in 蓮友園地; hidden: kept with the project only. */
export const POST_STATES = ["pending", "shown", "hidden"] as const;
export type PostState = (typeof POST_STATES)[number];
export const REPLY_MAX = 2000;
/** A page of 蓮友園地. */
export const COMMUNITY_PAGE = 30;
/** How many 我也想要 one browser or phone (and one address) may change in a day. */
export const WANTS_PER_DAY = 60;

/** The name a post stands under: 蓮友 and four letters from who wrote it, the same for the same phone or browser. */
export async function whoOf(writer: string): Promise<string> {
  const h = await sha256(`who:${writer}`);
  const letters = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  let tag = "";
  for (let i = 0; i < 4; i++) tag += letters[parseInt(h.slice(i * 2, i * 2 + 2), 16) % letters.length];
  return `蓮友 ${tag}`;
}

/** A browser's own random id for 我也想要 (the site keeps it); anything else is no id. */
export function clientOf(value: string | null): string | null {
  return value && /^[A-Za-z0-9_-]{16,64}$/.test(value) ? value : null;
}

/** What the project may change on a post, cut to size; null when nothing in it is known. */
export function postEdit(body: unknown): { id: number; state?: PostState; status?: PostStatus; version?: string; reply?: string } | null {
  if (!body || typeof body !== "object") return null;
  const b = body as Record<string, unknown>;
  const id = Number(b.id);
  if (!Number.isInteger(id) || id < 1) return null;
  const edit: { id: number; state?: PostState; status?: PostStatus; version?: string; reply?: string } = { id };
  const state = POST_STATES.find((x) => x === b.state);
  if (state) edit.state = state;
  const status = POST_STATUS.find((x) => x === b.status);
  if (status !== undefined && typeof b.status === "string") edit.status = status;
  if (typeof b.version === "string") edit.version = b.version.trim().slice(0, 20);
  if (typeof b.reply === "string") edit.reply = b.reply.trim().slice(0, REPLY_MAX);
  return Object.keys(edit).length > 1 ? edit : null;
}

/** The note the project's mailbox gets for one message. */
export function feedbackMail(f: Feedback, id: number): { subject: string; text: string } {
  const label = { bug: "問題", idea: "建議", wish: "許願", other: "其他" }[f.kind];
  const head = f.text.replace(/\s+/g, " ").slice(0, 40) || "（附記錄）";
  const lines = [
    f.text,
    "",
    `#${id} · ${label} · ${f.source === "app" ? "App" : "網站"}${f.open ? " · 願意公開，待審" : ""}`,
    [f.version && `版本 ${f.version}`, f.os, f.device].filter(Boolean).join(" · "),
    f.contact && `聯絡：${f.contact}`,
    f.log && `\n記錄：\n${f.log}`,
  ];
  return { subject: `蓮寶意見 · ${label} · ${head}`, text: lines.filter((l) => l !== "").join("\n") };
}

// Waffo Pancake: a merchant of record for one-time packs, paid with Alipay, WeChat Pay or a card on its page.
// Requests are signed with the merchant's RSA key; its webhooks are signed with Waffo's, one per mode.

export const WAFFO_API = "https://api.waffo.ai";
export const WAFFO_CHECKOUT_PATH = "/v1/actions/checkout/create-session";

/** Waffo's webhook keys as its SDK carries them (waffo-pancake-sdk-ts, src/webhooks.ts); the dashboard's copy wins when set. */
export const WAFFO_WEBHOOK_KEYS: Record<"prod" | "test", string> = {
  prod: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAz+xApdTIb4ua+DgZKQ54iBsD82ybyhGCLRETONW4Jgbb3A8DUM1LqBk6r/CmTOCHqLalTQHNigvP3R5zkDNX" +
    "iRJz6gA4MJ/+8K0+mnEE2RISQzN+Qu65TNd6svb+INm/kMaftY4uIXr6y6kchtTJdwnQhcKdAL2v7h7IFnkVelQsKxDdb2PqX8xX/qwd01iXvMcpCCaXovUwZsxH2QN5" +
    "ZKBTseJivbhUeyJCco4fdUyxOMHe2ybCVhyvim2uxAl1nkvL5L8RCWMCAV55LLo09OhmLahz/DYNu13YLVP6dvIT09ZFBYU6Owj1NxdinTynlJCFS9VYwBgmftosSE1UdwIDAQAB",
  test: "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAxnmRY6yMMA3lVqmAU6ZGb1sjL/+r/z6E+ZjkXaDAKiqOhk9rpazni0bNsGXwmftTPk9jy2wn+j6JHODD/WH/" +
    "SCnSfvKkLIjy4Hk7BuCgB174C0ydan7J+KgXLkOwgCAxxB68t2tezldwo74ZpXgnF49opzMvQ9prEwIAWOE+kV9iK6gx/AckSMtHIHpUesoPDkldpmFHlB2qpf1vsFTZ" +
    "5kD6DmGl+2GIVK01aChy2lk8pLv0yUMu18v44sLkO5M44TkGPJD9qG09wrvVG2wpOTVCn1n5pP8P+HRLcgzbUB3OlZVfdFurn6EZwtyL4ZD9kdkQ4EZE/9inKcp3c1h4xwIDAQAB",
};

const RSA = { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" } as const;

/** The DER bytes of a key given as PEM or as bare base64, whatever its line breaks and quotes. */
export function derOf(key: string): Uint8Array {
  const b64 = key.replace(/-----[^-]+-----/g, "").replace(/\\n/g, "").replace(/["'\s]/g, "");
  return Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
}

function base64(bytes: ArrayBuffer | Uint8Array): string {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s);
}

/**
 * The headers of a request to Waffo's API: `METHOD\nPATH\nTIMESTAMP\nbase64(sha256(body))` signed with the
 * merchant's PKCS#8 key, the timestamp in seconds (Waffo takes it up to five minutes old, one minute early).
 */
export async function waffoHeaders(method: string, path: string, body: string, merchant: string, privateKey: string, now: number): Promise<Record<string, string>> {
  const timestamp = String(Math.floor(now / 1000));
  const bodyHash = base64(await crypto.subtle.digest("SHA-256", encoder.encode(body)));
  const key = await crypto.subtle.importKey("pkcs8", derOf(privateKey), RSA, false, ["sign"]);
  const signature = base64(await crypto.subtle.sign(RSA, key, encoder.encode(`${method}\n${path}\n${timestamp}\n${bodyHash}`)));
  return { "x-merchant-id": merchant, "x-timestamp": timestamp, "x-signature": signature, "content-type": "application/json" };
}

/** "10.00" as 分 (1000); NaN for anything that is not an amount. */
export function centsOf(amount: unknown): number {
  const s = typeof amount === "number" ? amount.toFixed(2) : String(amount ?? "");
  const m = s.trim().match(/^(\d+)(?:\.(\d{1,2}))?$/);
  return m ? Number(m[1]) * 100 + Number((m[2] ?? "").padEnd(2, "0")) : NaN;
}

/**
 * The body of one checkout session for [product] (Waffo's one product, priced here), bought by [owner]; [order] is our
 * id for it, and the page speaks [language] as [payPageLanguage] has it.
 */
export function waffoSession(product: Product, productId: string, owner: string, site: string, order: string, language?: unknown): Record<string, unknown> {
  const page = payPageLanguage(language);
  return {
    productId,
    currency: product.currency.toUpperCase(),
    priceSnapshot: { amount: (product.amount / 100).toFixed(2), taxCategory: "digital_goods" },
    successUrl: `${site.replace(/\/$/, "")}/paid`,
    orderMerchantExternalId: order,
    metadata: { owner, product: product.id },
    ...(product.methods ? { includePaymentMethods: product.methods } : {}),
    ...(page ? { language: page.waffo } : {}),
  };
}

/**
 * Whether [header] (X-Waffo-Signature, `t=<ms>,v1=<base64>`) signs [payload] with Waffo's [publicKey]: RSA-SHA256
 * over "t.payload", made no more than 45 minutes before [now] (its retries keep the first t) nor a minute after.
 */
export async function waffoSigned(header: string | null, payload: string, publicKey: string, now: number): Promise<boolean> {
  if (!header || !publicKey) return false;
  const parts = header.split(",").map((p) => {
    const i = p.indexOf("=");
    return [p.slice(0, i).trim(), p.slice(i + 1).trim()];
  });
  const t = Number(parts.find(([k]) => k === "t")?.[1]);
  const sig = parts.find(([k]) => k === "v1")?.[1];
  if (!Number.isFinite(t) || !sig || now - t > 45 * 60_000 || t - now > 60_000) return false;
  try {
    const key = await crypto.subtle.importKey("spki", derOf(publicKey), RSA, false, ["verify"]);
    return await crypto.subtle.verify(RSA, key, derOf(sig), encoder.encode(`${t}.${payload}`));
  } catch {
    return false;
  }
}

/** The app's version as its request says it (x-lotus-version, "0.2.5"); anything else is no version. */
export function versionOf(said: string | null): string {
  return said && /^\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(said) ? said : "";
}
