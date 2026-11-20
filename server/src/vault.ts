// Pure rules of the vault (docs/SYNC.md): what a device may send, and which of two versions of a row stands.
// The service never sees what a row holds. A change is a slot (an HMAC of the table and key, made with a key the
// service does not have), a clock (HLC) and a sealed blob; a deletion is a change too, so it can be passed on.
// No Cloudflare bindings, so they run under node.

/**
 * A hybrid logical clock: 13 digits of milliseconds since 1970, 6 of a counter, and the device that wrote it, in hex.
 * Fixed widths, so comparing two as strings orders them, and no two devices ever write the same one.
 */
export const HLC = /^(\d{13})-(\d{6})-([0-9a-f]{16})$/;
/** HMAC-SHA256 in base64url, unpadded. */
export const SLOT = /^[A-Za-z0-9_-]{43}$/;
export const PACK_ID = /^[A-Za-z0-9_-]{8,64}$/;
/** An encrypted file's id: an HMAC of what it holds, so the same photo is kept once. */
export const FILE_ID = /^[0-9a-f]{64}$/;
/** The data key sealed with the password's key or the recovery code's: nonce, 32 bytes and a tag, base64url. */
export const WRAP = /^[A-Za-z0-9_-]{40,400}$/;
/** What the data key is called, so a device holding another one knows: an HMAC from it, base64url. */
export const KEY_ID = /^[A-Za-z0-9_-]{16,64}$/;
const BLOB = /^[A-Za-z0-9_-]+$/;

/** One sealed row, in base64url characters: a diary page or a long answer fits many times over. */
export const MAX_BLOB = 350_000;
export const MAX_PACK_CHANGES = 500;
export const MAX_PACK_CHARS = 4_000_000;
/** A pull stops near this many characters, then finishes the pack it is in. */
export const MAX_PULL_CHARS = 4_000_000;
export const PULL_LIMIT = 500;
export const MAX_PULL_LIMIT = 1000;
/** A deletion is passed on for half a year; a device away longer starts again from the beginning. */
export const TOMBSTONE_KEEP_MS = 180 * 86400_000;
/** How long the answer to a pack is kept, so one sent again is answered the same and done once. */
export const PACK_KEEP_MS = 31 * 86400_000;
/** A clock this far ahead of the service's is wrong; its changes would win over everything else for as long. */
export const MAX_SKEW_MS = 86400_000;
/** Not a limit anyone writing should meet: a guard against a vault filled on purpose. */
export const MAX_VAULT_CHARS = 1_000_000_000;
/** One file: the largest original photo or attached file, sealed. */
export const MAX_FILE_BYTES = 64 * 1024 * 1024;
/** Files an account may keep, unless VAULT_FILE_BYTES says otherwise. */
export const FILE_BYTES = 5 * 1024 * 1024 * 1024;
export const MAX_SCHEMA = 10_000;

export type Change = { slot: string; hlc: string; deleted: boolean; blob: string };
/** What one transaction on a device changed: sent together, applied together. [key] is the data key's id. */
export type Pack = { id: string; schema: number; key: string; changes: Change[] };
export type VaultKeys = { wrap: string; rwrap: string; keyId: string };

export function changeOf(input: unknown): Change | null {
  if (!input || typeof input !== "object") return null;
  const { slot, hlc, deleted, blob } = input as Record<string, unknown>;
  if (typeof slot !== "string" || !SLOT.test(slot)) return null;
  if (typeof hlc !== "string" || !HLC.test(hlc)) return null;
  if (deleted !== undefined && typeof deleted !== "boolean") return null;
  if (typeof blob !== "string" || blob.length === 0 || blob.length > MAX_BLOB || !BLOB.test(blob)) return null;
  return { slot, hlc, deleted: deleted === true, blob };
}

/** A pack as sent, or what is wrong with it. */
export function packOf(input: unknown): Pack | "bad_pack" | "too_big" {
  if (!input || typeof input !== "object") return "bad_pack";
  const { id, schema, key, changes } = input as Record<string, unknown>;
  if (typeof id !== "string" || !PACK_ID.test(id)) return "bad_pack";
  if (typeof schema !== "number" || !Number.isInteger(schema) || schema < 1 || schema > MAX_SCHEMA) return "bad_pack";
  if (typeof key !== "string" || !KEY_ID.test(key)) return "bad_pack";
  if (!Array.isArray(changes) || changes.length === 0) return "bad_pack";
  if (changes.length > MAX_PACK_CHANGES) return "too_big";
  const out: Change[] = [];
  const slots = new Set<string>();
  let chars = 0;
  for (const c of changes) {
    const change = changeOf(c);
    // One row once in a pack: a transaction that changed it twice sends what it came to.
    if (!change || slots.has(change.slot)) return "bad_pack";
    slots.add(change.slot);
    chars += change.blob.length;
    out.push(change);
  }
  if (chars > MAX_PACK_CHARS) return "too_big";
  return { id, schema, key, changes: out };
}

export function wrapOf(input: unknown): string | null {
  return typeof input === "string" && WRAP.test(input) ? input : null;
}

/** Milliseconds since 1970 of a clock. */
export function hlcMs(hlc: string): number {
  return Number(HLC.exec(hlc)?.[1] ?? 0);
}

/** Whether [a] was written after [b]: the later clock wins, and the device breaks a tie, so every vault agrees. */
export function newer(a: string, b: string): boolean {
  return a > b;
}

/** Whether any change in [pack] says it was made later than the service's clock allows. */
export function aheadOf(pack: Pack, now: number): boolean {
  return pack.changes.some((c) => hlcMs(c.hlc) > now + MAX_SKEW_MS);
}

/** How many bytes of files an account may keep: VAULT_FILE_BYTES when it is a number, else [FILE_BYTES]. */
export function fileBytesOf(setting: string | undefined): number {
  const n = Number(setting);
  return Number.isFinite(n) && n > 0 ? n : FILE_BYTES;
}
