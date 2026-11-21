// Makes a throwaway account on the service run on this machine (`wrangler dev`, docs/SYNC.md 在這台電腦上對一遍),
// turns its sync on as a phone would, and puts a journal into its vault, for looking at the web version. It refuses
// any service that is not on this machine. The password is made here and written only to the file named by
// LOTUS_SEED_OUT (outside the repository), never printed.
//
//   LOTUS_SERVICE=http://127.0.0.1:8787/v1 LOTUS_SEED_OUT=/tmp/…/login node --experimental-strip-types web/dev/seed.ts

import { writeFileSync } from "node:fs";
import * as seal from "../../sync/seal.ts";

const service = (process.env.LOTUS_SERVICE ?? "").replace(/\/$/, "");
const outFile = process.env.LOTUS_SEED_OUT ?? "";
if (!/^http:\/\/(127\.0\.0\.1|localhost)(:\d+)?\//.test(service + "/")) throw new Error("only a service on this machine");
if (!outFile) throw new Error("LOTUS_SEED_OUT is needed");

type Json = Record<string, any>;

async function call(method: string, path: string, body: unknown, headers: Record<string, string>): Promise<Json> {
  const r = await fetch(service + path, { method, headers: { "content-type": "application/json", ...headers }, body: body === undefined ? undefined : JSON.stringify(body) });
  const o = (await r.json().catch(() => ({}))) as Json;
  if (!r.ok) throw new Error(`${method} ${path}: ${r.status} ${JSON.stringify(o)}`);
  return o;
}

const login = `web-${seal.hex(crypto.getRandomValues(new Uint8Array(4)))}@example.test`;
const password = `Lotus-${seal.b64url(crypto.getRandomValues(new Uint8Array(12)))}`;

const install = (await call("POST", "/install", {}, {})).token as string;
const bearer = { authorization: `Bearer ${install}` };
const salt = seal.hex(crypto.getRandomValues(new Uint8Array(16)));
const master = await seal.masterKey(password, salt, seal.KDF_ITERATIONS);
const signed = await call("POST", "/account/register", { login, key: await seal.loginKey(master), kdf: { name: seal.KDF_NAME, salt, iterations: seal.KDF_ITERATIONS } }, bearer);
const as = { ...bearer, "x-lotus-account": signed.session as string };

const data = crypto.getRandomValues(new Uint8Array(32));
const keys = await seal.dataKeys(data);
const code = crypto.getRandomValues(new Uint8Array(20));
const nonce = () => crypto.getRandomValues(new Uint8Array(12));
await call("POST", "/vault/keys", {
  wrap: await seal.wrap(await seal.wrapKey(master), data, nonce()),
  rwrap: await seal.wrap(await seal.recoveryKey(code), data, nonce(), seal.RWRAP_AAD),
  keyId: keys.keyId,
}, as);

const now = Date.now();
const iso = (offset: number) => {
  const t = new Date();
  t.setDate(t.getDate() + offset);
  return `${t.getFullYear()}-${String(t.getMonth() + 1).padStart(2, "0")}-${String(t.getDate()).padStart(2, "0")}`;
};
const record = (id: string, r: Json) => ({
  id, type: "todo", title: "", body: "", date: iso(0), time: null, repeat: "None", repeatUntil: null, remindBefore: null, data: null,
  refArticle: null, refParagraph: null, refQuote: null, refTitle: null, refHash: null, aiReadable: 1, category: null,
  createdAt: now, updatedAt: now, endTime: null, endDate: null, undated: 0, ...r,
});
const rows: [string, string, Json | null][] = [
  ["category", "practice", { id: "practice", name: "修行", color: "c39", sortOrder: 0, createdAt: now }],
  ["category", "life", { id: "life", name: "生活", color: "c21", sortOrder: 1, createdAt: now }],
  ["record", "r1", record("r1", { type: "event", title: "早課", date: iso(-20), time: 330, endTime: 390, repeat: "Daily", category: "practice", remindBefore: 10 })],
  ["record", "r2", record("r2", { type: "event", title: "共修念佛", date: iso(-12), time: 1140, endTime: 1260, repeat: "Weekly", category: "practice" })],
  ["record", "r3", record("r3", { type: "todo", title: "買香和蠟燭", date: iso(2), time: 600, category: "life", remindBefore: 0 })],
  ["record", "r4", record("r4", { type: "todo", title: "給媽媽打電話", date: iso(-1), category: "life" })],
  ["record", "r5", record("r5", { type: "todo", title: "哪天整理經書", undated: 1, category: "practice" })],
  ["record", "r6", record("r6", { type: "event", title: "回老家", date: iso(8), endDate: iso(11), category: "life" })],
  ["record", "r7", record("r7", { type: "todo", title: "放生", date: iso(-40), repeat: "LunarMonthly", category: "practice" })],
  ["record", "r8", record("r8", { type: "diary", title: "", body: "今天下了一點雨。早課念了一串佛號，心比較靜。\n\n晚上讀了一封印光大師的信。", date: iso(0), aiReadable: 0 })],
  ["record", "r9", record("r9", { type: "note", title: "", body: "要時時記得。", date: iso(-3), refTitle: "復永嘉某居士書", refQuote: "念佛一法，乃至簡至易、至穩至當之法。" })],
  ["record", "r10", record("r10", { type: "todo", title: "交水電費", date: iso(-2), category: "life" })],
  ["record", "r11", record("r11", { type: "merit", title: "", body: "讓座", date: iso(0), aiReadable: 0 })],
  ["record_done", `r10\u001f${iso(-2)}`, { recordId: "r10", day: iso(-2), doneAt: now }],
  ["record_done", `r7\u001f${iso(-40)}`, { recordId: "r7", day: iso(-40), doneAt: now }],
  ["record", "gone", record("gone", { type: "todo", title: "（刪了）", date: iso(0) })],
  ["record", "gone", null],
  ["setting", "journal.fastDays", { v: { s: "Ten" } }],
];
const changes = [];
let n = 0;
for (const [table, key, row] of rows) {
  const slot = await seal.slotOf(keys.slot, table, key);
  const payload = row === null ? { t: table, k: key, d: true } : { t: table, k: key, r: row };
  const blob = await seal.sealRow(keys.row, slot, new TextEncoder().encode(JSON.stringify(payload)), nonce(), seal.DEFLATED);
  changes.push({ slot, hlc: `${String(now + n).padStart(13, "0")}-${String(n).padStart(6, "0")}-00000000000000e2`, deleted: row === null, blob });
  n++;
}
// A slot sent twice in one pack is the later; send the deletion in its own pack.
const last = changes.findIndex((c) => c.deleted);
await call("POST", "/vault/push", { id: seal.b64url(crypto.getRandomValues(new Uint8Array(12))), schema: 13, key: keys.keyId, changes: changes.filter((_, i) => i !== last) }, as);
await call("POST", "/vault/push", { id: seal.b64url(crypto.getRandomValues(new Uint8Array(12))), schema: 13, key: keys.keyId, changes: [changes[last]] }, as);

writeFileSync(outFile, JSON.stringify({ login, password, recovery: seal.recoveryCode(code) }), { mode: 0o600 });
console.log(`seeded ${login}: ${rows.length} rows; its password is in LOTUS_SEED_OUT`);
