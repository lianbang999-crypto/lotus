import { test } from "node:test";
import assert from "node:assert/strict";
import { accessToken, buyerOf, consume, lookUp, playProducts, playVerdict, serviceAccountOf, serviceJwt, sessionOfVoided, voidedSince } from "../src/play.ts";
import { sha256 } from "../src/rules.ts";

const PRODUCT = { id: "credits_1500", credits: 1500 };

test("Play's packs are read from the list, anything malformed left out", () => {
  assert.deepEqual(playProducts("credits_1500:1500, credits_300:300,Bad:5,x:0,credits_300:9,:7,y_y:abc"), [
    { id: "credits_300", credits: 300 },
    { id: "credits_1500", credits: 1500 },
  ]);
  assert.deepEqual(playProducts(undefined), []);
});

test("the buyer handed to Play names no one, and is the same for the same owner", async () => {
  const a = await buyerOf("secret", "u:7");
  assert.equal(a, await buyerOf("secret", "u:7"));
  assert.notEqual(a, await buyerOf("secret", "u:8"));
  assert.notEqual(a, await buyerOf("another", "u:7"));
  assert.match(a, /^[0-9a-f]{32}$/);
  assert.ok(!a.includes("u:7"));
});

test("only a paid purchase of the buyer's own adds credits, counted by Play's order", () => {
  const buyers = ["b1", "b2"];
  assert.deepEqual(playVerdict({ purchaseState: 0, orderId: "GPA.1", obfuscatedExternalAccountId: "b2" }, PRODUCT, buyers, "h"),
    { grant: true, credits: 1500, session: "play:GPA.1", test: false });
  // Paid in a way that finishes later, cancelled, or another's: nothing.
  assert.deepEqual(playVerdict({ purchaseState: 2, orderId: "GPA.2" }, PRODUCT, buyers, "h"), { grant: false, state: "pending" });
  assert.deepEqual(playVerdict({ purchaseState: 1, orderId: "GPA.3" }, PRODUCT, buyers, "h"), { grant: false, state: "cancelled" });
  assert.deepEqual(playVerdict({ orderId: "GPA.4" }, PRODUCT, buyers, "h"), { grant: false, state: "cancelled" });
  assert.deepEqual(playVerdict({ purchaseState: 0, orderId: "GPA.5", obfuscatedExternalAccountId: "someone" }, PRODUCT, buyers, "h"), { grant: false, state: "not_yours" });
  // Play told no one's word: still counted (an older app, a promo code redeemed in the Play Store).
  assert.equal(playVerdict({ purchaseState: 0, orderId: "GPA.6" }, PRODUCT, buyers, "h").grant, true);
});

test("a tester's purchase is marked, one without an order is known by its token, and quantities multiply", () => {
  assert.deepEqual(playVerdict({ purchaseState: 0, purchaseType: 0 }, PRODUCT, [], "abc"), { grant: true, credits: 1500, session: "play-token:abc", test: true });
  assert.equal((playVerdict({ purchaseState: 0, orderId: "o", quantity: 3 }, PRODUCT, [], "h") as { credits: number }).credits, 4500);
  assert.equal((playVerdict({ purchaseState: 0, orderId: "o", quantity: 0 }, PRODUCT, [], "h") as { credits: number }).credits, 1500);
});

test("a voided purchase is found under the session it was counted by", async () => {
  assert.equal(await sessionOfVoided({ orderId: "GPA.1", purchaseToken: "t" }, sha256), "play:GPA.1");
  assert.equal(await sessionOfVoided({ purchaseToken: "t" }, sha256), `play-token:${await sha256("t")}`);
  assert.equal(await sessionOfVoided({}, sha256), null);
});

async function serviceAccount(): Promise<{ json: string; publicKey: CryptoKey }> {
  const pair = await crypto.subtle.generateKey(
    { name: "RSASSA-PKCS1-v1_5", modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]), hash: "SHA-256" }, true, ["sign", "verify"],
  );
  const der = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
  const b64 = btoa(String.fromCharCode(...der)).replace(/(.{64})/g, "$1\n");
  const pem = `-----BEGIN PRIVATE KEY-----\n${b64}\n-----END PRIVATE KEY-----\n`;
  return { json: JSON.stringify({ type: "service_account", client_email: "lotus@p.iam.gserviceaccount.com", private_key: pem }), publicKey: pair.publicKey };
}

const fromB64url = (s: string) => Uint8Array.from(atob(s.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((s.length + 3) % 4)), (c) => c.charCodeAt(0));

