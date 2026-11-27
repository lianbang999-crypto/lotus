// The Worker answering Google Play's build as it buys a pack (docs/PLAY.md): the shop names Play's products and the
// buyer, a payment is checked with Google and counted once, and a refund Google reports takes the credits back once.
// Quota is the production Durable Object over node's SQLite; Google is a stand-in; nothing leaves the test.
import { test } from "node:test";
import assert from "node:assert/strict";
import { register } from "node:module";
import { newDevice } from "../src/rules.ts";
import { sqlStorage } from "./sqlite.ts";

register("./durable-object-loader.mjs", import.meta.url);
const { default: worker, Quota } = await import("../src/index.ts");

const SECRET = "test-device-secret";
const PUBLISHER = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.foyue.lotus";

async function serviceAccountJson(): Promise<string> {
  const pair = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign", "verify"],
  );
  const der = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
  const pem = `-----BEGIN PRIVATE KEY-----\n${btoa(String.fromCharCode(...der))}\n-----END PRIVATE KEY-----\n`;
  return JSON.stringify({ client_email: "flow@p.iam.gserviceaccount.com", private_key: pem });
}

/** Google, as far as this service asks it: purchases by token, what is consumed, and what was voided. */
function google() {
  const purchases = new Map<string, Record<string, unknown>>();
  const consumed: string[] = [];
  const voided: { orderId?: string; purchaseToken?: string }[] = [];
  let down = false;
  const fetch = (async (input: string | URL | Request, init?: RequestInit) => {
    const url = String(input instanceof Request ? input.url : input);
    if (url === "https://oauth2.googleapis.com/token") return new Response(JSON.stringify({ access_token: "A", expires_in: 3600 }));
    if (down) return new Response("", { status: 503 });
    if (url.startsWith(`${PUBLISHER}/purchases/voidedpurchases`)) return new Response(JSON.stringify({ voidedPurchases: voided }));
    const m = url.match(/\/purchases\/products\/([^/]+)\/tokens\/([^/:]+)(:consume)?$/);
    if (!m) return new Response("", { status: 404 });
    const token = decodeURIComponent(m[2]);
    const p = purchases.get(token);
    if (!p) return new Response("{}", { status: 404 });
    if (m[3]) {
      assert.equal(init?.method, "POST");
      consumed.push(token);
      p.consumptionState = 1;
      return new Response("");
    }
    return new Response(JSON.stringify(p));
  }) as typeof globalThis.fetch;
  return { purchases, consumed, voided, fetch, setDown: (d: boolean) => { down = d; } };
}

async function service() {
  const { db, ctx } = sqlStorage();
  const quota = new Quota(ctx, {});
  // As a Durable Object's stub does, every call answers with a promise, as the Worker expects of it.
  const stub = new Proxy(quota, {
    get: (target, name) => {
      const v = (target as any)[name];
      return typeof v === "function" ? (...args: unknown[]) => Promise.resolve(v.apply(target, args)) : v;
    },
  });
  const env: any = {
    DEVICE_SECRET: SECRET,
    MODEL_KEY: "test",
    CREDITS_PER_YUAN: "50",
    PLAY_PACKAGE: "org.foyue.lotus",
    PLAY_PRODUCTS: "credits_300:300,credits_1500:1500",
    PLAY_SERVICE_ACCOUNT: await serviceAccountJson(),
    QUOTA: { idFromName: () => "quota", get: () => stub },
  };
  const waiting: Promise<unknown>[] = [];
  const exec: any = { waitUntil: (p: Promise<unknown>) => waiting.push(p) };
  async function call(path: string, install: string, body?: unknown) {
    const headers: Record<string, string> = { authorization: `Bearer ${install}` };
    if (body !== undefined) headers["content-type"] = "application/json";
    const r = await worker.fetch(new Request(`https://lotus-api.foyue.org${path}`, {
      method: body !== undefined ? "POST" : "GET", headers, body: body !== undefined ? JSON.stringify(body) : undefined,
    }), env, exec);
    await Promise.all(waiting.splice(0));
    return { status: r.status, data: await r.json() as any };
  }
  return { env, call, close: () => db.close() };
}

