// 功課 on the web held to the app: ids as `PracticeIdTest` and `CounterSettingsTest` work them out, the counter as the
// app's RecitationCounterTest has it (taps in one sitting, a pause or midnight or another 功課 starting the next, undo
// whole and never below nothing, never into yesterday, a correction for seven days), and a sitting as the sum of its
// devices' parts, this browser writing only its own.
//
//   node --experimental-strip-types --test web/test/practice.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import {
  Counter, type CounterHost, DEFAULT_PRACTICE, IDLE_MS, PRACTICES, addPractice, choicesOf, cleanName, cleanUnitWord, countOf, goalOf, guessUnit, isId,
  localDay, minutesOf, nameOf, practiceIdOf, practicesOf, sittingsOf, totalsBetween, unitOf, unitWord, verseOf, vowOf,
} from "../src/practice.ts";
import type { Change } from "../src/rows.ts";
import type { Opened } from "../src/vault.ts";

const ME = "0123456789abcdef";

/** Rows kept in memory as the vault keeps them, a clock to move, and a write that can be made to fail. */
function world(start = new Date(2026, 10, 21, 9, 0).getTime()) {
  const rows = new Map<string, Opened>();
  let now = start;
  let n = 0;
  let failing = false;
  const host: CounterHost = {
    device: async () => ME,
    sittings: async () => sittingsOf([...rows.values()]),
    write: async (changes: Change[]) => {
      if (failing) throw new Error("disk full");
      for (const c of changes) rows.set(`${c.table}|${c.key}`, { table: c.table, key: c.key, row: c.row as never, hlc: "", waiting: true });
    },
    now: () => now,
    newId: () => `s${++n}`,
  };
  const put = (changes: Change[]) => host.write(changes);
  return {
    host, rows, put,
    at: (ms: number) => { now = ms; },
    pass: (ms: number) => { now += ms; },
    fail: (on: boolean) => { failing = on; },
    sittings: () => sittingsOf([...rows.values()]),
    counter: () => new Counter(host),
  };
}

const AMITUOFO = DEFAULT_PRACTICE;
const GUANYIN = "namo-guanyin";

test("a 功課's id is worked out from its name as the app works it out", async () => {
  assert.equal(await practiceIdOf("南無阿彌陀佛"), "namo-amituofo");
  assert.equal(await practiceIdOf("阿彌陀佛"), "amituofo");
  assert.equal(await practiceIdOf("南無觀世音菩薩"), "namo-guanyin");
  const digest = (s: string) => "own-" + createHash("sha256").update(s).digest("hex").slice(0, 16);
  assert.equal(await practiceIdOf("大悲咒"), digest("大悲咒"));
  // The two the app once offered still read by their names.
  for (const name of ["南無大勢至菩薩", "南無地藏王菩薩"]) assert.equal(nameOf({ own: [], names: new Map(), units: new Map(), goals: null }, digest(name)), name);
  assert.ok(isId("namo-amituofo") && isId(digest("大悲咒")) && !isId("大悲咒"));
});

test("the shared settings read as the app reads them, a name where an id belongs taken as its id", async () => {
  const dabei = await practiceIdOf("大悲咒");
  const settings = new Map<string, unknown>([
    ["counter.phrases", `${dabei}\n香讚`],
    ["counter.names", `${dabei}\t大悲咒`],
    ["counter.units", `${dabei}\tbian\n香讚\town:支香`],
    ["counter.goals", `${dabei}\t3\nnamo-amituofo\t0`],
  ]);
  const p = await practicesOf(settings);
  const xiang = await practiceIdOf("香讚");
  assert.deepEqual(p.own, [dabei, xiang]);
  assert.equal(nameOf(p, xiang), "香讚");
  assert.equal(unitWord(unitOf(p.units.get(xiang))), "支香");
  assert.equal(goalOf(p, dabei), 3);
  // 0 is none, and stays none; a 功課 never given one takes its unit's.
  assert.equal(goalOf(p, AMITUOFO), 0);
  assert.equal(goalOf(p, GUANYIN), 108);
  assert.equal(goalOf(p, xiang), 0);
  assert.deepEqual(choicesOf(p, AMITUOFO), [...PRACTICES, dabei, xiang]);
  // Until goals are kept per 功課, each takes its unit's.
  assert.equal(goalOf(await practicesOf(new Map([["counter.units", `${dabei}\tbian`]])), dabei), 1);
});

