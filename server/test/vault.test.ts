import { test } from "node:test";
import assert from "node:assert/strict";
import { register } from "node:module";
import { aheadOf, changeOf, fileBytesOf, FILE_BYTES, MAX_BLOB, MAX_PACK_CHANGES, newer, packOf, PULL_LIMIT, TOMBSTONE_KEEP_MS, type Pack } from "../src/vault.ts";
import { sqlStorage } from "./sqlite.ts";

register("./durable-object-loader.mjs", import.meta.url);
const { Vault } = await import("../src/vault-store.ts");

const now = Date.parse("2026-11-19T12:00:00+08:00");
const phone = "00000000000000a1";
const web = "00000000000000b2";

/** A clock as a device writes it. */
function hlc(ms: number, device = phone, counter = 0): string {
  return `${String(ms).padStart(13, "0")}-${String(counter).padStart(6, "0")}-${device}`;
}

/** A slot for a row: 43 base64url characters, as an HMAC would give. */
function slot(name: string): string {
  return Buffer.from(name.padEnd(32, ".")).toString("base64url").slice(0, 43);
}

function pack(id: string, changes: { row: string; at: number; device?: string; deleted?: boolean; blob?: string }[], schema = 12): Pack {
  return {
    id,
    schema,
    key: "key-one-aaaaaaaaaaaa",
    changes: changes.map((c) => ({ slot: slot(c.row), hlc: hlc(c.at, c.device), deleted: c.deleted ?? false, blob: c.blob ?? `sealed-${c.row}-${c.at}` })),
  };
}

function vault() {
  const { db, ctx } = sqlStorage();
  return { db, v: new Vault(ctx, {}) };
}

test("a change is a slot, a clock and a sealed blob, nothing the service could read", () => {
  const ok = { slot: slot("record:1"), hlc: hlc(now), blob: "c2VhbGVk" };
  assert.deepEqual(changeOf(ok), { ...ok, deleted: false });
  assert.equal(changeOf({ ...ok, deleted: true })?.deleted, true);
  for (const bad of [
    { ...ok, slot: "record:1" },
    { ...ok, hlc: String(now) },
    { ...ok, hlc: hlc(now, "PHONE0000000000A") },
    { ...ok, blob: "" },
    { ...ok, blob: "not base64url!" },
    { ...ok, blob: "a".repeat(MAX_BLOB + 1) },
    { ...ok, deleted: "yes" },
  ]) {
    assert.equal(changeOf(bad), null, JSON.stringify(bad).slice(0, 80));
  }
});

test("a pack names one row once, says its database and key, and has a size it can be taken in", () => {
  const good = pack("pack-0001", [{ row: "a", at: now }, { row: "b", at: now }]);
  assert.deepEqual(packOf(good), good);
  assert.equal(packOf({ ...good, changes: [good.changes[0], good.changes[0]] }), "bad_pack");
  assert.equal(packOf({ ...good, changes: [] }), "bad_pack");
  assert.equal(packOf({ ...good, schema: 0 }), "bad_pack");
  assert.equal(packOf({ ...good, key: "k" }), "bad_pack");
  assert.equal(packOf({ ...good, id: "x" }), "bad_pack");
  const many = pack("pack-many", Array.from({ length: MAX_PACK_CHANGES + 1 }, (_, i) => ({ row: `r${i}`, at: now })));
  assert.equal(packOf(many), "too_big");
});

test("the later clock wins and the device breaks a tie, the same way everywhere", () => {
  assert.ok(newer(hlc(now + 1), hlc(now)));
  assert.ok(newer(hlc(now, phone, 1), hlc(now, phone, 0)));
  assert.ok(newer(hlc(now, web), hlc(now, phone)));
  assert.ok(!newer(hlc(now), hlc(now)));
  // Fixed widths: a clock of 2001 is not later than one of 2026 because it is written with more nines.
  assert.ok(!newer(hlc(999_999_999_999), hlc(now)));
});

test("a clock a day and more ahead of the service is refused; a little ahead is not", () => {
  assert.ok(!aheadOf(pack("p-ahead-1", [{ row: "a", at: now + 3600_000 }]), now));
  assert.ok(aheadOf(pack("p-ahead-2", [{ row: "a", at: now + 2 * 86400_000 }]), now));
});

