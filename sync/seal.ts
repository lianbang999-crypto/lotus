// The sealing every device shares (docs/SYNC.md, sync/README.md): how a password becomes keys, how the data key is
// sealed, and how a row and a file are sealed and named. WebCrypto only, so this one file runs in the browser and
// under node. The app's Kotlin (org.foyue.lotus.sync.Seal) must give the same bytes; sync/vectors/seal.json holds
// both to that.

const encode = (s: string) => new TextEncoder().encode(s);
const decode = (b: Uint8Array) => new TextDecoder("utf-8", { fatal: true }).decode(b);

export function hex(bytes: Uint8Array): string {
  return [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export function unhex(s: string): Uint8Array {
  if (!/^(?:[0-9a-f]{2})*$/.test(s)) throw new Error("not hex");
  return new Uint8Array((s.match(/../g) ?? []).map((h) => parseInt(h, 16)));
}

export function b64url(bytes: Uint8Array): string {
  let s = "";
  for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function unb64url(s: string): Uint8Array {
  if (!/^[A-Za-z0-9_-]*$/.test(s)) throw new Error("not base64url");
  const t = s.replace(/-/g, "+").replace(/_/g, "/");
  const bin = atob(t + "=".repeat((4 - (t.length % 4)) % 4));
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

function concat(...parts: Uint8Array[]): Uint8Array {
  const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const p of parts) {
    out.set(p, at);
    at += p.length;
  }
  return out;
}

// Keys

export const KDF_NAME = "pbkdf2-sha256";
export const KDF_ITERATIONS = 600_000;

/** The password, NFC and UTF-8, through PBKDF2-HMAC-SHA256 with the account's salt: 32 bytes. */
export async function masterKey(password: string, saltHex: string, iterations: number): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey("raw", encode(password.normalize("NFC")), "PBKDF2", false, ["deriveBits"]);
  return new Uint8Array(await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt: unhex(saltHex), iterations }, key, 256));
}

/** HKDF-SHA256 with no salt (the same as 32 zero bytes) and [info] in UTF-8: 32 bytes. */
export async function hkdf(ikm: Uint8Array, info: string): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey("raw", ikm, "HKDF", false, ["deriveBits"]);
  return new Uint8Array(await crypto.subtle.deriveBits({ name: "HKDF", hash: "SHA-256", salt: new Uint8Array(32), info: encode(info) }, key, 256));
}

/**
 * A key as raw bytes, or already imported: a browser keeps the vault's keys as CryptoKeys it cannot export
 * (docs/SYNC.md), and they go through the same functions.
 */
export type Key = Uint8Array | CryptoKey;

function isRaw(key: Key): key is Uint8Array {
  return key instanceof Uint8Array;
}

export async function hmac(key: Key, data: Uint8Array): Promise<Uint8Array> {
  const k = isRaw(key) ? await crypto.subtle.importKey("raw", key, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]) : key;
  return new Uint8Array(await crypto.subtle.sign("HMAC", k, data));
}

/** What is sent to sign in, in place of the password: 64 hex. */
export async function loginKey(master: Uint8Array): Promise<string> {
  return hex(await hkdf(master, "lotus/login"));
}

/** What seals the data key; never leaves the device. */
export function wrapKey(master: Uint8Array): Promise<Uint8Array> {
  return hkdf(master, "lotus/wrap");
}

/** The keys made from the vault's data key, each for one thing, and the data key's name ([keyId], 22 base64url). */
export type DataKeys = { row: Uint8Array; slot: Uint8Array; file: Uint8Array; fileId: Uint8Array; keyId: string };

export async function dataKeys(dataKey: Uint8Array): Promise<DataKeys> {
  return {
    row: await hkdf(dataKey, "lotus/row"),
    slot: await hkdf(dataKey, "lotus/slot"),
    file: await hkdf(dataKey, "lotus/file"),
    fileId: await hkdf(dataKey, "lotus/file-id"),
    keyId: b64url(await hmac(dataKey, encode("lotus/key-id"))).slice(0, 22),
  };
}

