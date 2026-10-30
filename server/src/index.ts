// 蓮寶's model proxy: the project's SiliconFlow key stays here, each install
// gets a daily allowance of questions, and nothing the user says is stored.

import { DurableObject } from "cloudflare:workers";
import {
  addMembership, costMicro, type CreditRules, dayOf, DEFAULT_MODEL, deviceOf, emptyWallet, MEMORY_MODEL, memoryBody, MODELS, newCode,
  newDevice, normalizeCode, SCRIPTURE, scriptureBody, settle, sha256, spend, turnOf, upstreamBody, usageOf, type Wallet,
} from "./rules";

export interface Env {
  QUOTA: DurableObjectNamespace<Quota>;
  /** Book packs and their index, from tools/corpus/make_packs.py. */
  BOOKS: R2Bucket;
  /** The project's model key (`wrangler secret put SILICONFLOW_KEY`). */
  SILICONFLOW_KEY: string;
  /** Signs install tokens (`wrangler secret put DEVICE_SECRET`). */
  DEVICE_SECRET: string;
  /** The project's key to the 文鈔 service (`wrangler secret put WENCHAO_KEY`), so no user needs one. */
  WENCHAO_KEY: string;
  UPSTREAM: string;
  DAILY_QUESTIONS: string;
  MAX_ROUNDS: string;
  GLOBAL_DAILY_QUESTIONS: string;
  INSTALLS_PER_IP: string;
  /** Looks through a conversation for 關於我, per install per day, apart from the user's questions. */
  DAILY_MEMORY: string;
  /** The model for those; MEMORY_MODEL in rules.ts when unset. */
  MEMORY_MODEL?: string;
  /** Free credits each day, topped up, not added up. */
  DAILY_FREE_CREDITS: string;
  /** Credits a membership pays in each month. */
  MEMBER_MONTHLY_CREDITS: string;
  /** What a question costs, to 蓮寶 and to a book agent. */
  PRICE_QUESTION: string;
  PRICE_SCRIPTURE: string;
  /** Issues redeem codes and reads the cost report (`wrangler secret put ADMIN_SECRET`); unset, neither works. */
  ADMIN_SECRET?: string;
  /** What users pay: 1 元 buys this many credits. Fixed; feature prices move instead. */
  CREDITS_PER_YUAN: string;
}

function creditRules(env: Env): CreditRules {
  return { dailyFree: Number(env.DAILY_FREE_CREDITS ?? "30"), memberMonthly: Number(env.MEMBER_MONTHLY_CREDITS ?? "900") };
}

const QUOTA_USED = "今天的免費積分用完了，午夜會再補上。也可以在「設定」輸入兌換碼，或填寫自己的硅基流動密鑰。";
const BUSY = "今天用的人很多，免費額度暫時用完了，請明天再來；也可以在「設定」中填寫自己的密鑰。";
const TOO_MANY_ROUNDS = "這個問題查了太多步，先停在這裡。可以換個問法再問一次。";
const TOO_MANY_INSTALLS = "這個網絡今天新開的裝置太多了，請明天再試。";

function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "content-type": "application/json; charset=utf-8" } });
}

/** An error in the OpenAI shape, which the app shows in its own words. */
function failure(status: number, code: string, message: string): Response {
  return json({ error: { message, type: code, code } }, status);
}

function bearer(request: Request): string | null {
  const h = request.headers.get("authorization") ?? "";
  return h.startsWith("Bearer ") ? h.slice(7).trim() : null;
}

async function register(request: Request, env: Env): Promise<Response> {
  const day = dayOf(Date.now());
  // The address only ever appears hashed, and only to limit new installs.
  const ip = await sha256(`${env.DEVICE_SECRET}:${request.headers.get("cf-connecting-ip") ?? "unknown"}`);
  if (!(await quotaOf(env).install(ip, day, Number(env.INSTALLS_PER_IP)))) return failure(429, "too_many_installs", TOO_MANY_INSTALLS);
  const { token } = await newDevice(env.DEVICE_SECRET);
  return json({ token });
}

type Verdict = "ok" | "daily_quota" | "too_many_rounds" | "busy";

/** How a question was paid for, so a failed answer can be paid back. */
type Charge = { verdict: Verdict; charged: boolean };

