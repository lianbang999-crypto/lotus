// The web's calendar held to the app's: the same tables (read from the Kotlin files themselves) and the app's own
// test cases (RecurrenceTest, LunarTest, SolarTermsTest), so a day never falls differently on the phone and the web.
//
//   node --experimental-strip-types --test web/test/*.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import {
  TERMS, YEARS, dayOf, holyDayOn, isFastDay, isoOf, lunarOf, lunarToDay, nextOnOrAfter, occurrences, solarTermOn, weekday, type Repeat,
} from "../src/days.ts";

const kotlin = (path: string) => readFileSync(fileURLToPath(new URL(`../../app/src/main/java/org/foyue/lotus/${path}`, import.meta.url)), "utf8");
const d = dayOf;
const iso = (days: number[]) => days.map(isoOf);
const sched = (start: string, repeat: Repeat, until?: string) => ({ start: d(start), repeat, until: until ? d(until) : null });
const lunar = (y: number, m: number, day: number, leap = false) => lunarToDay(y, m, day, leap)!;

test("the lunar and solar-term tables are the app's, entry for entry", () => {
  const lunarKt = kotlin("core/Lunar.kt");
  const years = [...lunarKt.slice(lunarKt.indexOf("intArrayOf(")).matchAll(/0x([0-9a-f]{5})/g)].map((m) => parseInt(m[1], 16));
  assert.deepEqual(YEARS, years);
  const termsKt = kotlin("core/SolarTerms.kt");
  const terms = [...termsKt.slice(termsKt.indexOf("private val TABLE")).matchAll(/"([0-9a-f]{30})"/g)].map((m) => m[1]);
  assert.deepEqual(TERMS, terms);
});

test("weekdays count from Monday as java.time does", () => {
  assert.equal(weekday(d("2026-10-21")), 3);
  assert.equal(weekday(d("2026-11-22")), 7);
  assert.equal(weekday(d("1970-01-01")), 4);
  assert.equal(weekday(d("1969-12-29")), 1);
});

test("lunar dates, as LunarTest has them", () => {
  const l = (s: string) => {
    const x = lunarOf(d(s))!;
    return [x.year, x.month, x.day, x.leap];
  };
  assert.deepEqual(l("2024-02-10"), [2024, 1, 1, false]);
  assert.deepEqual(l("2025-01-29"), [2025, 1, 1, false]);
  assert.deepEqual(l("2026-02-17"), [2026, 1, 1, false]);
  assert.deepEqual(l("2027-02-06"), [2027, 1, 1, false]);
  assert.deepEqual(l("2027-02-05"), [2026, 12, 29, false]);
  assert.deepEqual(l("2026-06-19"), [2026, 5, 5, false]);
  assert.deepEqual(l("2026-09-25"), [2026, 8, 15, false]);
  assert.deepEqual(l("2026-10-28"), [2026, 9, 19, false]);
  assert.equal(isoOf(lunar(2026, 9, 19)), "2026-10-28");
  assert.equal(lunarOf(d("1899-12-31")), null);
});

test("solar terms, as SolarTermsTest has them", () => {
  assert.equal(solarTermOn(d("2026-01-05")), "小寒");
  assert.equal(solarTermOn(d("2026-02-04")), "立春");
  assert.equal(solarTermOn(d("2026-04-05")), "清明");
  assert.equal(solarTermOn(d("2026-06-21")), "夏至");
  assert.equal(solarTermOn(d("2026-11-07")), "立冬");
  assert.equal(solarTermOn(d("2026-12-22")), "冬至");
  assert.equal(solarTermOn(d("2026-11-08")), null);
  assert.equal(solarTermOn(d("1899-12-22")), null);
  assert.equal(solarTermOn(d("2101-01-05")), null);
});

test("holy days and fast days", () => {
  assert.equal(holyDayOn(d("2026-10-28"))?.short, "觀音出家");
  // 地藏菩薩聖誕 on 七月三十, kept on the 廿九 of a short seventh month.
  for (let y = 2020; y <= 2040; y++) assert.equal(holyDayOn(lunar(y, 7, 30))?.short, "地藏聖誕", String(y));
  assert.equal(holyDayOn(lunar(2025, 6, 19, true)), null);
  assert.ok(isFastDay(lunar(2026, 10, 1), "Ten"));
  assert.ok(!isFastDay(lunar(2026, 10, 1), "Six"));
  assert.ok(isFastDay(lunar(2026, 10, 15), "Six"));
  assert.ok(!isFastDay(lunar(2026, 10, 15), "None"));
});