// AES-256-GCM: what is sealed is nonce (12) || ciphertext || tag (16).

export async function seal(key: Key, nonce: Uint8Array, plain: Uint8Array, aad: Uint8Array): Promise<Uint8Array> {
  if (nonce.length !== 12) throw new Error("nonce");
  const k = isRaw(key) ? await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["encrypt"]) : key;
  return concat(nonce, new Uint8Array(await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, additionalData: aad }, k, plain)));
}

/** What [sealed] holds, or an error when it was not sealed with [key] for [aad] or was changed since. */
export async function open(key: Key, sealed: Uint8Array, aad: Uint8Array): Promise<Uint8Array> {
  if (sealed.length < 28) throw new Error("short");
  const k = isRaw(key) ? await crypto.subtle.importKey("raw", key, "AES-GCM", false, ["decrypt"]) : key;
  return new Uint8Array(await crypto.subtle.decrypt({ name: "AES-GCM", iv: sealed.subarray(0, 12), additionalData: aad }, k, sealed.subarray(12)));
}

export const WRAP_AAD = "lotus/wrap/v1";
export const RWRAP_AAD = "lotus/rwrap/v1";

/** The data key sealed with the password's [wrapKey] (or, with [RWRAP_AAD], the recovery code's): base64url. */
export async function wrap(key: Uint8Array, dataKey: Uint8Array, nonce: Uint8Array, aad = WRAP_AAD): Promise<string> {
  return b64url(await seal(key, nonce, dataKey, encode(aad)));
}

export async function unwrap(key: Uint8Array, wrapped: string, aad = WRAP_AAD): Promise<Uint8Array> {
  const dataKey = await open(key, unb64url(wrapped), encode(aad));
  if (dataKey.length !== 32) throw new Error("not a data key");
  return dataKey;
}

// The recovery code: 20 random bytes in Crockford's base32, 32 characters, shown in eight groups of four.

const CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";

export function recoveryCode(bytes: Uint8Array): string {
  if (bytes.length !== 20) throw new Error("20 bytes");
  let bits = 0;
  let value = 0;
  let out = "";
  for (const b of bytes) {
    value = (value << 8) | b;
    bits += 8;
    while (bits >= 5) {
      out += CROCKFORD[(value >>> (bits - 5)) & 31];
      bits -= 5;
    }
  }
  return out.match(/.{4}/g)!.join("-");
}

/** The bytes of a recovery code as typed: any case, spaces and dashes, O for 0, I and L for 1; null when it is not one. */
export function recoveryBytes(typed: string): Uint8Array | null {
  const s = typed.toUpperCase().replace(/[\s-]/g, "").replace(/O/g, "0").replace(/[IL]/g, "1");
  if (s.length !== 32) return null;
  const out = new Uint8Array(20);
  let bits = 0;
  let value = 0;
  let at = 0;
  for (const c of s) {
    const v = CROCKFORD.indexOf(c);
    if (v < 0) return null;
    value = ((value << 5) | v) & 0xffff;
    bits += 5;
    if (bits >= 8) {
      out[at++] = (value >>> (bits - 8)) & 0xff;
      bits -= 8;
    }
  }
  return out;
}

export function recoveryKey(bytes: Uint8Array): Promise<Uint8Array> {
  return hkdf(bytes, "lotus/recovery");
}

// Rows

/** Where a row lies in the vault: HMAC of its table and key, joined by U+001F, as 43 base64url. */
export async function slotOf(slotKey: Key, table: string, key: string): Promise<string> {
  return b64url(await hmac(slotKey, encode(`${table}\u001f${key}`)));
}

export const ROW_VERSION = 1;
/** How the row's bytes lie inside the seal: as they are, or through raw DEFLATE. */
export const RAW = 0;
export const DEFLATED = 1;

function rowAad(slot: string): Uint8Array {
  return encode(`lotus/row/v1|${slot}`);
}

async function pipe(bytes: Uint8Array, stream: { readable: ReadableStream; writable: WritableStream }): Promise<Uint8Array> {
  const out = new Response(new Blob([bytes]).stream().pipeThrough(stream as any)).arrayBuffer();
  return new Uint8Array(await out);
}

