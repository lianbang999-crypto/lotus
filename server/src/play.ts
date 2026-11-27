// Google Play's billing, for the packs of credits sold in Google Play's build of the app (docs/PLAY.md). The app tells
// this service of a payment by its token; the service asks Google itself, with the project's service account, whether
// it was paid, for what and by whom, adds the credits once (by Play's order), and tells Google it is used up. Refunds
// are read back from Google's Voided Purchases once a day. Nothing the app says is taken on its word.

import { derOf } from "./rules.ts";

const encoder = new TextEncoder();

export const ANDROID_PUBLISHER = "https://androidpublisher.googleapis.com/androidpublisher/v3";
const SCOPE = "https://www.googleapis.com/auth/androidpublisher";
const TOKEN_URI = "https://oauth2.googleapis.com/token";
const RSA = { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" } as const;

/** One pack as Google Play sells it: its product id in Play Console and the credits it adds. */
export type PlayProduct = { id: string; credits: number };

/** What a product id on Google Play may be: lower-case letters, digits, underscores and dots, from a letter or digit. */
const PRODUCT_ID = /^[a-z0-9][a-z0-9_.]{0,138}$/;

/**
 * The packs sold on Google Play, from "credits_300:300,credits_1500:1500"; anything malformed is left out, and a
 * product named twice keeps its first credits. Sorted by credits, as the shop lists them.
 */
export function playProducts(list: string | undefined): PlayProduct[] {
  const seen = new Set<string>();
  const out: PlayProduct[] = [];
  for (const part of (list ?? "").split(",")) {
    const [id, n] = part.split(":").map((s) => s.trim());
    const credits = Number(n);
    if (!id || !PRODUCT_ID.test(id) || !Number.isInteger(credits) || credits < 1 || credits > 1_000_000 || seen.has(id)) continue;
    seen.add(id);
    out.push({ id, credits });
  }
  return out.sort((a, b) => a.credits - b.credits);
}

function hex(bytes: ArrayBuffer): string {
  return [...new Uint8Array(bytes)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/**
 * The word Google Play is given for whose credits a payment buys (its obfuscated account id): an HMAC of the owner,
 * so it names no one to Google, and neither the install's id nor the account's can be read back from it.
 */
export async function buyerOf(secret: string, owner: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return hex(await crypto.subtle.sign("HMAC", key, encoder.encode(`play-buyer:${owner}`))).slice(0, 32);
}

/** The project's service account, as the JSON key Google gives for it; null where it is not one. */
export type ServiceAccount = { client_email: string; private_key: string; token_uri?: string };

export function serviceAccountOf(json: string | undefined): ServiceAccount | null {
  if (!json) return null;
  try {
    const o = JSON.parse(json) as Record<string, unknown>;
    if (typeof o.client_email !== "string" || typeof o.private_key !== "string") return null;
    return { client_email: o.client_email, private_key: o.private_key, token_uri: typeof o.token_uri === "string" ? o.token_uri : undefined };
  } catch {
    return null;
  }
}

function base64url(bytes: ArrayBuffer | Uint8Array): string {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

/** The signed assertion a service account trades for an access token: an hour, for the Android Publisher API alone. */
export async function serviceJwt(sa: ServiceAccount, nowSeconds: number): Promise<string> {
  const header = base64url(encoder.encode(JSON.stringify({ alg: "RS256", typ: "JWT" })));
  const claims = base64url(encoder.encode(JSON.stringify({
    iss: sa.client_email, scope: SCOPE, aud: sa.token_uri ?? TOKEN_URI, iat: nowSeconds, exp: nowSeconds + 3600,
  })));
  const key = await crypto.subtle.importKey("pkcs8", derOf(sa.private_key), RSA, false, ["sign"]);
  const signature = await crypto.subtle.sign(RSA, key, encoder.encode(`${header}.${claims}`));
  return `${header}.${claims}.${base64url(signature)}`;
}

type Fetch = typeof fetch;

/** One access token per isolate, used until a minute before Google says it ends. */
let kept: { email: string; token: string; until: number } | null = null;

/** An access token for the Android Publisher API, or null where Google would not give one. */
export async function accessToken(sa: ServiceAccount, now: number, get: Fetch = fetch): Promise<string | null> {
  if (kept && kept.email === sa.client_email && kept.until > now) return kept.token;
  const assertion = await serviceJwt(sa, Math.floor(now / 1000));
  const r = await get(sa.token_uri ?? TOKEN_URI, {
    method: "POST",
    headers: { "content-type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }).toString(),
    signal: AbortSignal.timeout(15_000),
  }).catch(() => null);
  const o = r && r.ok ? await r.json<{ access_token?: string; expires_in?: number }>().catch(() => null) : null;
  if (!o?.access_token) return null;
  kept = { email: sa.client_email, token: o.access_token, until: now + Math.max(60, (o.expires_in ?? 3600) - 60) * 1000 };
  return o.access_token;
}

/** What Google says of one purchase of a one-time product (purchases.products.get), the parts this service reads. */
export type ProductPurchase = {
  /** 0 purchased, 1 cancelled, 2 pending. */
  purchaseState?: number;
  /** 0 not yet consumed, 1 consumed. */
  consumptionState?: number;
  orderId?: string;
  /** 0 a test purchase (a license tester's), 1 promo, 2 rewarded; absent for an ordinary purchase. */
  purchaseType?: number;
  obfuscatedExternalAccountId?: string;
  quantity?: number;
};

/** Google's answer about one purchase token, or why there is none. */
export type Looked = { purchase: ProductPurchase } | { unknown: true } | { unreachable: true };

/** Asks Google of [token], a purchase of [product] in [pkg]. A token Google does not know is `unknown`. */
export async function lookUp(pkg: string, product: string, token: string, access: string, get: Fetch = fetch): Promise<Looked> {
  const url = `${ANDROID_PUBLISHER}/applications/${encodeURIComponent(pkg)}/purchases/products/${encodeURIComponent(product)}/tokens/${encodeURIComponent(token)}`;
  const r = await get(url, { headers: { authorization: `Bearer ${access}` }, signal: AbortSignal.timeout(15_000) }).catch(() => null);
  if (!r) return { unreachable: true };
  // 400, 404, 410: no such purchase of this product here (a made-up or another app's token). 401, 403, 5xx: ours to fix, asked again later.
  if (r.status === 400 || r.status === 404 || r.status === 410) return { unknown: true };
  if (!r.ok) return { unreachable: true };
  const purchase = await r.json<ProductPurchase>().catch(() => null);
  return purchase ? { purchase } : { unreachable: true };
}

/** Tells Google a counted purchase is used up, so the same pack can be bought again; false where it did not take. */
export async function consume(pkg: string, product: string, token: string, access: string, get: Fetch = fetch): Promise<boolean> {
  const url = `${ANDROID_PUBLISHER}/applications/${encodeURIComponent(pkg)}/purchases/products/${encodeURIComponent(product)}/tokens/${encodeURIComponent(token)}:consume`;
  const r = await get(url, { method: "POST", headers: { authorization: `Bearer ${access}` }, signal: AbortSignal.timeout(15_000) }).catch(() => null);
  return Boolean(r?.ok);
}

/** What one purchase comes to here. */
export type Verdict =
  | { grant: true; credits: number; session: string; test: boolean }
  | { grant: false; state: "pending" | "cancelled" | "not_yours" };

/**
 * Whether [p], a purchase of [product], adds credits for one of [buyers] (the words this owner and this install were
 * given to hand to Play): only paid ones, and only theirs where Play was told whose. A purchase is known by Play's
 * order, or, where it has none (some test purchases), by its token's hash [tokenHash]; that is what is counted once.
 */
export function playVerdict(p: ProductPurchase, product: PlayProduct, buyers: string[], tokenHash: string): Verdict {
  if (p.purchaseState === 2) return { grant: false, state: "pending" };
  if (p.purchaseState !== 0) return { grant: false, state: "cancelled" };
  const named = p.obfuscatedExternalAccountId;
  if (named && !buyers.includes(named)) return { grant: false, state: "not_yours" };
  const quantity = Number.isInteger(p.quantity) && (p.quantity ?? 0) > 0 ? Math.min(p.quantity!, 10) : 1;
  const session = p.orderId ? `play:${p.orderId}` : `play-token:${tokenHash}`;
  return { grant: true, credits: product.credits * quantity, session, test: p.purchaseType === 0 };
}

/** One purchase Google says was paid back or taken back (a refund, a chargeback, a cancelled order). */
export type Voided = { orderId?: string; purchaseToken?: string };

/**
 * The one-time purchases voided since [since] (Google keeps 30 days), page by page; null where Google could not be
 * asked, so a day without an answer takes nothing back and the next day's look covers it.
 */
export async function voidedSince(pkg: string, since: number, access: string, get: Fetch = fetch): Promise<Voided[] | null> {
  const out: Voided[] = [];
  let page: string | undefined;
  for (let i = 0; i < 20; i++) {
    const q = new URLSearchParams({ startTime: String(since), type: "0", maxResults: "1000" });
    if (page) q.set("token", page);
    const r = await get(`${ANDROID_PUBLISHER}/applications/${encodeURIComponent(pkg)}/purchases/voidedpurchases?${q}`, {
      headers: { authorization: `Bearer ${access}` }, signal: AbortSignal.timeout(20_000),
    }).catch(() => null);
    if (!r?.ok) return null;
    const o = await r.json<{ voidedPurchases?: Voided[]; tokenPagination?: { nextPageToken?: string } }>().catch(() => null);
    if (!o) return null;
    out.push(...(o.voidedPurchases ?? []));
    page = o.tokenPagination?.nextPageToken;
    if (!page) break;
  }
  return out;
}

/** The session a voided purchase was counted under, as [playVerdict] named it; null where it names neither. */
export async function sessionOfVoided(v: Voided, hash: (s: string) => Promise<string>): Promise<string | null> {
  if (v.orderId) return `play:${v.orderId}`;
  if (v.purchaseToken) return `play-token:${await hash(v.purchaseToken)}`;
  return null;
}