test("a 功課 of one's own is added as the app adds it, keeping the unit it was counted in before", async () => {
  const empty = await practicesOf(new Map());
  const id = await practiceIdOf("拜佛");
  assert.equal(guessUnit("拜佛"), "bai");
  assert.equal(guessUnit("阿彌陀經"), "bian");
  assert.equal(guessUnit("南無藥師佛"), "sheng");
  const { changes, unit } = addPractice(empty, id, "拜佛", { kind: "bai", word: null });
  assert.equal(unit.kind, "bai");
  assert.deepEqual(changes.map((c) => c.key), ["counter.phrases", "counter.units", "counter.names"]);
  assert.deepEqual((changes[1].row as any).v, { s: `${id}\tbai` });
  // Taken away and written again with another unit: the old unit stands, so 16 拜 are not read as 16 遍.
  const before = await practicesOf(new Map([["counter.units", `${id}\tbai`]]));
  const again = addPractice(before, id, "拜佛", { kind: "bian", word: null });
  assert.equal(again.unit.kind, "bai");
  assert.deepEqual(again.changes.map((c) => c.key), ["counter.phrases", "counter.names"]);
  // One of the three is never one's own.
  assert.deepEqual(addPractice(empty, AMITUOFO, "南無阿彌陀佛", { kind: "sheng", word: null }).changes, []);
  assert.equal(cleanName("  大悲咒 \n "), "大悲咒");
  assert.equal(cleanName("   "), null);
  assert.equal(cleanUnitWord(" 支 香 卷 部 本"), "支香卷部");
});

test("taps in a row are one sitting; a long pause, midnight or another 功課 starts the next", async () => {
  const w = world();
  const c = w.counter();
  for (let i = 0; i < 3; i++) await c.recite(AMITUOFO, 1);
  assert.equal(w.sittings().size, 1);
  assert.equal(countOf([...w.sittings().values()][0]), 3);
  w.pass(IDLE_MS + 1);
  await c.recite(AMITUOFO, 1);
  assert.equal(w.sittings().size, 2);
  await c.recite(GUANYIN, 1);
  assert.equal(w.sittings().size, 3);
  w.at(new Date(2026, 10, 21, 23, 59, 30).getTime());
  await c.recite(GUANYIN, 1);
  w.pass(60_000);
  await c.recite(GUANYIN, 1);
  const days = [...w.sittings().values()].map((s) => s.day).sort();
  assert.deepEqual(days, ["2026-11-21", "2026-11-21", "2026-11-21", "2026-11-21", "2026-11-22"]);
  const today = c.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME);
  assert.equal(today, 4);
});

test("ending a sitting says what it held, and the next tap starts another; one never begun says nothing", async () => {
  const w = world();
  const c = w.counter();
  assert.equal(await c.end(), null);
  await c.recite(AMITUOFO, 1);
  w.pass(3 * 60_000);
  await c.recite(AMITUOFO, 1);
  const s = await c.end();
  assert.equal(s?.count, 2);
  assert.equal(minutesOf(s!), 3);
  await c.recite(AMITUOFO, 1);
  assert.equal(w.sittings().size, 2);
  await c.undo(AMITUOFO, 1);
  assert.equal(await c.end(), null);
});

test("undo takes back the last thing done to that 功課 whole, never another's, never below nothing", async () => {
  const w = world();
  const c = w.counter();
  await c.recite(AMITUOFO, 10);
  await c.recite(GUANYIN, 1);
  await c.recite(AMITUOFO, 1);
  await c.undo(AMITUOFO, 1);
  await c.undo(AMITUOFO, 1);
  const day = "2026-11-21";
  assert.equal(c.dayOf(AMITUOFO, day, w.sittings(), ME), 0);
  assert.equal(c.dayOf(GUANYIN, day, w.sittings(), ME), 1);
  assert.ok(!c.undoable(AMITUOFO));
  // Nothing left to take back: nothing goes below nothing.
  await c.undo(AMITUOFO, 1);
  assert.equal(c.dayOf(AMITUOFO, day, w.sittings(), ME), 0);
});

test("after a reload undo comes off today's latest sitting, as much as a tap counts now, never into yesterday", async () => {
  const w = world();
  await w.counter().recite(AMITUOFO, 5);
  w.pass(60_000);
  const after = w.counter();
  await after.undo(AMITUOFO, 10);
  assert.equal(after.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME), 0);
  await w.counter().recite(AMITUOFO, 3);
  w.at(new Date(2026, 10, 22, 8, 0).getTime());
  const tomorrow = w.counter();
  await tomorrow.undo(AMITUOFO, 1);
  assert.equal(tomorrow.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME), 3);
  // Undo made today leaves yesterday's taps where they are.
  const same = world(new Date(2026, 10, 21, 23, 59).getTime());
  const c = same.counter();
  await c.recite(AMITUOFO, 2);
  same.at(new Date(2026, 10, 22, 0, 1).getTime());
  await c.undo(AMITUOFO, 1);
  assert.equal(c.dayOf(AMITUOFO, "2026-11-21", same.sittings(), ME), 2);
});