/**
 * A row's bytes (its JSON, UTF-8) sealed for [slot]: base64url of 0x01 || nonce || GCM(row key, [how] || bytes).
 * The slot is in what is authenticated, so the service cannot move one row's blob to another's place.
 */
export async function sealRow(rowKey: Key, slot: string, payload: Uint8Array, nonce: Uint8Array, how: number = RAW): Promise<string> {
  const body = how === DEFLATED ? await pipe(payload, new CompressionStream("deflate-raw")) : payload;
  return b64url(concat(new Uint8Array([ROW_VERSION]), await seal(rowKey, nonce, concat(new Uint8Array([how]), body), rowAad(slot))));
}

export async function openRow(rowKey: Key, slot: string, blob: string): Promise<Uint8Array> {
  const bytes = unb64url(blob);
  if (bytes[0] !== ROW_VERSION) throw new Error("row version");
  const plain = await open(rowKey, bytes.subarray(1), rowAad(slot));
  if (plain[0] === RAW) return plain.subarray(1);
  if (plain[0] === DEFLATED) return pipe(plain.subarray(1), new DecompressionStream("deflate-raw"));
  throw new Error("row encoding");
}

/** The JSON a row is sealed as, read back. */
export async function openRowJson(rowKey: Key, slot: string, blob: string): Promise<unknown> {
  return JSON.parse(decode(await openRow(rowKey, slot, blob)));
}

// Files: sealed in chunks of 2^log2 bytes (64 KiB in use), each with its own nonce, the last marked as last, so
// that a file cut short or reordered does not open (the STREAM construction).

export const FILE_VERSION = 1;
export const FILE_LOG2 = 16;

/** A file's name in the vault: HMAC of its bytes with the file-id key, 64 hex; the same photo has the same name. */
export async function fileIdOf(fileIdKey: Key, bytes: Uint8Array): Promise<string> {
  return hex(await hmac(fileIdKey, bytes));
}

function fileNonce(prefix: Uint8Array, index: number, last: boolean): Uint8Array {
  const n = new Uint8Array(12);
  n.set(prefix, 0);
  new DataView(n.buffer).setUint32(7, index);
  n[11] = last ? 1 : 0;
  return n;
}

/** 0x01 || log2 || prefix (7) || each chunk sealed (its bytes and a 16-byte tag), for the file named [id]. */
export async function sealFile(fileKey: Key, id: string, bytes: Uint8Array, prefix: Uint8Array, log2 = FILE_LOG2): Promise<Uint8Array> {
  if (prefix.length !== 7 || log2 < 4 || log2 > 24) throw new Error("file header");
  const size = 2 ** log2;
  const aad = encode(`lotus/file/v1|${id}`);
  const parts = [new Uint8Array([FILE_VERSION, log2]), prefix];
  const count = Math.max(1, Math.ceil(bytes.length / size));
  for (let i = 0; i < count; i++) {
    const sealed = await seal(fileKey, fileNonce(prefix, i, i === count - 1), bytes.subarray(i * size, (i + 1) * size), aad);
    parts.push(sealed.subarray(12));
  }
  return concat(...parts);
}

export async function openFile(fileKey: Key, id: string, sealed: Uint8Array): Promise<Uint8Array> {
  if (sealed.length < 9 + 16 || sealed[0] !== FILE_VERSION || sealed[1] < 4 || sealed[1] > 24) throw new Error("file header");
  const full = 2 ** sealed[1] + 16;
  const prefix = sealed.subarray(2, 9);
  const aad = encode(`lotus/file/v1|${id}`);
  const parts: Uint8Array[] = [];
  let at = 9;
  for (let i = 0; at < sealed.length; i++) {
    const last = sealed.length - at <= full;
    const end = last ? sealed.length : at + full;
    parts.push(await open(fileKey, concat(fileNonce(prefix, i, last), sealed.subarray(at, end)), aad));
    at = end;
  }
  return concat(...parts);
}
