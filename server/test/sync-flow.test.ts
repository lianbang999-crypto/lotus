// The Worker answering as a phone and a browser would ask it: accounts on login keys and the vault, end to end.
// Quota and the vaults are the production Durable Objects over node's SQLite; R2 is a map; nothing leaves the test.
import { test } from "node:test";
import assert from "node:assert/strict";
import { register } from "node:module";
import { hashPassword } from "../src/accounts.ts";
import { newDevice, sha256 } from "../src/rules.ts";
import { sqlStorage } from "./sqlite.ts";

register("./durable-object-loader.mjs", import.meta.url);
const { default: worker, Quota, Vault } = await import("../src/index.ts");

const SECRET = "test-device-secret";
const kdf = { name: "pbkdf2-sha256", iterations: 600_000, salt: "00112233445566778899aabbccddeeff" };
const kdf2 = { ...kdf, salt: "ffeeddccbbaa99887766554433221100" };
const keyOne = "a1".repeat(32);
const keyTwo = "b2".repeat(32);
const wrap = (n: string) => `sealed-data-key-${n}`.padEnd(48, "x");
const KEY_ID = "data-key-id-0001";

function bucket() {
  const objects = new Map<string, Uint8Array>();
  return {
    objects,
    async put(key: string, body: ReadableStream) {
      const bytes = new Uint8Array(await new Response(body).arrayBuffer());
      objects.set(key, bytes);
      return { key, size: bytes.length };
    },
    async get(key: string) {
      const bytes = objects.get(key);
      return bytes ? { body: new Response(bytes).body, size: bytes.length } : null;
    },
    async delete(keys: string | string[]) {
      for (const k of [keys].flat()) objects.delete(k);
    },
    async list({ prefix, limit }: { prefix: string; limit: number }) {
      const keys = [...objects.keys()].filter((k) => k.startsWith(prefix)).sort();
      return { objects: keys.slice(0, limit).map((key) => ({ key })), truncated: keys.length > limit };
    },
  };
}

function service() {
  const dbs: { close(): void }[] = [];
  const store = (Kind: any) => {
    const { db, ctx } = sqlStorage();
    dbs.push(db);
    return new Kind(ctx, {});
  };
  const quota = store(Quota);
  const vaults = new Map<string, any>();
  const files = bucket();
  const env: any = {
    DEVICE_SECRET: SECRET,
    MODEL_KEY: "test",
    VAULT_FILE_BYTES: "1000",
    QUOTA: { idFromName: () => "quota", get: () => quota },
    VAULT: {
      idFromName: (name: string) => name,
      get: (id: string) => vaults.get(id) ?? vaults.set(id, store(Vault)).get(id),
    },
    VAULT_FILES: files,
  };
  const waiting: Promise<unknown>[] = [];
  const ctx: any = { waitUntil: (p: Promise<unknown>) => waiting.push(p) };
  async function call(path: string, init: { method?: string; body?: unknown; session?: string; install: string; headers?: Record<string, string> }) {
    const headers: Record<string, string> = { authorization: `Bearer ${init.install}`, ...init.headers };
    if (init.session) headers["x-lotus-account"] = init.session;
    let body: BodyInit | undefined;
    if (init.body instanceof Uint8Array) body = init.body;
    else if (init.body !== undefined) {
      body = JSON.stringify(init.body);
      headers["content-type"] = "application/json";
    }
    const r = await worker.fetch(new Request(`https://lotus-api.foyue.org${path}`, { method: init.method ?? (body ? "POST" : "GET"), headers, body }), env, ctx);
    await Promise.all(waiting.splice(0));
    const text = await r.text();
    let data: any = text;
    try {
      data = JSON.parse(text);
    } catch {}
    return { status: r.status, data };
  }
  return { quota, files, call, close: () => dbs.forEach((d) => d.close()) };
}