test("the files an account may keep are 5 GiB unless set", () => {
  assert.equal(fileBytesOf(undefined), FILE_BYTES);
  assert.equal(fileBytesOf("abc"), FILE_BYTES);
  assert.equal(fileBytesOf("1000"), 1000);
});

test("each row keeps its latest version only; an older one sent later is passed over and named", () => {
  const { db, v } = vault();
  try {
    assert.deepEqual(v.push(pack("pack-a001", [{ row: "a", at: now }, { row: "b", at: now }]), now), { ok: true, stale: [], schema: 12 });
    // The web changed "a" later; the phone, offline, had changed it earlier and sends that only now.
    v.push(pack("pack-b001", [{ row: "a", at: now + 5000, device: web }]), now + 6000);
    const late = v.push(pack("pack-a002", [{ row: "a", at: now + 1000 }, { row: "c", at: now + 1000 }]), now + 7000);
    assert.deepEqual(late, { ok: true, stale: [slot("a")], schema: 12 });
    const all = v.pull(0, PULL_LIMIT).changes;
    assert.deepEqual(all.map((c) => c.blob).sort(), [`sealed-a-${now + 5000}`, `sealed-b-${now}`, `sealed-c-${now + 1000}`]);
    assert.equal(v.usage().rows, 3);
  } finally {
    db.close();
  }
});

test("a pack sent again is answered as before and changes nothing, even after a later change", () => {
  const { db, v } = vault();
  try {
    const first = v.push(pack("pack-once", [{ row: "a", at: now }]), now);
    v.push(pack("pack-later", [{ row: "a", at: now + 10, device: web }]), now + 20);
    // The phone never heard the answer and sends the same pack again.
    assert.deepEqual(v.push(pack("pack-once", [{ row: "a", at: now }]), now + 30), first);
    assert.deepEqual(v.pull(0, PULL_LIMIT).changes.map((c) => c.blob), [`sealed-a-${now + 10}`]);
    // The very same change in a new pack (an app that lost its answer and packed again) is no news and not stale.
    assert.deepEqual(v.push(pack("pack-again", [{ row: "a", at: now + 10, device: web }]), now + 40), { ok: true, stale: [], schema: 12 });
  } finally {
    db.close();
  }
});

test("pulling goes on from where it was, and a row changed since comes again after", () => {
  const { db, v } = vault();
  try {
    v.push(pack("pack-0001", [{ row: "a", at: now }, { row: "b", at: now }]), now);
    const first = v.pull(0, PULL_LIMIT);
    assert.equal(first.changes.length, 2);
    assert.equal(first.more, false);
    assert.deepEqual(v.pull(first.next, PULL_LIMIT).changes, []);
    v.push(pack("pack-0002", [{ row: "a", at: now + 1, deleted: true }]), now + 1);
    const then = v.pull(first.next, PULL_LIMIT);
    assert.deepEqual(then.changes.map((c) => [c.slot, c.deleted]), [[slot("a"), true]]);
  } finally {
    db.close();
  }
});

test("a pull reaching into a pack takes all of it, so a transaction is never applied in part", () => {
  const { db, v } = vault();
  try {
    v.push(pack("pack-small", [{ row: "x", at: now }]), now);
    v.push(pack("pack-split", Array.from({ length: 5 }, (_, i) => ({ row: `s${i}`, at: now }))), now);
    v.push(pack("pack-after", [{ row: "y", at: now }]), now);
    const page = v.pull(0, 2);
    assert.deepEqual(page.changes.map((c) => c.blob), [`sealed-x-${now}`, ...Array.from({ length: 5 }, (_, i) => `sealed-s${i}-${now}`)]);
    assert.equal(page.more, true);
    assert.deepEqual(v.pull(page.next, 2).changes.map((c) => c.blob), [`sealed-y-${now}`]);
    // A row of the pack changed since lies later now; what is left of the pack is still taken whole.
    v.push(pack("pack-fix", [{ row: "s2", at: now + 1 }]), now + 1);
    const again = v.pull(0, 2);
    assert.deepEqual(again.changes.map((c) => c.blob), [`sealed-x-${now}`, ...[0, 1, 3, 4].map((i) => `sealed-s${i}-${now}`)]);
  } finally {
    db.close();
  }
});

