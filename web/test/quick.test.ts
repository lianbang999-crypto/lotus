// Quick add's hearing held to the app's: every case of app/src/test/…/core/QuickParseTest.kt, the same words and
// the same days, so a line typed on the web is placed as the phone would place it.
//
//   node --experimental-strip-types --test web/test/quick.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { dayOf, lunarOf, lunarToDay } from "../src/days.ts";
import { parse } from "../src/quick.ts";

// A Friday.
const today = dayOf("2026-10-30");
const p = (text: string) => parse(text, today);
const d = dayOf;

test("a time makes an event and leaves the title", () => {
  const g = p("明早8點看醫生");
  assert.equal(g.kind, "event");
  assert.equal(g.date, today + 1);
  assert.equal(g.time, 8 * 60);
  assert.equal(g.title, "看醫生");
  assert.equal(p("下午三點半 共修").time, 15 * 60 + 30);
  assert.equal(p("19:30 法會").time, 19 * 60 + 30);
  assert.equal(p("今晚8點打電話給媽媽").time, 20 * 60);
  assert.equal(p("今晚8點打電話給媽媽").title, "打電話給媽媽");
  assert.equal(p("中午12點一刻吃飯").time, 12 * 60 + 15);
});

test("day words give the date", () => {
  assert.equal(p("後天交報告").date, today + 2);
  assert.equal(p("11月3日 繳費").date, d("2026-11-03"));
  assert.equal(p("十月十五號 補記放生").date, d("2026-10-15"));
  assert.equal(p("週一開會").date, d("2026-11-02"));
  assert.equal(p("星期五 買香").date, today);
  assert.equal(p("下週五 回診").date, d("2026-11-06"));
  assert.equal(p("20號 繳電費").date, d("2026-10-20"));
  assert.equal(p("20號 繳電費").title, "繳電費");
});

test("the rest is a to-do, a gathering or a diary", () => {
  const todo = p("記得買香");
  assert.equal(todo.kind, "todo");
  assert.equal(todo.title, "買香");
  assert.equal(todo.date, null);
  assert.equal(todo.time, null);
  assert.equal(p("週日共修").kind, "event");
  const words = "今天念佛的時候心比較靜，想起師父說的話，覺得要更珍惜每一天的時間，好好用功，不再浪費。";
  assert.equal(p(words).kind, "diary");
  assert.equal(p(words).title, words);
  assert.equal(p("早課\n晚課").kind, "diary");
});

test("a reminder asked for is heard", () => {
  const morning = p("明天早上六點提醒我做早課");
  assert.equal(morning.kind, "event");
  assert.equal(morning.title, "做早課");
  assert.equal(morning.time, 6 * 60);
  assert.equal(morning.remind, 0);
  const after = p("明天六點做早課，提醒我");
  assert.equal(after.title, "做早課");
  assert.equal(after.remind, 0);
  const ahead = p("明天三點看醫生，提前一小時提醒我。");
  assert.equal(ahead.title, "看醫生");
  assert.equal(p("下午三點看醫生，提前半小时").time, 15 * 60);
  assert.equal(ahead.time, 3 * 60);
  assert.equal(ahead.remind, 60);
  assert.equal(p("下午三點看醫生，提前半小时").remind, 30);
  assert.equal(p("下午三點開會提前兩天提醒").remind, 2880);
  const noHour = p("提醒我買香");
  assert.equal(noHour.title, "買香");
  assert.equal(noHour.time, null);
  assert.equal(noHour.remind, 0);
  assert.equal(p("明天六點做早課").remind, null);
  assert.equal(p("明天六點做早課，不用提醒我").remind, null);
});

test("a passage stays a passage whatever it mentions", () => {
  const words = "今天早上八點起床，" + "念佛的時候心比較靜，想起師父說的話，覺得要更珍惜每一天的時間。".repeat(3) + "提醒我自己。";
  const diary = p(words);
  assert.equal(diary.kind, "diary");
  assert.equal(diary.title, words);
  assert.equal(diary.remind, null);
});

test("nothing recognised leaves the line as it is", () => {
  assert.equal(p("八正道").title, "八正道");
  assert.equal(p("八正道").time, null);
  assert.equal(p("25:70 會").time, null);
});

