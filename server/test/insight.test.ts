import { test } from "node:test";
import assert from "node:assert/strict";
import { register } from "node:module";
import { DatabaseSync } from "node:sqlite";
import {
  cohorts, crashKey, crashOf, featureTotals, feedbackQueryOf, frequency, grantOf, periodOf, periodsTo, phonesBy, propShares, replyMail, retention,
  periodsWithin, rangeOf, sourceOf, stayedFeatures, sumBy, unitOf, usageReportOf, USAGE_KEYS,
} from "../src/insight.ts";

register("./durable-object-loader.mjs", import.meta.url);
const { Quota } = await import("../src/index.ts");

const now = Date.parse("2026-11-20T12:00:00+08:00");
const rules = { dailyFree: 50, memberMonthly: 900 };

function fixture() {
  const db = new DatabaseSync(":memory:");
  const sql = {
    exec(query: string, ...args: any[]) {
      // A column added after the table was made: the runtime runs it through exec as it does a script.
      if (query.includes("CREATE TABLE") || /^\s*ALTER/.test(query)) {
        db.exec(query);
        return { toArray: () => [] };
      }
      // Run at once, as the runtime does: a write whose cursor is never read still happens.
      const rows = db.prepare(query).all(...args);
      return { toArray: () => rows };
    },
  };
  return { db, quota: new Quota({ storage: { sql } } as any, {} as any) };
}

test("a usage report keeps known names, near days and whole counts, and nothing else", () => {
  const u = usageReportOf({
    days: [
      { day: "2026-11-20", counts: { "open:journal": 3, "BAD KEY": 2, "tab:home.minutes": 4.6, "neg": -1, "text:hello": "words" }, recited: 1080 },
      { day: "2026-11-20", counts: { "open:reader": 1 } },
      { day: "2025-01-01", counts: { "open:reader": 1 } },
      { day: "not a day" },
    ],
    props: { model: "Pixel 8", fontScale: 1.3, signedIn: true, nested: { a: 1 }, "Bad Key": "x" },
  }, now)!;
  assert.deepEqual(u.days, [{ day: "2026-11-20", counts: { "open:journal": 3, "tab:home.minutes": 5 }, recited: 1080 }]);
  assert.deepEqual(u.props, { model: "Pixel 8", fontScale: "1.3", signedIn: "true" });
  assert.equal(usageReportOf({}, now), null);
  const many = Object.fromEntries(Array.from({ length: USAGE_KEYS + 50 }, (_, i) => [`k${i}`, 1]));
  assert.equal(Object.keys(usageReportOf({ days: [{ day: "2026-11-20", counts: many }] }, now)!.days[0].counts).length, USAGE_KEYS);
});

test("a crash is known by its deepest cause and the app's own frame, not by its message", () => {
  const trace = [
    "java.lang.RuntimeException: Unable to start activity ComponentInfo{org.foyue.lotus/123}",
    "\tat android.app.ActivityThread.performLaunchActivity(ActivityThread.java:3644)",
    "Caused by: java.lang.IllegalStateException: index 42 out of range",
    "\tat kotlin.collections.ArraysKt.get(Arrays.kt:10)",
    "\tat org.foyue.lotus.feature.journal.Agenda.split(Agenda.kt:88)",
  ].join("\n");
  const again = trace.replace("index 42", "index 7").replace("Agenda.kt:88", "Agenda.kt:91");
  assert.equal(crashKey(trace).signature, crashKey(again).signature);
  assert.equal(crashKey(trace).title, "java.lang.IllegalStateException @ org.foyue.lotus.feature.journal.Agenda.split");
  assert.equal(crashOf({ trace: "" }, now), null);
  assert.equal(crashOf({ trace, at: now - 400 * 86400_000 }, now)!.at, now);
});

