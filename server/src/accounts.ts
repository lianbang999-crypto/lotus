// Pure rules of accounts: who may sign up with what, how passwords and codes are kept,
// and the one email the service ever sends. No Cloudflare bindings, so they run under node.

const encoder = new TextEncoder();

function hex(bytes: ArrayBuffer | Uint8Array): string {
  return [...new Uint8Array(bytes)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

function unhex(s: string): Uint8Array {
  return new Uint8Array((s.match(/../g) ?? []).map((h) => parseInt(h, 16)));
}

/** A sign-in name: an email, or a phone number (mainland 11 digits, or + and 8–15 digits). */
export type Login = { kind: "email" | "phone"; value: string };

export function loginOf(input: unknown): Login | null {
  if (typeof input !== "string") return null;
  const s = input.trim();
  if (s.includes("@")) {
    const email = s.toLowerCase();
    return email.length <= 254 && /^[^\s@]+@[^\s@]+\.[a-z]{2,}$/.test(email) ? { kind: "email", value: email } : null;
  }
  const digits = s.replace(/[\s-]/g, "");
  if (/^1[3-9]\d{9}$/.test(digits)) return { kind: "phone", value: "+86" + digits };
  if (/^\+86(1[3-9]\d{9})$/.test(digits)) return { kind: "phone", value: digits };
  if (/^\+[1-9]\d{7,14}$/.test(digits)) return { kind: "phone", value: digits };
  return null;
}

export const MIN_PASSWORD = 8;
export const MAX_PASSWORD = 128;

/** What is wrong with a password, in the user's words, or null when it will do. */
export function passwordProblem(p: unknown): string | null {
  if (typeof p !== "string" || p.length < MIN_PASSWORD) return `密碼至少要 ${MIN_PASSWORD} 個字`;
  if (p.length > MAX_PASSWORD) return "密碼太長了";
  if (/^\d+$/.test(p) || new Set(p).size < 4) return "密碼太簡單了，請混用字母、數字或符號";
  return null;
}

/** The most rounds the Workers runtime allows for PBKDF2. */
export const PBKDF2_ROUNDS = 100_000;

async function pbkdf2(password: string, salt: Uint8Array, rounds: number): Promise<string> {
  const key = await crypto.subtle.importKey("raw", encoder.encode(password), "PBKDF2", false, ["deriveBits"]);
  return hex(await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt, iterations: rounds }, key, 256));
}

/** A password as kept: `pbkdf2$<rounds>$<salt>$<hash>`; the password itself never is. */
export async function hashPassword(password: string, rounds = PBKDF2_ROUNDS): Promise<string> {
  const salt = crypto.getRandomValues(new Uint8Array(16));
  return `pbkdf2$${rounds}$${hex(salt)}$${await pbkdf2(password, salt, rounds)}`;
}

export async function passwordMatches(password: string, kept: string): Promise<boolean> {
  const [scheme, rounds, salt, hash] = kept.split("$");
  if (scheme !== "pbkdf2" || !rounds || !salt || !hash) return false;
  return same(await pbkdf2(password, unhex(salt), Number(rounds)), hash);
}

// Login keys (docs/SYNC.md). The app turns the password into a master key on the phone, with the account's own salt,
// and sends only a key derived from it; the service hashes that as it hashed passwords. Another key derived from the
// same master wraps the vault's data key and never leaves the phone, so the service can open nothing it keeps.

/** How the app turns a password into keys: kept with the account and said back before sign-in. */
export type Kdf = { name: "pbkdf2-sha256"; iterations: number; salt: string };

export const KDF_NAME = "pbkdf2-sha256";
/** OWASP's floor for PBKDF2-HMAC-SHA256; done on the phone or in the browser, not here, so the Workers cap does not apply. */
export const KDF_MIN_ITERATIONS = 600_000;
export const KDF_MAX_ITERATIONS = 10_000_000;

