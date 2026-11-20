// The reference sealing against its vectors, and what must not open.
//   node --experimental-strip-types --test sync/seal.test.ts
import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import {
  b64url, dataKeys, DEFLATED, fileIdOf, hex, loginKey, masterKey, open, openFile, openRow, recoveryBytes, recoveryCode, recoveryKey,
  RWRAP_AAD, sealFile, sealRow, slotOf, unb64url, unhex, unwrap, wrap, wrapKey,
} from "./seal.ts";

const v = JSON.parse(readFileSync(new URL("./vectors/seal.json", import.meta.url), "utf8"));
const encode = (s: string) => new TextEncoder().encode(s);
const decode = (b: Uint8Array) => new TextDecoder().decode(b);

test("a password becomes the same keys everywhere", async () => {
  const master = await masterKey(v.kdf.password, v.kdf.salt, v.kdf.iterations);
  assert.equal(hex(master), v.kdf.master);
  assert.equal(await loginKey(master), v.kdf.loginKey);
  assert.equal(hex(await wrapKey(master)), v.kdf.wrapKey);
  // The same password typed in another Unicode form is the same password.
  const decomposed = v.kdf.password.normalize("NFD");
  assert.equal(hex(await masterKey(decomposed, v.kdf.salt, v.kdf.iterations)), v.kdf.master);
});

test("the data key gives one key for each use, and its name", async () => {
  const k = await dataKeys(unhex(v.dataKey));
  assert.deepEqual({ row: hex(k.row), slot: hex(k.slot), file: hex(k.file), fileId: hex(k.fileId), keyId: k.keyId }, v.keys);
  assert.match(k.keyId, /^[A-Za-z0-9_-]{22}$/);
});

test("the data key sealed with the password's key and the recovery code's opens again, and with nothing else", async () => {
  const wk = unhex(v.kdf.wrapKey);
  assert.equal(await wrap(wk, unhex(v.dataKey), unhex(v.wrap.nonce)), v.wrap.wrapped);
  assert.equal(hex(await unwrap(wk, v.wrap.wrapped)), v.dataKey);
  const rk = await recoveryKey(unhex(v.recovery.bytes));
  assert.equal(hex(rk), v.recovery.key);
  assert.equal(await wrap(rk, unhex(v.dataKey), unhex(v.recovery.nonce), RWRAP_AAD), v.recovery.rwrap);
  assert.equal(hex(await unwrap(rk, v.recovery.rwrap, RWRAP_AAD)), v.dataKey);
  // Each sealing opens only with its own key and for its own use.
  await assert.rejects(unwrap(rk, v.wrap.wrapped));
  await assert.rejects(unwrap(wk, v.recovery.rwrap, RWRAP_AAD));
  await assert.rejects(unwrap(wk, v.recovery.rwrap));
});

test("a recovery code is 32 letters in eight fours, read back however it is typed", () => {
  assert.equal(recoveryCode(unhex(v.recovery.bytes)), v.recovery.code);
  assert.match(v.recovery.code, /^([0-9A-HJKMNP-TV-Z]{4}-){7}[0-9A-HJKMNP-TV-Z]{4}$/);
  assert.equal(hex(recoveryBytes(v.recovery.code)!), v.recovery.bytes);
  assert.equal(hex(recoveryBytes(v.recovery.typed)!), v.recovery.bytes);
  assert.equal(recoveryBytes(v.recovery.code.slice(1)), null);
  assert.equal(recoveryBytes(v.recovery.code.replace(/^./, "U")), null);
  for (let i = 0; i < 50; i++) {
    const b = crypto.getRandomValues(new Uint8Array(20));
    assert.deepEqual(recoveryBytes(recoveryCode(b)), b);
  }
});

test("a row's slot is the same everywhere and tells nothing of its table or key", async () => {
  const k = await dataKeys(unhex(v.dataKey));
  for (const s of v.slots) {
    assert.equal(await slotOf(k.slot, s.table, s.key), s.slot);
    assert.match(s.slot, /^[A-Za-z0-9_-]{43}$/);
  }
});

test("a row is sealed to the same bytes, opens to its payload, and only in its own slot", async () => {
  const k = await dataKeys(unhex(v.dataKey));
  for (const r of v.rows) {
    if (r.how !== DEFLATED) assert.equal(await sealRow(k.row, r.slot, encode(r.payload), unhex(r.nonce), r.how), r.blob);
    assert.equal(decode(await openRow(k.row, r.slot, r.blob)), r.payload);
    // Moved to another row's place by the service, or changed by one bit, it does not open.
    await assert.rejects(openRow(k.row, v.slots[0].slot === r.slot ? v.slots[1].slot : v.slots[0].slot, r.blob));
    const bent = unb64url(r.blob);
    bent[bent.length - 1] ^= 1;
    await assert.rejects(openRow(k.row, r.slot, b64url(bent)));
  }
  // A deflated row is smaller than it would be as it is.
  const long = v.rows.find((r: any) => r.how === DEFLATED);
  assert.ok(unb64url(long.blob).length < encode(long.payload).length);
});

test("a file is named by what it holds, sealed in chunks, and does not open cut short or reordered", async () => {
  const k = await dataKeys(unhex(v.dataKey));
  for (const f of v.files) {
    assert.equal(await fileIdOf(k.fileId, unhex(f.data)), f.id, f.name);
    assert.equal(hex(await sealFile(k.file, f.id, unhex(f.data), unhex(f.prefix), f.log2)), f.sealed, f.name);
    assert.equal(hex(await openFile(k.file, f.id, unhex(f.sealed))), f.data, f.name);
    await assert.rejects(openFile(k.file, "00".repeat(32), unhex(f.sealed)), f.name);
  }
  const many = unhex(v.files[0].sealed);
  const chunk = 16 + 16;
  // The last chunk dropped: the one before it was not sealed as last.
  await assert.rejects(openFile(k.file, v.files[0].id, many.subarray(0, many.length - (many.length - 9) % chunk)));
  // Two chunks swapped.
  const swapped = many.slice();
  swapped.set(many.subarray(9 + chunk, 9 + 2 * chunk), 9);
  swapped.set(many.subarray(9, 9 + chunk), 9 + chunk);
  await assert.rejects(openFile(k.file, v.files[0].id, swapped));
  // A whole file of 64 KiB chunks goes there and back.
  const big = Uint8Array.from({ length: 65536 * 2 + 5 }, (_, i) => (i * 31 + 7) & 0xff);
  const id = await fileIdOf(k.fileId, big);
  assert.deepEqual(await openFile(k.file, id, await sealFile(k.file, id, big, new Uint8Array(7))), big);
});

test("sealing checks its nonce", async () => {
  await assert.rejects(open(new Uint8Array(32), new Uint8Array(10), new Uint8Array()));
});
