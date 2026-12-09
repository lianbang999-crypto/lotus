// What the web writes is what the phone takes: every column of each table as the app's exported Room schema has it,
// the keys in the order of the app's SyncSchema.TABLES, the clock by the app's HlcTest cases, and a deletion carrying
// its record's tags, ticks, skipped days and photos as the phone's cascade would.

import { positionRow, readingDayRow } from "../src/marks.ts";
import { sittingChanges } from "../src/practice.ts";
import { test } from "node:test";
import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { Clock, format } from "../src/clock.ts";
import { KEYS, SCHEMA, categoryRow, keyOf, deletionOf, doneRow, memoryRow, messageRow, newRecord, recordRow, settingChange, skipRow, stickerRow, threadRow } from "../src/rows.ts";

const repo = (p: string) => fileURLToPath(new URL(`../../${p}`, import.meta.url));
const schemaDir = repo("app/schemas/org.foyue.lotus.data.LotusDatabase");
const latest = Math.max(...readdirSync(schemaDir).map((f) => Number(f.replace(".json", ""))));
const entities = JSON.parse(readFileSync(`${schemaDir}/${SCHEMA}.json`, "utf8")).database.entities as any[];
const columnsOf = (table: string) => entities.find((e) => e.tableName === table).fields as { columnName: string; notNull: boolean }[];

test("the web writes the app's newest database version", () => {
  assert.equal(SCHEMA, latest, "the app's database moved on: bring web/src/rows.ts to it");
});

test("a record carries every column, in the schema's order", () => {
  const row = recordRow({ id: "a", type: "todo", date: "2026-11-20", createdAt: 1, updatedAt: 1 });
  assert.deepEqual(Object.keys(row), columnsOf("record").map((c) => c.columnName));
  for (const c of columnsOf("record")) if (c.notNull) assert.notEqual(row[c.columnName], null, c.columnName);
  assert.deepEqual(Object.keys(doneRow("a", "2026-11-20", 1)), columnsOf("record_done").map((c) => c.columnName));
  assert.deepEqual(Object.keys(skipRow("a", "2026-11-20")), columnsOf("record_skip").map((c) => c.columnName));
});

test("a sticker and a category carry every column the app's tables ask for", () => {
  assert.deepEqual(Object.keys(stickerRow("s", "2026-11-20", "mala", 0.5, 1.4, 1)), columnsOf("sticker").map((c) => c.columnName));
  assert.equal(stickerRow("s", "2026-11-20", "mala", 0.5, 1.4, 1).y, 1);
  assert.deepEqual(Object.keys(categoryRow("c", "修行", "c34", 0, 1)), columnsOf("category").map((c) => c.columnName));
  assert.equal(categoryRow("c", "一二三四五六七八九十十一十二", "c01", 0, 1).name, "一二三四五六七八九十十一");
});

test("a conversation, its messages and 關於我 carry every column the app's tables ask for", () => {
  const thread = threadRow("t", "baolian", "", 1, 2);
  assert.deepEqual(Object.keys(thread), columnsOf("chat_thread").map((c) => c.columnName));
  const m = messageRow({ id: "m", threadId: "t", fromUser: 1, createdAt: 3, text: "你好" });
  assert.deepEqual(Object.keys(m), columnsOf("chat_message").map((c) => c.columnName));
  for (const c of columnsOf("chat_message")) if (c.notNull) assert.notEqual(m[c.columnName], null, c.columnName);
  const mem = memoryRow("x", "  早上六點\n 做早課 ", "assistant", 1, 1, "t");
  assert.deepEqual(Object.keys(mem), columnsOf("memory").map((c) => c.columnName));
  assert.equal(mem.text, "早上六點 做早課");
  assert.deepEqual(settingChange("assistant.main_thread", "t").row, { v: { s: "t" } });
  assert.deepEqual(settingChange("assistant.answerPoints", true).row, { v: { b: true } });
});