test("a pack paid through Google Play is checked with Google, counted once, used up, and taken back once when refunded", async () => {
  const g = google();
  const realFetch = globalThis.fetch;
  globalThis.fetch = g.fetch;
  const s = await service();
  try {
    const { token: phone } = await newDevice(SECRET);
    const shop = (await s.call("/v1/shop?store=play", phone)).data;
    assert.equal(shop.open, true);
    assert.deepEqual(shop.products.map((p: any) => [p.play, p.credits]), [["credits_300", 300], ["credits_1500", 1500]]);
    assert.match(shop.buyer, /^[0-9a-f]{32}$/);
    // The site's build is told of Waffo's packs as before, with no buyer.
    assert.equal((await s.call("/v1/shop", phone)).data.buyer, undefined);

    g.purchases.set("tok-1", { purchaseState: 0, consumptionState: 0, orderId: "GPA.1", obfuscatedExternalAccountId: shop.buyer });
    const paid = await s.call("/v1/play/purchase", phone, { product: "credits_1500", token: "tok-1" });
    assert.deepEqual([paid.status, paid.data], [200, { state: "granted", credits: 1500, consumed: true }]);
    assert.deepEqual(g.consumed, ["tok-1"]);
    assert.equal((await s.call("/v1/quota", phone)).data.paid, 1500);

    // Told again (the answer was lost, a settle at the next start): counted already, nothing more.
    const again = await s.call("/v1/play/purchase", phone, { product: "credits_1500", token: "tok-1" });
    assert.deepEqual([again.status, again.data], [200, { state: "counted", credits: 0, consumed: true }]);
    assert.equal((await s.call("/v1/quota", phone)).data.paid, 1500);

    // Another phone's payment, a pending one, an unknown token, a product Play does not sell here.
    g.purchases.set("tok-other", { purchaseState: 0, orderId: "GPA.2", obfuscatedExternalAccountId: "0".repeat(32) });
    assert.equal((await s.call("/v1/play/purchase", phone, { product: "credits_300", token: "tok-other" })).status, 403);
    g.purchases.set("tok-cash", { purchaseState: 2, orderId: "GPA.3" });
    assert.deepEqual((await s.call("/v1/play/purchase", phone, { product: "credits_300", token: "tok-cash" })).data, { state: "pending" });
    assert.deepEqual((await s.call("/v1/play/purchase", phone, { product: "credits_300", token: "made-up" })).data, { state: "cancelled" });
    assert.equal((await s.call("/v1/play/purchase", phone, { product: "credits_9", token: "tok-1" })).status, 400);
    assert.equal((await s.call("/v1/quota", phone)).data.paid, 1500);

    // Google out of reach: the app is told to tell it again later, and nothing is added meanwhile.
    g.setDown(true);
    g.purchases.set("tok-2", { purchaseState: 0, consumptionState: 0, orderId: "GPA.4", obfuscatedExternalAccountId: shop.buyer });
    assert.equal((await s.call("/v1/play/purchase", phone, { product: "credits_300", token: "tok-2" })).status, 502);
    g.setDown(false);
    assert.equal((await s.call("/v1/play/purchase", phone, { product: "credits_300", token: "tok-2" })).data.credits, 300);
    assert.equal((await s.call("/v1/quota", phone)).data.paid, 1800);

    // Refunded in Play: the day's look takes that pack's credits back, once however often it looks.
    g.voided.push({ orderId: "GPA.1", purchaseToken: "tok-1" });
    await worker.scheduled({} as any, s.env);
    await worker.scheduled({} as any, s.env);
    assert.equal((await s.call("/v1/quota", phone)).data.paid, 300);
  } finally {
    globalThis.fetch = realFetch;
    s.close();
  }
});

test("Play's shop is closed until the service account is set, and a payment told then is not lost but asked again", async () => {
  const s = await service();
  try {
    s.env.PLAY_SERVICE_ACCOUNT = undefined;
    const { token: phone } = await newDevice(SECRET);
    assert.equal((await s.call("/v1/shop?store=play", phone)).data.open, false);
    assert.equal((await s.call("/v1/play/purchase", phone, { product: "credits_300", token: "t" })).status, 503);
  } finally {
    s.close();
  }
});