/** A clock as a device writes it. */
function hlc(ms: number, device = "00000000000000a1"): string {
  return `${String(ms).padStart(13, "0")}-000000-${device}`;
}
const slot = (name: string) => Buffer.from(name.padEnd(32, ".")).toString("base64url").slice(0, 43);

test("an account made with a login key is proven by it, says its salt before sign-in, and its password never comes", async () => {
  const s = service();
  try {
    const { token: phone } = await newDevice(SECRET);
    const made = await s.call("/v1/account/register", { install: phone, body: { login: "lotus@example.org", key: keyOne, kdf } });
    assert.equal(made.status, 200);
    assert.equal(made.data.account.keyed, true);
    // The salt the phone made is said back to any device before it signs in.
    const { token: browser } = await newDevice(SECRET);
    assert.deepEqual((await s.call("/v1/account/prelogin", { install: browser, body: { login: "Lotus@example.org" } })).data, { legacy: false, kdf });
    assert.equal((await s.call("/v1/account/login", { install: browser, body: { login: "lotus@example.org", key: keyOne } })).status, 200);
    assert.equal((await s.call("/v1/account/login", { install: browser, body: { login: "lotus@example.org", key: keyTwo } })).status, 401);
    // An older app sends the password itself: it is told to update, and the password is not tried against anything.
    const old = await s.call("/v1/account/login", { install: browser, body: { login: "lotus@example.org", password: "lotus-2026" } });
    assert.equal(old.status, 426);
    assert.equal(old.data.error.code, "update_app");
    // A name with no account gets a salt too, the same each time, so asking tells nothing.
    const none = (await s.call("/v1/account/prelogin", { install: browser, body: { login: "nobody@example.org" } })).data;
    assert.equal(none.legacy, false);
    assert.deepEqual((await s.call("/v1/account/prelogin", { install: browser, body: { login: "nobody@example.org" } })).data, none);
    assert.equal((await s.call("/v1/account/register", { install: browser, body: { login: "weak@example.org", key: "short", kdf } })).status, 400);
    assert.equal((await s.call("/v1/account/register", { install: browser, body: { login: "weak@example.org", key: keyOne, kdf: { ...kdf, iterations: 1000 } } })).status, 400);
  } finally {
    s.close();
  }
});

test("an account from before login keys moves on at its next sign-in from a newer app, and keeps its other sessions", async () => {
  const s = service();
  try {
    const { token: phone } = await newDevice(SECRET);
    const made = await s.call("/v1/account/register", { install: phone, body: { login: "13812345678", password: "lotus-2026" } });
    assert.equal(made.data.account.keyed, false);
    const { token: other } = await newDevice(SECRET);
    assert.deepEqual((await s.call("/v1/account/prelogin", { install: other, body: { login: "13812345678" } })).data, { legacy: true, kdf: null });
    // The newer app proves the password once more and gives its login key and salt with it.
    assert.equal((await s.call("/v1/account/login", { install: other, body: { login: "13812345678", password: "wrong-pass", key: keyOne, kdf } })).status, 401);
    const moved = await s.call("/v1/account/login", { install: other, body: { login: "13812345678", password: "lotus-2026", key: keyOne, kdf } });
    assert.equal(moved.status, 200);
    assert.equal(moved.data.account.keyed, true);
    assert.equal((await s.call("/v1/account/me", { install: phone, session: made.data.session, method: "POST", body: {} })).status, 200);
    assert.deepEqual((await s.call("/v1/account/prelogin", { install: other, body: { login: "13812345678" } })).data, { legacy: false, kdf });
    // From here on the password itself opens nothing.
    assert.equal((await s.call("/v1/account/login", { install: other, body: { login: "13812345678", password: "lotus-2026" } })).status, 426);
    assert.equal((await s.call("/v1/account/login", { install: other, body: { login: "13812345678", key: keyOne } })).status, 200);
  } finally {
    s.close();
  }
});

async function keyedAccount(s: ReturnType<typeof service>) {
  const { token: install } = await newDevice(SECRET);
  const made = await s.call("/v1/account/register", { install, body: { login: "vault@example.org", key: keyOne, kdf } });
  return { install, session: made.data.session as string };
}

