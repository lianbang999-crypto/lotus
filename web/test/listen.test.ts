// 聽 on the web held to the app's own cases (ListenLiveTest, ListenCatalogTest, DiscTest): the catalog read as the
// site writes it, each part of an audio name encoded on its own, places kept as the phone keeps them, and 晝夜六時 on
// the same timetable, so a browser and a phone tuned in at one moment hear the same.
//
//   node --experimental-strip-types --test web/test/listen.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import {
  LiveSchedule, type LiveSpot, type Series, audioUrl, chinaHour, clock, heard, labelOf, length, parseCatalog, placeToKeep, readMemory,
  recordOf, resumeFrom, sameLane, watchOf, withHeard, withPlace, writeMemory,
} from "../src/listen.ts";

test("the catalog is read as the site writes it", () => {
  const series = parseCatalog(`{"name":"佛乐","generatedAt":"2026-07-02","totalEpisodes":2,"series":[
    {"id":"amtj","title":"《佛说阿弥陀经》","cat":"讲经","count":1,"totalDur":100,"bucket":"daan",
     "episodes":[{"i":0,"title":"第1讲","key":"阿弥陀经/第1讲.mp3","dur":100,"size":2048}]},
    {"id":"empty","title":"没有集","cat":"讲经","bucket":"daan","episodes":[]}]}`);
  assert.deepEqual(series.map((s) => s.id), ["amtj"]);
  assert.deepEqual(series[0].episodes[0], { title: "第1讲", key: "阿弥陀经/第1讲.mp3", dur: 100, size: 2048 });
});

test("every part of an audio name is encoded on its own", () => {
  assert.equal(audioUrl("fohao", "佛号.mp3"), "https://foyue.org/audio/fohao/%E4%BD%9B%E5%8F%B7.mp3");
  assert.equal(audioUrl("daan", "《经》/第 01 讲.mp3"), "https://foyue.org/audio/daan/%E3%80%8A%E7%BB%8F%E3%80%8B/%E7%AC%AC%2001%20%E8%AE%B2.mp3");
});

test("a place at the very end is the start next time, and going back starts a little before", () => {
  assert.equal(placeToKeep(60_000, 100_000), 60_000);
  assert.equal(placeToKeep(96_000, 100_000), 0);
  assert.equal(placeToKeep(60_000, -1), 60_000);
  assert.equal(placeToKeep(-5, 100_000), 0);
  assert.equal(resumeFrom(60_000), 57_000);
  assert.equal(resumeFrom(1_000), 0);
  assert.equal(clock(5_000), "0:05");
  assert.equal(clock(750_000), "12:30");
  assert.equal(clock(3_725_000), "1:02:05");
  assert.equal(length(5_400), "2 小時");
  assert.equal(length(61), "2 分鐘");
});

test("what 聽 remembers is the app's own JSON, read either way, and a copy that cannot be read is no memory", () => {
  // As kotlinx writes it, defaults left out.
  const phone = readMemory(`{"last":"amtj","places":{"amtj":{"key":"a/1.mp3","at":61000},"wlsjy":{"key":"w/3.mp3"}},"heard":{"amtj":["a/0.mp3"]}}`);
  assert.equal(phone.speed, 1);
  assert.equal(phone.places.wlsjy.at, 0);
  assert.ok(heard(phone, "amtj", "a/0.mp3"));
  const next = withHeard(withPlace(phone, "wlsjy", "w/4.mp3", 1234.6), "wlsjy", "w/3.mp3");
  assert.equal(next.last, "wlsjy");
  assert.deepEqual(next.places.amtj, { key: "a/1.mp3", at: 61000 });
  assert.deepEqual(readMemory(writeMemory(next)), next);
  assert.equal(withHeard(next, "wlsjy", "w/3.mp3"), next);
  assert.deepEqual(readMemory("{not json"), { last: null, speed: 1, places: {}, heard: {} });
  assert.equal(readMemory(`{"speed":3}`).speed, 1);
  assert.equal(readMemory(`{"speed":1.25}`).speed, 1.25);
});

test("each series has its record, its label turned the same way the app turns it", () => {
  assert.equal(recordOf("amtj", "讲经").label, "basket");
  assert.equal(recordOf("gjszs", "讲经").label, "sunset");
  assert.equal(recordOf("a-new-sutra", "讲经").label, "pond");
  assert.equal(labelOf("問答"), "trees");
  assert.equal(labelOf("新类"), "music");
  // Worked out with Java's own int arithmetic, as the app's Kotlin does it.
  assert.equal(recordOf("amtj", "讲经").turn, 189);
  assert.equal(recordOf("wlsjy", "讲经").turn, 242);
  assert.equal(recordOf("念佛", "课诵").turn, 129);
});

// 晝夜六時, the app's ListenLiveTest.

const series = (id: string, cat: string, ...minutes: number[]): Series => ({
  id, title: id, cat, totalDur: minutes.reduce((a, b) => a + b, 0) * 60, bucket: "b",
  episodes: minutes.map((m, i) => ({ title: `${id}-${i}`, key: `${id}/${i}.mp3`, dur: m * 60, size: 1 })),
});
const catalog = [
  series("sutra", "讲经", 90, 90, 90),
  series("story", "故事", 10, 10, 10),
  series("life", "传记", 20),
  series("ask", "问答", 30, 30),
  series("chant", "课诵", 25, 15),
];
const live = new LiveSchedule(catalog);
const hour = 3_600_000;
const minute = 60_000;
/** China's clock: [day] days after the epoch, [h]:[m]. */
const china = (day: number, h: number, m = 0) => day * 24 * hour + h * hour + m * minute - 8 * hour;

