import { test } from "node:test";
import assert from "node:assert/strict";
import { register } from "node:module";
import { DatabaseSync } from "node:sqlite";
import type { PondOp } from "../src/rules.ts";

register("./durable-object-loader.mjs", import.meta.url);
const { Quota } = await import("../src/index.ts");

const day = "2026-11-15";
const now = Date.parse(`${day}T12:00:00+08:00`);
const rules = { dailyFree: 50, memberMonthly: 900 };
const prices = { pail: 5, food: 1 };

function fixture() {
  const db = new DatabaseSync(":memory:");
  const sql = {
    exec(query: string, ...args: any[]) {
      // The constructor creates the actual production schema in one SQL script.
      if (query.includes("CREATE TABLE")) {
        db.exec(query);
        return { toArray: () => [] };
      }
      const rows = db.prepare(query).all(...args);
      return { toArray: () => rows };
    },
  };
  const quota = new Quota({ storage: { sql } } as any, {} as any);
  return { db, quota, sql };
}

for (const op of [
  { id: "old-food", kind: "buy_food" },
  { id: "old-fish", kind: "buy_fish", look: "r" },
  { id: "old-pail", kind: "buy_pail" },
] as PondOp[]) {
  test(`a purchase refused by the removed daily cap can be retried and is charged only once: ${op.kind}`, () => {
    const { db, quota, sql } = fixture();
    try {
      // This is what an earlier deployment kept when the user first tried paying.
      sql.exec("INSERT INTO pond_ops (owner, id, result, at) VALUES (?, ?, 'enough', ?)", "phone", op.id, now - 1000);
      const bought = quota.pond("phone", day, now, rules, [op], prices, 300);
      assert.equal(bought.results[op.id], "ok");
      const balance = quota.wallet("phone", day, now, rules);
      assert.ok(balance.free < 50);
      assert.equal(sql.exec("SELECT result FROM pond_ops WHERE owner = ? AND id = ?", "phone", op.id).toArray()[0].result, "ok");
      assert.equal(sql.exec("SELECT COUNT(*) AS n FROM ledger WHERE owner = ?", "phone").toArray()[0].n, 1);

      // A lost response or repeated pay tap uses the same id; the result and inventory stay the same.
      const repeated = quota.pond("phone", day, now + 1, rules, [op], prices, 300);
      assert.deepEqual(repeated, bought);
      assert.deepEqual(quota.wallet("phone", day, now + 1, rules), balance);
      assert.equal(sql.exec("SELECT COUNT(*) AS n FROM ledger WHERE owner = ?", "phone").toArray()[0].n, 1);
    } finally {
      db.close();
    }
  });
}

test("a purchase retried after the removed cap still needs enough credits", () => {
  const { db, quota, sql } = fixture();
  try {
    sql.exec("INSERT INTO pond_ops (owner, id, result, at) VALUES ('phone', 'old-food', 'enough', ?)", now - 1000);
    const result = quota.pond("phone", day, now, { ...rules, dailyFree: 0 }, [{ id: "old-food", kind: "buy_food" }], prices, 300);
    assert.equal(result.results["old-food"], "not_enough");
    assert.equal(result.state.boughtFood, 0);
    assert.equal(sql.exec("SELECT COUNT(*) AS n FROM ledger").toArray()[0].n, 0);
  } finally {
    db.close();
  }
});

test("signing an install in to an account carries its pond over, so no place closes again", () => {
  const { db, quota, sql } = fixture();
  try {
    // The install has played a while: the river is open, a creature waits, and a handful was bought.
    quota.pond("phone", day, now, rules, [
      { id: "r1", kind: "released", n: 15 },
      { id: "b1", kind: "buy_fish", look: "r" },
      { id: "b2", kind: "buy_food" },
      { id: "p1", kind: "pail" },
    ], prices, 300);
    const had = quota.pond("phone", day, now, rules, [], prices, 300).state;
    assert.equal(had.released, 15);

    sql.exec("INSERT INTO users (id, email, phone, emailVerified, pass, createdAt) VALUES ('u1', 'a@b.c', NULL, 1, 'x', ?)", now);
    quota.link("phone", "u1", day, now, rules);

    const mine = quota.pond("u:u1", day, now, rules, [], prices, 300).state;
    assert.equal(mine.released, had.released);
    assert.deepEqual(mine.waiting, had.waiting);
    assert.equal(mine.boughtFood, had.boughtFood);
    // Today's free pails are not given again by signing in.
    assert.equal(mine.pails, had.pails);
    // The install keeps no pond of its own, and its ops came along, so one still on its way is not done twice.
    assert.equal(sql.exec("SELECT COUNT(*) AS n FROM pond WHERE owner = 'phone'").toArray()[0].n, 0);
    assert.equal(sql.exec("SELECT result FROM pond_ops WHERE owner = 'u:u1' AND id = 'b1'").toArray()[0].result, "ok");
    const spent = sql.exec("SELECT COUNT(*) AS n FROM ledger WHERE owner = 'phone'").toArray()[0].n;
    quota.pond("u:u1", day, now + 1, rules, [{ id: "b1", kind: "buy_fish", look: "r" }], prices, 300);
    assert.equal(sql.exec("SELECT COUNT(*) AS n FROM ledger WHERE owner = 'u:u1'").toArray()[0].n, 0);
    assert.ok(spent > 0);
  } finally {
    db.close();
  }
});

test("a pond carried to an account that already has one keeps the further of the two", () => {
  const { db, quota, sql } = fixture();
  try {
    quota.pond("phone", day, now, rules, [{ id: "r1", kind: "released", n: 10 }, { id: "f1", kind: "buy_food" }], prices, 300);
    quota.pond("u:u1", day, now, rules, [{ id: "r2", kind: "released", n: 5 }, { id: "f2", kind: "buy_food" }], prices, 300);
    sql.exec("INSERT INTO users (id, email, phone, emailVerified, pass, createdAt) VALUES ('u1', 'a@b.c', NULL, 1, 'x', ?)", now);
    quota.link("phone", "u1", day, now, rules);
    const mine = quota.pond("u:u1", day, now, rules, [], prices, 300).state;
    // How far the places have opened is the further of the two, never the two added up.
    assert.equal(mine.released, 10);
    // What was bought is put together.
    assert.equal(mine.boughtFood, 2);
  } finally {
    db.close();
  }
});

test("the pond's ops are swept with the rest after a month", () => {
  const { db, quota, sql } = fixture();
  try {
    const old = now - 40 * 86400_000;
    sql.exec("INSERT INTO pond_ops (owner, id, result, at) VALUES ('phone', 'long-ago', 'ok', ?)", old);
    quota.pond("phone", day, now, rules, [{ id: "today", kind: "pail" }], prices, 300);
    quota.prune("2026-10-15", now - 31 * 86400_000);
    assert.equal(sql.exec("SELECT COUNT(*) AS n FROM pond_ops WHERE id = 'long-ago'").toArray()[0].n, 0);
    assert.equal(sql.exec("SELECT COUNT(*) AS n FROM pond_ops WHERE id = 'today'").toArray()[0].n, 1);
  } finally {
    db.close();
  }
});