test("a vault is made once; a second device that made a key of its own at the same moment is given the first", async () => {
  const s = service();
  try {
    const { install, session } = await keyedAccount(s);
    const empty = await s.call("/v1/vault", { install, session });
    assert.equal(empty.data.keys, null);
    assert.equal(empty.data.keyed, true);
    assert.equal((await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("a"), keyId: KEY_ID } })).status, 409);
    const made = await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("a"), rwrap: wrap("r"), keyId: KEY_ID } });
    assert.deepEqual(made.data, { ok: true, made: true });
    const second = await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("b"), rwrap: wrap("s"), keyId: "another-key-id-002" } });
    assert.equal(second.status, 409);
    assert.equal(second.data.error.code, "taken");
    assert.deepEqual(second.data.keys, { wrap: wrap("a"), rwrap: wrap("r"), keyId: KEY_ID, wrapKdf: kdf, current: true });
    // Sealing the same key again names what it replaces; a stale one, or another key, is refused.
    assert.equal((await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("c"), keyId: KEY_ID, replaces: wrap("x") } })).data.error.code, "changed");
    assert.equal((await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("c"), keyId: "another-key-id-002", replaces: wrap("a") } })).data.error.code, "changed");
    assert.deepEqual((await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("c"), keyId: KEY_ID, replaces: wrap("a") } })).data, { ok: true, made: false });
    assert.equal((await s.call("/v1/vault", { install, session })).data.keys.rwrap, wrap("r"));
  } finally {
    s.close();
  }
});

test("an account whose password still reaches the service cannot keep a vault", async () => {
  const s = service();
  try {
    const { token: install } = await newDevice(SECRET);
    const made = await s.call("/v1/account/register", { install, body: { login: "old@example.org", password: "lotus-2026" } });
    const r = await s.call("/v1/vault/keys", { install, session: made.data.session, body: { wrap: wrap("a"), rwrap: wrap("r"), keyId: KEY_ID } });
    assert.equal(r.status, 409);
    assert.equal(r.data.error.code, "update_login");
    assert.equal((await s.call("/v1/vault", { install })).status, 401);
  } finally {
    s.close();
  }
});

test("what one device pushes another pulls, under the vault's key only", async () => {
  const s = service();
  try {
    const { install, session } = await keyedAccount(s);
    const at = Date.now();
    const pack = { id: "pack-0001", schema: 12, key: KEY_ID, changes: [{ slot: slot("record:1"), hlc: hlc(at), blob: "c2VhbGVk" }] };
    assert.equal((await s.call("/v1/vault/push", { install, session, body: pack })).data.error.code, "no_keys");
    await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("a"), rwrap: wrap("r"), keyId: KEY_ID } });
    assert.deepEqual((await s.call("/v1/vault/push", { install, session, body: pack })).data, { ok: true, stale: [], schema: 12 });
    assert.equal((await s.call("/v1/vault/push", { install, session, body: { ...pack, id: "pack-0002", key: "an-old-key-id-0001" } })).data.error.code, "key_changed");
    assert.equal((await s.call("/v1/vault/push", { install, session, body: { ...pack, id: "x" } })).status, 400);

    const { token: browser } = await newDevice(SECRET);
    const signed = await s.call("/v1/account/login", { install: browser, body: { login: "vault@example.org", key: keyOne } });
    const pulled = await s.call(`/v1/vault/pull?after=0&key=${KEY_ID}`, { install: browser, session: signed.data.session });
    assert.equal(pulled.status, 200);
    assert.deepEqual(pulled.data.changes.map((c: any) => [c.slot, c.blob, c.deleted]), [[slot("record:1"), "c2VhbGVk", false]]);
    assert.equal((await s.call("/v1/vault/pull?after=0&key=nope-nope-nope-nope", { install: browser, session: signed.data.session })).data.error.code, "key_changed");
    const vault = await s.call("/v1/vault", { install: browser, session: signed.data.session });
    assert.equal(vault.data.usage.rows, 1);
    assert.equal(vault.data.schema, 12);
    // The project's numbers see that a vault is there and how much it holds, never whose or what.
    const stats = await s.quota.stats("2026-01-01", 0, "2026-01-01");
    assert.equal(stats.vaults, 1);
    assert.equal(stats.vaultChars, "c2VhbGVk".length);
  } finally {
    s.close();
  }
});