test("the service account's assertion is signed with its key, for the Android Publisher API alone", async () => {
  const { json, publicKey } = await serviceAccount();
  const sa = serviceAccountOf(json)!;
  const jwt = await serviceJwt(sa, 1_800_000_000);
  const [h, c, sig] = jwt.split(".");
  assert.deepEqual(JSON.parse(new TextDecoder().decode(fromB64url(h))), { alg: "RS256", typ: "JWT" });
  assert.deepEqual(JSON.parse(new TextDecoder().decode(fromB64url(c))), {
    iss: "lotus@p.iam.gserviceaccount.com", scope: "https://www.googleapis.com/auth/androidpublisher",
    aud: "https://oauth2.googleapis.com/token", iat: 1_800_000_000, exp: 1_800_003_600,
  });
  assert.ok(await crypto.subtle.verify("RSASSA-PKCS1-v1_5", publicKey, fromB64url(sig), new TextEncoder().encode(`${h}.${c}`)));
  assert.equal(serviceAccountOf("not json"), null);
  assert.equal(serviceAccountOf(JSON.stringify({ client_email: "x" })), null);
});

test("an access token is asked for once and kept until a minute before it ends", async () => {
  const { json } = await serviceAccount();
  const sa = { ...serviceAccountOf(json)!, client_email: "kept@p.iam.gserviceaccount.com" };
  let asked = 0;
  const google = (async (url: string, init: RequestInit) => {
    asked++;
    assert.equal(url, "https://oauth2.googleapis.com/token");
    assert.match(String(init.body), /grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=/);
    return new Response(JSON.stringify({ access_token: `a${asked}`, expires_in: 3600 }));
  }) as typeof fetch;
  assert.equal(await accessToken(sa, 1_000_000, google), "a1");
  assert.equal(await accessToken(sa, 1_000_000 + 3_000_000, google), "a1");
  assert.equal(await accessToken(sa, 1_000_000 + 3_600_000, google), "a2");
  const refused = (async () => new Response("no", { status: 401 })) as typeof fetch;
  assert.equal(await accessToken({ ...sa, client_email: "refused@p" }, 0, refused), null);
});

test("Google is asked of a token, told it is used up, and read for what was voided, page by page", async () => {
  const seen: string[] = [];
  const google = (async (url: string, init?: RequestInit) => {
    seen.push(`${init?.method ?? "GET"} ${url.replace("https://androidpublisher.googleapis.com/androidpublisher/v3/applications/org.foyue.lotus", "")}`);
    assert.equal((init?.headers as Record<string, string>).authorization, "Bearer A");
    if (url.includes("/tokens/gone")) return new Response("{}", { status: 410 });
    if (url.includes("/tokens/down")) return new Response("{}", { status: 503 });
    if (url.endsWith(":consume")) return new Response("");
    if (url.includes("voidedpurchases")) {
      return new Response(JSON.stringify(url.includes("token=p2")
        ? { voidedPurchases: [{ orderId: "GPA.2" }] }
        : { voidedPurchases: [{ orderId: "GPA.1" }], tokenPagination: { nextPageToken: "p2" } }));
    }
    return new Response(JSON.stringify({ purchaseState: 0, consumptionState: 0, orderId: "GPA.1" }));
  }) as typeof fetch;
  assert.deepEqual(await lookUp("org.foyue.lotus", "credits_1500", "t/1", "A", google), { purchase: { purchaseState: 0, consumptionState: 0, orderId: "GPA.1" } });
  assert.deepEqual(await lookUp("org.foyue.lotus", "credits_1500", "gone", "A", google), { unknown: true });
  assert.deepEqual(await lookUp("org.foyue.lotus", "credits_1500", "down", "A", google), { unreachable: true });
  assert.equal(await consume("org.foyue.lotus", "credits_1500", "t/1", "A", google), true);
  assert.deepEqual(await voidedSince("org.foyue.lotus", 5, "A", google), [{ orderId: "GPA.1" }, { orderId: "GPA.2" }]);
  assert.deepEqual(seen.slice(0, 4), [
    "GET /purchases/products/credits_1500/tokens/t%2F1",
    "GET /purchases/products/credits_1500/tokens/gone",
    "GET /purchases/products/credits_1500/tokens/down",
    "POST /purchases/products/credits_1500/tokens/t%2F1:consume",
  ]);
  assert.match(seen[4], /^GET \/purchases\/voidedpurchases\?startTime=5&type=0&maxResults=1000$/);
  assert.match(seen[5], /token=p2/);
  const down = (async () => new Response("", { status: 500 })) as typeof fetch;
  assert.equal(await voidedSince("org.foyue.lotus", 5, "A", down), null);
});