test("the six watches of four hours", () => {
  assert.deepEqual([2, 5, 6, 9, 10, 13, 14, 17, 18, 21, 22, 23].map(watchOf), [5, 5, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4]);
  assert.equal(watchOf(0), 4);
  assert.equal(chinaHour(china(3, 6)), 6);
  assert.equal(chinaHour(china(3, 23, 59)), 23);
});

test("each watch plays its own kind, and everyone hears the same at the same moment", () => {
  assert.equal(live.at(china(100, 7))!.series.id, "sutra");
  assert.equal(live.at(china(100, 19))!.series.id, "sutra");
  assert.ok(["story", "life"].includes(live.at(china(100, 11))!.series.id));
  assert.equal(live.at(china(100, 15))!.series.id, "ask");
  assert.equal(live.at(china(100, 23))!.series.id, "chant");
  assert.equal(live.at(china(100, 3))!.series.id, "chant");
  const a = live.at(china(321, 8, 17))!;
  const b = new LiveSchedule(catalog.map((s) => ({ ...s }))).at(china(321, 8, 17))!;
  assert.deepEqual([a.series.id, a.index, a.offsetMs], [b.series.id, b.index, b.offsetMs]);
  const m1 = live.at(china(100, 6, 10))!;
  const m2 = live.at(china(100, 6, 11))!;
  assert.equal(m1.index, m2.index);
  assert.equal(m1.offsetMs + minute, m2.offsetMs);
});

test("the evening takes the lectures up where the morning left them, and the night is one tape", () => {
  const along = (s: LiveSpot) => s.index * 90 * minute + s.offsetMs;
  assert.equal(along(live.at(china(100, 18))!), (along(live.at(china(100, 9, 59))!) + minute) % (270 * minute));
  assert.ok(sameLane(4, 5));
  assert.ok(!sameLane(0, 1));
  assert.ok(sameLane(0, 3));
  const night = (s: LiveSpot) => (s.index === 0 ? 0 : 25 * minute) + s.offsetMs;
  const before = live.at(china(100, 1, 59))!;
  const after = live.at(china(100, 2, 0))!;
  assert.equal(night(after), (night(before) + minute) % (40 * minute));
  assert.deepEqual([before.watch, after.watch], [4, 5]);
});

test("what follows runs on in the same lane", () => {
  const queue = live.from(china(100, 11), 5);
  assert.equal(queue.length, 6);
  assert.ok(queue.every((q) => ["story", "life"].includes(q.series.id)));
  assert.ok(queue.slice(1).every((q) => q.offsetMs === 0));
  assert.deepEqual([queue[0].series.id, queue[0].index], [queue[4].series.id, queue[4].index]);
  const more = live.after(queue[queue.length - 1], 2);
  assert.deepEqual([more[0].series.id, more[0].index], [queue[2].series.id, queue[2].index]);
});

test("an unknown kind plays in the afternoon, an empty lane plays from everything, and silence is left out", () => {
  const odd = new LiveSchedule([...catalog, series("new", "新类", 60)]);
  const ids = new Set(Array.from({ length: 240 }, (_, k) => odd.at(china(7, 14) + k * minute)!.series.id));
  assert.ok(ids.has("new"));
  const few = new LiveSchedule([series("sutra", "讲经", 60)]);
  assert.equal(few.at(china(5, 23))!.series.id, "sutra");
  assert.equal(few.at(china(5, 12))!.series.id, "sutra");
  const s = new LiveSchedule([series("sutra", "讲经", 0, 30, 0)]);
  for (let k = 0; k < 50; k++) assert.equal(s.at(china(9, 6) + k * 7 * minute)!.index, 1);
  assert.ok(new LiveSchedule([]).empty);
  assert.equal(new LiveSchedule([]).at(china(1, 1)), null);
  assert.deepEqual(new LiveSchedule([series("x", "讲经", 0)]).from(china(1, 1), 3), []);
  const early = live.at(-5 * 24 * hour + 3 * hour)!;
  assert.ok(early.offsetMs >= 0 && early.offsetMs < early.series.episodes[early.index].dur * 1_000);
});

test("the day ahead is the watch on, then the five after it", () => {
  const now = china(200, 11, 25);
  const day = live.ahead(now);
  assert.deepEqual(day.map((d) => d.spot.watch), [1, 2, 3, 4, 5, 0]);
  assert.equal(day[0].from, china(200, 10));
  assert.equal(day[0].spot.offsetMs, live.at(now)!.offsetMs);
  for (let k = 1; k < day.length; k++) assert.equal(day[k].from - day[k - 1].from, 4 * hour);
  assert.equal(day[5].from, china(201, 6));
  assert.equal(day[2].spot.index, live.at(china(200, 18))!.index);
  const small = live.ahead(china(50, 1, 30));
  assert.equal(small[0].from, china(49, 22));
  assert.deepEqual([small[0].spot.watch, small[1].spot.watch], [4, 5]);
  assert.equal(small[1].from, china(50, 2));
  assert.deepEqual(new LiveSchedule([]).ahead(china(50, 1)), []);
});