test("where an article was left and the day it was opened carry every column the app's tables ask for", () => {
  const at = positionRow("jy-001", 4, "7bfb002b6d7eb452", 1);
  assert.deepEqual(Object.keys(at), columnsOf("reading_position").map((c) => c.columnName));
  for (const c of columnsOf("reading_position")) if (c.notNull) assert.notEqual(at[c.columnName], null, c.columnName);
  assert.deepEqual(Object.keys(readingDayRow("2026-11-21", "jy-001", 1, 2)), columnsOf("reading_day").map((c) => c.columnName));
  assert.equal(keyOf("reading_day", readingDayRow("2026-11-21", "jy-001", 1, 2)), "2026-11-21\u001fjy-001");
});

test("a new record of any type is 蓮寶's to read, as Agenda.create makes it", () => {
  // One switch over what 蓮寶 knows of the user (the user, 12-09): no type starts hidden, and the
  // column is kept only because every device's sync schema holds it.
  assert.equal(newRecord("todo", "2026-11-20", 5).aiReadable, 1);
  assert.equal(newRecord("diary", "2026-11-20", 5).aiReadable, 1);
  const r = newRecord("todo", "2026-11-20", 5, { title: "買香", undated: 1 });
  assert.match(String(r.id), /^[0-9a-f-]{36}$/);
  assert.equal(r.createdAt, 5);
  assert.equal(r.undated, 1);
});

test("the keys are the app's, table by table and part by part", () => {
  const kt = readFileSync(repo("app/src/main/java/org/foyue/lotus/data/Sync.kt"), "utf8");
  const app = Object.fromEntries([...kt.matchAll(/Synced\("(\w+)", listOf\(([^)]*)\)\)/g)].map((m) => [m[1], [...m[2].matchAll(/"(\w+)"/g)].map((x) => x[1])]));
  assert.deepEqual(KEYS, app);
});

test("deleting a record deletes what goes with it, and nothing of another's", () => {
  const all = [
    { table: "record", key: "a" }, { table: "record", key: "ab" },
    { table: "record_done", key: "a\u001f2026-11-20" }, { table: "record_done", key: "ab\u001f2026-11-20" },
    { table: "record_tag", key: "a\u001f念佛" }, { table: "record_skip", key: "a\u001f2026-11-21" },
    { table: "file", key: "photo/a/1.jpg" }, { table: "file", key: "photo/ab/1.jpg" }, { table: "file", key: "attachment/a/x.pdf" },
  ];
  assert.deepEqual(deletionOf("a", all).map((c) => `${c.table}:${c.key}`).sort(), [
    "file:photo/a/1.jpg", "record:a", "record_done:a\u001f2026-11-20", "record_skip:a\u001f2026-11-21", "record_tag:a\u001f念佛",
  ]);
  assert.ok(deletionOf("a", all).every((c) => c.row === null));
});

const me = "00000000000000a1";
const other = "00000000000000b2";

test("the clock, as the app's HlcTest has it", () => {
  assert.equal(format(1_763_500_000_000, 3, me), "1763500000000-000003-00000000000000a1");
  const c = new Clock(me);
  const a = c.next(1000);
  const b = c.next(1000);
  const x = c.next(900);
  const d = c.next(2000);
  assert.ok(a < b && b < x && x < d);
  assert.equal(x, format(1000, 2, me));
  assert.equal(d, format(2000, 0, me));
  const seen = new Clock(me, format(1000, 0, me));
  seen.seen(format(5000, 7, other));
  assert.equal(seen.next(3000), format(5000, 8, me));
  seen.seen(format(4000, 0, other));
  assert.equal(seen.next(3000), format(5000, 9, me));
  assert.equal(new Clock(me, format(1000, 999_999, me)).next(500), format(1001, 0, me));
});

test("a sitting and this browser's part of it carry every column the app's tables ask for", () => {
  const [session, part] = sittingChanges("s1", "0123456789abcdef", { day: "2026-11-21", practice: "namo-amituofo", startedAt: 1, updatedAt: 2, count: 3, others: 4 });
  assert.deepEqual(Object.keys(session.row!), columnsOf("recitation_session").map((c) => c.columnName));
  assert.deepEqual(Object.keys(part.row!), columnsOf("recitation_part").map((c) => c.columnName));
  assert.equal(session.key, keyOf("recitation_session", session.row!));
  assert.equal(part.key, keyOf("recitation_part", part.row!));
  // The session says the sum; the part is this browser's own share, the only thing it ever writes of a sitting.
  assert.equal(session.row!.count, 7);
  assert.equal(part.row!.count, 3);
});