type Redeemed = { ok: true; credits: number; months: number } | { ok: false; reason: "unknown" | "used" | "too_many_tries" };

/**
 * The counts, in one Durable Object with its own SQLite: one at a time, so they
 * are exact. A new question takes one of the day's allowance; the tool rounds
 * that follow it are free, up to a limit.
 */
export class Quota extends DurableObject<Env> {
  constructor(ctx: DurableObjectState, env: Env) {
    super(ctx, env);
    ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS turns (
        device TEXT NOT NULL, day TEXT NOT NULL, turn TEXT NOT NULL, rounds INTEGER NOT NULL DEFAULT 1,
        PRIMARY KEY (device, day, turn)
      );
      CREATE INDEX IF NOT EXISTS turns_day ON turns (day);
      CREATE TABLE IF NOT EXISTS installs (ip TEXT NOT NULL, day TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (ip, day));
      CREATE TABLE IF NOT EXISTS wallet (
        owner TEXT PRIMARY KEY, free INTEGER NOT NULL, freeDay TEXT NOT NULL, paid INTEGER NOT NULL,
        memberLeft INTEGER NOT NULL, memberNext INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS ledger (
        id INTEGER PRIMARY KEY AUTOINCREMENT, owner TEXT NOT NULL, at INTEGER NOT NULL, delta INTEGER NOT NULL, kind TEXT NOT NULL
      );
      CREATE INDEX IF NOT EXISTS ledger_owner ON ledger (owner, at);
      CREATE TABLE IF NOT EXISTS charges (
        owner TEXT NOT NULL, day TEXT NOT NULL, turn TEXT NOT NULL, fromFree INTEGER NOT NULL, fromPaid INTEGER NOT NULL,
        refunded INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (owner, day, turn)
      );
      CREATE TABLE IF NOT EXISTS codes (
        hash TEXT PRIMARY KEY, credits INTEGER NOT NULL, months INTEGER NOT NULL, batch TEXT NOT NULL,
        createdAt INTEGER NOT NULL, usedBy TEXT, usedAt INTEGER
      );
      CREATE TABLE IF NOT EXISTS tries (owner TEXT NOT NULL, day TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (owner, day));
      CREATE TABLE IF NOT EXISTS usage (
        day TEXT NOT NULL, kind TEXT NOT NULL, model TEXT NOT NULL, prompt INTEGER NOT NULL, completion INTEGER NOT NULL,
        costMicro INTEGER NOT NULL
      );
      CREATE INDEX IF NOT EXISTS usage_day ON usage (day);
    `);
  }

  private one(query: string, ...args: unknown[]): number {
    const row = this.ctx.storage.sql.exec<{ n: number }>(query, ...args).toArray()[0];
    return row?.n ?? 0;
  }

  /** Records a new install from [ip]; false once that address has made too many today. */
  install(ip: string, day: string, limit: number): boolean {
    const n = this.one("INSERT INTO installs (ip, day, n) VALUES (?, ?, 1) ON CONFLICT (ip, day) DO UPDATE SET n = n + 1 RETURNING n", ip, day);
    return n <= limit;
  }

  count(device: string, day: string, turn: string, daily: number, rounds: number, global: number): Verdict {
    const seen = this.ctx.storage.sql.exec<{ rounds: number }>("SELECT rounds FROM turns WHERE device = ? AND day = ? AND turn = ?", device, day, turn).toArray()[0];
    if (seen) {
      if (seen.rounds >= rounds) return "too_many_rounds";
      this.ctx.storage.sql.exec("UPDATE turns SET rounds = rounds + 1 WHERE device = ? AND day = ? AND turn = ?", device, day, turn);
      return "ok";
    }
    if (this.used(device, day) >= daily) return "daily_quota";
    if (this.one("SELECT COUNT(*) AS n FROM turns WHERE day = ?", day) >= global) return "busy";
    this.ctx.storage.sql.exec("INSERT INTO turns (device, day, turn, rounds) VALUES (?, ?, ?, 1)", device, day, turn);
    return "ok";
  }

  private load(owner: string): Wallet {
    return this.ctx.storage.sql.exec<Wallet>("SELECT free, freeDay, paid, memberLeft, memberNext FROM wallet WHERE owner = ?", owner).toArray()[0]
      ?? emptyWallet();
  }

  private store(owner: string, w: Wallet): void {
    this.ctx.storage.sql.exec(
      "INSERT INTO wallet (owner, free, freeDay, paid, memberLeft, memberNext) VALUES (?, ?, ?, ?, ?, ?) " +
        "ON CONFLICT (owner) DO UPDATE SET free = excluded.free, freeDay = excluded.freeDay, paid = excluded.paid, " +
        "memberLeft = excluded.memberLeft, memberNext = excluded.memberNext",
      owner, w.free, w.freeDay, w.paid, w.memberLeft, w.memberNext,
    );
  }

  /** Daily top-ups are not written to the history: they would be most of it and say nothing. */
  private note(owner: string, now: number, delta: number, kind: string): void {
    if (delta !== 0) this.ctx.storage.sql.exec("INSERT INTO ledger (owner, at, delta, kind) VALUES (?, ?, ?, ?)", owner, now, delta, kind);
  }

  /** The wallet as of now, with whatever came due paid in. */
  wallet(owner: string, day: string, now: number, rules: CreditRules): Wallet {
    const { wallet, grants } = settle(this.load(owner), day, now, rules);
    grants.filter((g) => g.kind !== "daily").forEach((g) => this.note(owner, now, g.delta, g.kind));
    this.store(owner, wallet);
    return wallet;
  }

  /**
   * A round of a question. The first round of a new question pays [price], free credits
   * first; the rounds after it are free up to [rounds]. The project's ceiling on free use
   * ([global] questions a day) does not stop anyone paying with their own credits.
   */
  charge(owner: string, day: string, turn: string, price: number, rounds: number, global: number, now: number, rules: CreditRules, kind: string): Charge {
    const seen = this.ctx.storage.sql.exec<{ rounds: number }>("SELECT rounds FROM turns WHERE device = ? AND day = ? AND turn = ?", owner, day, turn).toArray()[0];
    if (seen) {
      if (seen.rounds >= rounds) return { verdict: "too_many_rounds", charged: false };
      this.ctx.storage.sql.exec("UPDATE turns SET rounds = rounds + 1 WHERE device = ? AND day = ? AND turn = ?", owner, day, turn);
      return { verdict: "ok", charged: false };
    }
    const w = this.wallet(owner, day, now, rules);
    const paid = spend(w, price);
    if (!paid) return { verdict: "daily_quota", charged: false };
    if (paid.fromFree > 0 && this.one("SELECT COUNT(*) AS n FROM charges WHERE day = ? AND fromFree > 0", day) >= global) {
      return { verdict: "busy", charged: false };
    }
    this.store(owner, paid.wallet);
    this.ctx.storage.sql.exec("INSERT INTO turns (device, day, turn, rounds) VALUES (?, ?, ?, 1)", owner, day, turn);
    this.ctx.storage.sql.exec("INSERT INTO charges (owner, day, turn, fromFree, fromPaid) VALUES (?, ?, ?, ?, ?)", owner, day, turn, paid.fromFree, paid.fromPaid);
    this.note(owner, now, -price, kind);
    return { verdict: "ok", charged: true };
  }

  /** A question the model service could not answer is paid back, to where it came from. */
  refund(owner: string, day: string, turn: string, now: number): void {
    const c = this.ctx.storage.sql.exec<{ fromFree: number; fromPaid: number }>(
      "SELECT fromFree, fromPaid FROM charges WHERE owner = ? AND day = ? AND turn = ? AND refunded = 0", owner, day, turn,
    ).toArray()[0];
    if (!c) return;
    const w = this.load(owner);
    // Free credits are paid back only on the day they were for.
    this.store(owner, { ...w, free: w.freeDay === day ? w.free + c.fromFree : w.free, paid: w.paid + c.fromPaid });
    this.ctx.storage.sql.exec("UPDATE charges SET refunded = 1 WHERE owner = ? AND day = ? AND turn = ?", owner, day, turn);
    // The question no longer counts, so asking it again is a new question.
    this.ctx.storage.sql.exec("DELETE FROM turns WHERE device = ? AND day = ? AND turn = ?", owner, day, turn);
    this.note(owner, now, c.fromFree + c.fromPaid, "refund");
  }

  /** A redeem code, by its hash: credits, membership months, or both. A few wrong tries a day per install. */
  redeem(owner: string, hash: string | null, day: string, now: number, rules: CreditRules): Redeemed {
    const tries = this.one("SELECT n FROM tries WHERE owner = ? AND day = ?", owner, day);
    if (tries >= MAX_WRONG_CODES) return { ok: false, reason: "too_many_tries" };
    const code = hash
      ? this.ctx.storage.sql.exec<{ credits: number; months: number; usedBy: string | null }>("SELECT credits, months, usedBy FROM codes WHERE hash = ?", hash).toArray()[0]
      : undefined;
    if (!code || code.usedBy) {
      this.ctx.storage.sql.exec("INSERT INTO tries (owner, day, n) VALUES (?, ?, 1) ON CONFLICT (owner, day) DO UPDATE SET n = n + 1", owner, day);
      return { ok: false, reason: code ? "used" : "unknown" };
    }
    this.ctx.storage.sql.exec("UPDATE codes SET usedBy = ?, usedAt = ? WHERE hash = ?", owner, now, hash);
    let w = this.wallet(owner, day, now, rules);
    w = addMembership({ ...w, paid: w.paid + code.credits }, code.months, now);
    this.store(owner, w);
    this.note(owner, now, code.credits, "redeem");
    // A membership that starts now pays its first month at once.
    this.wallet(owner, day, now, rules);
    return { ok: true, credits: code.credits, months: code.months };
  }

  issue(codes: { hash: string; credits: number; months: number }[], batch: string, now: number): void {
    for (const c of codes) {
      this.ctx.storage.sql.exec("INSERT INTO codes (hash, credits, months, batch, createdAt) VALUES (?, ?, ?, ?, ?)", c.hash, c.credits, c.months, batch, now);
    }
  }

  /** One model answer's real cost; no user, no words, only what it used. */
  record(day: string, kind: string, model: string, prompt: number, completion: number, cost: number): void {
    this.ctx.storage.sql.exec("INSERT INTO usage (day, kind, model, prompt, completion, costMicro) VALUES (?, ?, ?, ?, ?, ?)", day, kind, model, prompt, completion, cost);
  }

  /**
   * Per feature since [from]: questions charged, credits charged (net of refunds) and what
   * the model answers cost, so each feature's price can be kept at about twice its cost.
   */
  report(from: string): { kind: string; questions: number; credits: number; answers: number; costMicro: number }[] {
    const charged = this.ctx.storage.sql.exec<{ kind: string; questions: number; credits: number }>(
      "SELECT CASE WHEN turn LIKE 's:%' THEN 'scripture' ELSE 'question' END AS kind, COUNT(*) AS questions, " +
        "SUM(fromFree + fromPaid) AS credits FROM charges WHERE day >= ? AND refunded = 0 GROUP BY 1", from,
    ).toArray();
    const cost = this.ctx.storage.sql.exec<{ kind: string; answers: number; costMicro: number }>(
      "SELECT kind, COUNT(*) AS answers, SUM(costMicro) AS costMicro FROM usage WHERE day >= ? GROUP BY kind", from,
    ).toArray();
    const kinds = new Set([...charged.map((c) => c.kind), ...cost.map((c) => c.kind)]);
    return [...kinds].map((kind) => {
      const c = charged.find((x) => x.kind === kind);
      const u = cost.find((x) => x.kind === kind);
      return { kind, questions: c?.questions ?? 0, credits: c?.credits ?? 0, answers: u?.answers ?? 0, costMicro: u?.costMicro ?? 0 };
    });
  }

  history(owner: string, limit: number): { at: number; delta: number; kind: string }[] {
    return this.ctx.storage.sql.exec<{ at: number; delta: number; kind: string }>(
      "SELECT at, delta, kind FROM ledger WHERE owner = ? ORDER BY at DESC, id DESC LIMIT ?", owner, limit,
    ).toArray();
  }

  used(device: string, day: string): number {
    return this.one("SELECT COUNT(*) AS n FROM turns WHERE device = ? AND day = ?", device, day);
  }

  /** Counts are only needed for the day they limit; a month is kept for the cost record. */
  prune(cutoff: string): void {
    this.ctx.storage.sql.exec("DELETE FROM turns WHERE day < ?", cutoff);
    this.ctx.storage.sql.exec("DELETE FROM charges WHERE day < ?", cutoff);
    this.ctx.storage.sql.exec("DELETE FROM tries WHERE day < ?", cutoff);
    this.ctx.storage.sql.exec("DELETE FROM usage WHERE day < ?", cutoff);
    this.ctx.storage.sql.exec("DELETE FROM installs WHERE day < ?", cutoff);
  }
}

const MAX_WRONG_CODES = 10;

function quotaOf(env: Env): DurableObjectStub<Quota> {
  return env.QUOTA.get(env.QUOTA.idFromName("quota"));
}

const REFUSALS: Record<Exclude<Verdict, "ok">, string> = {
  daily_quota: QUOTA_USED,
  too_many_rounds: TOO_MANY_ROUNDS,
  busy: BUSY,
};

async function chat(request: Request, env: Env, device: string, ctx: ExecutionContext): Promise<Response> {
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  if (!body || !Array.isArray(body.messages)) return failure(400, "bad_request", "請求格式不對");
  const turn = await turnOf(body.messages, request.headers.get("x-lotus-turn"));
  if (!turn) return failure(400, "bad_request", "沒有提問");
  // Keeping 關於我 is 蓮寶's own work, not the user's question: its own small allowance, one round each.
  const memory = request.headers.get("x-lotus-purpose") === "memory";
  const day = dayOf(Date.now());
  const charge: Charge = memory
    ? { verdict: await quotaOf(env).count(`m:${device}`, day, turn, Number(env.DAILY_MEMORY ?? "6"), 1, Number(env.GLOBAL_DAILY_QUESTIONS)), charged: false }
    : await quotaOf(env).charge(
      device, day, turn, Number(env.PRICE_QUESTION ?? "3"), Number(env.MAX_ROUNDS), Number(env.GLOBAL_DAILY_QUESTIONS),
      Date.now(), creditRules(env), "question",
    );
  if (charge.verdict !== "ok") return failure(429, charge.verdict, REFUSALS[charge.verdict]);

  const upstream = await fetch(`${env.UPSTREAM}/chat/completions`, {
    method: "POST",
    headers: {
      authorization: `Bearer ${env.SILICONFLOW_KEY}`,
      "content-type": "application/json",
      accept: request.headers.get("accept") ?? "application/json",
    },
    body: JSON.stringify(memory ? memoryBody(body, env.MEMORY_MODEL || undefined) : upstreamBody(body)),
  });
  // The model service's own refusal mentions our key; say it plainly instead.
  // Not answered: the question is paid back.
  if (!upstream.ok && charge.charged) await quotaOf(env).refund(device, day, turn, Date.now());
  if (upstream.status === 401 || upstream.status === 403) return failure(502, "upstream", "服務暫時無法使用，請稍後再試");
  let answer = upstream.body;
  if (upstream.ok && answer) {
    // One copy goes to the app as it comes; the other is read afterwards for what the answer used.
    const [toApp, toCount] = answer.tee();
    answer = toApp;
    const sent = memory ? memoryBody(body, env.MEMORY_MODEL || undefined) : upstreamBody(body);
    const model = String(sent.model ?? (memory ? MEMORY_MODEL : DEFAULT_MODEL));
    ctx.waitUntil(new Response(toCount).text().then(async (text) => {
      const u = usageOf(text);
      if (u) await quotaOf(env).record(day, memory ? "memory" : "question", model, u.prompt, u.completion, costMicro(model, u));
    }).catch(() => undefined));
  }
  return new Response(answer, {
    status: upstream.status,
    headers: { "content-type": upstream.headers.get("content-type") ?? "application/json", "cache-control": "no-store" },
  });
}

/**
 * A question for a scripture agent, asked with the project's key. It has its own
 * daily allowance, counted like 蓮寶's, and the answer streams back as the
 * service sends it, so the app reads it as it would from the service itself.
 */
async function scripture(request: Request, env: Env, device: string, agent: string): Promise<Response> {
  const upstreamUrl = SCRIPTURE[agent];
  if (!upstreamUrl) return failure(404, "not_found", "Not found");
  const body = scriptureBody(await request.json<Record<string, unknown>>().catch(() => null));
  if (!body) return failure(400, "bad_request", "沒有提問");
  const turn = await turnOf(body.messages as { role: string; content: string }[]);
  const day = dayOf(Date.now());
  // The same wallet as 蓮寶's; the turn is marked so a scripture question never shares a 蓮寶 question's rounds.
  const sturn = `s:${turn!}`;
  const charge = await quotaOf(env).charge(
    device, day, sturn, Number(env.PRICE_SCRIPTURE ?? "2"), Number(env.MAX_ROUNDS), Number(env.GLOBAL_DAILY_QUESTIONS),
    Date.now(), creditRules(env), "scripture",
  );
  if (charge.verdict !== "ok") return failure(429, charge.verdict, REFUSALS[charge.verdict]);

  const upstream = await fetch(upstreamUrl, {
    method: "POST",
    headers: { authorization: `Bearer ${env.WENCHAO_KEY}`, "content-type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!upstream.ok && charge.charged) await quotaOf(env).refund(device, day, sturn, Date.now());
  if (upstream.status === 401 || upstream.status === 403) return failure(502, "upstream", "服務暫時無法使用，請稍後再試");
  return new Response(upstream.body, {
    status: upstream.status,
    headers: { "content-type": upstream.headers.get("content-type") ?? "application/x-ndjson", "cache-control": "no-store" },
  });
}

/**
 * A book pack or the index of them. Public: it is scripture, and a pack's name
 * carries its version, so it never changes once published.
 */
async function book(env: Env, name: string): Promise<Response> {
  if (name !== "index.json" && !/^[a-z0-9-]+-[0-9a-f]{16}\.db\.gz$/.test(name)) return failure(404, "not_found", "Not found");
  const object = await env.BOOKS.get(name);
  if (!object) return failure(404, "not_found", "Not found");
  return new Response(object.body, {
    headers: {
      "content-type": name === "index.json" ? "application/json; charset=utf-8" : "application/gzip",
      "content-length": String(object.size),
      "cache-control": name === "index.json" ? "public, max-age=300" : "public, max-age=31536000, immutable",
      etag: object.httpEtag,
    },
  });
}

/**
 * The install's credits: today's free ones as used of the day's amount (the shape the app
 * has always read), what is bought or redeemed, membership months to come, and the prices.
 */
async function quota(env: Env, device: string): Promise<Response> {
  const day = dayOf(Date.now());
  const rules = creditRules(env);
  const w = await quotaOf(env).wallet(device, day, Date.now(), rules);
  return json({
    day,
    used: Math.max(0, rules.dailyFree - w.free),
    limit: rules.dailyFree,
    paid: w.paid,
    memberLeft: w.memberLeft,
    memberNext: w.memberLeft > 0 ? w.memberNext : null,
    prices: { question: Number(env.PRICE_QUESTION ?? "3"), scripture: Number(env.PRICE_SCRIPTURE ?? "2") },
    perYuan: Number(env.CREDITS_PER_YUAN ?? "50"),
  });
}

async function redeem(request: Request, env: Env, device: string): Promise<Response> {
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  const code = normalizeCode(body?.code);
  const r = await quotaOf(env).redeem(device, code ? await sha256(code) : null, dayOf(Date.now()), Date.now(), creditRules(env));
  if (r.ok) return json({ credits: r.credits, months: r.months });
  const words = { unknown: "兌換碼不對，請再核對一次。", used: "這個兌換碼已經用過了。", too_many_tries: "今天試錯太多次了，明天再試。" };
  return failure(r.reason === "too_many_tries" ? 429 : 400, r.reason, words[r.reason]);
}

/**
 * The cost report, for the project only: per feature over the last [days], what was charged
 * (in credits and in 元 at the fixed rate) against what the model answers cost, and the ratio.
 */
async function report(request: Request, env: Env): Promise<Response> {
  if (!env.ADMIN_SECRET || bearer(request) !== env.ADMIN_SECRET) return failure(404, "not_found", "Not found");
  const days = Math.min(31, Math.max(1, Number(new URL(request.url).searchParams.get("days") ?? "7")));
  const from = dayOf(Date.now() - (days - 1) * 86400_000);
  const perYuan = Number(env.CREDITS_PER_YUAN ?? "50");
  const rows = (await quotaOf(env).report(from)).map((r) => {
    const charged = r.credits / perYuan;
    const cost = r.costMicro / 1_000_000;
    return { ...r, chargedYuan: Number(charged.toFixed(2)), costYuan: Number(cost.toFixed(4)), ratio: cost > 0 ? Number((charged / cost).toFixed(2)) : null };
  });
  return json({ from, perYuan, rows });
}

/** Issues redeem codes, for the project only: the codes come back once and are kept only hashed. */
async function issue(request: Request, env: Env): Promise<Response> {
  if (!env.ADMIN_SECRET || bearer(request) !== env.ADMIN_SECRET) return failure(404, "not_found", "Not found");
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  const count = Number(body?.count ?? 0);
  const credits = Number(body?.credits ?? 0);
  const months = Number(body?.months ?? 0);
  const batch = typeof body?.batch === "string" ? body.batch.slice(0, 60) : "";
  if (!(count >= 1 && count <= 500) || !(credits >= 0 && credits <= 100_000) || !(months >= 0 && months <= 24) || credits + months === 0 || !batch) {
    return failure(400, "bad_request", "count 1–500, credits 0–100000, months 0–24, batch required");
  }
  const codes = Array.from({ length: count }, () => newCode());
  const hashed = await Promise.all(codes.map(async (c) => ({ hash: await sha256(normalizeCode(c)!), credits, months })));
  await quotaOf(env).issue(hashed, batch, Date.now());
  return json({ batch, credits, months, codes });
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const books = new URL(request.url).pathname.match(/^\/v1\/books\/([^/]+)$/);
    if (books && request.method === "GET") return book(env, books[1]);

    const { pathname } = new URL(request.url);
    const method = request.method;

    // Scripture needs only the install secret and the 文鈔 key, not the model key.
    const ask = pathname.match(/^\/v1\/ask\/([a-z0-9-]+)$/);
    if (ask && method === "POST") {
      if (!env.DEVICE_SECRET || !env.WENCHAO_KEY) return failure(503, "not_ready", "服務尚未就緒");
      const device = await deviceOf(bearer(request), env.DEVICE_SECRET);
      if (!device) return failure(401, "unauthorized", "裝置未登記");
      return scripture(request, env, device, ask[1]);
    }

    // Until both secrets are set the proxy serves nothing: an empty secret would sign tokens anyone could forge.
    if (!env.DEVICE_SECRET || !env.SILICONFLOW_KEY) return failure(503, "not_ready", "服務尚未就緒");

    if (method === "POST" && pathname === "/v1/install") return register(request, env);
    if (method === "POST" && pathname === "/v1/admin/codes") return issue(request, env);
    if (method === "GET" && pathname === "/v1/admin/report") return report(request, env);

    if (pathname === "/v1/chat/completions" || pathname === "/v1/models" || pathname === "/v1/quota" || pathname === "/v1/redeem" || pathname === "/v1/history") {
      const device = await deviceOf(bearer(request), env.DEVICE_SECRET);
      if (!device) return failure(401, "unauthorized", "裝置未登記");
      if (method === "POST" && pathname === "/v1/chat/completions") return chat(request, env, device, ctx);
      if (method === "GET" && pathname === "/v1/models") return json({ object: "list", data: MODELS.map((id) => ({ id, object: "model" })) });
      if (method === "GET" && pathname === "/v1/quota") return quota(env, device);
      if (method === "POST" && pathname === "/v1/redeem") return redeem(request, env, device);
      if (method === "GET" && pathname === "/v1/history") return json({ items: await quotaOf(env).history(device, 50) });
    }
    return failure(404, "not_found", "Not found");
  },

  async scheduled(_event: ScheduledController, env: Env): Promise<void> {
    await quotaOf(env).prune(dayOf(Date.now() - 31 * 86400_000));
  },
} satisfies ExportedHandler<Env>;
