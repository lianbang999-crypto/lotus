// The web's account and vault against the service's own code, run in this process as the server's tests run it
// (its Durable Objects over node's SQLite, R2 a map): two browsers of one account, as a person's laptop and another
// computer would be. Nothing leaves the test.
//
//   node --experimental-strip-types --experimental-sqlite --test web/test/sync.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { register } from "node:module";
import { Memory } from "../src/keep.ts";
import { deletionOf, doneRow, newRecord, recordRow, type Change } from "../src/rows.ts";
import { Refused, Service, type Json, type Session } from "../src/service.ts";
import { Stop, Vault, passwordProblem } from "../src/vault.ts";
import { Journal } from "../src/journal.ts";
import { photosOf } from "../src/diary.ts";
import { sha256 } from "../../server/src/rules.ts";
import { sqlStorage } from "../../server/test/sqlite.ts";

register("../../server/test/durable-object-loader.mjs", import.meta.url);
const { default: worker, Quota, Vault: VaultStore } = await import("../../server/src/index.ts");

function theService() {
  const dbs: { close(): void }[] = [];
  const store = (Kind: any) => {
    const { db, ctx } = sqlStorage();
    dbs.push(db);
    return new Kind(ctx, {});
  };
  const quota = store(Quota);
  const vaults = new Map<string, any>();
  const objects = new Map<string, Uint8Array>();
  const env: any = {
    DEVICE_SECRET: "test-device-secret",
    MODEL_KEY: "test",
    INSTALLS_PER_IP: "100",
    QUOTA: { idFromName: () => "quota", get: () => quota },
    VAULT: { idFromName: (n: string) => n, get: (id: string) => vaults.get(id) ?? vaults.set(id, store(VaultStore)).get(id) },
    VAULT_FILES: {
      async put(key: string, body: ReadableStream) { const b = new Uint8Array(await new Response(body).arrayBuffer()); objects.set(key, b); return { key, size: b.length }; },
      async get(key: string) { const b = objects.get(key); return b ? { body: new Response(b).body, size: b.length } : null; },
      async delete(keys: string | string[]) { for (const k of [keys].flat()) objects.delete(k); },
      async list({ prefix, limit }: { prefix: string; limit: number }) {
        const keys = [...objects.keys()].filter((k) => k.startsWith(prefix)).sort();
        return { objects: keys.slice(0, limit).map((key) => ({ key })), truncated: keys.length > limit };
      },
    },
  };
  const waiting: Promise<unknown>[] = [];
  const ctx: any = { waitUntil: (p: Promise<unknown>) => waiting.push(p) };

  /** The web's client, answered by the Worker itself. */
  class InProcess extends Service {
    constructor() {
      super("https://lotus-api.foyue.org/v1");
    }

    override async call(method: string, path: string, session: Session | null, body?: unknown): Promise<Json> {
      const headers: Record<string, string> = {};
      if (body !== undefined) headers["content-type"] = "application/json";
      if (session) headers.authorization = `Bearer ${session.install}`;
      if (session?.account) headers["x-lotus-account"] = session.account;
      const r = await worker.fetch(new Request(this.base + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) }), env, ctx);
      await Promise.all(waiting.splice(0));
      const o = (await r.json().catch(() => ({}))) as Json;
      if (!r.ok) throw new Refused(r.status, String(o.error?.code ?? r.status), String(o.error?.message ?? ""), o);
      return o;
    }

    override async raw(method: string, path: string, session: Session | null, body?: Uint8Array, extra: Record<string, string> = {}): Promise<Response> {
      const headers: Record<string, string> = { ...extra };
      if (body !== undefined) headers["content-length"] = String(body.length);
      if (session) headers.authorization = `Bearer ${session.install}`;
      if (session?.account) headers["x-lotus-account"] = session.account;
      const r = await worker.fetch(new Request(this.base + path, { method, headers, body, duplex: "half" } as RequestInit), env, ctx);
      await Promise.all(waiting.splice(0));
      if (!r.ok) {
        const o = (await r.json().catch(() => ({}))) as Json;
        throw new Refused(r.status, String(o.error?.code ?? r.status), String(o.error?.message ?? ""), o);
      }
      return r;
    }
  }
  return { quota, objects, browser: () => new Vault(new InProcess(), new Memory()), close: () => dbs.forEach((d) => d.close()) };
}

const login = "lotus@example.org";
const password = "lotus-web-2026";
const pause = () => new Promise((r) => setTimeout(r, 5));

async function stopOf(run: () => Promise<unknown>): Promise<Stop> {
  try {
    await run();
  } catch (e) {
    if (e instanceof Stop) return e;
    throw e;
  }
  throw new Error("went through without stopping");
}