test("a device on an older database waits for its update; a newer one moves the vault on", () => {
  const { db, v } = vault();
  try {
    v.push(pack("pack-v12", [{ row: "a", at: now }], 12), now);
    assert.equal(v.push(pack("pack-v13", [{ row: "b", at: now }], 13), now).ok, true);
    assert.deepEqual(v.push(pack("pack-v12b", [{ row: "c", at: now }], 12), now), { ok: false, reason: "update_app", schema: 13 });
    // Refused, so not kept as answered: after the update it is sent again and taken.
    assert.equal(v.push(pack("pack-v12b", [{ row: "c", at: now }], 13), now).ok, true);
    assert.equal(v.pull(0, PULL_LIMIT).schema, 13);
  } finally {
    db.close();
  }
});

test("a phone whose clock runs days ahead is told so and changes nothing", () => {
  const { db, v } = vault();
  try {
    assert.deepEqual(v.push(pack("pack-2030", [{ row: "a", at: now + 30 * 86400_000 }]), now), { ok: false, reason: "clock", schema: 0 });
    assert.equal(v.usage().rows, 0);
  } finally {
    db.close();
  }
});

test("deletions are let go of after half a year, and a device that had not seen them starts again", () => {
  const { db, v } = vault();
  try {
    v.push(pack("pack-0001", [{ row: "a", at: now }, { row: "b", at: now }]), now);
    const seen = v.pull(0, PULL_LIMIT).next;
    v.push(pack("pack-0002", [{ row: "a", at: now + 1, deleted: true }]), now + 1);
    const later = now + TOMBSTONE_KEEP_MS + 10;
    v.push(pack("pack-0003", [{ row: "c", at: later }]), later);
    assert.deepEqual(v.pull(0, PULL_LIMIT).changes.map((c) => c.blob), [`sealed-b-${now}`, `sealed-c-${later}`]);
    // The phone that last pulled before the deletion cannot learn of it any more: it starts again from the beginning.
    assert.deepEqual(v.pull(seen, PULL_LIMIT), { changes: [], next: 0, more: true, schema: 12, reset: true });
    // One that had pulled past the deletion goes on as before.
    assert.equal(v.pull(seen + 1, PULL_LIMIT).reset, false);
    assert.equal(v.usage().chars, `sealed-b-${now}`.length + `sealed-c-${later}`.length);
  } finally {
    db.close();
  }
});

test("an emptied vault sends every device that had pulled from it back to the beginning", () => {
  const { db, v } = vault();
  try {
    v.push(pack("pack-0001", [{ row: "a", at: now }]), now);
    const held = v.pull(0, PULL_LIMIT).next;
    v.clear();
    assert.deepEqual(v.usage(), { schema: 0, rows: 0, chars: 0, files: 0, fileBytes: 0 });
    assert.equal(v.pull(held, PULL_LIMIT).reset, true);
    v.push(pack("pack-new1", [{ row: "a", at: now + 5 }]), now + 5);
    const fresh = v.pull(0, PULL_LIMIT);
    assert.ok(fresh.next > held);
    assert.equal(v.pull(fresh.next, PULL_LIMIT).reset, false);
  } finally {
    db.close();
  }
});

test("files are kept once each, within what an account may keep", () => {
  const { db, v } = vault();
  try {
    assert.equal(v.mayKeepFile("f1", 600, 1000), "ok");
    v.keptFile("f1", 600, now);
    assert.equal(v.mayKeepFile("f1", 600, 1000), "there");
    assert.equal(v.mayKeepFile("f2", 500, 1000), "full");
    assert.equal(v.mayKeepFile("f2", 400, 1000), "ok");
    v.droppedFile("f1");
    assert.equal(v.mayKeepFile("f2", 500, 1000), "ok");
    assert.equal(v.usage().files, 0);
  } finally {
    db.close();
  }
});
