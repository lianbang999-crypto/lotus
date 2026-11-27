// 設定 on the web: what the usage card says of the credits, and the journal's lunar line when every day is marked.
import { test } from "node:test";
import assert from "node:assert/strict";
import { dayOf } from "../src/days.ts";
import { lunarLabel } from "../src/journal.ts";
import { creditsOf } from "../src/settings.ts";

test("the credits left are the day's allowance and what was bought, counted in questions", () => {
  assert.deepEqual(creditsOf({ limit: 50, used: 0, paid: 0, prices: { question: 3 } }), { total: 50, left: 16, usedUp: false });
  assert.deepEqual(creditsOf({ limit: 50, used: 48, paid: 0, prices: { question: 3 } }), { total: 2, left: 0, usedUp: true });
  assert.deepEqual(creditsOf({ limit: 50, used: 50, paid: 30, prices: { question: 3 } }), { total: 30, left: 10, usedUp: false });
  // More used than the day gave (a price raised meanwhile) never takes from what was bought.
  assert.deepEqual(creditsOf({ limit: 50, used: 53, paid: 6 }), { total: 6, left: 2, usedUp: false });
  assert.equal(creditsOf({ error: "unauthorized" }), null);
});

test("every lunar day is named only when asked; the first, the fifteenth and the holy days always are", () => {
  const plain = dayOf("2026-11-24"); // 十月十六, no holy day or 節氣
  assert.equal(lunarLabel(plain, "None"), null);
  assert.equal(lunarLabel(plain, "None", true)?.text, "十六");
  const fifteenth = dayOf("2026-11-23"); // 十月十五
  assert.equal(lunarLabel(fifteenth, "None")?.text, lunarLabel(fifteenth, "None", true)?.text);
  const term = dayOf("2026-11-22"); // 小雪
  assert.equal(lunarLabel(term, "None", true)?.text, "小雪");
});