test("repeats, as RecurrenceTest has them", () => {
  assert.deepEqual(iso(occurrences(sched("2026-10-25", "None"), d("2026-10-01"), d("2026-10-31"))), ["2026-10-25"]);
  assert.equal(nextOnOrAfter(sched("2026-10-25", "None"), d("2026-10-26")), null);
  assert.deepEqual(iso(occurrences(sched("2026-10-20", "Daily", "2026-10-22"), d("2026-10-01"), d("2026-10-31"))), ["2026-10-20", "2026-10-21", "2026-10-22"]);
  const weekly = sched("2026-10-21", "Weekly");
  assert.deepEqual(iso(occurrences(weekly, d("2026-10-19"), d("2026-11-08"))), ["2026-10-21", "2026-10-28", "2026-11-04"]);
  assert.equal(nextOnOrAfter(weekly, d("2026-12-30")), d("2026-12-30"));
  assert.notEqual(nextOnOrAfter(weekly, d("2026-12-31")), d("2026-12-31"));
  assert.deepEqual(iso(occurrences(sched("2026-01-31", "Monthly"), d("2026-01-01"), d("2026-09-15"))),
    ["2026-01-31", "2026-03-31", "2026-05-31", "2026-07-31", "2026-08-31"]);
  const leap = sched("2024-02-29", "Yearly");
  assert.equal(isoOf(nextOnOrAfter(leap, d("2024-03-01"))!), "2028-02-29");
  assert.deepEqual(iso(occurrences(leap, d("2024-01-01"), d("2031-12-31"))), ["2024-02-29", "2028-02-29"]);
  assert.equal(isoOf(nextOnOrAfter(sched("2026-10-25", "Daily"), d("2026-01-01"))!), "2026-10-25");
});

test("lunar repeats, as RecurrenceTest has them", () => {
  const start = lunar(2026, 9, 15);
  const monthly = { start, repeat: "LunarMonthly" as Repeat, until: null };
  assert.deepEqual(occurrences(monthly, start, start + 100), [start, lunar(2026, 10, 15), lunar(2026, 11, 15), lunar(2026, 12, 15)]);
  const y2025 = { start: lunar(2025, 6, 15), repeat: "LunarMonthly" as Repeat, until: null };
  assert.equal(nextOnOrAfter(y2025, lunar(2025, 6, 16)), lunar(2025, 6, 15, true));
  const thirtieth = { start: lunar(2026, 11, 30), repeat: "LunarMonthly" as Repeat, until: null };
  assert.equal(isoOf(nextOnOrAfter(thirtieth, lunar(2026, 12, 1))!), "2027-02-05");
  // 初一十五 keeps its own two days, not the day it was written on.
  const twice = { start: lunar(2026, 9, 21), repeat: "LunarTwiceMonthly" as Repeat, until: null };
  assert.deepEqual(occurrences(twice, twice.start, twice.start + 70).slice(0, 4),
    [lunar(2026, 10, 1), lunar(2026, 10, 15), lunar(2026, 11, 1), lunar(2026, 11, 15)]);
  assert.equal(occurrences(twice, lunar(2026, 11, 1), lunar(2026, 11, 30)).length, 2);
  assert.equal(nextOnOrAfter({ start: lunar(2026, 10, 1), repeat: "LunarTwiceMonthly", until: null }, lunar(2026, 10, 1)), lunar(2026, 10, 1));
  assert.equal(nextOnOrAfter({ start: lunar(2025, 1, 1), repeat: "LunarTwiceMonthly", until: null }, lunar(2025, 6, 16)), lunar(2025, 6, 1, true));
  assert.deepEqual(occurrences({ ...twice, until: lunar(2026, 10, 14) }, twice.start, twice.start + 70), [lunar(2026, 10, 1)]);
  const yearly = sched("2026-10-28", "LunarYearly");
  const next = lunarOf(nextOnOrAfter(yearly, d("2026-10-29"))!)!;
  assert.deepEqual([next.year, next.month, next.day], [2027, 9, 19]);
  assert.equal(nextOnOrAfter(yearly, d("2026-11-28")) === d("2026-11-28"), false);
  const june = { start: lunar(2024, 6, 19), repeat: "LunarYearly" as Repeat, until: null };
  assert.deepEqual(occurrences(june, lunar(2025, 1, 1), lunar(2025, 12, 1)), [lunar(2025, 6, 19)]);
});