test("a new password comes with the data key sealed again; one set by email leaves it to the recovery code", async () => {
  const s = service();
  try {
    const { install, session } = await keyedAccount(s);
    await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("a"), rwrap: wrap("r"), keyId: KEY_ID } });
    // Without the data key sealed with the new password, the change would leave the vault sealed with nothing.
    const bare = await s.call("/v1/account/password/change", { install, session, body: { oldKey: keyOne, key: keyTwo, kdf: kdf2 } });
    assert.equal(bare.data.error.code, "needs_wrap");
    assert.equal((await s.call("/v1/account/password/change", { install, session, body: { oldKey: keyTwo, key: keyTwo, kdf: kdf2, wrap: wrap("b") } })).status, 401);
    const changed = await s.call("/v1/account/password/change", { install, session, body: { oldKey: keyOne, key: keyTwo, kdf: kdf2, wrap: wrap("b") } });
    assert.equal(changed.status, 200);
    const after = (await s.call("/v1/vault", { install, session: changed.data.session })).data;
    assert.deepEqual(after.keys, { wrap: wrap("b"), rwrap: wrap("r"), keyId: KEY_ID, wrapKdf: kdf2, current: true });
    // The old session ended with the old password.
    assert.equal((await s.call("/v1/vault", { install, session })).status, 401);

    // Forgotten: the email's code sets a new one, on a phone without the data key.
    const code = "246810";
    await s.quota.keepCode("vault@example.org", "reset", await sha256(`vault@example.org:reset:${code}`), Date.now());
    const old = await s.call("/v1/account/password/reset", { install, body: { email: "vault@example.org", code, password: "lotus-2027" } });
    assert.equal(old.status, 426);
    const reset = await s.call("/v1/account/password/reset", { install, body: { email: "vault@example.org", code, key: keyOne, kdf } });
    assert.equal(reset.status, 200);
    const stale = (await s.call("/v1/vault", { install, session: reset.data.session })).data;
    assert.equal(stale.keys.current, false);
    assert.deepEqual(stale.keys.wrapKdf, kdf2);
    // The recovery code opened it on the phone, which seals it with the new password, naming what it replaces.
    const resealed = await s.call("/v1/vault/keys", { install, session: reset.data.session, body: { wrap: wrap("c"), keyId: KEY_ID, replaces: wrap("b") } });
    assert.deepEqual(resealed.data, { ok: true, made: false });
    assert.equal((await s.call("/v1/vault", { install, session: reset.data.session })).data.keys.current, true);
  } finally {
    s.close();
  }
});

