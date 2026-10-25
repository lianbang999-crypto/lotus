// 蓮寶's model proxy: the project's SiliconFlow key stays here, each install
// gets a daily allowance of questions, and nothing the user says is stored.

import { DurableObject } from "cloudflare:workers";
import { dayOf, deviceOf, MODELS, newDevice, sha256, turnOf, upstreamBody } from "./rules";

export interface Env {
  QUOTA: DurableObjectNamespace<Quota>;
  /** Book packs and their index, from tools/corpus/make_packs.py. */
  BOOKS: R2Bucket;
  /** The project's model key (`wrangler secret put SILICONFLOW_KEY`). */
  SILICONFLOW_KEY: string;
  /** Signs install tokens (`wrangler secret put DEVICE_SECRET`). */
  DEVICE_SECRET: string;
  UPSTREAM: string;
  DAILY_QUESTIONS: string;
  MAX_ROUNDS: string;
  GLOBAL_DAILY_QUESTIONS: string;
  INSTALLS_PER_IP: string;
}

const QUOTA_USED = "今天的免費額度用完了，明天再來吧。也可以在「設定」中填寫自己的密鑰，不受次數限制。";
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

  used(device: string, day: string): number {
    return this.one("SELECT COUNT(*) AS n FROM turns WHERE device = ? AND day = ?", device, day);
  }

  /** Counts are only needed for the day they limit; a month is kept for the cost record. */
  prune(cutoff: string): void {
    this.ctx.storage.sql.exec("DELETE FROM turns WHERE day < ?", cutoff);
    this.ctx.storage.sql.exec("DELETE FROM installs WHERE day < ?", cutoff);
  }
}

function quotaOf(env: Env): DurableObjectStub<Quota> {
  return env.QUOTA.get(env.QUOTA.idFromName("quota"));
}

const REFUSALS: Record<Exclude<Verdict, "ok">, string> = {
  daily_quota: QUOTA_USED,
  too_many_rounds: TOO_MANY_ROUNDS,
  busy: BUSY,
};

async function chat(request: Request, env: Env, device: string): Promise<Response> {
  const body = await request.json<Record<string, unknown>>().catch(() => null);
  if (!body || !Array.isArray(body.messages)) return failure(400, "bad_request", "請求格式不對");
  const turn = await turnOf(body.messages);
  if (!turn) return failure(400, "bad_request", "沒有提問");
  const verdict = await quotaOf(env).count(
    device, dayOf(Date.now()), turn,
    Number(env.DAILY_QUESTIONS), Number(env.MAX_ROUNDS), Number(env.GLOBAL_DAILY_QUESTIONS),
  );
  if (verdict !== "ok") return failure(429, verdict, REFUSALS[verdict]);

  const upstream = await fetch(`${env.UPSTREAM}/chat/completions`, {
    method: "POST",
    headers: {
      authorization: `Bearer ${env.SILICONFLOW_KEY}`,
      "content-type": "application/json",
      accept: request.headers.get("accept") ?? "application/json",
    },
    body: JSON.stringify(upstreamBody(body)),
  });
  // The model service's own refusal mentions our key; say it plainly instead.
  if (upstream.status === 401 || upstream.status === 403) return failure(502, "upstream", "服務暫時無法使用，請稍後再試");
  return new Response(upstream.body, {
    status: upstream.status,
    headers: { "content-type": upstream.headers.get("content-type") ?? "application/json", "cache-control": "no-store" },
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

async function quota(env: Env, device: string): Promise<Response> {
  const day = dayOf(Date.now());
  return json({ day, used: await quotaOf(env).used(device, day), limit: Number(env.DAILY_QUESTIONS) });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const books = new URL(request.url).pathname.match(/^\/v1\/books\/([^/]+)$/);
    if (books && request.method === "GET") return book(env, books[1]);

    // Until both secrets are set the proxy serves nothing: an empty secret would sign tokens anyone could forge.
    if (!env.DEVICE_SECRET || !env.SILICONFLOW_KEY) return failure(503, "not_ready", "服務尚未就緒");
    const { pathname } = new URL(request.url);
    const method = request.method;

    if (method === "POST" && pathname === "/v1/install") return register(request, env);

    if (pathname === "/v1/chat/completions" || pathname === "/v1/models" || pathname === "/v1/quota") {
      const device = await deviceOf(bearer(request), env.DEVICE_SECRET);
      if (!device) return failure(401, "unauthorized", "裝置未登記");
      if (method === "POST" && pathname === "/v1/chat/completions") return chat(request, env, device);
      if (method === "GET" && pathname === "/v1/models") return json({ object: "list", data: MODELS.map((id) => ({ id, object: "model" })) });
      if (method === "GET" && pathname === "/v1/quota") return quota(env, device);
    }
    return failure(404, "not_found", "Not found");
  },

  async scheduled(_event: ScheduledController, env: Env): Promise<void> {
    await quotaOf(env).prune(dayOf(Date.now() - 31 * 86400_000));
  },
} satisfies ExportedHandler<Env>;
