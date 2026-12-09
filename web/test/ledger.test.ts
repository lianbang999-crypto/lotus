// The 功過格 on the web held to the app's LedgerJarTest and LedgerShelfTest, with its bean pile and its writes as the
// app's Agenda makes them.
//
//   node --experimental-strip-types --test web/test/ledger.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { BeanPile, BowlShape, javaHash, landingOf } from "../src/beanPile.ts";
import { Journal, type Record } from "../src/journal.ts";
import {
  type JarBean, JarShape, backfilled, beanRow, beansOf, heapShares, ledgerOn, ledgerView, moduleChanges, moveChange, pourChanges, removal, turnChange,
  vowChange, wordsChange,
} from "../src/ledger.ts";
import type { Change } from "../src/rows.ts";
import type { Opened } from "../src/vault.ts";

const jarBean = (i: number, white = i % 2 === 0): JarBean => ({ id: `b${i}`, white, date: "2026-11-01", words: "" });

function bean(id: string, date: string, at: number, white = true): Record {
  return {
    id, type: white ? "merit" : "fault", title: "", body: "", date, time: null, repeat: "None", repeatUntil: null, remindBefore: null, category: null,
    createdAt: at, updatedAt: at, endTime: null, endDate: null, undated: false, aiReadable: false, refTitle: null, refQuote: null, refArticle: null,
    refParagraph: null, data: null, refHash: null,
  };
}

const today = "2026-11-06";
const view = (all: Record[], o: { pouredAt?: number; seen?: string | null; earlier?: string | null; month?: string } = {}) =>
  ledgerView(all, today, o.pouredAt ?? 0, o.seen === undefined ? today : o.seen, o.earlier ?? null, o.month ?? "2026-11");
const ids = (rs: Record[]) => rs.map((r) => r.id);

test("every bean has its own place while there is room", () => {
  const beans = Array.from({ length: 40 }, (_, i) => jarBean(i));
  const slots = JarShape.slots(beans);
  assert.equal(slots.length, 40);
  assert.deepEqual(slots.map((s) => s.bean.id), beans.map((b) => b.id));
});

test("a very full month stays in the jar and shows all of it", () => {
  const slots = JarShape.slots(Array.from({ length: 2000 }, (_, i) => jarBean(i)));
  assert.equal(slots.length, JarShape.capacity);
  assert.ok(JarShape.capacity >= 100 && JarShape.capacity <= 170, String(JarShape.capacity));
  assert.ok(slots[0].y > slots[slots.length - 1].y);
  assert.ok(["b6", "b7", "b8"].includes(slots[0].bean.id), slots[0].bean.id);
});

test("no bean lies outside the glass", () => {
  for (const s of JarShape.slots(Array.from({ length: 500 }, (_, i) => jarBean(i)))) {
    assert.ok(Math.abs(s.x) + JarShape.BEAN < JarShape.halfWidth(s.y) + 1, `${s.x},${s.y}`);
    assert.ok(s.y + JarShape.BEAN < JarShape.BOTTOM + 1);
  }
});

test("the jar's outline has no flats and passes its points", () => {
  assert.ok(Math.abs(JarShape.halfWidth(10) - 44.5) < 0.01);
  assert.ok(Math.abs(JarShape.halfWidth(-41) - 12) < 0.01);
  assert.equal(JarShape.halfWidth(-60), 15.5);
  assert.equal(JarShape.halfWidth(60), 25.5);
});

test("a look shows every bean of a small month and the proportion of a big one", () => {
  assert.deepEqual(JarShape.shares([jarBean(0), jarBean(2), jarBean(4), jarBean(1), jarBean(3)]), [3, 2]);
  const [white, black] = JarShape.shares(Array.from({ length: 300 }, (_, i) => jarBean(i, i < 75)));
  assert.equal(white + black, 58);
  assert.ok(Math.abs(white - 15) <= 1);
  assert.deepEqual(JarShape.shares([]), [0, 0]);
});

