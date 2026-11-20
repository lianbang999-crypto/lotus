// A second device for checking sync end to end (docs/SYNC.md): it signs in by login key, opens the account's vault
// with the password, reads every row and puts one, with the same sealing the web version will use (seal.ts). It talks
// to whatever service LOTUS_SERVICE names, so it is pointed at one run on this machine (`wrangler dev`), never at
// another person's account. The password comes from the environment and is never written anywhere.
//
//   LOTUS_SERVICE=http://127.0.0.1:8787/v1 LOTUS_LOGIN=… LOTUS_PASSWORD=… \
//     node --experimental-strip-types sync/device.ts rows
//   … sync/device.ts put record <id> '{"title": "…", …}'     (the whole row, as the phone holds it)
//   … sync/device.ts delete record <id>

import * as seal from "./seal.ts";

const service = (process.env.LOTUS_SERVICE ?? "").replace(/\/$/, "");
const login = process.env.LOTUS_LOGIN ?? "";
const password = process.env.LOTUS_PASSWORD ?? "";
/** This device's id in its clocks: one no phone is given (a phone's are random). */
const device = process.env.LOTUS_DEVICE ?? "00000000000000e1";

type Json = Record<string, any>;

async function call(method: string, path: string, body: unknown, headers: Record<string, string>): Promise<Json> {
  const r = await fetch(service + path, {
    method,
    headers: { "content-type": "application/json", ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const o = (await r.json().catch(() => ({}))) as Json;
  if (!r.ok) throw new Error(`${method} ${path}: ${r.status} ${JSON.stringify(o.error ?? o)}`);
  return o;
}

/** Signed in, with the vault's data key opened by the password: everything a device needs to read and write. */
async function openVault(): Promise<{ as: Record<string, string>; keys: seal.DataKeys; schema: number }> {
  if (!service || !login || !password) throw new Error("LOTUS_SERVICE, LOTUS_LOGIN and LOTUS_PASSWORD are needed");
  const install = (await call("POST", "/install", {}, {})).token as string;
  const bearer = { authorization: `Bearer ${install}` };
  const pre = await call("POST", "/account/prelogin", { login }, bearer);
  if (pre.legacy || !pre.kdf) throw new Error("an account from before login keys: sign in once from the app first");
  const master = await seal.masterKey(password, pre.kdf.salt, pre.kdf.iterations);
  const signed = await call("POST", "/account/login", { login, key: await seal.loginKey(master) }, bearer);
  const as = { ...bearer, "x-lotus-account": signed.session as string };
  const vault = await call("GET", "/vault", undefined, as);
  if (!vault.keys) throw new Error("this account has no vault yet: turn sync on in the app first");
  if (!vault.keys.current) throw new Error("the vault is sealed with an earlier password: open it with the recovery code in the app");
  const data = await seal.unwrap(await seal.wrapKey(master), vault.keys.wrap);
  const keys = await seal.dataKeys(data);
  if (keys.keyId !== vault.keys.keyId) throw new Error("the key opened is not the vault's");
  return { as, keys, schema: vault.schema as number };
}

/** Every row the vault holds, opened: table, key, and the row or null for one deleted, with its clock. */
async function rows(): Promise<{ table: string; key: string; row: Json | null; hlc: string }[]> {
  const { as, keys } = await openVault();
  const out: { table: string; key: string; row: Json | null; hlc: string }[] = [];
  let after = 0;
  for (;;) {
    const page = await call("GET", `/vault/pull?after=${after}&limit=500&key=${keys.keyId}`, undefined, as);
    for (const c of page.changes as Json[]) {
      const p = (await seal.openRowJson(keys.row, c.slot, c.blob)) as Json;
      if ((await seal.slotOf(keys.slot, p.t, p.k)) !== c.slot) throw new Error("a row under another's slot");
      out.push({ table: p.t, key: p.k, row: p.d ? null : p.r, hlc: c.hlc });
    }
    after = page.next;
    if (!page.more) return out;
  }
}

/** Puts one row (or its deletion) as this device, stamped now. */
async function put(table: string, key: string, row: Json | null): Promise<Json> {
  const { as, keys, schema } = await openVault();
  const slot = await seal.slotOf(keys.slot, table, key);
  const payload = row === null ? { t: table, k: key, d: true } : { t: table, k: key, r: row };
  const blob = await seal.sealRow(keys.row, slot, new TextEncoder().encode(JSON.stringify(payload)), crypto.getRandomValues(new Uint8Array(12)), seal.DEFLATED);
  const hlc = `${String(Date.now()).padStart(13, "0")}-000000-${device}`;
  const id = seal.b64url(crypto.getRandomValues(new Uint8Array(12)));
  return call("POST", "/vault/push", { id, schema: Math.max(schema, 1), key: keys.keyId, changes: [{ slot, hlc, deleted: row === null, blob }] }, as);
}

const [command, table, key, json] = process.argv.slice(2);
if (command === "rows") {
  for (const r of await rows()) console.log(JSON.stringify(r));
} else if (command === "put" && table && key && json) {
  console.log(JSON.stringify(await put(table, key, JSON.parse(json))));
} else if (command === "delete" && table && key) {
  console.log(JSON.stringify(await put(table, key, null)));
} else {
  console.error("rows | put <table> <key> <row json> | delete <table> <key>");
  process.exit(2);
}