test("files go up sealed under the vault's key, once each, within the account's room, and the vault empties whole", async () => {
  const s = service();
  try {
    const { install, session } = await keyedAccount(s);
    await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("a"), rwrap: wrap("r"), keyId: KEY_ID } });
    const id = "ab".repeat(32);
    const bytes = new Uint8Array(600).fill(7);
    const put = (fileId: string, body: Uint8Array, key = KEY_ID) =>
      s.call(`/v1/vault/file/${fileId}`, { install, session, method: "PUT", body, headers: { "content-length": String(body.length), "x-lotus-key": key } });
    assert.equal((await put(id, bytes, "an-old-key-id-0001")).data.error.code, "key_changed");
    assert.deepEqual((await put(id, bytes)).data, { ok: true, there: false });
    assert.deepEqual((await put(id, bytes)).data, { ok: true, there: true });
    assert.equal((await put("cd".repeat(32), new Uint8Array(500))).data.error.code, "full");
    const got = await s.call(`/v1/vault/file/${id}`, { install, session });
    assert.equal(got.status, 200);
    assert.equal((await s.call(`/v1/vault/file/${"ef".repeat(32)}`, { install, session })).status, 404);
    assert.equal((await s.call("/v1/vault", { install, session })).data.usage.fileBytes, 600);

    await s.call("/v1/vault/push", { install, session, body: { id: "pack-0001", schema: 12, key: KEY_ID, changes: [{ slot: slot("a"), hlc: hlc(Date.now()), blob: "c2VhbGVk" }] } });
    const gone = await s.call("/v1/vault", { install, session, method: "DELETE" });
    assert.deepEqual(gone.data, { done: true });
    assert.equal(s.files.objects.size, 0);
    const after = (await s.call("/v1/vault", { install, session })).data;
    assert.equal(after.keys, null);
    assert.deepEqual(after.usage, { rows: 0, chars: 0, files: 0, fileBytes: 0 });
    // Begun again with a new key, from this phone.
    assert.deepEqual((await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("n"), rwrap: wrap("m"), keyId: "a-new-key-id-0002" } })).data, { ok: true, made: true });
  } finally {
    s.close();
  }
});

test("an account kept before the kdf column is read as one made with a password", async () => {
  // The users table as an earlier deployment made it: the constructor adds the column without touching the rows.
  const { db, ctx } = sqlStorage();
  try {
    db.exec("CREATE TABLE users (id TEXT PRIMARY KEY, email TEXT UNIQUE, phone TEXT UNIQUE, emailVerified INTEGER NOT NULL DEFAULT 0, pass TEXT NOT NULL, createdAt INTEGER NOT NULL)");
    db.prepare("INSERT INTO users (id, email, emailVerified, pass, createdAt) VALUES ('u1', 'old@example.org', 1, ?, 1)").run(await hashPassword("lotus-2026", 1000));
    const quota = new Quota(ctx, {});
    assert.equal(quota.userBy("email", "old@example.org")?.kdf, null);
    new Quota(ctx, {});
    assert.equal(db.prepare("SELECT COUNT(*) AS n FROM pragma_table_info('users') WHERE name = 'kdf'").get()?.n, 1);
  } finally {
    db.close();
  }
});

test("an account is deleted at its own word, with its vault, sessions and credits, and its name is free again", async () => {
  const s = service();
  try {
    const { install, session } = await keyedAccount(s);
    await s.call("/v1/vault/keys", { install, session, body: { wrap: wrap("a"), rwrap: wrap("r"), keyId: KEY_ID } });
    const id = "ab".repeat(32);
    const bytes = new Uint8Array(100).fill(7);
    await s.call(`/v1/vault/file/${id}`, { install, session, method: "PUT", body: bytes, headers: { "content-length": "100", "x-lotus-key": KEY_ID } });
    const { token: other } = await newDevice(SECRET);
    const second = (await s.call("/v1/account/login", { install: other, body: { login: "vault@example.org", key: keyOne } })).data.session;
    const user = s.quota.userBy("email", "vault@example.org")!.id;
    // Not without the session, and not with another password.
    assert.equal((await s.call("/v1/account/delete", { install, body: { key: keyOne } })).status, 401);
    assert.equal((await s.call("/v1/account/delete", { install, session, body: { key: keyTwo } })).data.error.code, "wrong_password");
    assert.equal((await s.call("/v1/account/delete", { install, session, body: { password: "lotus-2026" } })).status, 426);
    assert.deepEqual((await s.call("/v1/account/delete", { install, session, body: { key: keyOne } })).data, { done: true });
    assert.equal(s.files.objects.size, 0);
    assert.equal(s.quota.userBy("email", "vault@example.org"), null);
    assert.equal(s.quota.vaultKeys(user), null);
    assert.equal(s.quota.ctx.storage.sql.exec("SELECT COUNT(*) AS n FROM links WHERE user = ?", user).toArray()[0].n, 0);
    for (const t of [session, second]) {
      assert.equal((await s.call("/v1/account/me", { install, session: t, method: "POST", body: {} })).status, 401);
    }
    // The name can be taken again, from the same phone, and the new account links to it.
    const again = await s.call("/v1/account/register", { install, body: { login: "vault@example.org", key: keyTwo, kdf: kdf2 } });
    assert.equal(again.status, 200);
    assert.equal((await s.call("/v1/vault", { install, session: again.data.session })).data.keys, null);
  } finally {
    s.close();
  }
});