test("more ways of saying the day", () => {
  assert.equal(p("三天後 回電").date, d("2026-11-02"));
  assert.equal(p("週末 大掃除").date, d("2026-10-31"));
  assert.equal(p("下週末 爬山").date, d("2026-11-07"));
  assert.equal(p("下個月5號 繳費").date, d("2026-11-05"));
  assert.equal(p("下個月5號 繳費").title, "繳費");
});

test("lunar days are the next such day", () => {
  assert.equal(p("初一 去寺裡").date, d("2026-11-09"));
  assert.equal(p("初一 去寺裡").title, "去寺裡");
  assert.equal(p("十五 放生").date, d("2026-11-23"));
  assert.equal(p("廿三 拜佛").date, d("2026-11-01"));
  assert.equal(p("臘月初八 煮粥").date, lunarToDay(2026, 12, 8));
  const guanyin = p("農曆九月十九 觀音出家日").date!;
  const l = lunarOf(guanyin)!;
  assert.deepEqual([l.month, l.day], [9, 19]);
  assert.ok(guanyin > today);
  assert.equal(p("十月十五號 補記").date, d("2026-10-15"));
  assert.equal(p("八點十五分 開會").time, 8 * 60 + 15);
  assert.equal(p("八點十五分 開會").date, null);
  assert.equal(p("十五個人吃飯").date, null);
});

/** The first day on or after today that is lunar [day] (of [month], when given). */
function nextLunar(day: number, month: number | null = null): number {
  for (let x = today; ; x++) {
    const l = lunarOf(x)!;
    if (!l.leap && l.day === day && (month === null || l.month === month)) return x;
  }
}

test("what repeats plainly is heard", () => {
  const weekly = p("每週三共修");
  assert.equal(weekly.repeat, "Weekly");
  assert.equal(weekly.date, d("2026-11-04"));
  assert.equal(weekly.title, "共修");
  assert.equal(weekly.kind, "event");
  assert.equal(p("每星期五 買香").date, today);
  assert.equal(p("每個禮拜天去寺院").date, d("2026-11-01"));

  const daily = p("每天早上6點念佛");
  assert.equal(daily.repeat, "Daily");
  assert.equal(daily.date, today);
  assert.equal(daily.time, 6 * 60);
  assert.equal(daily.title, "念佛");
  assert.equal(p("每晚八點晚課").time, 20 * 60);
  assert.equal(p("天天拜佛").repeat, "Daily");

  const rent = p("每月15號繳房租");
  assert.equal(rent.repeat, "Monthly");
  assert.equal(rent.date, d("2026-11-15"));
  assert.equal(rent.title, "繳房租");
  assert.equal(p("每個月30日 繳電費").date, d("2026-10-30"));
  assert.equal(p("每月31號對帳").date, d("2026-10-31"));

  const bow = p("每月初一拜佛");
  assert.equal(bow.repeat, "LunarMonthly");
  assert.equal(bow.date, nextLunar(1));
  assert.equal(bow.title, "拜佛");
  assert.equal(p("每逢十五放生").date, nextLunar(15));
  assert.equal(p("農曆每月廿三 誦經").repeat, "LunarMonthly");

  // 初一十五 is one repeat of its own, however it is said, and begins on whichever of the two comes first.
  const fast = p("初一十五吃素");
  assert.equal(fast.repeat, "LunarTwiceMonthly");
  assert.equal(fast.date, Math.min(nextLunar(1), nextLunar(15)));
  assert.equal(fast.title, "吃素");
  assert.equal(fast.unsure, false);
  for (const line of ["每逢初一十五吃素", "每月初一十五吃素", "農曆初一、十五吃素", "初一和十五吃素"]) {
    assert.equal(p(line).repeat, "LunarTwiceMonthly", line);
    assert.equal(p(line).title, "吃素", line);
  }

  const birthday = p("每年三月八日 媽媽生日");
  assert.equal(birthday.repeat, "Yearly");
  assert.equal(birthday.date, d("2027-03-08"));
  assert.equal(birthday.title, "媽媽生日");
  const guanyin = p("每年農曆九月十九 觀音聖誕");
  assert.equal(guanyin.repeat, "LunarYearly");
  assert.equal(guanyin.date, nextLunar(19, 9));
  assert.equal(guanyin.title, "觀音聖誕");

  const evening = p("每週三晚上七點到九點共修");
  assert.deepEqual([evening.time, evening.endTime], [19 * 60, 21 * 60]);
  assert.equal(p("每天9點吃藥 提醒我").remind, 0);
  assert.equal(p("每週打掃佛堂").repeat, "Weekly");
  assert.equal(p("每週打掃佛堂").date, today);
});

