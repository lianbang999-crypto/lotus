// Writes sync/vectors/seal.json: fixed inputs (password, salt, keys, nonces) and what sealing them gives, from the
// reference in sync/seal.ts. Run again only when the format changes on purpose, and change the version with it:
//   node --experimental-strip-types sync/vectors/make.ts
import { writeFileSync } from "node:fs";
import {
  dataKeys, DEFLATED, fileIdOf, hex, KDF_ITERATIONS, loginKey, masterKey, RAW, recoveryCode, recoveryKey, RWRAP_AAD, sealFile, sealRow,
  slotOf, unhex, wrap, wrapKey,
} from "../seal.ts";

const bytes = (n: number, start: number) => Uint8Array.from({ length: n }, (_, i) => (start + i * 7) & 0xff);
const encode = (s: string) => new TextEncoder().encode(s);

const password = "蓮寶 念佛-2026";
const salt = "00112233445566778899aabbccddeeff";
const master = await masterKey(password, salt, KDF_ITERATIONS);
const dataKey = bytes(32, 3);
const keys = await dataKeys(dataKey);
const recovery = bytes(20, 101);

const slots = [
  ["record", "5f0c1a2e-7d3b-4c2a-9e1f-0a1b2c3d4e5f"],
  ["record_tag", "5f0c1a2e-7d3b-4c2a-9e1f-0a1b2c3d4e5f\u001f早課"],
  ["recitation_part", "8a7b6c5d-0000-4000-8000-000000000001\u001f00000000000000a1"],
];

const rows = [
  {
    table: "record",
    key: "5f0c1a2e-7d3b-4c2a-9e1f-0a1b2c3d4e5f",
    nonce: hex(bytes(12, 200)),
    how: RAW,
    payload: JSON.stringify({ t: "record", k: "5f0c1a2e-7d3b-4c2a-9e1f-0a1b2c3d4e5f", r: { id: "5f0c1a2e-7d3b-4c2a-9e1f-0a1b2c3d4e5f", type: "todo", title: "買香", date: "2026-11-20", time: 420, aiReadable: 1, createdAt: 1763600000000 } }),
  },
  {
    table: "chat_message",
    key: "m-0001",
    nonce: hex(bytes(12, 90)),
    how: DEFLATED,
    payload: JSON.stringify({ t: "chat_message", k: "m-0001", r: { id: "m-0001", text: "念佛時妄念很多，怎麼辦？".repeat(8) } }),
  },
  {
    table: "record",
    key: "gone-0001",
    nonce: hex(bytes(12, 17)),
    how: RAW,
    payload: JSON.stringify({ t: "record", k: "gone-0001", d: true }),
  },
];

const files = [
  { name: "three chunks and a short one", log2: 4, prefix: hex(bytes(7, 60)), data: hex(bytes(53, 9)) },
  { name: "exactly two chunks", log2: 4, prefix: hex(bytes(7, 61)), data: hex(bytes(32, 10)) },
  { name: "empty", log2: 4, prefix: hex(bytes(7, 62)), data: "" },
];

const out = {
  note: "Made by sync/vectors/make.ts from sync/seal.ts. Every implementation must give exactly these bytes, except a DEFLATED row's blob, which it need only open to the same payload.",
  kdf: { password, salt, iterations: KDF_ITERATIONS, master: hex(master), loginKey: await loginKey(master), wrapKey: hex(await wrapKey(master)) },
  dataKey: hex(dataKey),
  keys: { row: hex(keys.row), slot: hex(keys.slot), file: hex(keys.file), fileId: hex(keys.fileId), keyId: keys.keyId },
  wrap: { nonce: hex(bytes(12, 40)), wrapped: await wrap(await wrapKey(master), dataKey, bytes(12, 40)) },
  recovery: {
    bytes: hex(recovery),
    code: recoveryCode(recovery),
    typed: recoveryCode(recovery).toLowerCase().replace(/-/g, " ").replace(/0/g, "o").replace(/1/g, "l"),
    key: hex(await recoveryKey(recovery)),
    nonce: hex(bytes(12, 41)),
    rwrap: await wrap(await recoveryKey(recovery), dataKey, bytes(12, 41), RWRAP_AAD),
  },
  slots: await Promise.all(slots.map(async ([table, key]) => ({ table, key, slot: await slotOf(keys.slot, table, key) }))),
  rows: await Promise.all(rows.map(async (r) => {
    const slot = await slotOf(keys.slot, r.table, r.key);
    return { ...r, slot, blob: await sealRow(keys.row, slot, encode(r.payload), unhex(r.nonce), r.how) };
  })),
  files: await Promise.all(files.map(async (f) => {
    const id = await fileIdOf(keys.fileId, unhex(f.data));
    return { ...f, id, sealed: hex(await sealFile(keys.file, id, unhex(f.data), unhex(f.prefix), f.log2)) };
  })),
};

writeFileSync(new URL("./seal.json", import.meta.url), JSON.stringify(out, null, 2) + "\n");
console.log("wrote sync/vectors/seal.json");