/** A browser that signed up here and turned sync on, the recovery code kept. */
async function firstBrowser(s: ReturnType<typeof theService>): Promise<{ vault: Vault; code: string }> {
  const vault = s.browser();
  const stop = await stopOf(() => vault.register(login, password));
  assert.equal(stop.why, "start");
  const code = vault.beginSync();
  assert.match(code, /^([0-9A-Z]{4}-){7}[0-9A-Z]{4}$/);
  await vault.keepCode();
  return { vault, code };
}

const records = async (v: Vault) => new Journal(await v.open()).records;

test("a password is held to the service's rule here, before anything is sent", () => {
  assert.match(passwordProblem("short")!, /至少/);
  assert.match(passwordProblem("12345678")!, /簡單/);
  assert.equal(passwordProblem(password), null);
});

test("signed up on the web, sync turned on there, and a second browser opens the same journal", async () => {
  const s = theService();
  try {
    const { vault: a } = await firstBrowser(s);
    const todo = newRecord("todo", "2026-11-20", Date.now(), { title: "買香" });
    await a.write([{ table: "record", key: String(todo.id), row: todo }]);
    assert.equal(await a.waiting(), 1);
    // Kept here first: it reads as written before anything is sent.
    assert.equal((await records(a)).get(String(todo.id))?.title, "買香");
    await a.sync();
    assert.equal(await a.waiting(), 0);

    const b = s.browser();
    await b.signIn(login, password);
    await b.sync();
    assert.equal((await records(b)).get(String(todo.id))?.title, "買香");
    // A wrong password opens nothing.
    await assert.rejects(s.browser().signIn(login, "not-the-password"), (e: any) => e instanceof Refused && e.status === 401);
  } finally {
    s.close();
  }
});

test("the later change stands, not the later sync; a deletion takes its ticks with it", async () => {
  const s = theService();
  try {
    const { vault: a } = await firstBrowser(s);
    const b = s.browser();
    await b.signIn(login, password);
    const id = crypto.randomUUID();
    const row = (title: string) => recordRow({ id, type: "todo", title, date: "2026-11-20", createdAt: 1, updatedAt: Date.now() });
    await a.write([{ table: "record", key: id, row: row("一") }]);
    await a.sync();
    await b.sync();

    // B changes it first, A after; B sends first. A's, the later change, stands on both.
    await b.write([{ table: "record", key: id, row: row("B 寫的") }]);
    await pause();
    await a.write([{ table: "record", key: id, row: row("A 後寫的") }]);
    await b.sync();
    await a.sync();
    await b.sync();
    assert.equal((await records(a)).get(id)?.title, "A 後寫的");
    assert.equal((await records(b)).get(id)?.title, "A 後寫的");

    // A ticks it, then B, later, deletes it: the deletion goes with its tick everywhere, and A's earlier edit, sent
    // after, does not bring it back.
    await a.write([{ table: "record_done", key: `${id}\u001f2026-11-20`, row: doneRow(id, "2026-11-20", Date.now()) }]);
    await a.sync();
    await b.sync();
    await a.write([{ table: "record", key: id, row: row("A 改了沒送") }]);
    await pause();
    const all: Change[] = deletionOf(id, (await b.open()).map((o) => ({ table: o.table, key: o.key })));
    assert.deepEqual(all.map((c) => c.table).sort(), ["record", "record_done"]);
    await b.write(all);
    await b.sync();
    await a.sync();
    const left = (await a.open()).filter((o) => o.row !== null && (o.key === id || o.key.startsWith(id)));
    assert.deepEqual(left, []);
    assert.equal(await a.waiting(), 0);
  } finally {
    s.close();
  }
});

test("a password changed on the web seals the vault again; one reset by email waits for the recovery code", async () => {
  const s = theService();
  try {
    const { vault: a, code } = await firstBrowser(s);
    const id = crypto.randomUUID();
    await a.write([{ table: "record", key: id, row: recordRow({ id, type: "diary", body: "今天", date: "2026-11-20", createdAt: 1, updatedAt: 1, aiReadable: 0 }) }]);
    await a.sync();

    await a.changePassword(password, "lotus-web-2027");
    await a.sync();
    const b = s.browser();
    await b.signIn(login, "lotus-web-2027");
    await b.sync();
    assert.equal((await records(b)).get(id)?.body, "今天");

    // Reset by email from a third browser, which has no data key: the vault stays sealed under the old password.
    const mailed = "123456";
    await s.quota.keepCode(login, "reset", await sha256(`${login}:reset:${mailed}`), Date.now());
    const c = s.browser();
    const stop = await stopOf(() => c.resetPassword(login, mailed, "lotus-web-2028"));
    assert.equal(stop.why, "recovery");
    await assert.rejects(c.openWithRecovery("0000-0000-0000-0000-0000-0000-0000-0000"), (e: any) => e instanceof Refused && e.code === "wrong_code");
    await c.openWithRecovery(code.toLowerCase());
    await c.sync();
    assert.equal((await records(c)).get(id)?.body, "今天");
    // And sealed again with the new password: a fourth browser opens it with that alone.
    const d = s.browser();
    await d.signIn(login, "lotus-web-2028");
    await d.sync();
    assert.equal((await records(d)).get(id)?.body, "今天");
  } finally {
    s.close();
  }
});