test("feature totals, phone properties and who came back are worked out from the rows", () => {
  const totals = featureTotals([
    { device: "a", counts: JSON.stringify({ "open:journal": 2, "open:reader": 1 }) },
    { device: "b", counts: JSON.stringify({ "open:journal": 5 }) },
    { device: "a", counts: "not json" },
  ]);
  assert.deepEqual(totals[0], { key: "open:journal", n: 7, phones: 2 });
  assert.deepEqual(totals[1], { key: "open:reader", n: 1, phones: 1 });
  const shares = propShares([{ device: "a", props: '{"look":"dunhuang"}' }, { device: "b", props: '{"look":"plain"}' }, { device: "c", props: '{"look":"plain"}' }]);
  assert.deepEqual(shares.look, [{ value: "plain", n: 2 }, { value: "dunhuang", n: 1 }]);
  const r = retention([
    { device: "a", day: "2026-11-01" }, { device: "a", day: "2026-11-09" },
    { device: "b", day: "2026-11-01" }, { device: "b", day: "2026-11-02" },
    { device: "c", day: "2026-11-19" },
  ], "2026-11-20");
  assert.deepEqual(r, [{ days: 1, of: 3, back: 2 }, { days: 7, of: 2, back: 1 }, { days: 30, of: 0, back: 0 }]);
});

