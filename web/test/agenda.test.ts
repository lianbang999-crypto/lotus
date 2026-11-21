// What the web's journal writes, held to the app's rules: a save keeps a moved one-off's tick (Agenda.keepDone), a
// repeating item changed from a later day is split there with its ticks and skipped days from that day on
// (Agenda.split), ↶ is the rows overwritten; the hours lay out as the app's WeekTimelineTest says; and the stickers are
// the app's own, key for key.
//
//   node --experimental-strip-types --test web/test/agenda.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { deleting, keptEnd, keptLastDay, defaultRemind, restoring, saved, split } from "../src/agenda.ts";
import { dayOf } from "../src/days.ts";
import { Journal, type Occurrence } from "../src/journal.ts";
import { type Change, SEP, doneRow, recordRow, skipRow } from "../src/rows.ts";
import { STICKERS } from "../src/stickers.ts";
import { openingHour, timelineBlocks } from "../src/timeline.ts";
import { photosOf } from "../src/diary.ts";
import type { Opened } from "../src/vault.ts";

const opened = (table: string, key: string, row: any): Opened => ({ table, key, row, hlc: "", waiting: false });
const journal = (...rows: Opened[]) => new Journal(rows);
const apply = (j: Journal, changes: Change[]) => {
  const at = new Map(j.rows.map((o) => [`${o.table}|${o.key}`, o]));
  for (const c of changes) at.set(`${c.table}|${c.key}`, opened(c.table, c.key, c.row));
  return new Journal([...at.values()].filter((o) => o.row !== null));
};

test("a one-off to-do moved to another day keeps its tick, the earliest kept", () => {
  const todo = recordRow({ id: "t", type: "todo", title: "買香", date: "2026-11-20", createdAt: 1, updatedAt: 1 });
  let j = journal(opened("record", "t", todo), opened("record_done", `t${SEP}2026-11-20`, doneRow("t", "2026-11-20", 500)));
  const changes = saved(j, { ...todo, date: "2026-11-22" }, 900);
  j = apply(j, changes);
  assert.equal(j.isDone("t", "2026-11-22"), true);
  assert.equal(j.isDone("t", "2026-11-20"), false);
  assert.equal(j.rows.find((o) => o.table === "record_done")!.row!.doneAt, 500);
  assert.equal(j.records.get("t")!.updatedAt, 900);
  // Changed in place, nothing else moves.
  assert.deepEqual(saved(j, { ...todo, date: "2026-11-22", title: "買好香" }, 901).map((c) => c.table), ["record"]);
});

test("a save keeps every column the web does not show", () => {
  const note = recordRow({ id: "n", type: "todo", title: "讀", date: "2026-11-20", createdAt: 1, updatedAt: 1, refArticle: "wc-1", data: "{\"x\":1}" });
  const [c] = saved(journal(opened("record", "n", note)), { ...note, title: "讀完" }, 2);
  assert.equal(c.row!.refArticle, "wc-1");
  assert.equal(c.row!.data, "{\"x\":1}");
});

test("a repeating item changed from a later day is split there, its marks from that day going with the change", () => {
  const daily = recordRow({ id: "d", type: "todo", title: "早課", date: "2026-11-01", repeat: "Daily", time: 360, createdAt: 1, updatedAt: 1 });
  let j = journal(
    opened("record", "d", daily),
    opened("record_tag", `d${SEP}修行`, { recordId: "d", tag: "修行" }),
    opened("record_done", `d${SEP}2026-11-09`, doneRow("d", "2026-11-09", 10)),
    opened("record_done", `d${SEP}2026-11-10`, doneRow("d", "2026-11-10", 11)),
    opened("record_done", `d${SEP}2026-11-12`, doneRow("d", "2026-11-12", 12)),
    opened("record_skip", `d${SEP}2026-11-11`, skipRow("d", "2026-11-11")),
  );
  const from = dayOf("2026-11-10");
  const changes = split(j, daily, { ...daily, time: 330, date: "2026-11-10" }, from, 99);
  const before = restoring(j, changes);
  j = apply(j, changes);
  const old = j.records.get("d")!;
  assert.equal(old.repeatUntil, "2026-11-09");
  const fresh = [...j.records.values()].find((r) => r.id !== "d")!;
  assert.equal(fresh.date, "2026-11-10");
  assert.equal(fresh.time, 330);
  // Before the day stays with the old; from it on goes with the new.
  assert.equal(j.isDone("d", "2026-11-09"), true);
  assert.equal(j.isDone(fresh.id, "2026-11-10"), true);
  assert.equal(j.isDone(fresh.id, "2026-11-12"), true);
  assert.equal(j.isDone("d", "2026-11-10"), false);
  const days = j.occurrences(dayOf("2026-11-08"), dayOf("2026-11-12")).sort((a, b) => a.day - b.day).map((o) => [o.item.id === "d" ? "old" : "new", o.day - dayOf("2026-11-08")]);
  assert.deepEqual(days, [["old", 0], ["old", 1], ["new", 2], ["new", 4]]);
  assert.ok(j.rows.some((o) => o.table === "record_tag" && o.key === `${fresh.id}${SEP}修行`));

  // ↶ puts the old back whole, and the new goes with its marks.
  j = apply(j, before);
  assert.equal(j.records.get("d")!.repeatUntil, null);
  assert.equal(j.records.size, 1);
  assert.equal(j.isDone("d", "2026-11-10"), true);
  assert.equal(j.rows.some((o) => o.row && o.key.startsWith(fresh.id)), false);
});