test("a new recovery code replaces the old; the vault erased and the account deleted leave nothing to open", async () => {
  const s = theService();
  try {
    const { vault: a, code: first } = await firstBrowser(s);
    const second = await a.newRecoveryCode(password);
    assert.notEqual(second, first);
    await a.keepCode();
    await a.sync();

    // The old code opens nothing now, the new one does.
    const mailed = "654321";
    await s.quota.keepCode(login, "reset", await sha256(`${login}:reset:${mailed}`), Date.now());
    const b = s.browser();
    await stopOf(() => b.resetPassword(login, mailed, "lotus-web-2029"));
    await assert.rejects(b.openWithRecovery(first), (e: any) => e instanceof Refused && e.code === "wrong_code");
    await b.openWithRecovery(second);

    await b.eraseVault();
    const c = s.browser();
    assert.equal((await stopOf(() => c.signIn(login, "lotus-web-2029"))).why, "start");
    await c.giveUp();

    const d = s.browser();
    await stopOf(() => d.signIn(login, "lotus-web-2029"));
    d.beginSync();
    await d.keepCode();
    await d.deleteAccount("lotus-web-2029");
    await assert.rejects(s.browser().signIn(login, "lotus-web-2029"), (e: any) => e instanceof Refused && e.status === 401);
  } finally {
    s.close();
  }
});

test("an install token the service no longer knows is replaced, and signing up goes on", async () => {
  const s = theService();
  try {
    const keep = new Memory();
    await keep.setInstall("a-token-from-a-service-with-another-secret");
    const vault = new Vault((s.browser() as any).service, keep);
    assert.equal((await stopOf(() => vault.register(login, password))).why, "start");
    assert.notEqual(await keep.install(), "a-token-from-a-service-with-another-secret");
  } finally {
    s.close();
  }
});

test("two browsers turning sync on at once end with one key, the second taking the first's", async () => {
  const s = theService();
  try {
    const a = s.browser();
    await stopOf(() => a.register(login, password));
    const b = s.browser();
    await stopOf(() => b.signIn(login, password));
    a.beginSync();
    b.beginSync();
    await a.keepCode();
    await b.keepCode();
    const id = crypto.randomUUID();
    await b.write([{ table: "record", key: id, row: recordRow({ id, type: "todo", title: "一起", date: "2026-11-20", createdAt: 1, updatedAt: 1 }) }]);
    await b.sync();
    await a.sync();
    assert.equal((await records(a)).get(id)?.title, "一起");
  } finally {
    s.close();
  }
});

test("a photo is sealed into the vault before its row, and another browser opens it byte for byte", async () => {
  const s = theService();
  try {
    const { vault: a } = await firstBrowser(s);
    const bytes = new Uint8Array(200_000);
    for (let i = 0; i < bytes.length; i += 65_536) crypto.getRandomValues(bytes.subarray(i, i + 65_536));
    const put = await a.putFile(bytes);
    // Named by what it holds: the same photo again is the same file, not sent twice.
    assert.deepEqual(await a.putFile(bytes), put);
    assert.equal(s.objects.size, 1);
    const sealed = [...s.objects.values()][0];
    assert.notDeepEqual(sealed.subarray(0, 64), bytes.subarray(0, 64));
    const id = crypto.randomUUID();
    await a.write([
      { table: "record", key: id, row: recordRow({ id, type: "diary", body: "山上", date: "2026-11-20", createdAt: 1, updatedAt: 1, aiReadable: 0 }) },
      { table: "file", key: `photo/${id}/1763600000000-0a1b2c3d.jpg`, row: { id: put.id, size: put.size } },
    ]);
    await a.sync();

    const b = s.browser();
    await b.signIn(login, password);
    await b.sync();
    const [photo] = photosOf(new Journal(await b.open()), id);
    assert.equal(photo.file, put.id);
    const got = new Uint8Array(await (await b.file(photo.file, "image/jpeg")).arrayBuffer());
    assert.deepEqual(got, bytes);
    // A file not in the vault opens nothing.
    await assert.rejects(b.file("0".repeat(64), "image/jpeg"), (e: any) => e instanceof Refused && e.status === 404);
  } finally {
    s.close();
  }
});