test("the admin page's asks are read with care", () => {
  const q = feedbackQueryOf(new URLSearchParams("kind=bug&source=app&q=閃退&log=1&limit=9999"));
  assert.deepEqual([q.kind, q.source, q.q, q.withLog, q.limit, q.state], ["bug", "app", "閃退", true, 500, "open"]);
  assert.equal(feedbackQueryOf(new URLSearchParams("all=1")).state, "all");
  assert.equal(feedbackQueryOf(new URLSearchParams("kind=drop table")).kind, undefined);
  assert.deepEqual(grantOf({ owner: "0123456789abcdef0123456789abcdef", delta: 30, reason: "補償" }), { owner: "0123456789abcdef0123456789abcdef", delta: 30, reason: "補償" });
  assert.equal(grantOf({ owner: "0123456789abcdef0123456789abcdef", delta: 30, reason: "" }), null);
  assert.equal(grantOf({ owner: "x", delta: 30, reason: "r" }), null);
  assert.equal(grantOf({ owner: "0123456789abcdef0123456789abcdef", delta: 1.5, reason: "r" }), null);
  assert.match(replyMail(3, "好用", "謝謝你").text, /謝謝你[\s\S]*#3[\s\S]*好用/);
});

test("a phone's days are replaced by its latest totals and joined to its account, and show on the admin's pages", () => {
  const { quota } = fixture();
  const device = "0123456789abcdef0123456789abcdef";
  quota.usage(device, "", "0.3.2", { days: [{ day: "2026-11-20", counts: { "open:journal": 1 }, recited: 10 }], props: { model: "P" } }, now);
  quota.usage(device, "", "0.3.2", { days: [{ day: "2026-11-20", counts: { "open:journal": 4 }, recited: 108 }], props: { model: "P" } }, now);
  const user = quota.createUser("email", "a@b.org", "pass", now)!;
  quota.link(device, user, "2026-11-20", now, rules);
  quota.usage(device, user, "0.3.2", { days: [{ day: "2026-11-21", counts: { "open:reader": 2 }, recited: 0 }], props: { model: "P" } }, now);

  const phones = quota.phones(null, 0, 50);
  assert.equal(phones.total, 1);
  assert.equal(phones.items[0].days, 2);
  // The list of phones says what each was doing on its last day, without carrying all of its counts.
  assert.equal(phones.items[0].counts, undefined);
  assert.deepEqual(phones.items[0].doing, { opens: 0, secs: 0, top: [{ key: "open:reader", n: 2 }] });
  const accounts = quota.accounts("a@b", 0, 50);
  assert.equal(accounts.total, 1);
  assert.equal(accounts.items[0].phones, 1);
  assert.equal(accounts.items[0].lastDay, "2026-11-21");
  assert.equal(quota.accounts("100%_", 0, 50).total, 0);

  const detail = quota.userDetail(`u:${user}`, "2026-11-21", now, rules, "2026-10-22")!;
  assert.deepEqual((detail.features as any[]).map((f) => [f.key, f.n]), [["open:journal", 4], ["open:reader", 2]]);
  assert.equal((detail.activity as any[])[0].recited, 108);
  // A row a day a phone, newest first, so the admin page can say what was done on which day.
  assert.deepEqual((detail.days as any[]).map((r) => [r.day, r.device, r.recited, r.counts]), [
    ["2026-11-21", device, 0, JSON.stringify({ "open:reader": 2 })],
    ["2026-11-20", device, 108, JSON.stringify({ "open:journal": 4 })],
  ]);

  const insight = quota.insight("2026-10-22", "2026-11-21", "2026-11-15") as any;
  assert.equal(insight.features[0].key, "open:journal");
  assert.equal(insight.props.model[0].value, "P");

  quota.forgetUsage(device);
  assert.equal(quota.phones(null, 0, 50).total, 0);
});

test("credits given by hand are noted with their reason, and taking never goes below nothing", () => {
  const { quota } = fixture();
  const owner = "0123456789abcdef0123456789abcdef";
  assert.equal(quota.grant(owner, 30, "補償", "2026-11-20", now, rules).paid, 30);
  assert.equal(quota.grant(owner, -100, "收回", "2026-11-20", now, rules).paid, 0);
  const ledger = quota.userDetail(owner, "2026-11-20", now, rules, "2026-10-22")!.ledger as any[];
  assert.deepEqual(ledger.map((l) => [l.delta, l.kind, l.note]).sort(), [[-30, "admin", "收回"], [30, "admin", "補償"]]);
});

test("a stopped account loses its sessions and says why; a message's status reaches its post; a deleted one is gone", () => {
  const { quota } = fixture();
  const user = quota.createUser("phone", "+8613812345678", "pass", now)!;
  quota.startSession(user, "h", now);
  assert.equal(quota.disable(user, true, "刷兌換碼"), true);
  assert.equal(quota.sessionUser("h", now), null);
  assert.equal(quota.disabledWhy(user), "刷兌換碼");
  quota.disable(user, false, "");
  assert.equal(quota.disabledWhy(user), null);

  const f = { kind: "wish", text: "想要", contact: "a@b.org", version: "0.3.2", os: "", device: "", log: "", source: "app", open: true } as const;
  const id = quota.feedback(f, "ip", "2026-11-20", 20, now, "蓮友 ABCD", "0123456789abcdef0123456789abcdef")!;
  assert.equal(quota.feedbackEdit(id, { status: "doing", note: "下一版" }), true);
  assert.equal(quota.postsIn("pending", 10)[0].status, "doing");
  quota.feedbackReplied(id, "在做了", now);
  const listed = quota.feedbackList({ state: "all", withLog: false, from: 0, limit: 10, q: "想" });
  assert.equal(listed.total, 1);
  assert.equal(listed.items[0].note, "下一版");
  assert.equal(JSON.parse(String(listed.items[0].replies))[0].text, "在做了");
  assert.equal(quota.feedbackList({ state: "open", withLog: false, from: 0, limit: 10, q: "沒有" }).total, 0);
  quota.feedbackEdit(id, { status: "done" });
  assert.equal(quota.feedbackList({ state: "open", withLog: false, from: 0, limit: 10 }).total, 0);
  assert.equal(quota.feedbackDelete(id), true);
  assert.equal(quota.postsIn("pending", 10).length, 0);
  assert.equal(quota.feedbackList({ state: "all", withLog: false, from: 0, limit: 10 }).total, 0);
});

test("crashes are grouped by where they happened, and one phone cannot fill the table", () => {
  const { quota } = fixture();
  const c = crashOf({ trace: "java.lang.NullPointerException: x\n\tat org.foyue.lotus.A.b(A.kt:1)", version: "0.3.2" }, now)!;
  for (let i = 0; i < 25; i++) quota.crash("0123456789abcdef0123456789abcdef", "", c, "2026-11-20", 20);
  quota.crash("fedcba9876543210fedcba9876543210", "", c, "2026-11-20", 20);
  const groups = quota.crashGroups(now - 86400_000, 10) as any[];
  assert.equal(groups.length, 1);
  assert.equal(groups[0].n, 21);
  assert.equal(groups[0].phones, 2);
});

test("days are gathered into weeks from Monday, months and years, and phones are counted once a period", () => {
  assert.equal(periodOf("2026-11-27", "week"), "2026-11-23");
  assert.equal(periodOf("2026-11-23", "week"), "2026-11-23");
  assert.equal(periodOf("2026-11-22", "week"), "2026-11-16");
  assert.equal(periodOf("2026-11-27", "month"), "2026-11");
  assert.equal(periodOf("2026-11-27", "year"), "2026");
  assert.deepEqual(periodsTo("2026-02-10", "month", 3), ["2025-12", "2026-01", "2026-02"]);
  assert.deepEqual(periodsTo("2026-11-27", "week", 2), ["2026-11-16", "2026-11-23"]);
  assert.deepEqual(periodsTo("2026-11-27", "year", 2), ["2025", "2026"]);
  assert.equal(unitOf("month"), "month");
  assert.equal(unitOf("decade"), "day");
  assert.deepEqual(sumBy([{ day: "2026-11-24", n: 2 }, { day: "2026-11-27", n: 3 }, { day: "2026-11-20", n: 5 }, { day: "2025-01-01", n: 9 }], "week", ["2026-11-16", "2026-11-23"]), [5, 5]);
  const p = phonesBy([{ device: "a", day: "2026-11-24" }, { device: "a", day: "2026-11-25" }, { device: "b", day: "2026-11-25" }, { device: "a", day: "2026-11-17" }], "week");
  assert.equal(p.get("2026-11-23"), 2);
  assert.equal(p.get("2026-11-16"), 1);
});

test("how often phones are used, which week they came and who stayed are worked out from the days", () => {
  const rows = [
    { device: "a", day: "2026-11-02" }, { device: "a", day: "2026-11-03" }, { device: "a", day: "2026-11-10" }, { device: "a", day: "2026-11-24" },
    { device: "b", day: "2026-11-03" },
    { device: "c", day: "2026-11-25" },
  ];
  const f = frequency(rows, "2026-10-29", "2026-11-27");
  assert.deepEqual(f.map((x) => x.n), [2, 0, 1, 0, 0, 0, 0, 0, 0, 0]);
  const c = cohorts(rows, "2026-11-27", 4);
  assert.deepEqual(c.map((x) => x.week), ["2026-11-02", "2026-11-09", "2026-11-16", "2026-11-23"]);
  assert.deepEqual(c[0], { week: "2026-11-02", size: 2, back: [2, 1, 0, 1] });
  assert.deepEqual(c[3], { week: "2026-11-23", size: 1, back: [1] });
  assert.deepEqual(c[1], { week: "2026-11-09", size: 0, back: [0, 0, 0] });
  const s = stayedFeatures([
    { device: "a", day: "2026-11-02", counts: '{"open:journal":1,"book:wenchao":2}' },
    { device: "a", day: "2026-11-10", counts: '{"open:journal":1}' },
    { device: "b", day: "2026-11-03", counts: '{"open:shop":1,"book:daan":1}' },
    { device: "c", day: "2026-11-25", counts: '{"open:journal":1}' },
  ], "2026-11-27", 1);
  assert.equal(s.stayed, 1);
  assert.equal(s.left, 1);
  assert.deepEqual(s.items[0], { key: "open:journal", stayed: 1, left: 0 });
  assert.ok(s.items.some((i) => i.key === "book:*" && i.stayed === 1 && i.left === 1));
  assert.equal(s.items.at(-1)!.key, "open:shop");
});

test("each day's sums outlive the rows they came from, and a period's phones are never fewer once noted", () => {
  const { db, quota } = fixture();
  const dayOf = (ms: number) => new Date(ms + 8 * 3600_000).toISOString().slice(0, 10);
  const today = dayOf(now);
  const ago = (n: number) => dayOf(now - n * 86400_000);
  for (const [device, day] of [["a", today], ["b", today], ["a", ago(8)], ["c", ago(40)]]) {
    quota.usage(device.repeat(32), "", "0.3.6", { days: [{ day, counts: { "app.open": 1 }, recited: 100 }], props: {} }, now);
  }
  db.prepare("INSERT INTO installs (ip, day, n) VALUES ('x', ?, 3)").run(ago(40));
  db.prepare("INSERT INTO installs (ip, day, n) VALUES ('x', ?, 2)").run(today);
  // Twenty days ago the install of forty days ago was still among the rows; then the rows of a month back go.
  quota.rollup(now - 20 * 86400_000);
  quota.prune(ago(31), now - 31 * 86400_000);
  quota.rollup(now);
  assert.equal(db.prepare("SELECT COUNT(*) AS n FROM installs").get()!.n, 1);
  const month = quota.series("month", today);
  assert.equal(month.periods.length, 12);
  assert.equal(month.periods.at(-1), today.slice(0, 7));
  const total = (xs: number[]) => xs.reduce((a, b) => a + b, 0);
  assert.equal(total(month.sums.installs), 5);
  assert.equal(total(month.sums["use:recited"]), 400);
  assert.equal(total(month.sums.new), 3);
  assert.equal(month.phones.reporting.at(-1), 2);
  const day = quota.series("day", today);
  assert.equal(day.periods.length, 30);
  assert.equal(day.phones.reporting.at(-1), 2);
  assert.equal(total(day.sums.new), 2);
  const year = quota.series("year", today);
  assert.deepEqual(year.periods, [today.slice(0, 4)]);
  assert.equal(year.phones.reporting[0], 3);
  // A phone's reports deleted leave the period as it was noted.
  quota.forgetUsage("b".repeat(32));
  quota.rollup(now);
  assert.equal(quota.series("year", today).phones.reporting[0], 3);
});

test("a download's source is kept to a plain name and counted by the day, the sums following it", () => {
  assert.equal(sourceOf("www.Google.com"), "google.com");
  assert.equal(sourceOf("qun1"), "qun1");
  assert.equal(sourceOf("line群"), "other");
  assert.equal(sourceOf(null), "unknown");
  const { quota } = fixture();
  const day = new Date(now + 8 * 3600_000).toISOString().slice(0, 10);
  quota.downloaded(day, "lotus-0.3.5.apk", "wechat");
  quota.downloaded(day, "lotus-0.3.5.apk", "wechat");
  quota.downloaded(day, "lotus-0.3.5.apk");
  quota.rollup(now);
  const s = quota.series("month", day);
  assert.equal(s.sums["dlfrom:wechat"].at(-1), 2);
  assert.equal(s.sums["dlfrom:unknown"].at(-1), 1);
  assert.equal(s.sums.downloads.at(-1), 3);
});

test("the page looks back 7, 30, 90 or 365 days, in whichever unit is chosen", () => {
  assert.equal(rangeOf("90"), 90);
  assert.equal(rangeOf("45"), 30);
  assert.equal(rangeOf(null), 30);
  assert.equal(periodsWithin("2026-11-27", "day", 7).length, 7);
  assert.equal(periodsWithin("2026-11-27", "day", 365).length, 365);
  assert.deepEqual(periodsWithin("2026-11-27", "week", 7), ["2026-11-16", "2026-11-23"]);
  assert.deepEqual(periodsWithin("2026-11-27", "month", 90), ["2026-08", "2026-09", "2026-10", "2026-11"]);
  assert.deepEqual(periodsWithin("2026-11-27", "year", 365), ["2025", "2026"]);
  const { quota } = fixture();
  assert.equal(quota.series("week", "2026-11-20", 90).periods.length, 14);
});