test("a sitting counted on a phone is the sum of its parts, and this browser takes a tap off it as its own part", async () => {
  const w = world();
  await w.put([
    { table: "recitation_session", key: "phone1", row: { id: "phone1", day: "2026-11-21", practice: AMITUOFO, count: 20, startedAt: 1, updatedAt: 2 } },
    { table: "recitation_part", key: "phone1\u001ffedcba9876543210", row: { session: "phone1", device: "fedcba9876543210", count: 20 } },
  ]);
  const c = w.counter();
  assert.equal(c.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME), 20);
  await c.undo(AMITUOFO, 1);
  const s = w.sittings().get("phone1")!;
  assert.equal(s.parts.get("fedcba9876543210"), 20);
  assert.equal(s.parts.get(ME), -1);
  assert.equal(countOf(s), 19);
  // Its own taps are a sitting of its own, never added to the phone's.
  await c.recite(AMITUOFO, 1);
  assert.equal(w.sittings().size, 2);
  assert.equal(c.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME), 20);
});

test("a day's count is set right for seven days, more as a sitting of its own and fewer off the latest, and taken back whole", async () => {
  const w = world();
  const c = w.counter();
  await c.recite(AMITUOFO, 5);
  w.pass(IDLE_MS + 1);
  await c.recite(AMITUOFO, 5);
  assert.ok(await c.correct(AMITUOFO, "2026-11-21", 3));
  assert.equal(c.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME), 3);
  // The latest sitting went first.
  const counts = [...w.sittings().values()].map(countOf);
  assert.deepEqual(counts, [3, 0]);
  await c.undo(AMITUOFO, 1);
  assert.equal(c.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME), 10);
  assert.ok(await c.correct(AMITUOFO, "2026-11-18", 108));
  assert.equal(c.dayOf(AMITUOFO, "2026-11-18", w.sittings(), ME), 108);
  assert.ok(!(await c.correct(AMITUOFO, "2026-11-14", 1)));
  assert.ok(!(await c.correct(AMITUOFO, "2026-11-22", 1)));
  assert.deepEqual(c.editableDays(), ["2026-11-21", "2026-11-20", "2026-11-19", "2026-11-18", "2026-11-17", "2026-11-16", "2026-11-15"]);
});

test("a failed write moves nothing, stays said until seen, and counting goes on", async () => {
  const w = world();
  const c = w.counter();
  await c.recite(AMITUOFO, 1);
  w.fail(true);
  assert.equal(await c.recite(AMITUOFO, 1), false);
  assert.ok(c.failed);
  w.fail(false);
  assert.equal(await c.recite(AMITUOFO, 1), true);
  assert.ok(c.failed);
  c.failureSeen();
  assert.ok(!c.failed);
  assert.equal(c.dayOf(AMITUOFO, "2026-11-21", w.sittings(), ME), 2);
});

test("each day's count of each 功課, for 蓮寶's look at the record", () => {
  const rows: Opened[] = [
    { table: "recitation_session", key: "a", row: { id: "a", day: "2026-11-20", practice: AMITUOFO, count: 0, startedAt: 0, updatedAt: 0 }, hlc: "", waiting: false },
    { table: "recitation_part", key: "a\u001fx", row: { session: "a", device: "x", count: 7 }, hlc: "", waiting: false },
    { table: "recitation_session", key: "b", row: { id: "b", day: "2026-11-21", practice: GUANYIN, count: 0, startedAt: 0, updatedAt: 0 }, hlc: "", waiting: false },
    { table: "recitation_part", key: "b\u001fx", row: { session: "b", device: "x", count: 0 }, hlc: "", waiting: false },
    // A part whose sitting has not come is held back.
    { table: "recitation_part", key: "c\u001fx", row: { session: "c", device: "x", count: 4 }, hlc: "", waiting: false },
  ];
  const t = totalsBetween(sittingsOf(rows), "2026-11-01", "2026-11-30");
  assert.deepEqual([...t.keys()], ["2026-11-20"]);
  assert.equal(t.get("2026-11-20")!.get(AMITUOFO), 7);
  assert.equal(localDay(new Date(2026, 0, 2, 0, 30).getTime()), "2026-01-02");
});

test("the 回向偈 is set as the book prints it, and the 發願文 follows the paragraph that names it", () => {
  assert.deepEqual(verseOf("願以此功德莊嚴佛淨土上報四重恩下濟三途苦若有見聞者悉發菩提心盡此一報身同生極樂國"), [
    "願以此功德，莊嚴佛淨土，", "上報四重恩，下濟三途苦，", "若有見聞者，悉發菩提心，", "盡此一報身，同生極樂國。",
  ]);
  assert.equal(verseOf("願以此功德，莊嚴佛淨土"), null);
  assert.deepEqual(vowOf(["答：……", "附：蓮池大師發願文", "稽首西方安樂國，", " 接引眾生大導師。 "]), ["稽首西方安樂國，", "接引眾生大導師。"]);
  assert.equal(vowOf(["答：……"]), null);
});