test("a repeat the page cannot place keeps its words", () => {
  for (const line of ["每週一三五運動", "每週一到週五早課", "每兩週回診", "每月底繳房租", "每週末去放生", "每天三次吃藥", "每年九月", "每月初 對帳"]) {
    const g = p(line);
    assert.equal(g.repeat, "None", line);
    assert.equal(g.unsure, true, line);
  }
  assert.equal(p("每週一三五運動").title, "每週一三五運動");
  assert.equal(p("每週一三五早上7點運動").time, 7 * 60);
  assert.equal(p("每週一三五運動").date, null);
});

test("how a day felt is a diary", () => {
  assert.equal(p("今天很開心").kind, "diary");
  assert.equal(p("今天很開心").title, "今天很開心");
  assert.equal(p("覺得累了").kind, "diary");
  assert.equal(p("買開心果").kind, "todo");
  assert.equal(p("準備感恩節禮物").kind, "todo");
  assert.equal(p("下午三點開心聚餐").kind, "event");
});

test("a stretch of hours gives an end", () => {
  const t = d("2026-11-07");
  const of = (text: string) => parse(text, t);
  assert.deepEqual([of("下午兩點到四點共修").time, of("下午兩點到四點共修").endTime], [14 * 60, 16 * 60]);
  assert.equal(of("下午兩點到四點共修").title, "共修");
  assert.deepEqual([of("14:00-16:00開會").time, of("14:00-16:00開會").endTime], [14 * 60, 16 * 60]);
  assert.deepEqual([of("上午9點半到11點讀文鈔").time, of("上午9點半到11點讀文鈔").endTime], [9 * 60 + 30, 11 * 60]);
  assert.deepEqual([of("上午十一點到一點聚餐").time, of("上午十一點到一點聚餐").endTime], [11 * 60, 13 * 60]);
  assert.equal(of("明天2點到4點看牙醫").kind, "event");
  assert.equal(of("明天2點到4點看牙醫").date, t + 1);
  assert.equal(of("下午三點開會").endTime, null);
});

test("a stretch of days is whole days", () => {
  const t = d("2026-11-07");
  const of = (text: string) => parse(text, t);
  const retreat = of("11月10日到16日佛七");
  assert.equal(retreat.kind, "event");
  assert.equal(retreat.date, d("2026-11-10"));
  assert.equal(retreat.endDate, d("2026-11-16"));
  assert.equal(retreat.time, null);
  assert.equal(retreat.title, "佛七");
  assert.deepEqual([of("下週一到週五閉關").date, of("下週一到週五閉關").endDate], [d("2026-11-09"), d("2026-11-13")]);
  assert.deepEqual([of("明天到後天出差").date, of("明天到後天出差").endDate], [t + 1, t + 2]);
  assert.deepEqual([of("12月3日-5日法會").date, of("12月3日-5日法會").endDate], [d("2026-12-03"), d("2026-12-05")]);
  assert.equal(of("每週三共修").endDate, null);
});

test("a to-do for no day is on none", () => {
  const g = p("哪天要買香");
  assert.equal(g.kind, "todo");
  assert.equal(g.undated, true);
  assert.equal(g.date, null);
  assert.equal(g.title, "買香");
  assert.equal(p("有空打給媽媽").title, "打給媽媽");
  assert.equal(p("整理書架 不急").undated, true);
  assert.equal(p("整理書架 不急").title, "整理書架");
  assert.equal(p("明天有空打給媽媽").undated, false);
  assert.equal(p("有空").undated, false);
  assert.equal(p("買香").undated, false);
});

test("what the page cannot place is said", () => {
  assert.equal(p("每週三共修").unsure, false);
  assert.equal(p("每週一三五共修").unsure, true);
  assert.equal(p("隔週六去放生").unsure, true);
  assert.equal(p("月底繳房租").unsure, true);
  assert.equal(p("明天下午三點開會").unsure, false);
  assert.equal(p("買香").unsure, false);
  assert.equal(p("幫隔壁收包裹").unsure, false);
  assert.equal(p("11月10日到16日佛七").unsure, false);
});
