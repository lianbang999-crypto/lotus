// Everything the user says costs credits, a word of small talk its own small price (the user, 2026-12-08):
// the Worker answering as a phone would ask it, Quota the production Durable Object over node's SQLite,
// the model service a stand-in. Nothing leaves the test.
import { test } from "node:test";
import assert from "node:assert/strict";
import { register } from "node:module";
import { DEFAULT_MODEL, newDevice, QUICK_MODEL } from "../src/rules.ts";
import { HAND_ON } from "../src/prompt.ts";
import { sqlStorage } from "./sqlite.ts";

register("./durable-object-loader.mjs", import.meta.url);
const { default: worker, Quota } = await import("../src/index.ts");

const SECRET = "test-device-secret";
const UPSTREAM = "https://upstream.test/v1";

/** The model service as far as this test is asked: whatever words it is told to answer, with usage. */
function service(said: string[]) {
  const asked: Record<string, unknown>[] = [];
  const dbs: { close(): void }[] = [];
  const store = (Kind: any) => {
    const { db, ctx } = sqlStorage();
    dbs.push(db);
    return new Kind(ctx, {});
  };
  // Over the real Durable Object the service's calls are RPC, so every answer is a promise; here the
  // object is called in-process, and `seen(...).catch()` would be called on nothing.
  const rpc = (o: any) => new Proxy(o, {
    get: (target, key) => (typeof target[key] === "function" ? (...a: unknown[]) => Promise.resolve(target[key].apply(target, a)) : target[key]),
  });
  const quota = rpc(store(Quota));
  const env: any = {
    DEVICE_SECRET: SECRET,
    MODEL_KEY: "test",
    UPSTREAM,
    DAILY_FREE_CREDITS: "50",
    PRICE_QUESTION: "3",
    PRICE_CHAT: "1",
    MAX_ROUNDS: "8",
    GLOBAL_DAILY_QUESTIONS: "3000",
    CREDITS_PER_YUAN: "50",
    QUOTA: { idFromName: () => "quota", get: () => quota },
  };
  const waiting: Promise<unknown>[] = [];
  const ctx: any = { waitUntil: (p: Promise<unknown>) => waiting.push(p) };
  const real = globalThis.fetch;
  globalThis.fetch = (async (input: string | URL | Request, init?: RequestInit) => {
    const url = String(input instanceof Request ? input.url : input);
    if (url !== `${UPSTREAM}/chat/completions`) return new Response("", { status: 404 });
    asked.push(JSON.parse(String(init?.body ?? "{}")));
    const words = said.shift() ?? "好";
    if (words === "down") return new Response(JSON.stringify({ error: { message: "rpm limit exceeded" } }), { status: 429 });
    return new Response(JSON.stringify({
      choices: [{ message: { role: "assistant", content: words }, finish_reason: "stop" }],
      usage: { prompt_tokens: 100, completion_tokens: 10 },
    }));
  }) as typeof fetch;

  async function call(path: string, init: { install: string; body?: unknown; turn?: string }) {
    const headers: Record<string, string> = { authorization: `Bearer ${init.install}` };
    if (init.turn) headers["x-lotus-turn"] = init.turn;
    let body: string | undefined;
    if (init.body !== undefined) {
      body = JSON.stringify(init.body);
      headers["content-type"] = "application/json";
    }
    const r = await worker.fetch(new Request(`https://lotus-api.foyue.org${path}`, { method: body ? "POST" : "GET", headers, body }), env, ctx);
    const text = await r.text();
    await Promise.all(waiting.splice(0));
    let data: any = text;
    try {
      data = JSON.parse(text);
    } catch {}
    return { status: r.status, data };
  }
  const brief = (task: string, extra: Record<string, unknown> = {}) =>
    ({ v: 6, task, today: "2026-12-08", weekday: "週二", lunar: "農曆十月十九", clock: "09:00", zone: "Asia/Hong_Kong", ...extra });
  const say = (install: string, task: string, text: string, turn: string, extra: Record<string, unknown> = {}) =>
    call("/v1/lotus/chat/completions", { install, turn, body: { messages: [{ role: "user", content: text }], lotus: brief(task, extra) } });
  const used = async (install: string) => (await call("/v1/quota", { install })).data.used;
  return { asked, call, say, used, close: () => { globalThis.fetch = real; dbs.forEach((d) => d.close()); } };
}