test("today's beans lie in the bowl and earlier days in the jar", () => {
  const v = view([bean("old", "2026-11-03", 10), bean("now", "2026-11-06", 20)]);
  assert.deepEqual(ids(v.bowl), ["now"]);
  assert.deepEqual(ids(v.jar), ["old"]);
  assert.equal(v.toPour.length, 0);
});

test("what was poured today lies in the jar", () => {
  const v = view([bean("poured", "2026-11-06", 20), bean("after", "2026-11-06", 40)], { pouredAt: 30 });
  assert.deepEqual(ids(v.bowl), ["after"]);
  assert.deepEqual(ids(v.jar), ["poured"]);
});

test("the first opening on a new day pours the last day still in the bowl", () => {
  const v = view([bean("older", "2026-11-03", 5), bean("a", "2026-11-05", 20), bean("b", "2026-11-05", 21)], { pouredAt: 10, seen: "2026-11-05" });
  assert.deepEqual(ids(v.toPour), ["a", "b"]);
  assert.deepEqual(ids(v.jar), ["older"]);
  assert.equal(v.bowl.length, 0);
});

test("on days away only the last bowl is poured", () => {
  const v = view([bean("first", "2026-11-02", 20), bean("last", "2026-11-04", 21)], { pouredAt: 10, seen: "2026-11-02" });
  assert.deepEqual(ids(v.toPour), ["last"]);
  assert.deepEqual(ids(v.jar), ["first"]);
});

test("a bean moved off today leaves the bowl for its day's jar", () => {
  const v = view([bean("moved", "2026-11-04", 20), bean("stays", "2026-11-06", 21)], { pouredAt: 10 });
  assert.deepEqual(ids(v.bowl), ["stays"]);
  assert.deepEqual(ids(v.jar), ["moved"]);
  assert.equal(v.toPour.length, 0);
});

test("a bean brought to today is put down now and lies in the bowl", () => {
  const v = view([bean("brought", "2026-11-06", 40)], { pouredAt: 30 });
  assert.deepEqual(ids(v.bowl), ["brought"]);
  assert.equal(v.jar.length, 0);
});

test("the first opening of all pours nothing", () => {
  const v = view([bean("a", "2026-11-05", 20)], { seen: null });
  assert.equal(v.toPour.length, 0);
  assert.deepEqual(ids(v.jar), ["a"]);
});

test("a day added to afterwards goes straight into the jar", () => {
  const v = view([bean("added", "2026-10-30", 50), bean("added2", "2026-11-01", 50)], { pouredAt: 10 });
  assert.equal(v.toPour.length, 0);
  assert.deepEqual(ids(v.jar), ["added2"]);
});

test("an earlier day is its own bowl with no jar", () => {
  const v = view([bean("that", "2026-11-02", 20), bean("other", "2026-11-03", 5)], { pouredAt: 100, earlier: "2026-11-02" });
  assert.deepEqual(ids(v.bowl), ["that"]);
  assert.equal(v.jar.length, 0);
  assert.equal(v.toPour.length, 0);
});

test("a jar holds only its own month", () => {
  const all = [bean("oct", "2026-10-30", 5), bean("nov", "2026-11-02", 6)];
  assert.deepEqual(ids(view(all).jar), ["nov"]);
  assert.deepEqual(ids(view(all, { month: "2026-10" }).jar), ["oct"]);
});

test("a month's end pours into the old jar", () => {
  const into = ledgerView([bean("last", "2026-11-30", 20)], "2026-12-01", 0, "2026-11-30", null, "2026-11");
  assert.deepEqual(ids(into.toPour), ["last"]);
  assert.ok(!into.jar.some((r) => r.id === "last"));
});

test("a month that fits is poured out whole; a fuller one keeps its true proportion; no colour is lost to rounding", () => {
  assert.deepEqual(heapShares(40, 12), [40, 12]);
  assert.deepEqual(heapShares(0, 3), [0, 3]);
  const [w, b] = heapShares(300, 100);
  assert.equal(w + b, 66);
  assert.ok(Math.abs(w / 66 - 0.75) < 0.02);
  const [w2, b2] = heapShares(1000, 1);
  assert.ok(b2 >= 1);
  assert.equal(w2 + b2, 66);
  assert.deepEqual(heapShares(0, 500), [0, 66]);
});

