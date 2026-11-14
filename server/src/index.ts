// 蓮寶's model proxy: the project's SiliconFlow key stays here, each install
// gets a daily allowance of questions, and nothing the user says is stored.

import { DurableObject } from "cloudflare:workers";
import {
  addMembership, centsOf, checkoutForm, WAFFO_API, WAFFO_CHECKOUT_PATH, WAFFO_WEBHOOK_KEYS, waffoHeaders, waffoSession, waffoSigned, costMicro, type Feedback, feedbackMail, feedbackOf, isMail, FEEDBACK_KINDS, POST_STATES, COMMUNITY_PAGE, WANTS_PER_DAY, clientOf, postEdit, whoOf, refundTakes, shopItems, type CreditRules, type Product, shopProducts, stripeSigned, dayOf, DEFAULT_MODEL, deviceOf, emptyWallet, memoryBody, MODELS, smallTalkBody, newCode,
  newDevice, normalizeCode, payUnlock, SCRIPTURE, scriptureBody, daanBody, settle, sha256, spend, turnOf, upstreamBody, usageOf, type Wallet,
  bochaResults, charsetOf, pageText, publicUrl, searchBody, LISTEN_MODEL, MAX_AUDIO_BYTES, UNLOCKABLE, POND_GOODS, POND_FISH_PRICES, POND_FREE, emptyPond, pondOn, pondStep, type PondOp, type PondResult, type PondState, versionOf,
} from "./rules";
import {
  CODE_GAP_MS, CODE_TRIES, CODE_TTL_MS, codeEmail, type CodePurpose, CODES_PER_DAY, hashPassword, loginOf, newEmailCode,
  newSessionToken, passwordMatches, passwordProblem, SESSION_TTL_MS, WRONG_PASSWORDS_PER_DAY,
} from "./accounts";

export interface Env {
  QUOTA: DurableObjectNamespace<Quota>;
  /** Book packs and their index, from tools/corpus/make_packs.py. */
  BOOKS: R2Bucket;
  /** The project's key to the model service at UPSTREAM (`wrangler secret put MODEL_KEY`); SILICONFLOW_KEY before. */
  MODEL_KEY?: string;
  SILICONFLOW_KEY?: string;
  /** The model answering at UPSTREAM; unset, the app's choice narrowed to MODELS (SiliconFlow's names). */
  MODEL?: string;
  /** Signs install tokens (`wrangler secret put DEVICE_SECRET`). */
  DEVICE_SECRET: string;
  /** The project's key to the 文鈔 service (`wrangler secret put WENCHAO_KEY`), so no user needs one. */
  WENCHAO_KEY: string;
  /**
   * The 文鈔 Worker itself. It lives on the same zone, where a plain fetch would skip its
   * route and reach the static site, so it is called through this binding.
   */
  WENCHAO?: Fetcher;
  /** foyue.org's own Worker (bojingtai), for 大安's 問法; without it, foyue.org is fetched. */
  FOYUE?: Fetcher;
  UPSTREAM: string;
  DAILY_QUESTIONS: string;
  MAX_ROUNDS: string;
  GLOBAL_DAILY_QUESTIONS: string;
  INSTALLS_PER_IP: string;
  /** Looks through a conversation for 關於我, per install per day, apart from the user's questions. */
  DAILY_MEMORY: string;
  /** The model for those, and for small talk; MEMORY_MODEL in rules.ts when unset. */
  MEMORY_MODEL?: string;
  /** Greetings and thanks answered by that small model, per install per day, free. */
  DAILY_SMALL_TALK: string;
  /** Free credits each day, topped up, not added up. */
  DAILY_FREE_CREDITS: string;
  /** Credits a membership pays in each month. */
  MEMBER_MONTHLY_CREDITS: string;
  /** What a question costs, to 蓮寶 and to a book agent. */
  PRICE_QUESTION: string;
  /** Credits a question to a book (文鈔, 大安) costs. */
  PRICE_SCRIPTURE?: string;
  /** Issues redeem codes and reads the cost report (`wrangler secret put ADMIN_SECRET`); unset, neither works. */
  ADMIN_SECRET?: string;
  /** What users pay: 1 元 buys this many credits. Fixed; feature prices move instead. */
  CREDITS_PER_YUAN: string;
  /** The project's key to Bocha web search (`wrangler secret put SEARCH_KEY`); unset, searching says so. */
  SEARCH_KEY?: string;
  /** What one web search costs, and what the search service charges the project for it (millionths of a 元). */
  PRICE_SEARCH: string;
  /** The lotus on the counter, once and for good. */
  PRICE_LOTUS: string;
  PRICE_LOTUS_BIBS: string;
  /** Each of the 放生池's sets of fish and places, one price for all; 300 unless set. */
  PRICE_POND_GOODS?: string;
  PRICE_POND_PAIL?: string;
  PRICE_POND_FOOD?: string;
  SEARCH_COST_MICRO: string;
  /** Pages read for 蓮寶, per install per day; free, since only this Worker does the work. */
  DAILY_READS: string;
  /** Recordings turned into words, per install per day; free (SenseVoice costs the project nothing). */
  DAILY_LISTENS?: string;
  /** Sends the sign-in codes (`wrangler secret put RESEND_API_KEY`), from MAIL_FROM. */
  RESEND_API_KEY?: string;
  MAIL_FROM: string;
  /** Where a note of each feedback message is mailed (the project's own mailbox); unset, they are only kept. */
  FEEDBACK_TO?: string;
  /** How many messages one address may send a day. */
  FEEDBACK_PER_DAY?: string;
  /** Stripe, for the shop (`wrangler secret put STRIPE_SECRET` and `STRIPE_WEBHOOK_SECRET`); unset, the shop says it is not open. */
  STRIPE_SECRET?: string;
  STRIPE_WEBHOOK_SECRET?: string;
  /**
   * Waffo Pancake, preferred over Stripe once set: the merchant id and its RSA private key (PKCS#8, a secret), and
   * the one-time product, priced in CNY in Waffo's dashboard, whose price each pack replaces.
   */
  WAFFO_MERCHANT_ID?: string;
  WAFFO_PRIVATE_KEY?: string;
  WAFFO_PRODUCT_ID?: string;
  /** Waffo's webhook public key from its dashboard, when it is not the one its SDK carries. */
  WAFFO_WEBHOOK_KEY?: string;
  /** "test" only on the test Worker (wrangler.test.toml): it takes Waffo's test payments and no others. */
  WAFFO_MODE?: string;
  WAFFO_API?: string;
  /** The packs on sale, in 元 ("6,30,100,300"); each adds CREDITS_PER_YUAN credits a 元. */
  SHOP_YUAN?: string;
  /** What credits are exchanged for in the shop (default: the lotus and the pond's goods); each must be in UNLOCKABLE. */
  SHOP_ITEMS?: string;
  /** Where Stripe's page returns to when paying is done (its /paid page). */
  SITE?: string;
}

/** The project's model key, whichever name it was set under. */
function modelKey(env: Env): string {
  return env.MODEL_KEY || env.SILICONFLOW_KEY || "";
}