test("a stranger's wrong passwords do not lock the owner's phone, and a password set by email clears them", async () => {
  const s = service();
  try {
    const { install: owner } = await keyedAccount(s);
    const tries = async (install: string, n: number) => {
      for (let i = 0; i < n; i++) await s.call("/v1/account/login", { install, body: { login: "vault@example.org", key: keyTwo } });
    };
    const { token: stranger } = await newDevice(SECRET);
    await tries(stranger, 10);
    assert.equal((await s.call("/v1/account/login", { install: stranger, body: { login: "vault@example.org", key: keyOne } })).data.error.code, "too_many_tries");
    // Many strangers: the name is held from anywhere new, but not on the phone it signed in on.
    for (let i = 0; i < 4; i++) await tries((await newDevice(SECRET)).token, 10);
    const { token: newPhone } = await newDevice(SECRET);
    assert.equal((await s.call("/v1/account/login", { install: newPhone, body: { login: "vault@example.org", key: keyOne } })).status, 429);
    assert.equal((await s.call("/v1/account/login", { install: owner, body: { login: "vault@example.org", key: keyOne } })).status, 200);
    const user = s.quota.userBy("email", "vault@example.org")!.id;
    s.quota.clearTries(["vault@example.org"]);
    assert.ok(s.quota.mayTryPassword("vault@example.org", "anywhere", new Date().toISOString().slice(0, 10), user));
    assert.equal((await s.call("/v1/account/login", { install: newPhone, body: { login: "vault@example.org", key: keyOne } })).status, 200);
  } finally {
    s.close();
  }
});

test("a session in use is renewed, at most once a day; one left unused runs out", async () => {
  const s = service();
  try {
    const now = Date.now();
    const day = 86400_000;
    s.quota.startSession("u1", "h1", now);
    s.quota.startSession("u1", "h2", now);
    const expiry = (h: string) => s.quota.ctx.storage.sql.exec("SELECT expiresAt FROM sessions WHERE hash = ?", h).toArray()[0].expiresAt;
    const first = expiry("h1");
    assert.equal(s.quota.sessionUser("h1", now + day / 2), "u1");
    assert.equal(expiry("h1"), first);
    assert.equal(s.quota.sessionUser("h1", now + 100 * day), "u1");
    assert.equal(expiry("h1"), now + 100 * day + 180 * day);
    assert.equal(s.quota.sessionUser("h2", now + 181 * day), null);
    assert.equal(s.quota.sessionUser("h1", now + 181 * day), "u1");
  } finally {
    s.close();
  }
});

test("a suspended account's reason is given on its own, so the app says the rest in the user's own language", async () => {
  const s = service();
  try {
    const { token: phone } = await newDevice(SECRET);
    assert.equal((await s.call("/v1/account/register", { install: phone, body: { login: "lotus@example.org", key: keyOne, kdf } })).status, 200);
    const user = s.quota.userBy("email", "lotus@example.org").id;
    s.quota.disable(user, true, "刷兌換碼");
    const no = await s.call("/v1/account/login", { install: phone, body: { login: "lotus@example.org", key: keyOne } });
    assert.equal(no.status, 403);
    assert.equal(no.data.error.code, "disabled");
    // The app writes the line itself; only this reason, written by hand for this one account, is the service's.
    assert.equal(no.data.error.reason, "刷兌換碼");
    assert.match(no.data.error.message, /已停用/);
  } finally {
    s.close();
  }
});