// The bowl.

test("a string hashes as Java's does", () => {
  assert.equal(javaHash(""), 0);
  assert.equal(javaHash("a"), 97);
  assert.equal(javaHash("hello"), 99162322);
  assert.equal(javaHash("功過格"), (((21151 * 31 + 36942) | 0) * 31 + 26684) | 0);
});

test("beans dropped into the bowl come to rest inside it, and the same beans always rest in the same places", () => {
  const lay = () => {
    const pile = new BeanPile();
    for (let i = 0; i < 40; i++) {
      const at = landingOf(`bean-${i}`);
      pile.drop(`bean-${i}`, i % 3 !== 0, at.u, at.v, 60);
      for (let k = 0; k < 20; k++) pile.advance(1 / 60);
    }
    for (let k = 0; k < 600 && pile.moving; k++) pile.advance(1 / 60);
    return pile;
  };
  const a = lay();
  const b = lay();
  assert.equal(a.moving, false);
  for (let i = 0; i < a.beans.length; i++) {
    const p = a.beans[i];
    assert.ok(Math.hypot(p.u, p.v * BowlShape.WALLS) <= BowlShape.FLOOR + 0.01, `${p.id} ${p.u},${p.v}`);
    assert.equal(p.z, 0);
    assert.equal(p.u, b.beans[i].u);
    assert.equal(p.v, b.beans[i].v);
  }
});

test("a bean settled at once lies still, and one turned over keeps its place", () => {
  const pile = new BeanPile();
  pile.settle("x", true);
  pile.settle("y", false);
  assert.equal(pile.moving, false);
  const before = { ...pile.beans[0] };
  pile.turnOver("x", false, false);
  assert.equal(pile.beans[0].white, false);
  assert.equal(pile.beans[0].u, before.u);
  assert.equal(pile.beans[0].v, before.v);
});

// Writes, as Agenda makes them.

const opened = (table: string, key: string, row: any): Opened => ({ table, key, row, hlc: "", waiting: false });
const rowOf = (c: Change) => c.row as any;

test("a bean is a record of its day with no line", () => {
  const c = beanRow("b1", false, "2026-11-06", 1000);
  assert.equal(c.table, "record");
  assert.equal(rowOf(c).type, "fault");
  // The beans are not read by 蓮寶 — its words say so and no tool of its reads them — but no type
  // is written as hidden any more: what 蓮寶 knows of the user is one switch (the user, 12-09).
  assert.equal(rowOf(c).aiReadable, 1);
  assert.equal(rowOf(c).title, "");
  assert.equal(rowOf(c).createdAt, 1000);
  assert.equal(rowOf(c).date, "2026-11-06");
});

test("a bean turned over keeps its line and hour; its words are cut at 200 and an empty one takes the line away", () => {
  const j = new Journal([opened("record", "b1", rowOf(beanRow("b1", true, "2026-11-06", 1000)))]);
  const turned = rowOf(turnChange(j, "b1", 2000)!);
  assert.equal(turned.type, "fault");
  assert.equal(turned.createdAt, 1000);
  assert.equal(turned.updatedAt, 2000);
  assert.equal(rowOf(wordsChange(j, "b1", "  " + "善".repeat(250) + " ", 3000)!).title, "善".repeat(200));
  assert.equal(wordsChange(j, "b1", "  ", 3000), null);
  assert.equal(turnChange(j, "missing", 1), null);
});