test("a word of small talk costs its own price, a question costs a question's, and neither is answered by a free model", async () => {
  const s = service(["不客氣", "好的"]);
  try {
    const { token } = await newDevice(SECRET);
    assert.equal(await s.used(token), 0);

    // 謝謝: the small model answers in words, and it is charged PRICE_CHAT.
    assert.equal((await s.say(token, "small_talk", "謝謝", "t1")).status, 200);
    assert.equal(await s.used(token), 1);

    // A question of its own: PRICE_QUESTION, apart from the small talk before it.
    assert.equal((await s.say(token, "answer", "這週有什麼安排？", "t2")).status, 200);
    assert.equal(await s.used(token), 4);

    // The small model is the one named in MEMORY_MODEL, never a free model by default.
    assert.equal(s.asked[0].model, "Qwen/Qwen3-32B");
    // A question that is not a 請教 is answered on the quick model, which is that same paid one:
    // its answer is short and mostly a tool call, and it is quicker to its first word (modelFor).
    assert.equal(s.asked[1].model, QUICK_MODEL);
  } finally {
    s.close();
  }
});

test("a 請教 is answered on the careful model, anything else on the quick one", async () => {
  const s = service(["好的", "好的"]);
  try {
    const { token } = await newDevice(SECRET);
    assert.equal((await s.say(token, "answer", "明天三點看醫生", "t1", { asking: false })).status, 200);
    assert.equal((await s.say(token, "answer", "念佛時妄念多怎麼辦？", "t2", { asking: true })).status, 200);
    assert.equal(s.asked[0].model, QUICK_MODEL);
    assert.equal(s.asked[1].model, DEFAULT_MODEL);
    assert.notEqual(QUICK_MODEL, DEFAULT_MODEL);
  } finally {
    s.close();
  }
});

test("small talk handed on to 蓮寶 itself is paid back, so the user pays for the question alone", async () => {
  const s = service([HAND_ON, "好的"]);
  try {
    const { token } = await newDevice(SECRET);
    // The small model答 nothing but 〔轉〕: nothing was answered, so the credit goes back.
    assert.equal((await s.say(token, "small_talk", "我好累", "t1")).status, 200);
    assert.equal(await s.used(token), 0);

    // The words then go to 蓮寶 itself under the same question, charged as the question it is.
    assert.equal((await s.say(token, "answer", "我好累", "t1")).status, 200);
    assert.equal(await s.used(token), 3);
  } finally {
    s.close();
  }
});

test("the model service's full minute is asked once more, and said in our own words if it is still full", async () => {
  // Its per-minute limit is the project's own, counted over every install together: one question of
  // 蓮寶's rounds can meet it through no fault of the user's.
  const s = service(["down", "不客氣"]);
  try {
    const { token } = await newDevice(SECRET);
    assert.equal((await s.say(token, "small_talk", "謝謝", "t1")).status, 200);
    // Asked twice, paid for once.
    assert.equal(s.asked.length, 2);
    assert.equal(await s.used(token), 1);
  } finally {
    s.close();
  }

  const still = service(["down", "down"]);
  try {
    const { token } = await newDevice(SECRET);
    const r = await still.say(token, "small_talk", "謝謝", "t1");
    assert.equal(r.status, 429);
    // Our own name for it, and our own words: `rpm limit exceeded` is English, about the provider's
    // own accounting, and nothing the user did; the app has 重試 for this code, never the shop.
    assert.equal(r.data.error.code, "upstream_busy");
    assert.ok(!String(r.data.error.message).toLowerCase().includes("rpm"));
    // Nothing was answered, so nothing is charged.
    assert.equal(await still.used(token), 0);
  } finally {
    still.close();
  }
});