test("a deletion goes with its photos, and ↶ brings them back", () => {
  const diary = recordRow({ id: "p", type: "diary", body: "今天", date: "2026-11-20", createdAt: 1, updatedAt: 1, aiReadable: 0 });
  const j = journal(
    opened("record", "p", diary),
    opened("file", "photo/p/1763600000000-0a1b2c3d.jpg", { id: "f1", size: 10 }),
    opened("file", "photo/p/1763600000001-0a1b2c3e.png", { id: "f2", size: 12 }),
  );
  assert.deepEqual(photosOf(j, "p").map((x) => x.file), ["f1", "f2"]);
  const plan = deleting(j, "p")!;
  assert.deepEqual(plan.files!.sort(), ["f1", "f2"]);
  const gone = apply(j, plan.changes);
  assert.equal(gone.records.size, 0);
  assert.deepEqual(photosOf(apply(gone, plan.before), "p").map((x) => x.file), ["f1", "f2"]);
});

test("the editor's pickers, as the app's", () => {
  assert.equal(defaultRemind("event", 600), 30);
  assert.equal(defaultRemind("todo", 600), 0);
  assert.equal(defaultRemind("event", null), null);
  assert.equal(keptEnd(540, 600, 600), 660);
  assert.equal(keptEnd(540, 600, 23 * 60 + 30), null);
  assert.equal(keptEnd(null, 600, 600), null);
  assert.equal(keptLastDay(10, 13, 20), 23);
  assert.equal(keptLastDay(10, null, 20), null);
});

// The app's WeekTimelineTest, case for case.

const at = (id: string, minutes: number | null, endTime: number | null = null): Occurrence => ({
  item: { id, type: "event", title: id, body: "", date: "2026-11-11", time: minutes, repeat: "None", repeatUntil: null, remindBefore: null, category: null,
    createdAt: 0, updatedAt: 0, endTime, endDate: null, undated: false, aiReadable: true, refTitle: null, refQuote: null },
  day: dayOf("2026-11-11"),
  done: false,
});
const places = (...items: Occurrence[]) => Object.fromEntries(timelineBlocks(items).map((b) => [b.o.item.id, [b.lane, b.lanes]]));

test("the hours lay out as the app's", () => {
  assert.deepEqual(places(at("a", null)), {});
  assert.deepEqual(places(at("a", 540), at("b", 600)), { a: [0, 1], b: [0, 1] });
  assert.deepEqual(places(at("a", 540), at("b", 570)), { a: [0, 2], b: [1, 2] });
  assert.deepEqual(places(at("c", 600), at("a", 540), at("b", 570)), { a: [0, 2], b: [1, 2], c: [0, 2] });
  const p = places(at("a", 540), at("b", 540), at("c", 720));
  assert.deepEqual(p.c, [0, 1]);
  assert.equal(p.a[1], 2);
  assert.deepEqual(places(at("a", 540, 720), at("b", 660)), { a: [0, 2], b: [1, 2] });
  assert.deepEqual(places(at("a", 540, 600), at("b", 600)), { a: [0, 1], b: [0, 1] });
  // Two hours before now, not before 7, or the earliest item if earlier.
  assert.equal(openingHour(14 * 60, null), 12);
  assert.equal(openingHour(8 * 60, null), 7);
  assert.equal(openingHour(14 * 60, 5 * 60 + 30), 5);
});

test("the stickers are the app's, key for key", () => {
  const kt = readFileSync(fileURLToPath(new URL("../../app/src/main/java/org/foyue/lotus/ui/components/StickerSet.kt", import.meta.url)), "utf8");
  const keys = [...kt.matchAll(/\w+\("([a-z_]+)", StickerPack\.(\w+), R\.drawable\.sticker_\1,/g)].map((m) => `${m[1]}:${m[2].toLowerCase()}`);
  assert.ok(keys.length >= 30);
  assert.deepEqual(STICKERS.map((s) => `${s.key}:${s.pack}`), keys);
});