test("a bean moved keeps its hour, unless brought to today, and the way back is its day as it was", () => {
  const j = new Journal([opened("record", "b1", { ...rowOf(beanRow("b1", true, "2026-11-02", 1000)), title: "讓座" })]);
  const away = moveChange(j, "b1", "2026-11-03", today, 9000)!;
  assert.equal(rowOf(away.change).date, "2026-11-03");
  assert.equal(rowOf(away.change).createdAt, 1000);
  assert.equal(rowOf(away.back).date, "2026-11-02");
  const here = moveChange(j, "b1", today, today, 9000, "讓座給老人")!;
  assert.equal(rowOf(here.change).createdAt, 9000);
  assert.equal(rowOf(here.change).title, "讓座給老人");
  assert.equal(moveChange(j, "b1", "2026-11-02", today, 9000), null);
});

test("a day's beans go together, and come back together", () => {
  const j = new Journal([opened("record", "a", rowOf(beanRow("a", true, today, 1))), opened("record", "b", rowOf(beanRow("b", false, today, 2)))]);
  const { changes, before } = removal(j, ["a", "b"]);
  assert.deepEqual(changes.filter((c) => c.table === "record").map((c) => [c.key, c.row]), [["a", null], ["b", null]]);
  assert.deepEqual(before.filter((c) => c.table === "record").map((c) => c.key), ["a", "b"]);
  assert.ok(before.filter((c) => c.table === "record").every((c) => c.row !== null));
});

test("beans are listed oldest first, and one put down on another day says so", () => {
  const j = new Journal([
    opened("record", "late", rowOf(beanRow("late", true, "2026-11-06", new Date(2026, 10, 6, 21).getTime()))),
    opened("record", "early", rowOf(beanRow("early", true, "2026-11-06", new Date(2026, 10, 6, 8).getTime()))),
    opened("record", "before", rowOf(beanRow("before", false, "2026-11-01", new Date(2026, 10, 6, 9).getTime()))),
    opened("record", "note", { ...rowOf(beanRow("note", true, "2026-11-01", 1)), type: "note" }),
  ]);
  assert.deepEqual(beansOf(j).map((r) => r.id), ["before", "early", "late"]);
  assert.equal(backfilled(j.records.get("before")!), true);
  assert.equal(backfilled(j.records.get("early")!), false);
});

test("the 功過格 is put on and away with the 功課 page's modules, as the phone keeps them", () => {
  assert.equal(ledgerOn(new Map()), false);
  assert.equal(ledgerOn(new Map([["practice.ledger", true]])), true);
  assert.equal(ledgerOn(new Map<string, unknown>([["practice.modules", "counter,pond"], ["practice.ledger", true]])), false);
  const on = moduleChanges(new Map(), true);
  assert.deepEqual(on.map((c) => [c.key, (c.row as any).v]), [["practice.modules", { s: "counter,pond,ledger" }], ["practice.ledger", { b: true }]]);
  const off = moduleChanges(new Map([["practice.modules", "counter,ledger,pond"]]), false);
  assert.deepEqual((off[0].row as any).v, { s: "counter,pond" });
});

test("pouring keeps when and the day; a vow is cut to sixty and an empty one taken away", () => {
  assert.deepEqual(pourChanges(1234.4, today).map((c) => [c.key, (c.row as any).v]), [["practice.ledger.pouredAt", { l: 1234 }], ["practice.ledger.seen", { s: today }]]);
  assert.equal((vowChange(" " + "行".repeat(70)).row as any).v.s, "行".repeat(60));
  assert.equal(vowChange("  ").row, null);
});

test("a bean taken up rises and rests there; let go, it goes back down before the page rests", async () => {
  const { LedgerStage } = await import("../src/ledgerStage.ts");
  const stage = new LedgerStage();
  stage.sync([{ id: "a", white: true }, { id: "b", white: false }]);
  const settle = () => {
    for (let i = 0; i < 600 && !stage.atRest; i++) stage.advance(1 / 60);
  };
  settle();
  stage.hold("a");
  assert.equal(stage.atRest, false);
  settle();
  assert.equal(stage.heldId, "a");
  assert.equal(stage.heldT, 1);
  stage.hold(null);
  assert.equal(stage.atRest, false, "a bean on its way back down keeps the frames coming");
  settle();
  assert.equal(stage.heldId, null);
  assert.equal(stage.heldT, 0);
});