function creditRules(env: Env): CreditRules {
  return { dailyFree: Number(env.DAILY_FREE_CREDITS ?? "50"), memberMonthly: Number(env.MEMBER_MONTHLY_CREDITS ?? "900") };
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

type Account = { id: string; email: string | null; phone: string | null; emailVerified: number; pass: string };

type StatRow = Record<string, SqlStorageValue>;

/** The admin page's numbers: counts and sums by day, and a few totals. */
type Stats = Record<string, StatRow[] | number>;

type Redeemed ={ ok: true; credits: number; months: number } | { ok: false; reason: "unknown" | "used" | "too_many_tries" };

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
      CREATE TABLE IF NOT EXISTS unlocks (owner TEXT NOT NULL, feature TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (owner, feature));
      CREATE TABLE IF NOT EXISTS pond (owner TEXT PRIMARY KEY, state TEXT NOT NULL);
      CREATE TABLE IF NOT EXISTS pond_ops (owner TEXT NOT NULL, id TEXT NOT NULL, result TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (owner, id));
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
      CREATE TABLE IF NOT EXISTS users (
        id TEXT PRIMARY KEY, email TEXT UNIQUE, phone TEXT UNIQUE, emailVerified INTEGER NOT NULL DEFAULT 0,
        pass TEXT NOT NULL, createdAt INTEGER NOT NULL
      );
      CREATE TABLE IF NOT EXISTS sessions (hash TEXT PRIMARY KEY, user TEXT NOT NULL, expiresAt INTEGER NOT NULL);
      CREATE INDEX IF NOT EXISTS sessions_user ON sessions (user);
      CREATE TABLE IF NOT EXISTS mail_codes (
        email TEXT NOT NULL, purpose TEXT NOT NULL, hash TEXT NOT NULL, expiresAt INTEGER NOT NULL, tries INTEGER NOT NULL,
        sentAt INTEGER NOT NULL, PRIMARY KEY (email, purpose)
      );
      CREATE TABLE IF NOT EXISTS mail_sent (email TEXT NOT NULL, day TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (email, day));
      CREATE TABLE IF NOT EXISTS links (device TEXT PRIMARY KEY, user TEXT NOT NULL, at INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS purchases (
        session TEXT PRIMARY KEY, owner TEXT NOT NULL, credits INTEGER NOT NULL, amount INTEGER NOT NULL, at INTEGER NOT NULL,
        intent TEXT, taken INTEGER NOT NULL DEFAULT 0
      );
      CREATE INDEX IF NOT EXISTS purchases_intent ON purchases (intent);
      CREATE TABLE IF NOT EXISTS refunds (id TEXT PRIMARY KEY, intent TEXT NOT NULL, amount INTEGER NOT NULL, at INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS feedback (
        id INTEGER PRIMARY KEY AUTOINCREMENT, at INTEGER NOT NULL, kind TEXT NOT NULL, text TEXT NOT NULL, contact TEXT NOT NULL,
        version TEXT NOT NULL, os TEXT NOT NULL, device TEXT NOT NULL, log TEXT NOT NULL, source TEXT NOT NULL,
        done INTEGER NOT NULL DEFAULT 0
      );
      CREATE TABLE IF NOT EXISTS feedback_sent (ip TEXT NOT NULL, day TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (ip, day));
      CREATE TABLE IF NOT EXISTS posts (
        id INTEGER PRIMARY KEY, kind TEXT NOT NULL, text TEXT NOT NULL, at INTEGER NOT NULL, who TEXT NOT NULL,
        state TEXT NOT NULL DEFAULT 'pending', status TEXT NOT NULL DEFAULT '', version TEXT NOT NULL DEFAULT '',
        reply TEXT NOT NULL DEFAULT '', repliedAt INTEGER NOT NULL DEFAULT 0, wants INTEGER NOT NULL DEFAULT 0
      );
      CREATE INDEX IF NOT EXISTS posts_state ON posts (state, id);
      CREATE TABLE IF NOT EXISTS wants (post INTEGER NOT NULL, voter TEXT NOT NULL, PRIMARY KEY (post, voter));
      CREATE TABLE IF NOT EXISTS wants_sent (ip TEXT NOT NULL, day TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (ip, day));
      -- For the project's numbers only: which installs came by on a day (their random id and app version, nothing
      -- they did; kept 31 days), the APK downloads a day, and running totals that outlive the 31 days.
      CREATE TABLE IF NOT EXISTS seen (day TEXT NOT NULL, device TEXT NOT NULL, version TEXT NOT NULL DEFAULT '', PRIMARY KEY (day, device));
      CREATE TABLE IF NOT EXISTS downloads (day TEXT NOT NULL, file TEXT NOT NULL, n INTEGER NOT NULL, PRIMARY KEY (day, file));
      CREATE TABLE IF NOT EXISTS totals (name TEXT PRIMARY KEY, n INTEGER NOT NULL);
    `);
  }

  private one(query: string, ...args: unknown[]): number {
    const row = this.ctx.storage.sql.exec<{ n: number }>(query, ...args).toArray()[0];
    return row?.n ?? 0;
  }

  /** Records a new install from [ip]; false once that address has made too many today. */
  install(ip: string, day: string, limit: number): boolean {
    const n = this.one("INSERT INTO installs (ip, day, n) VALUES (?, ?, 1) ON CONFLICT (ip, day) DO UPDATE SET n = n + 1 RETURNING n", ip, day);
    if (n <= limit) this.tally("installs");
    return n <= limit;
  }

  private tally(name: string): void {
    this.ctx.storage.sql.exec("INSERT INTO totals (name, n) VALUES (?, 1) ON CONFLICT (name) DO UPDATE SET n = n + 1", name);
  }

  /** That an install came by on [day], with the app's version if it said; once a day each. */
  seen(day: string, device: string, version: string): void {
    this.ctx.storage.sql.exec(
      "INSERT INTO seen (day, device, version) VALUES (?, ?, ?) ON CONFLICT (day, device) DO UPDATE SET version = CASE WHEN excluded.version = '' THEN version ELSE excluded.version END",
      day, device, version,
    );
  }

  /** One APK download begun. */
  downloaded(day: string, file: string): void {
    this.ctx.storage.sql.exec("INSERT INTO downloads (day, file, n) VALUES (?, ?, 1) ON CONFLICT (day, file) DO UPDATE SET n = n + 1", day, file);
    this.tally("downloads");
  }

  /**
   * The project's numbers since [from] (a day; [fromMs] the same moment), all of them counts or sums: no one's
   * words, no one's id. [week] is the first of the last seven days.
   */
  stats(from: string, fromMs: number, week: string): Stats {
    const rows = <T extends Record<string, SqlStorageValue>>(query: string, ...args: unknown[]) =>
      this.ctx.storage.sql.exec<T>(query, ...args).toArray();
    const dayAt = (column: string) => `strftime('%Y-%m-%d', (${column} + 28800000) / 1000, 'unixepoch')`;
    return {
      installs: rows("SELECT day, SUM(n) AS n FROM installs WHERE day >= ? GROUP BY day ORDER BY day", from),
      installsTotal: this.one("SELECT n FROM totals WHERE name = 'installs'"),
      phones: this.one("SELECT COUNT(*) AS n FROM wallet WHERE owner NOT LIKE 'u:%'"),
      downloads: rows("SELECT day, file, n FROM downloads WHERE day >= ? ORDER BY day, file", from),
      downloadsTotal: this.one("SELECT n FROM totals WHERE name = 'downloads'"),
      active: rows("SELECT day, COUNT(*) AS n FROM seen WHERE day >= ? GROUP BY day ORDER BY day", from),
      active7: this.one("SELECT COUNT(DISTINCT device) AS n FROM seen WHERE day >= ?", week),
      active30: this.one("SELECT COUNT(DISTINCT device) AS n FROM seen WHERE day >= ?", from),
      versions: rows(
        "SELECT version, COUNT(*) AS n FROM (SELECT device, MAX(version) AS version FROM seen WHERE day >= ? GROUP BY device) GROUP BY version ORDER BY n DESC",
        week,
      ),
      questions: rows(
        "SELECT day, CASE WHEN turn LIKE 's:%' THEN 'scripture' WHEN turn LIKE 'w:%' THEN 'search' ELSE 'question' END AS kind, COUNT(*) AS n " +
          "FROM charges WHERE day >= ? AND refunded = 0 GROUP BY 1, 2 ORDER BY 1",
        from,
      ),
      usage: rows("SELECT day, kind, COUNT(*) AS n, SUM(costMicro) AS costMicro FROM usage WHERE day >= ? GROUP BY 1, 2 ORDER BY 1", from),
      credits: rows(
        `SELECT ${dayAt("at")} AS day, CASE WHEN kind LIKE 'pond_fish:%' THEN 'pond_fish' ELSE kind END AS kind, COUNT(*) AS n, SUM(delta) AS credits ` +
          "FROM ledger WHERE at >= ? AND kind != 'moved' GROUP BY 1, 2 ORDER BY 1",
        fromMs,
      ),
      purchases: rows(`SELECT ${dayAt("at")} AS day, COUNT(*) AS n, SUM(amount) AS amount FROM purchases WHERE at >= ? GROUP BY 1 ORDER BY 1`, fromMs),
      paidTotal: this.one("SELECT COALESCE(SUM(amount), 0) AS n FROM purchases"),
      buyers: this.one("SELECT COUNT(DISTINCT owner) AS n FROM purchases"),
      refundedTotal: this.one("SELECT COALESCE(SUM(amount), 0) AS n FROM refunds"),
      accounts: rows(`SELECT ${dayAt("createdAt")} AS day, COUNT(*) AS n FROM users WHERE createdAt >= ? GROUP BY 1 ORDER BY 1`, fromMs),
      accountsTotal: this.one("SELECT COUNT(*) AS n FROM users"),
      pond: rows(`SELECT ${dayAt("at")} AS day, COUNT(*) AS n, COUNT(DISTINCT owner) AS players FROM pond_ops WHERE at >= ? GROUP BY 1 ORDER BY 1`, fromMs),
      feedback: rows(`SELECT ${dayAt("at")} AS day, kind, COUNT(*) AS n FROM feedback WHERE at >= ? GROUP BY 1, 2 ORDER BY 1`, fromMs),
      postsWaiting: this.one("SELECT COUNT(*) AS n FROM posts WHERE state = 'pending'"),
      feedbackOpen: this.one("SELECT COUNT(*) AS n FROM feedback WHERE done = 0"),
    };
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

  /**
   * A pack paid for through Stripe or Waffo: its credits added once, whatever number of times it is told ([session] is
   * kept), to what was bought, which never expires. False when this session was already counted.
   */
  purchase(owner: string, session: string, intent: string | null, credits: number, amount: number, day: string, now: number, rules: CreditRules): boolean {
    const seen = this.one("SELECT COUNT(*) AS n FROM purchases WHERE session = ?", session);
    if (seen > 0) return false;
    this.ctx.storage.sql.exec(
      "INSERT INTO purchases (session, owner, credits, amount, at, intent) VALUES (?, ?, ?, ?, ?, ?)", session, owner, credits, amount, now, intent,
    );
    const w = this.wallet(owner, day, now, rules);
    this.store(owner, { ...w, paid: w.paid + credits });
    this.note(owner, now, credits, "purchase");
    return true;
  }

  /**
   * Stripe has paid [refunded] of a pack's [intent] back: as much of its credits as that part of the price is
   * taken back, once, from what is left; credits already used are not asked for.
   */
  paidBack(intent: string, refunded: number, day: string, now: number, rules: CreditRules): number {
    const p = this.ctx.storage.sql.exec<{ session: string; owner: string; credits: number; amount: number; taken: number }>(
      "SELECT session, owner, credits, amount, taken FROM purchases WHERE intent = ?", intent,
    ).toArray()[0];
    if (!p) return 0;
    const due = refundTakes(p.credits, p.amount, refunded, p.taken);
    if (due <= 0) return 0;
    this.ctx.storage.sql.exec("UPDATE purchases SET taken = taken + ? WHERE session = ?", due, p.session);
    const w = this.wallet(p.owner, day, now, rules);
    const take = Math.min(due, w.paid);
    if (take > 0) {
      this.store(p.owner, { ...w, paid: w.paid - take });
      this.note(p.owner, now, -take, "paid_back");
    }
    return take;
  }

  /**
   * One refund of a pack's [intent], told by its own [id] (Waffo tells each on its own): kept once, and what all of
   * that pack's refunds come to so far is taken back as Stripe's is. Nothing when this refund was already counted.
   */
  refundOnce(id: string, intent: string, amount: number, day: string, now: number, rules: CreditRules): number {
    if (this.one("SELECT COUNT(*) AS n FROM refunds WHERE id = ?", id) > 0) return 0;
    this.ctx.storage.sql.exec("INSERT INTO refunds (id, intent, amount, at) VALUES (?, ?, ?, ?)", id, intent, amount, now);
    const total = this.one("SELECT COALESCE(SUM(amount), 0) AS n FROM refunds WHERE intent = ?", intent);
    return this.paidBack(intent, total, day, now, rules);
  }

  /**
   * Keeps one message; null once [ip] has sent [limit] today, so a script cannot fill the box. One its writer opened
   * waits, as [who], for the project to read it before 蓮友園地 shows its words.
   */
  feedback(f: Feedback, ip: string, day: string, limit: number, now: number, who: string): number | null {
    const n = this.one("INSERT INTO feedback_sent (ip, day, n) VALUES (?, ?, 1) ON CONFLICT (ip, day) DO UPDATE SET n = n + 1 RETURNING n", ip, day);
    if (n > limit) return null;
    const id = this.one(
      "INSERT INTO feedback (at, kind, text, contact, version, os, device, log, source) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?) RETURNING id AS n",
      now, f.kind, f.text, f.contact, f.version, f.os, f.device, f.log, f.source,
    );
    if (f.open) this.ctx.storage.sql.exec("INSERT INTO posts (id, kind, text, at, who) VALUES (?, ?, ?, ?, ?)", id, f.kind, f.text, now, who);
    return id;
  }

  /**
   * A page of 蓮友園地: posts the project has shown, newest first or by how many want them, of one [kind] or all,
   * each saying whether [voter] wants it. Nothing but the words, kind, name, day and the project's answer.
   */
  community(kind: string | null, wanted: boolean, from: number, limit: number, voter: string | null): Record<string, unknown>[] {
    const where = kind ? "state = 'shown' AND kind = ?" : "state = 'shown'";
    const order = wanted ? "wants DESC, id DESC" : "id DESC";
    const args: unknown[] = [voter ?? "", ...(kind ? [kind] : []), limit, from];
    return this.ctx.storage.sql.exec(
      `SELECT id, kind, text, at, who, status, version, reply, repliedAt, wants,
         EXISTS (SELECT 1 FROM wants w WHERE w.post = posts.id AND w.voter = ?) AS mine
       FROM posts WHERE ${where} ORDER BY ${order} LIMIT ? OFFSET ?`, ...args,
    ).toArray() as Record<string, unknown>[];
  }

  /** [voter] wants a shown post (or no longer); the count after, -1 for no such post, or null past today's [limit]. */
  want(post: number, voter: string, on: boolean, ip: string, day: string, limit: number): number | null {
    if (this.one("SELECT COUNT(*) AS n FROM posts WHERE id = ? AND state = 'shown'", post) === 0) return -1;
    const had = this.one("SELECT COUNT(*) AS n FROM wants WHERE post = ? AND voter = ?", post, voter) > 0;
    if (had !== on) {
      const n = this.one("INSERT INTO wants_sent (ip, day, n) VALUES (?, ?, 1) ON CONFLICT (ip, day) DO UPDATE SET n = n + 1 RETURNING n", ip, day);
      if (n > limit) return null;
      if (on) this.ctx.storage.sql.exec("INSERT INTO wants (post, voter) VALUES (?, ?)", post, voter);
      else this.ctx.storage.sql.exec("DELETE FROM wants WHERE post = ? AND voter = ?", post, voter);
      this.ctx.storage.sql.exec("UPDATE posts SET wants = (SELECT COUNT(*) FROM wants WHERE post = ?) WHERE id = ?", post, post);
    }
    return this.one("SELECT wants AS n FROM posts WHERE id = ?", post);
  }

  /** The posts in one [state], for the project. */
  postsIn(state: string, limit: number): Record<string, unknown>[] {
    return this.ctx.storage.sql.exec("SELECT * FROM posts WHERE state = ? ORDER BY id DESC LIMIT ?", state, limit).toArray() as Record<string, unknown>[];
  }

  /** Shows or hides a post, or answers it; false for no such post. */
  editPost(e: { id: number; state?: string; status?: string; version?: string; reply?: string }, now: number): boolean {
    if (this.one("SELECT COUNT(*) AS n FROM posts WHERE id = ?", e.id) === 0) return false;
    if (e.state !== undefined) this.ctx.storage.sql.exec("UPDATE posts SET state = ? WHERE id = ?", e.state, e.id);
    if (e.status !== undefined) this.ctx.storage.sql.exec("UPDATE posts SET status = ? WHERE id = ?", e.status, e.id);
    if (e.version !== undefined) this.ctx.storage.sql.exec("UPDATE posts SET version = ? WHERE id = ?", e.version, e.id);
    if (e.reply !== undefined) this.ctx.storage.sql.exec("UPDATE posts SET reply = ?, repliedAt = ? WHERE id = ?", e.reply, e.reply ? now : 0, e.id);
    return true;
  }

  /** The newest messages, those not yet marked done unless [all]. */
  feedbackList(all: boolean, limit: number): Record<string, unknown>[] {
    return this.ctx.storage.sql.exec(
      `SELECT * FROM feedback ${all ? "" : "WHERE done = 0"} ORDER BY id DESC LIMIT ?`, limit,
    ).toArray() as Record<string, unknown>[];
  }

  feedbackDone(id: number, done: boolean): void {
    this.ctx.storage.sql.exec("UPDATE feedback SET done = ? WHERE id = ?", done ? 1 : 0, id);
  }

  /** What [owner] has unlocked. */
  unlocks(owner: string): string[] {
    return this.ctx.storage.sql.exec<{ feature: string }>("SELECT feature FROM unlocks WHERE owner = ?", owner).toArray().map((r) => r.feature);
  }

  /** Unlocks [feature] for good, paid once from what was bought; asking again changes nothing and charges nothing. */
  unlock(owner: string, feature: string, price: number, day: string, now: number, rules: CreditRules): { ok: true; charged: number; paid: number } | { ok: false; paid: number } {
    const w = this.wallet(owner, day, now, rules);
    const paid = payUnlock(w, price, this.unlocks(owner).includes(feature));
    if (!paid) return { ok: false, paid: w.paid };
    if (paid.charged > 0) {
      this.store(owner, paid.wallet);
      this.ctx.storage.sql.exec("INSERT INTO unlocks (owner, feature, at) VALUES (?, ?, ?)", owner, feature, now);
      this.note(owner, now, -paid.charged, "unlock");
    }
    return { ok: true, charged: paid.charged, paid: paid.wallet.paid };
  }

  /**
   * The 放生池's [ops] for [owner], each once by its id (one sent again answers as it did the first time), in order;
   * what the pond then is, and how each went.
   */
  pond(owner: string, day: string, now: number, rules: CreditRules, ops: PondOp[], prices: { pail: number; food: number }, setPrice: number): { state: PondState; results: Record<string, PondResult> } {
    const row = this.ctx.storage.sql.exec<{ state: string }>("SELECT state FROM pond WHERE owner = ?", owner).toArray()[0];
    let state = pondOn(row ? { ...emptyPond(day), ...JSON.parse(row.state) } : emptyPond(day), day);
    const results: Record<string, PondResult> = {};
    let wallet: Wallet | null = null;
    // A set of fish exchanged before creatures were sold one by one: what was paid for it given back, once.
    const sets = this.unlocks(owner).filter((f) => POND_GOODS.includes(f));
    if (sets.length > 0) {
      wallet = this.wallet(owner, day, now, rules);
      for (const set of sets) {
        this.ctx.storage.sql.exec("DELETE FROM unlocks WHERE owner = ? AND feature = ?", owner, set);
        wallet = { ...wallet, paid: wallet.paid + setPrice };
        this.note(owner, now, setPrice, "pond_set_refund");
      }
      this.store(owner, wallet);
    }
    for (const op of ops) {
      const seen = this.ctx.storage.sql.exec<{ result: string }>("SELECT result FROM pond_ops WHERE owner = ? AND id = ?", owner, op.id).toArray()[0];
      if (seen) {
        results[op.id] = seen.result as PondResult;
        continue;
      }
      wallet ??= this.wallet(owner, day, now, rules);
      const step = pondStep(state, op, wallet, prices);
      state = step.state;
      wallet = step.wallet;
      results[op.id] = step.result;
      if (step.charged > 0) {
        this.store(owner, wallet);
        // A creature's line names it ("pond_fish:r"), so the record says what was bought.
        this.note(owner, now, -step.charged, op.kind === "buy_pail" ? "pond_pail" : op.kind === "buy_fish" ? `pond_fish:${op.look ?? ""}` : "pond_food");
      }
      this.ctx.storage.sql.exec("INSERT INTO pond_ops (owner, id, result, at) VALUES (?, ?, ?, ?)", owner, op.id, step.result, now);
    }
    this.ctx.storage.sql.exec("INSERT INTO pond (owner, state) VALUES (?, ?) ON CONFLICT (owner) DO UPDATE SET state = excluded.state", owner, JSON.stringify(state));
    return { state, results };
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
      "SELECT CASE WHEN turn LIKE 's:%' THEN 'scripture' WHEN turn LIKE 'w:%' THEN 'search' ELSE 'question' END AS kind, COUNT(*) AS questions, " +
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

  // Accounts. Passwords are hashed and checked in the Worker; this keeps only the results.

  userBy(column: "email" | "phone" | "id", value: string): Account | null {
    return this.ctx.storage.sql.exec<Account>(
      `SELECT id, email, phone, emailVerified, pass FROM users WHERE ${column} = ?`, value,
    ).toArray()[0] ?? null;
  }

  /** A new account under [value]; null when that email or phone already has one. */
  createUser(kind: "email" | "phone", value: string, pass: string, now: number): string | null {
    if (this.userBy(kind, value)) return null;
    const id = crypto.randomUUID();
    this.ctx.storage.sql.exec(`INSERT INTO users (id, ${kind}, emailVerified, pass, createdAt) VALUES (?, ?, 0, ?, ?)`, id, value, pass, now);
    return id;
  }

  /** Wrong passwords for [login] today; [add] counts one more. */
  wrongPasswords(login: string, day: string, add: boolean): number {
    if (add) this.ctx.storage.sql.exec("INSERT INTO tries (owner, day, n) VALUES (?, ?, 1) ON CONFLICT (owner, day) DO UPDATE SET n = n + 1", `login:${login}`, day);
    return this.one("SELECT n FROM tries WHERE owner = ? AND day = ?", `login:${login}`, day);
  }

  startSession(user: string, hash: string, now: number): void {
    this.ctx.storage.sql.exec("DELETE FROM sessions WHERE expiresAt < ?", now);
    this.ctx.storage.sql.exec("INSERT INTO sessions (hash, user, expiresAt) VALUES (?, ?, ?)", hash, user, now + SESSION_TTL_MS);
  }

  sessionUser(hash: string, now: number): string | null {
    return this.ctx.storage.sql.exec<{ user: string }>("SELECT user FROM sessions WHERE hash = ? AND expiresAt > ?", hash, now).toArray()[0]?.user ?? null;
  }

  endSession(hash: string): void {
    this.ctx.storage.sql.exec("DELETE FROM sessions WHERE hash = ?", hash);
  }

  /** A new password ends every session of the account. */
  setPassword(user: string, pass: string): void {
    this.ctx.storage.sql.exec("UPDATE users SET pass = ? WHERE id = ?", pass, user);
    this.ctx.storage.sql.exec("DELETE FROM sessions WHERE user = ?", user);
  }

  /** Why a code may not be sent to [email] now, or null after noting that one is. */
  mayMail(email: string, purpose: string, day: string, now: number): "too_soon" | "too_many" | null {
    const last = this.one("SELECT sentAt AS n FROM mail_codes WHERE email = ? AND purpose = ?", email, purpose);
    if (last && now - last < CODE_GAP_MS) return "too_soon";
    if (this.one("SELECT n FROM mail_sent WHERE email = ? AND day = ?", email, day) >= CODES_PER_DAY) return "too_many";
    this.ctx.storage.sql.exec("INSERT INTO mail_sent (email, day, n) VALUES (?, ?, 1) ON CONFLICT (email, day) DO UPDATE SET n = n + 1", email, day);
    return null;
  }

  keepCode(email: string, purpose: string, hash: string, now: number): void {
    this.ctx.storage.sql.exec(
      "INSERT INTO mail_codes (email, purpose, hash, expiresAt, tries, sentAt) VALUES (?, ?, ?, ?, 0, ?) " +
        "ON CONFLICT (email, purpose) DO UPDATE SET hash = excluded.hash, expiresAt = excluded.expiresAt, tries = 0, sentAt = excluded.sentAt",
      email, purpose, hash, now + CODE_TTL_MS, now,
    );
  }

  /** A code given back: used up when right, and after a few wrong tries. */
  takeCode(email: string, purpose: string, hash: string, now: number): boolean {
    const c = this.ctx.storage.sql.exec<{ hash: string; expiresAt: number; tries: number }>(
      "SELECT hash, expiresAt, tries FROM mail_codes WHERE email = ? AND purpose = ?", email, purpose,
    ).toArray()[0];
    if (!c || c.expiresAt < now || c.tries >= CODE_TRIES) return false;
    if (c.hash !== hash) {
      this.ctx.storage.sql.exec("UPDATE mail_codes SET tries = tries + 1 WHERE email = ? AND purpose = ?", email, purpose);
      return false;
    }
    this.ctx.storage.sql.exec("DELETE FROM mail_codes WHERE email = ? AND purpose = ?", email, purpose);
    return true;
  }

  /** The email proven to be [user]'s; false when another account has it. */
  setEmail(user: string, email: string): boolean {
    const other = this.userBy("email", email);
    if (other && other.id !== user) return false;
    this.ctx.storage.sql.exec("UPDATE users SET email = ?, emailVerified = 1 WHERE id = ?", email, user);
    return true;
  }

  /**
   * An install signing in to [user] for the first time: what it bought or redeemed, and its
   * membership months, move to the account once. Its free credits stay with the day.
   */
  link(device: string, user: string, day: string, now: number, rules: CreditRules): void {
    if (this.one("SELECT COUNT(*) AS n FROM links WHERE device = ?", device) > 0) return;
    this.ctx.storage.sql.exec("INSERT INTO links (device, user, at) VALUES (?, ?, ?)", device, user, now);
    // What was unlocked goes with the rest of what was paid for, and whether or not any credits are left to move.
    this.ctx.storage.sql.exec("INSERT OR IGNORE INTO unlocks (owner, feature, at) SELECT ?, feature, at FROM unlocks WHERE owner = ?", `u:${user}`, device);
    this.ctx.storage.sql.exec("DELETE FROM unlocks WHERE owner = ?", device);
    const from = this.wallet(device, day, now, rules);
    if (from.paid === 0 && from.memberLeft === 0) return;
    const owner = `u:${user}`;
    const to = this.wallet(owner, day, now, rules);
    this.store(owner, { ...to, paid: to.paid + from.paid, memberLeft: to.memberLeft + from.memberLeft, memberNext: to.memberLeft > 0 ? to.memberNext : from.memberNext });
    this.store(device, { ...from, paid: 0, memberLeft: 0 });
    this.note(owner, now, from.paid, "moved");
    this.note(device, now, -from.paid, "moved");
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
    this.ctx.storage.sql.exec("DELETE FROM seen WHERE day < ?", cutoff);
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

/** What goes on to the model service, by what the app says the request is for. */
function sentBody(body: Record<string, unknown>, purpose: string | null, env: Env): Record<string, unknown> {
  if (purpose === "memory") return memoryBody(body, env.MEMORY_MODEL || undefined);
  if (purpose === "chat") return smallTalkBody(body, env.MEMORY_MODEL || undefined);
  return upstreamBody(body, env.MODEL);
}

async function chat(request: Request, env: Env, device: string, ctx: ExecutionContext): Promise<Response> {
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  if (!body || !Array.isArray(body.messages)) return failure(400, "bad_request", "請求格式不對");
  const turn = await turnOf(body.messages, request.headers.get("x-lotus-turn"));
  if (!turn) return failure(400, "bad_request", "沒有提問");
  // Keeping 關於我 is 蓮寶's own work, not the user's question: its own small allowance, one round each.
  // Greetings and thanks are answered by the same small model, free, within an allowance of their own.
  const purpose = request.headers.get("x-lotus-purpose");
  const memory = purpose === "memory";
  const small = purpose === "chat";
  const day = dayOf(Date.now());
  const charge: Charge = memory || small
    ? {
      verdict: await quotaOf(env).count(
        `${memory ? "m" : "c"}:${device}`, day, turn, Number(memory ? env.DAILY_MEMORY ?? "6" : env.DAILY_SMALL_TALK ?? "40"), 1,
        Number(env.GLOBAL_DAILY_QUESTIONS),
      ),
      charged: false,
    }
    : await quotaOf(env).charge(
      device, day, turn, Number(env.PRICE_QUESTION ?? "3"), Number(env.MAX_ROUNDS), Number(env.GLOBAL_DAILY_QUESTIONS),
      Date.now(), creditRules(env), "question",
    );
  if (charge.verdict !== "ok") return failure(429, charge.verdict, REFUSALS[charge.verdict]);

  const upstream = await fetch(`${env.UPSTREAM}/chat/completions`, {
    method: "POST",
    headers: {
      authorization: `Bearer ${modelKey(env)}`,
      "content-type": "application/json",
      accept: request.headers.get("accept") ?? "application/json",
    },
    body: JSON.stringify(sentBody(body, purpose, env)),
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
    const sent = sentBody(body, purpose, env);
    const model = String(sent.model ?? DEFAULT_MODEL);
    ctx.waitUntil(new Response(toCount).text().then(async (text) => {
      const u = usageOf(text);
      if (u) await quotaOf(env).record(day, memory ? "memory" : small ? "chat" : "question", model, u.prompt, u.completion, costMicro(model, u));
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
  if (agent === "wenchao" && !env.WENCHAO_KEY) return failure(503, "not_ready", "服務尚未就緒");
  const raw = await request.json<Record<string, unknown>>().catch(() => null);
  // 文鈔 takes the conversation as messages; 大安 (foyue.org's 問法) one question and a short history.
  const daan = agent === "daan" ? daanBody(raw) : null;
  const body = agent === "daan" ? daan : scriptureBody(raw);
  if (!body) return failure(400, "bad_request", "沒有提問");
  const turn = await turnOf(daan ? [...daan.history, { role: "user", content: daan.q }] : body.messages as { role: string; content: string }[]);
  const day = dayOf(Date.now());
  // The same wallet as 蓮寶's; the turn is marked so a scripture question never shares a 蓮寶 question's rounds.
  const sturn = `s:${turn!}`;
  const charge = await quotaOf(env).charge(
    device, day, sturn, Number(env.PRICE_SCRIPTURE ?? "1"), Number(env.MAX_ROUNDS), Number(env.GLOBAL_DAILY_QUESTIONS),
    Date.now(), creditRules(env), "scripture",
  );
  if (charge.verdict !== "ok") return failure(429, charge.verdict, REFUSALS[charge.verdict]);

  const binding = agent === "wenchao" ? env.WENCHAO : env.FOYUE;
  const call = binding ? binding.fetch.bind(binding) : fetch;
  const headers: Record<string, string> = agent === "daan"
    // foyue.org limits each asker by address: it is told the user's, as when the app asked it directly.
    ? { "content-type": "application/json", accept: "text/event-stream", "cf-connecting-ip": request.headers.get("cf-connecting-ip") ?? "" }
    : { authorization: `Bearer ${env.WENCHAO_KEY}`, "content-type": "application/json" };
  const upstream = await call(upstreamUrl, { method: "POST", headers, body: JSON.stringify(body) }).catch(() => null);
  if (!upstream?.ok && charge.charged) await quotaOf(env).refund(device, day, sturn, Date.now());
  if (!upstream) return failure(502, "upstream", "服務暫時無法使用，請稍後再試");
  if (upstream.status === 401 || upstream.status === 403) return failure(502, "upstream", "服務暫時無法使用，請稍後再試");
  return new Response(upstream.body, {
    status: upstream.status,
    headers: {
      "content-type": upstream.headers.get("content-type") ?? (agent === "daan" ? "text/event-stream" : "application/x-ndjson"),
      "cache-control": "no-store",
    },
  });
}

const NO_SEARCH = "上網搜尋暫時無法使用，請稍後再試。";

/**
 * A web search for 蓮寶, through Bocha with the project's key. Only the words, how recent
 * and how many go out; nothing about the user. Each search is paid for on its own and paid
 * back when Bocha does not answer.
 */
async function webSearch(request: Request, env: Env, device: string): Promise<Response> {
  const body = searchBody(await request.json<Record<string, unknown>>().catch(() => null));
  if (!body) return failure(400, "bad_request", "沒有要搜尋的詞");
  if (!env.SEARCH_KEY) return failure(503, "not_ready", NO_SEARCH);
  const day = dayOf(Date.now());
  const turn = `w:${crypto.randomUUID()}`;
  const charge = await quotaOf(env).charge(
    device, day, turn, Number(env.PRICE_SEARCH ?? "4"), 1, Number.MAX_SAFE_INTEGER, Date.now(), creditRules(env), "search",
  );
  if (charge.verdict !== "ok") return failure(429, charge.verdict, REFUSALS[charge.verdict]);
  const answer = await fetch("https://api.bochaai.com/v1/web-search", {
    method: "POST",
    headers: { authorization: `Bearer ${env.SEARCH_KEY}`, "content-type": "application/json" },
    body: JSON.stringify(body),
    signal: AbortSignal.timeout(15_000),
  }).then(async (r) => (r.ok ? r.json() : null)).catch(() => null);
  if (answer == null) {
    if (charge.charged) await quotaOf(env).refund(device, day, turn, Date.now());
    return failure(502, "upstream", NO_SEARCH);
  }
  await quotaOf(env).record(day, "search", "bocha", 0, 0, Number(env.SEARCH_COST_MICRO ?? "36000"));
  return json({ query: body.query, results: bochaResults(answer) });
}

/**
 * Words from what the user said, for a phone with no speech recognizer of its own: the
 * recording goes on to SiliconFlow's free SenseVoice and only the words come back. Nothing is
 * kept. Free, within a daily allowance of its own.
 */
async function transcribe(request: Request, env: Env, device: string): Promise<Response> {
  const form = await request.formData().catch(() => null);
  const file = form?.get("file");
  if (!(file instanceof File) || file.size === 0) return failure(400, "bad_request", "沒有聲音");
  if (file.size > MAX_AUDIO_BYTES) return failure(413, "too_large", "說得太長了，分幾次說吧。");
  const day = dayOf(Date.now());
  const verdict = await quotaOf(env).count(`v:${device}`, day, crypto.randomUUID(), Number(env.DAILY_LISTENS ?? "100"), 1, Number.MAX_SAFE_INTEGER);
  if (verdict !== "ok") return failure(429, "daily_quota", "今天說的話太多了，明天再試，或用打字。");
  const sent = new FormData();
  sent.append("model", LISTEN_MODEL);
  sent.append("file", file, file.name || "speech.wav");
  const answer = await fetch(`${env.UPSTREAM}/audio/transcriptions`, {
    method: "POST",
    headers: { authorization: `Bearer ${env.MODEL_KEY}` },
    body: sent,
    signal: AbortSignal.timeout(30_000),
  }).then(async (r) => (r.ok ? r.json<{ text?: unknown }>() : null)).catch(() => null);
  if (answer == null || typeof answer.text !== "string") return failure(502, "upstream", "沒聽清楚，再說一次。");
  return json({ text: answer.text.trim() });
}

const MAX_PAGE_BYTES = 2_000_000;
const MAX_REDIRECTS = 5;

/**
 * The words of one public page, for 蓮寶 to read: fetched here, so the phone never
 * opens what it has not shown; every redirect checked again; only text comes back.
 */
async function readPage(request: Request, env: Env, device: string): Promise<Response> {
  const asked = await request.json<Record<string, unknown>>().catch(() => null);
  let url = publicUrl(asked?.url);
  if (!url) return failure(400, "bad_request", "只能讀公開的網頁");
  const day = dayOf(Date.now());
  const verdict = await quotaOf(env).count(`r:${device}`, day, crypto.randomUUID(), Number(env.DAILY_READS ?? "40"), 1, Number.MAX_SAFE_INTEGER);
  if (verdict !== "ok") return failure(429, "daily_quota", "今天讀的網頁太多了，明天再試。");

  let page: Response | null = null;
  for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
    page = await fetch(url, {
      redirect: "manual",
      headers: { "user-agent": "Mozilla/5.0 (compatible; LotusReader/1.0)", accept: "text/html,text/plain;q=0.9" },
      signal: AbortSignal.timeout(10_000),
    }).catch(() => null);
    const next = page && page.status >= 300 && page.status < 400 ? page.headers.get("location") : null;
    if (!next) break;
    url = publicUrl(new URL(next, url).toString());
    if (!url) return failure(400, "bad_request", "這個網頁轉到了不能讀的地方");
    page = null;
  }
  if (!page || !page.ok || !page.body) return failure(502, "upstream", "這個網頁打不開");
  const type = page.headers.get("content-type") ?? "";
  if (type && !/text\/(html|plain)|application\/xhtml/i.test(type)) return failure(415, "unsupported", "這不是文字網頁");

  // At most so many bytes, however long the page says it is.
  const chunks: Uint8Array[] = [];
  let size = 0;
  const reader = page.body.getReader();
  while (size < MAX_PAGE_BYTES) {
    const { done, value } = await reader.read();
    if (done) break;
    chunks.push(value);
    size += value.byteLength;
  }
  await reader.cancel().catch(() => undefined);
  const bytes = new Uint8Array(size);
  let at = 0;
  for (const c of chunks) {
    bytes.set(c.subarray(0, Math.min(c.byteLength, size - at)), at);
    at += c.byteLength;
  }
  const head = new TextDecoder("latin1").decode(bytes.subarray(0, 2048));
  let html: string;
  try {
    html = new TextDecoder(charsetOf(type, head)).decode(bytes);
  } catch {
    html = new TextDecoder().decode(bytes);
  }
  const { title, text, cut } = /text\/plain/i.test(type) ? { title: "", text: html.slice(0, 6000), cut: html.length > 6000 } : pageText(html);
  return json({ url: url.toString(), title, text, cut });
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
 * The APK the site gives out, and release.json naming the newest one (read by the site's
 * download button and by the app's own updater). Public; an APK's name carries its version.
 */
async function app(request: Request, env: Env, ctx: ExecutionContext, name: string): Promise<Response> {
  if (name !== "release.json" && !/^lotus-\d+\.\d+\.\d+\.apk$/.test(name)) return failure(404, "not_found", "Not found");
  const object = await env.BOOKS.get(`app/${name}`);
  if (!object) return failure(404, "not_found", "Not found");
  const release = name === "release.json";
  // A download begun is counted once: not a HEAD, nor a download manager taking up the rest of one.
  const range = request.headers.get("range");
  if (!release && request.method === "GET" && (!range || /^bytes=0-/.test(range))) {
    ctx.waitUntil(quotaOf(env).downloaded(dayOf(Date.now()), name).catch(() => {}));
  }
  return new Response(object.body, {
    headers: {
      "content-type": release ? "application/json; charset=utf-8" : "application/vnd.android.package-archive",
      "content-length": String(object.size),
      "cache-control": release ? "public, max-age=300" : "public, max-age=31536000, immutable",
      ...(release ? { "access-control-allow-origin": "*" } : { "content-disposition": `attachment; filename="${name}"` }),
      etag: object.httpEtag,
    },
  });
}

/**
 * The site's film, from R2 under film/. Answered in parts (206) when a Range is asked, as Safari will
 * play a video no other way, which the site's own static assets do not do. Public; a name is never reused.
 */
async function film(env: Env, name: string, request: Request): Promise<Response> {
  if (!/^[a-z0-9-]+\.mp4$/.test(name)) return failure(404, "not_found", "Not found");
  const asked = request.headers.has("range");
  const object = await env.BOOKS.get(`film/${name}`, asked ? { range: request.headers } : {});
  if (!object) return failure(404, "not_found", "Not found");
  const headers: Record<string, string> = {
    "content-type": "video/mp4",
    "accept-ranges": "bytes",
    "cache-control": "public, max-age=86400",
    "access-control-allow-origin": "*",
    etag: object.httpEtag,
  };
  const range = object.range as { offset?: number; length?: number; suffix?: number } | undefined;
  if (asked && range) {
    const offset = range.suffix !== undefined ? Math.max(0, object.size - range.suffix) : (range.offset ?? 0);
    const length = range.suffix !== undefined ? object.size - offset : (range.length ?? object.size - offset);
    headers["content-range"] = `bytes ${offset}-${offset + length - 1}/${object.size}`;
    headers["content-length"] = String(length);
    return new Response(request.method === "HEAD" ? null : object.body, { status: 206, headers });
  }
  headers["content-length"] = String(object.size);
  return new Response(request.method === "HEAD" ? null : object.body, { headers });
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
    prices: {
      question: Number(env.PRICE_QUESTION ?? "3"), scripture: Number(env.PRICE_SCRIPTURE ?? "1"), search: Number(env.PRICE_SEARCH ?? "4"),
      pondPail: pondBuyPrice(env, "pail"), pondFood: pondBuyPrice(env, "food"),
    },
    perYuan: Number(env.CREDITS_PER_YUAN ?? "50"),
    unlocks: await quotaOf(env).unlocks(device),
    unlockPrices: { lotus: lotusPrice(env), lotus_bibs: bibsPrice(env) },
  });
}

/** What an item costs in credits. */
function priceOf(env: Env, id: string): number {
  return id === "lotus_bibs" ? bibsPrice(env) : lotusPrice(env);
}

/** One more of the 放生池's pails, or handfuls of food, beyond the day's free three; the same for every creature. */
function pondBuyPrice(env: Env, item: string): number {
  return Number(item === "pail" ? env.PRICE_POND_PAIL ?? "5" : env.PRICE_POND_FOOD ?? "1");
}

/**
 * The 放生池, kept here per owner: `{ops: [{id, kind, n?}]}` (kinds "pail", "feed", "buy_pail", "buy_food",
 * "released"), each done once by its id, in order; an empty list only reads. Answers with the pond as it now is, the
 * service's day, how each op went, and the prices. The phone keeps ops it has not heard back on and sends them again.
 */
async function pond(request: Request, env: Env, device: string): Promise<Response> {
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  const raw = Array.isArray(body?.ops) ? body.ops : [];
  if (raw.length > 50) return failure(400, "bad_request", "太多了");
  const ops: PondOp[] = [];
  for (const o of raw) {
    const r = o as Record<string, unknown>;
    if (typeof r?.id !== "string" || !r.id || r.id.length > 64 || typeof r.kind !== "string") return failure(400, "bad_request", "沒有這一項");
    if (r.look !== undefined && (typeof r.look !== "string" || r.look.length > 8)) return failure(400, "bad_request", "沒有這一項");
    ops.push({ id: r.id, kind: r.kind, n: typeof r.n === "number" ? r.n : undefined, look: typeof r.look === "string" ? r.look : undefined });
  }
  const day = dayOf(Date.now());
  const prices = { pail: pondBuyPrice(env, "pail"), food: pondBuyPrice(env, "food") };
  const r = await quotaOf(env).pond(device, day, Date.now(), creditRules(env), ops, prices, pondPrice(env));
  return json({ ...r.state, day, free: POND_FREE, results: r.results, prices: { ...prices, fish: POND_FISH_PRICES } });
}

/** What a set of the pond's fish was exchanged for, while sets were sold: what is given back for one (`refundSets`). */
function pondPrice(env: Env): number {
  return Number(env.PRICE_POND_GOODS ?? "300");
}

function lotusPrice(env: Env): number {
  return Number(env.PRICE_LOTUS ?? "450");
}

function bibsPrice(env: Env): number {
  return Number(env.PRICE_LOTUS_BIBS ?? "450");
}

async function unlock(request: Request, env: Env, device: string): Promise<Response> {
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  const feature = typeof body?.feature === "string" ? body.feature : "";
  if (!UNLOCKABLE.includes(feature)) return failure(400, "bad_request", "沒有這一項");
  const r = await quotaOf(env).unlock(device, feature, priceOf(env, feature), dayOf(Date.now()), Date.now(), creditRules(env));
  if (!r.ok) return failure(402, "not_enough", "積分不夠");
  return json({ charged: r.charged, paid: r.paid, unlocks: await quotaOf(env).unlocks(device) });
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

/** The admin page's numbers over the last [days] (7 to 31), for the project only; the site's admin page asks. */
async function stats(request: Request, env: Env): Promise<Response> {
  if (!env.ADMIN_SECRET || bearer(request) !== env.ADMIN_SECRET) return withCors(request, failure(404, "not_found", "Not found"));
  const days = Math.min(31, Math.max(7, Number(new URL(request.url).searchParams.get("days") ?? "30") || 30));
  const now = Date.now();
  const from = dayOf(now - (days - 1) * 86400_000);
  // The first moment of [from] in China's day, as dayOf counts.
  const fromMs = Date.parse(`${from}T00:00:00+08:00`);
  const numbers = await quotaOf(env).stats(from, fromMs, dayOf(now - 6 * 86400_000));
  return withCors(request, json({ from, today: dayOf(now), days, perYuan: Number(env.CREDITS_PER_YUAN ?? "50"), ...numbers }));
}

/** Notes that an install came by today, with the version its app says (0.2.5 on), after the answer. */
function cameBy(request: Request, env: Env, ctx: ExecutionContext, device: string): void {
  ctx.waitUntil(quotaOf(env).seen(dayOf(Date.now()), device, versionOf(request.headers.get("x-lotus-version"))).catch(() => {}));
}

/** The packs on sale; one that only some ways may pay for is sold only through Waffo, which can keep to them. */
function products(env: Env): Product[] {
  const all = shopProducts(Number(env.CREDITS_PER_YUAN ?? "50"), env.SHOP_YUAN);
  return waffoReady(env) ? all : all.filter((p) => !p.methods);
}

function waffoReady(env: Env): boolean {
  return Boolean(env.WAFFO_MERCHANT_ID && env.WAFFO_PRIVATE_KEY && env.WAFFO_PRODUCT_ID);
}

function shopOpen(env: Env): boolean {
  return waffoReady(env) || Boolean(env.STRIPE_SECRET && env.STRIPE_WEBHOOK_SECRET);
}

/** What the shop sells, and whether it is open (until Waffo or Stripe is set up, it is not). */
function shop(env: Env): Response {
  return json({
    open: shopOpen(env),
    products: products(env).map(({ id, credits, amount, currency, methods }) => ({ id, credits, amount, currency, ...(methods ? { methods } : {}) })),
    // What credits are exchanged for, once and for good; the app shows only those it knows how to draw.
    items: shopItems(env.SHOP_ITEMS).map((id) => ({ id, price: priceOf(env, id) })),
  });
}

/** A Stripe Checkout page for one pack, for [owner]; the app opens its url, and Stripe tells the webhook when it is paid. */
async function checkout(request: Request, env: Env, owner: string): Promise<Response> {
  if (!shopOpen(env)) return failure(503, "shop_closed", "商店還沒開。");
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  const product = products(env).find((p) => p.id === body?.product);
  if (!product) return failure(400, "bad_request", "沒有這一項。");
  if (waffoReady(env)) return waffoCheckout(env, product, owner);
  const r = await fetch("https://api.stripe.com/v1/checkout/sessions", {
    method: "POST",
    headers: { authorization: `Bearer ${env.STRIPE_SECRET}`, "content-type": "application/x-www-form-urlencoded" },
    body: checkoutForm(product, owner, env.SITE ?? "https://lotus.foyue.org"),
    signal: AbortSignal.timeout(20_000),
  }).catch(() => null);
  const session = r && r.ok ? await r.json<{ url?: string }>().catch(() => null) : null;
  if (!session?.url) return failure(502, "upstream", "付款頁打不開，請稍後再試。");
  return json({ url: session.url });
}

/** Stripe's word that a pack was paid for: checked by its signature, counted once per session. */
async function stripeWebhook(request: Request, env: Env): Promise<Response> {
  const payload = await request.text();
  if (!(await stripeSigned(request.headers.get("stripe-signature"), payload, env.STRIPE_WEBHOOK_SECRET ?? "", Date.now()))) {
    return failure(400, "bad_signature", "bad signature");
  }
  const event = JSON.parse(payload) as { type?: string; data?: { object?: Record<string, unknown> } };
  const o = event.data?.object;
  if (event.type === "checkout.session.completed" && o?.payment_status === "paid") {
    const meta = (o.metadata ?? {}) as Record<string, string>;
    const credits = Number(meta.credits);
    const owner = meta.owner;
    if (typeof o.id === "string" && owner && Number.isInteger(credits) && credits > 0) {
      const intent = typeof o.payment_intent === "string" ? o.payment_intent : null;
      await quotaOf(env).purchase(owner, o.id, intent, credits, Number(o.amount_total ?? 0), dayOf(Date.now()), Date.now(), creditRules(env));
    }
  }
  // Paid back in Stripe's dashboard: the credits that part bought go back too.
  if (event.type === "charge.refunded" && typeof o?.payment_intent === "string") {
    await quotaOf(env).paidBack(o.payment_intent, Number(o.amount_refunded ?? 0), dayOf(Date.now()), Date.now(), creditRules(env));
  }
  return json({ received: true });
}

/** Waffo's checkout page for one pack: the app opens its url, and Waffo tells the webhook when it is paid. */
async function waffoCheckout(env: Env, product: Product, owner: string): Promise<Response> {
  const body = JSON.stringify(waffoSession(product, env.WAFFO_PRODUCT_ID!, owner, env.SITE ?? "https://lotus.foyue.org", crypto.randomUUID()));
  const headers = await waffoHeaders("POST", WAFFO_CHECKOUT_PATH, body, env.WAFFO_MERCHANT_ID!, env.WAFFO_PRIVATE_KEY!, Date.now()).catch(() => null);
  if (!headers) return failure(503, "shop_closed", "商店還沒開。");
  const r = await fetch(`${(env.WAFFO_API ?? WAFFO_API).replace(/\/$/, "")}${WAFFO_CHECKOUT_PATH}`, {
    method: "POST", headers, body, signal: AbortSignal.timeout(20_000),
  }).catch(() => null);
  const answer = r && r.ok ? await r.json<{ data?: { checkoutUrl?: string } }>().catch(() => null) : null;
  const url = answer?.data?.checkoutUrl;
  if (!url || !url.startsWith("https://")) return failure(502, "upstream", "付款頁打不開，請稍後再試。");
  return json({ url });
}

/**
 * Waffo's word that a pack was paid for, or paid back: checked by its signature with the key of its mode, a pack
 * counted once per order and a refund once per refund. The credits are the pack's own, never what the message says.
 */
async function waffoWebhook(request: Request, env: Env): Promise<Response> {
  const payload = await request.text();
  const event = (() => {
    try {
      return JSON.parse(payload) as { eventType?: string; eventId?: string; mode?: string; data?: Record<string, unknown> };
    } catch {
      return null;
    }
  })();
  const mode = event?.mode === "test" ? "test" : "prod";
  const own = env.WAFFO_MODE === "test" ? "test" : "prod";
  const key = mode === own && env.WAFFO_WEBHOOK_KEY ? env.WAFFO_WEBHOOK_KEY : WAFFO_WEBHOOK_KEYS[mode];
  if (!event || !(await waffoSigned(request.headers.get("x-waffo-signature"), payload, key, Date.now()))) {
    return failure(400, "bad_signature", "bad signature");
  }
  // Only payments of this Worker's own mode count: a test payment never adds real credits, nor a real one test credits.
  if (mode !== own) return json({ received: true });
  const d = event.data ?? {};
  const now = Date.now();
  if (event.eventType === "order.completed" && d.orderStatus === "completed" && typeof d.orderId === "string") {
    const meta = (d.orderMetadata ?? {}) as Record<string, unknown>;
    const product = products(env).find((p) => p.id === meta.product);
    const owner = typeof meta.owner === "string" ? meta.owner : "";
    if (product && owner) {
      const paid = centsOf(d.chargedAmount);
      const intent = typeof d.paymentId === "string" ? d.paymentId : null;
      await quotaOf(env).purchase(owner, `waffo:${d.orderId}`, intent, product.credits, Number.isFinite(paid) && paid > 0 ? paid : product.amount, dayOf(now), now, creditRules(env));
    }
  }
  if (event.eventType === "refund.succeeded" && typeof d.paymentId === "string" && typeof event.eventId === "string") {
    const back = centsOf(d.refundedAmount);
    if (Number.isFinite(back) && back > 0) await quotaOf(env).refundOnce(`waffo:${event.eventId}`, d.paymentId, back, dayOf(now), now, creditRules(env));
  }
  return json({ received: true });
}

/** Where the site is served; only it may send feedback from a browser. */
const SITE_ORIGINS = ["https://lotus.foyue.org", "http://127.0.0.1:5591", "http://localhost:5591", "http://127.0.0.1:5596", "http://localhost:5596"];

function cors(request: Request): Record<string, string> {
  const origin = request.headers.get("origin") ?? "";
  return SITE_ORIGINS.includes(origin)
    ? { "access-control-allow-origin": origin, "access-control-allow-methods": "GET, POST, OPTIONS", "access-control-allow-headers": "content-type, authorization, x-lotus-client", vary: "origin" }
    : {};
}

/**
 * A problem, a wish or a thought, from the app (with its install token) or the site. Kept for the project to
 * read; a note goes to FEEDBACK_TO when it is set. Nothing about the sender is kept beyond what they wrote.
 */
async function feedback(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
  const headers = cors(request);
  const answer = (r: Response) => {
    Object.entries(headers).forEach(([k, v]) => r.headers.set(k, v));
    return r;
  };
  const fromApp = Boolean(await deviceOf(bearer(request), env.DEVICE_SECRET));
  const body = await request.json<unknown>().catch(() => null);
  const f = feedbackOf(body, fromApp ? "app" : "site");
  if (!f) return answer(failure(400, "bad_request", "沒有收到內容。"));
  const ip = await sha256(`${env.DEVICE_SECRET}:${request.headers.get("cf-connecting-ip") ?? "unknown"}`);
  const who = await whoOf(await writerOf(request, env, body, ip));
  const id = await quotaOf(env).feedback(f, ip, dayOf(Date.now()), Number(env.FEEDBACK_PER_DAY ?? "20"), Date.now(), who);
  if (id == null) return answer(failure(429, "too_many", "今天已經收到很多了，明天再寫給我們。"));
  if (env.FEEDBACK_TO && env.RESEND_API_KEY) {
    const { subject, text } = feedbackMail(f, id);
    ctx.waitUntil(fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: { authorization: `Bearer ${env.RESEND_API_KEY}`, "content-type": "application/json" },
      body: JSON.stringify({ from: env.MAIL_FROM, to: [env.FEEDBACK_TO], subject, text, ...(isMail(f.contact) ? { reply_to: f.contact } : {}) }),
    }).catch(() => null));
  }
  return answer(json({ received: true }));
}

/** Who a phone or browser is, kept only hashed: the app's install, or the site's own random id, or else its address. */
async function writerOf(request: Request, env: Env, body: unknown, ip: string): Promise<string> {
  const device = await deviceOf(bearer(request), env.DEVICE_SECRET);
  if (device) return `app:${device}`;
  const client = clientOf(request.headers.get("x-lotus-client") ?? (body && typeof body === "object" ? String((body as Record<string, unknown>).client ?? "") : null));
  return client ? sha256(`${env.DEVICE_SECRET}:client:${client}`) : `ip:${ip}`;
}

/** 蓮友園地: what the project has shown, `?kind=wish&sort=wanted&from=30`. Anyone may read it. */
async function communityRead(request: Request, env: Env): Promise<Response> {
  const url = new URL(request.url);
  const kind = FEEDBACK_KINDS.find((k) => k === url.searchParams.get("kind")) ?? null;
  const from = Math.max(0, Math.min(10_000, Number(url.searchParams.get("from") ?? "0") || 0));
  const ip = await sha256(`${env.DEVICE_SECRET}:${request.headers.get("cf-connecting-ip") ?? "unknown"}`);
  const voter = await writerOf(request, env, null, ip);
  const items = await quotaOf(env).community(kind, url.searchParams.get("sort") === "wanted", from, COMMUNITY_PAGE + 1, voter.startsWith("ip:") ? null : voter);
  const more = items.length > COMMUNITY_PAGE;
  return withCors(request, json({
    items: items.slice(0, COMMUNITY_PAGE).map((p) => ({ ...p, mine: p.mine === 1 })),
    next: more ? from + COMMUNITY_PAGE : null,
  }));
}

/** 我也想要, or no longer: `{ id, on }`, from the app or a browser with its own id. */
async function communityWant(request: Request, env: Env): Promise<Response> {
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  const id = Number(body?.id);
  if (!Number.isInteger(id)) return withCors(request, failure(400, "bad_request", "id"));
  const ip = await sha256(`${env.DEVICE_SECRET}:${request.headers.get("cf-connecting-ip") ?? "unknown"}`);
  const voter = await writerOf(request, env, body, ip);
  if (voter.startsWith("ip:")) return withCors(request, failure(400, "bad_request", "client"));
  const wants = await quotaOf(env).want(id, voter, body?.on !== false, ip, dayOf(Date.now()), WANTS_PER_DAY);
  if (wants == null) return withCors(request, failure(429, "too_many", "今天點得夠多了，明天再來。"));
  if (wants < 0) return withCors(request, failure(404, "not_found", "沒有這一條。"));
  return withCors(request, json({ id, wants, mine: body?.on !== false }));
}

/** The posts waiting to be read (or shown, or hidden), for the project only. */
async function communityAdmin(request: Request, env: Env): Promise<Response> {
  if (!env.ADMIN_SECRET || bearer(request) !== env.ADMIN_SECRET) return withCors(request, failure(404, "not_found", "Not found"));
  const url = new URL(request.url);
  const state = POST_STATES.find((s) => s === url.searchParams.get("state")) ?? "pending";
  return withCors(request, json({ items: await quotaOf(env).postsIn(state, 200) }));
}

/** Shows, hides or answers one post: `{ id, state?, status?, version?, reply? }`. */
async function communityEdit(request: Request, env: Env): Promise<Response> {
  if (!env.ADMIN_SECRET || bearer(request) !== env.ADMIN_SECRET) return withCors(request, failure(404, "not_found", "Not found"));
  const edit = postEdit(await request.json<unknown>().catch(() => null));
  if (!edit) return withCors(request, failure(400, "bad_request", "id and something to change"));
  if (!(await quotaOf(env).editPost(edit, Date.now()))) return withCors(request, failure(404, "not_found", "no such post"));
  return withCors(request, json({ ok: true }));
}

function withCors(request: Request, r: Response): Response {
  Object.entries(cors(request)).forEach(([k, v]) => r.headers.set(k, v));
  return r;
}

/** The messages, for the project only: `?all=1` includes those marked done. */
async function feedbackRead(request: Request, env: Env): Promise<Response> {
  if (!env.ADMIN_SECRET || bearer(request) !== env.ADMIN_SECRET) return withCors(request, failure(404, "not_found", "Not found"));
  const url = new URL(request.url);
  const limit = Math.min(500, Math.max(1, Number(url.searchParams.get("limit") ?? "100")));
  return withCors(request, json({ items: await quotaOf(env).feedbackList(url.searchParams.get("all") === "1", limit) }));
}

/** Marks one message done (or not): `{ id, done }`. */
async function feedbackMark(request: Request, env: Env): Promise<Response> {
  if (!env.ADMIN_SECRET || bearer(request) !== env.ADMIN_SECRET) return withCors(request, failure(404, "not_found", "Not found"));
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  const id = Number(body?.id);
  if (!Number.isInteger(id)) return withCors(request, failure(400, "bad_request", "id"));
  await quotaOf(env).feedbackDone(id, body?.done !== false);
  return withCors(request, json({ ok: true }));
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

// Accounts: optional. Without one, credits stay with the install as before.

const ACCOUNT_HEADER = "x-lotus-account";

/** Whose credits a request spends: the signed-in account's, else the install's. */
async function ownerOf(request: Request, env: Env, device: string): Promise<string> {
  const token = request.headers.get(ACCOUNT_HEADER);
  if (!token) return device;
  const user = await quotaOf(env).sessionUser(await sha256(token), Date.now());
  return user ? `u:${user}` : device;
}

function accountJson(a: Account): Record<string, unknown> {
  return { email: a.email, phone: a.phone, emailVerified: a.emailVerified === 1 };
}

/** Sends a code to [email], when the day's and the minute's limits allow; the code is kept only hashed. */
async function mailCode(env: Env, email: string, purpose: CodePurpose): Promise<Response | null> {
  if (!env.RESEND_API_KEY) return failure(503, "not_ready", "暫時無法寄送郵件");
  const now = Date.now();
  const refused = await quotaOf(env).mayMail(email, purpose, dayOf(now), now);
  if (refused) return failure(429, refused, refused === "too_soon" ? "請等一分鐘再寄一次。" : "這個郵箱今天收的驗證碼太多了，明天再試。");
  const code = newEmailCode();
  await quotaOf(env).keepCode(email, purpose, await sha256(`${email}:${purpose}:${code}`), now);
  const { subject, text, html } = codeEmail(code, purpose);
  const sent = await fetch("https://api.resend.com/emails", {
    method: "POST",
    headers: { authorization: `Bearer ${env.RESEND_API_KEY}`, "content-type": "application/json" },
    body: JSON.stringify({ from: env.MAIL_FROM, to: [email], subject, text, html }),
  }).catch(() => null);
  return sent?.ok ? null : failure(502, "mail_failed", "郵件寄不出去，請稍後再試。");
}

async function codeMatches(env: Env, email: string, purpose: CodePurpose, code: unknown): Promise<boolean> {
  if (typeof code !== "string" || !/^\d{6}$/.test(code.trim())) return false;
  return quotaOf(env).takeCode(email, purpose, await sha256(`${email}:${purpose}:${code.trim()}`), Date.now());
}

/** Signs this install in to [user]: a new session, and its bought credits moved over once. */
async function signedIn(env: Env, device: string, user: string): Promise<Response> {
  const token = newSessionToken();
  const now = Date.now();
  await quotaOf(env).startSession(user, await sha256(token), now);
  await quotaOf(env).link(device, user, dayOf(now), now, creditRules(env));
  const a = await quotaOf(env).userBy("id", user);
  return json({ session: token, account: a ? accountJson(a) : {} });
}

async function account(request: Request, env: Env, device: string, path: string): Promise<Response> {
  const body: Record<string, unknown> = request.method === "POST" ? (await request.json<Record<string, unknown>>().catch(() => null)) ?? {} : {};
  const q = quotaOf(env);
  const token = request.headers.get(ACCOUNT_HEADER);
  const tokenHash = token ? await sha256(token) : null;
  const me = tokenHash ? await q.sessionUser(tokenHash, Date.now()) : null;
  const day = dayOf(Date.now());

  switch (path) {
    case "register": {
      const login = loginOf(body.login);
      if (!login) return failure(400, "bad_login", "請填寫正確的手機號或郵箱");
      const problem = passwordProblem(body.password);
      if (problem) return failure(400, "weak_password", problem);
      const user = await q.createUser(login.kind, login.value, await hashPassword(String(body.password)), Date.now());
      if (!user) return failure(409, "taken", login.kind === "email" ? "這個郵箱已經註冊過了，請直接登入。" : "這個手機號已經註冊過了，請直接登入。");
      // An email given at sign-up is proven by a code, sent now; signing in does not wait for it.
      if (login.kind === "email") await mailCode(env, login.value, "verify");
      return signedIn(env, device, user);
    }
    case "login": {
      const login = loginOf(body.login);
      if (!login || typeof body.password !== "string") return failure(400, "bad_login", "請填寫手機號或郵箱和密碼");
      if ((await q.wrongPasswords(login.value, day, false)) >= WRONG_PASSWORDS_PER_DAY) {
        return failure(429, "too_many_tries", "密碼錯太多次了，請明天再試，或用郵箱重設密碼。");
      }
      const a = await q.userBy(login.kind, login.value);
      if (!a || !(await passwordMatches(body.password, a.pass))) {
        await q.wrongPasswords(login.value, day, true);
        return failure(401, "wrong_password", "帳號或密碼不對");
      }
      return signedIn(env, device, a.id);
    }
    case "logout": {
      if (tokenHash) await q.endSession(tokenHash);
      return json({ ok: true });
    }
    case "me": {
      const a = me ? await q.userBy("id", me) : null;
      return a ? json({ account: accountJson(a) }) : failure(401, "signed_out", "請重新登入");
    }
    case "email/code": {
      const login = loginOf(body.email);
      if (!login || login.kind !== "email") return failure(400, "bad_email", "請填寫正確的郵箱");
      const purpose: CodePurpose = body.purpose === "reset" ? "reset" : "verify";
      if (purpose === "verify" && !me) return failure(401, "signed_out", "請先登入");
      // A reset code goes only to an email an account has; the answer is the same either way.
      if (purpose === "reset" && !(await q.userBy("email", login.value))) return json({ ok: true });
      return (await mailCode(env, login.value, purpose)) ?? json({ ok: true });
    }
    case "email/verify": {
      if (!me) return failure(401, "signed_out", "請先登入");
      const login = loginOf(body.email);
      if (!login || login.kind !== "email" || !(await codeMatches(env, login.value, "verify", body.code))) {
        return failure(400, "wrong_code", "驗證碼不對或已過期");
      }
      if (!(await q.setEmail(me, login.value))) return failure(409, "taken", "這個郵箱已經綁定了別的帳號");
      const a = await q.userBy("id", me);
      return json({ account: a ? accountJson(a) : {} });
    }
    case "password/reset": {
      const login = loginOf(body.email);
      const problem = passwordProblem(body.password);
      if (problem) return failure(400, "weak_password", problem);
      if (!login || login.kind !== "email" || !(await codeMatches(env, login.value, "reset", body.code))) {
        return failure(400, "wrong_code", "驗證碼不對或已過期");
      }
      const a = await q.userBy("email", login.value);
      if (!a) return failure(400, "wrong_code", "驗證碼不對或已過期");
      await q.setPassword(a.id, await hashPassword(String(body.password)));
      // The code proved the mailbox, so the email is now verified too.
      await q.setEmail(a.id, login.value);
      return signedIn(env, device, a.id);
    }
    case "password/change": {
      if (!me) return failure(401, "signed_out", "請先登入");
      const a = await q.userBy("id", me);
      if (!a || typeof body.old !== "string" || !(await passwordMatches(body.old, a.pass))) return failure(401, "wrong_password", "原來的密碼不對");
      const problem = passwordProblem(body.password);
      if (problem) return failure(400, "weak_password", problem);
      await q.setPassword(me, await hashPassword(String(body.password)));
      return signedIn(env, device, me);
    }
  }
  return failure(404, "not_found", "Not found");
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const books = new URL(request.url).pathname.match(/^\/v1\/books\/([^/]+)$/);
    if (books && request.method === "GET") return book(env, books[1]);
    const download = new URL(request.url).pathname.match(/^\/v1\/app\/([^/]+)$/);
    // HEAD too: some phones' download managers ask it first, and the publish script does.
    if (download && (request.method === "GET" || request.method === "HEAD")) return app(request, env, ctx, download[1]);
    const movie = new URL(request.url).pathname.match(/^\/v1\/film\/([^/]+)$/);
    if (movie && (request.method === "GET" || request.method === "HEAD")) return film(env, movie[1], request);

    const { pathname } = new URL(request.url);
    const method = request.method;

    // Scripture needs only the install secret (and, for 文鈔, its key), not the model key.
    const ask = pathname.match(/^\/v1\/ask\/([a-z0-9-]+)$/);
    if (ask && method === "POST") {
      if (!env.DEVICE_SECRET) return failure(503, "not_ready", "服務尚未就緒");
      const installed = await deviceOf(bearer(request), env.DEVICE_SECRET);
      if (!installed) return failure(401, "unauthorized", "裝置未登記");
      cameBy(request, env, ctx, installed);
      return scripture(request, env, await ownerOf(request, env, installed), ask[1]);
    }

    // Until both secrets are set the proxy serves nothing: an empty secret would sign tokens anyone could forge.
    if (!env.DEVICE_SECRET || !modelKey(env)) return failure(503, "not_ready", "服務尚未就緒");

    if (method === "POST" && pathname === "/v1/install") return register(request, env);
    if (method === "POST" && pathname === "/v1/admin/codes") return issue(request, env);
    if (method === "GET" && pathname === "/v1/admin/report") return report(request, env);
    if (method === "GET" && pathname === "/v1/admin/stats") return stats(request, env);
    // Feedback, from the app or the site; the site's browser asks first.
    if (method === "OPTIONS" && (pathname === "/v1/feedback" || pathname.startsWith("/v1/community") || pathname.startsWith("/v1/admin/"))) {
      return new Response(null, { status: 204, headers: cors(request) });
    }
    // 蓮友園地: anyone reads what is shown; the project reads what waits, and shows or answers it.
    if (method === "GET" && pathname === "/v1/community") return communityRead(request, env);
    if (method === "POST" && pathname === "/v1/community/want") return communityWant(request, env);
    if (method === "GET" && pathname === "/v1/admin/community") return communityAdmin(request, env);
    if (method === "POST" && pathname === "/v1/admin/community") return communityEdit(request, env);
    if (pathname === "/v1/feedback" && method === "POST") return feedback(request, env, ctx);
    if (method === "GET" && pathname === "/v1/admin/feedback") return feedbackRead(request, env);
    if (method === "POST" && pathname === "/v1/admin/feedback/done") return feedbackMark(request, env);
    // Stripe calls this, not the app; its signature is its key.
    if (method === "POST" && pathname === "/v1/stripe/webhook") return stripeWebhook(request, env);
    if (method === "POST" && pathname === "/v1/waffo/webhook") return waffoWebhook(request, env);

    const accountPath = pathname.match(/^\/v1\/account\/([a-z/]+)$/);
    if (accountPath) {
      const device = await deviceOf(bearer(request), env.DEVICE_SECRET);
      if (!device) return failure(401, "unauthorized", "裝置未登記");
      return account(request, env, device, accountPath[1]);
    }

    if (pathname === "/v1/chat/completions" || pathname === "/v1/models" || pathname === "/v1/quota" || pathname === "/v1/redeem" || pathname === "/v1/unlock" || pathname === "/v1/pond" || pathname === "/v1/shop" || pathname === "/v1/shop/checkout" || pathname === "/v1/history" ||
      pathname === "/v1/web/search" || pathname === "/v1/web/read" || pathname === "/v1/audio/transcriptions") {
      const installed = await deviceOf(bearer(request), env.DEVICE_SECRET);
      if (!installed) return failure(401, "unauthorized", "裝置未登記");
      cameBy(request, env, ctx, installed);
      // A signed-in account spends its own credits and allowances, on whichever install.
      const device = await ownerOf(request, env, installed);
      if (method === "POST" && pathname === "/v1/chat/completions") return chat(request, env, device, ctx);
      if (method === "GET" && pathname === "/v1/models") return json({ object: "list", data: MODELS.map((id) => ({ id, object: "model" })) });
      if (method === "GET" && pathname === "/v1/quota") return quota(env, device);
      if (method === "POST" && pathname === "/v1/redeem") return redeem(request, env, device);
      if (method === "POST" && pathname === "/v1/unlock") return unlock(request, env, device);
      if (method === "POST" && pathname === "/v1/pond") return pond(request, env, device);
      if (method === "GET" && pathname === "/v1/shop") return shop(env);
      if (method === "POST" && pathname === "/v1/shop/checkout") return checkout(request, env, device);
      if (method === "GET" && pathname === "/v1/history") return json({ items: await quotaOf(env).history(device, 50) });
      if (method === "POST" && pathname === "/v1/web/search") return webSearch(request, env, device);
      if (method === "POST" && pathname === "/v1/web/read") return readPage(request, env, device);
      if (method === "POST" && pathname === "/v1/audio/transcriptions") return transcribe(request, env, device);
    }
    return failure(404, "not_found", "Not found");
  },

  async scheduled(_event: ScheduledController, env: Env): Promise<void> {
    await quotaOf(env).prune(dayOf(Date.now() - 31 * 86400_000));
  },
} satisfies ExportedHandler<Env>;