export function kdfOf(input: unknown): Kdf | null {
  if (!input || typeof input !== "object") return null;
  const { name, iterations, salt } = input as Record<string, unknown>;
  if (name !== KDF_NAME) return null;
  if (typeof iterations !== "number" || !Number.isInteger(iterations) || iterations < KDF_MIN_ITERATIONS || iterations > KDF_MAX_ITERATIONS) return null;
  if (typeof salt !== "string" || !/^[0-9a-f]{32}$/.test(salt)) return null;
  return { name, iterations, salt };
}

/** A [Kdf] as kept in the account's row: `pbkdf2-sha256$<iterations>$<salt>`. */
export function kdfText(k: Kdf): string {
  return `${k.name}$${k.iterations}$${k.salt}`;
}

export function kdfFromText(s: string | null): Kdf | null {
  if (!s) return null;
  const [name, iterations, salt] = s.split("$");
  return kdfOf({ name, iterations: Number(iterations), salt });
}

/** A login key as the app sends it: 32 bytes in lowercase hex. */
export function loginKeyOf(input: unknown): string | null {
  return typeof input === "string" && /^[0-9a-f]{64}$/.test(input) ? input : null;
}

/**
 * What to say before sign-in for a name no account has: a salt that looks like any other and is the same each time,
 * so asking does not tell whether an account is there.
 */
export async function standInKdf(secret: string, login: string): Promise<Kdf> {
  const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const mac = await crypto.subtle.sign("HMAC", key, encoder.encode(`prelogin:${login}`));
  return { name: KDF_NAME, iterations: KDF_MIN_ITERATIONS, salt: hex(mac).slice(0, 32) };
}

/** Compares in time that does not depend on where they differ. */
export function same(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

/** A six-digit code for an email, evenly drawn. */
export function newEmailCode(): string {
  const n = crypto.getRandomValues(new Uint32Array(1))[0] % 1_000_000;
  return String(n).padStart(6, "0");
}

/** A session: a random token the app keeps; the service keeps only its hash. */
export function newSessionToken(): string {
  return "ls_" + hex(crypto.getRandomValues(new Uint8Array(32)));
}

export const CODE_TTL_MS = 10 * 60_000;
export const CODES_PER_DAY = 5;
export const CODE_GAP_MS = 60_000;
export const CODE_TRIES = 5;
/** Wrong passwords a day for one name from one install, and for one name from anywhere (see `Quota.mayTryPassword`). */
export const WRONG_PASSWORDS_PER_DAY = 10;
export const WRONG_PASSWORDS_ANYWHERE_PER_DAY = 50;
/** A session not used for this long runs out; one in use is renewed, at most once a [SESSION_RENEW_MS]. */
export const SESSION_TTL_MS = 180 * 86400_000;
export const SESSION_RENEW_MS = 86400_000;

export type CodePurpose = "verify" | "reset";

/** The one kind of email the service sends: a code, what it is for, and nothing else. */
export function codeEmail(code: string, purpose: CodePurpose): { subject: string; text: string; html: string } {
  const what = purpose === "reset" ? "重設蓮寶的密碼" : "驗證你在蓮寶的郵箱";
  const subject = `蓮寶驗證碼 ${code}`;
  const text = `你正在${what}。驗證碼：${code}\n10 分鐘內有效。不是你本人操作的話，不用理會這封信。\n\n蓮寶`;
  const html =
    `<div style="font-family:-apple-system,'PingFang TC','Noto Sans TC',sans-serif;max-width:420px;margin:24px auto;color:#111">` +
    `<p>你正在${what}。</p>` +
    `<p style="font-size:32px;letter-spacing:6px;font-weight:600;margin:24px 0">${code}</p>` +
    `<p style="color:#666">10 分鐘內有效。不是你本人操作的話，不用理會這封信。</p>` +
    `<p style="color:#666">蓮寶</p></div>`;
  return { subject, text, html };
}
