// 蓮寶's conversation on the web, held to the app's rules: the plain sentences carded with no model and the greetings
// sent to the small one, case for case from the app's OnPhoneTest; 關於我 chosen for a question as MemoryRank chooses;
// the sources of one turn numbered on as TurnSourcesTest says; and the loop itself, against a model that answers as
// it is told: a reading tool runs at once, a change waits on its card, nothing is written before the yes, and the
// outcome the model hears says the user confirmed it.
//
//   node --experimental-strip-types --test web/test/lotus.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { dayOf } from "../src/days.ts";
import { Journal } from "../src/journal.ts";
import { Engine, WINDOW_TURNS, aboutFor, isSmallTalk, onPhone, toLlm, tokensOf, windowOf } from "../src/lotus.ts";
import { type Change, SEP, recordRow } from "../src/rows.ts";
import { Talk, isCut, openCalls } from "../src/talk.ts";
import * as tools from "../src/tools.ts";
import type { Opened } from "../src/vault.ts";

const today = dayOf("2026-10-30"); // a Friday

const thing = (text: string) => {
  const c = onPhone(text, today);
  return c ? { name: c.name, ...JSON.parse(c.arguments) } : null;
};

test("a day and a time make an event here, with no model", () => {
  assert.deepEqual(thing("明天下午三點看醫生"), { name: "create_record", type: "event", title: "看醫生", date: "2026-10-31", time: "15:00" });
  assert.deepEqual(thing("11月3日 19:30 共修。"), { name: "create_record", type: "event", title: "共修", date: "2026-11-03", time: "19:30" });
});

test("a day alone needs the user to ask for it", () => {
  assert.deepEqual(thing("提醒我後天交報告"), { name: "create_record", type: "todo", title: "交報告", date: "2026-11-01" });
  assert.deepEqual(thing("記得明天買香"), { name: "create_record", type: "todo", title: "買香", date: "2026-10-31" });
  assert.equal(thing("明天買香"), null);
});

test("a reminder ahead at the end stays here", () => {
  assert.equal(thing("明天下午三點看醫生，提前一小時提醒我")!.remind_before_minutes, 60);
  assert.deepEqual(thing("明天下午三点陪妈妈看医生，提前一小时提醒我"), { name: "create_record", type: "event", title: "陪妈妈看医生", date: "2026-10-31", time: "15:00", remind_before_minutes: 60 });
  assert.equal(thing("明天 19:30 共修 提前半小时")!.remind_before_minutes, 30);
  assert.equal(thing("明天上午九點法會，提前15分鐘提醒")!.remind_before_minutes, 15);
  assert.deepEqual(thing("11月5日十點面試，提前兩天提醒我"), { name: "create_record", type: "event", title: "面試", date: "2026-11-05", time: "10:00", remind_before_minutes: 2880 });
});

test("anything more goes to the model", () => {
  for (const s of [
    "明天三點看醫生嗎", "明天三點要做什麼？", "明天三點看醫生，順便買菜", "明天三點看醫生和買菜",
    "每天晚上九點念佛", "明天三點的會改到四點", "取消明天三點的會", "提醒我明天交報告，提前一天", "明天三點看醫生，提前一小時提醒我順便買菜",
    "幫我查明天三點有什麼", "明天三點", "看醫生", "昨天三點看醫生",
    "今天下午三點去醫院看了媽媽，她氣色好多了，心裡很歡喜，感恩佛菩薩加持",
    "明天三點\n看醫生",
  ]) assert.equal(onPhone(s, today), null, s);
});

test("greetings and thanks are small talk, and nothing else", () => {
  for (const s of ["謝謝", "謝謝蓮寶！", "早安", "晚安～", "阿彌陀佛", "感恩", "好的", "辛苦了", "哈哈"]) assert.ok(isSmallTalk(s), s);
  for (const s of ["", "今天好累", "明天三點看醫生", "謝謝，再幫我記一件事", "你好嗎", "念佛要注意什麼", "幫我看看", "我想問一下",
    "法會", "早課做完了", "謝謝你今天提醒我吃藥還有幫我安排", "3"]) assert.ok(!isSmallTalk(s), s);
});

test("how the user is is never small talk", () => {
  for (const s of ["我好累", "心裡好亂", "有點煩", "睡不着", "我很難過", "压力好大", "一個人好孤單", "身體不舒服",
    "剛跟家裡吵架", "放不下", "我想哭", "撐不住了", "最近很迷茫"]) assert.ok(!isSmallTalk(s), s);
  for (const s of ["辛苦了", "阿彌陀佛", "謝謝"]) assert.ok(isSmallTalk(s), s);
});

const opened = (table: string, key: string, row: any): Opened => ({ table, key, row, hlc: "", waiting: false });

test("關於我 for a question: the user's requests first, then what shares its words, then the newest", () => {
  assert.deepEqual([...tokensOf("早課 at 6am")].sort(), ["6am", "at", "早課"]);
  const mem = (id: string, text: string, updatedAt: number, kind: string | null = null) => opened("memory", id, { id, text, source: "assistant", createdAt: updatedAt, updatedAt, kind, threadId: null });
  const talk = new Talk([mem("a", "媽媽住在台中", 3), mem("b", "早上六點做早課", 1), mem("c", "回答短一點", 0, "instruction"), mem("d", "喜歡聽阿彌陀經", 2)]);
  assert.deepEqual(aboutFor(talk, "明天的早課幾點"), ["回答短一點", "早上六點做早課", "媽媽住在台中", "喜歡聽阿彌陀經"]);
});

test("the sources of one turn are numbered on, marks in a relayed answer moved with them", () => {
  const book = JSON.stringify({ source: "wenchao", answer: "依文鈔[1]，又見[2]；網頁上寫著[3]", sources: [{ n: 1, title: "甲" }, { n: 2, title: "乙" }] });
  const moved = JSON.parse(tools.renumber(book, 3));
  assert.deepEqual(moved.sources.map((s: any) => s.n), [4, 5]);
  assert.equal(moved.answer, "依文鈔[4]，又見[5]；網頁上寫著[3]");
  assert.equal(tools.sourceCount(book), 2);
  assert.equal(tools.renumber(book, 0), book);
});

test("a long talk is sent as its last questions, earlier long results shortened, what fell out as the user's own words", () => {
  const rows: Opened[] = [];
  let at = 1;
  const say = (fromUser: boolean, text: string, extra: any = {}) => rows.push(opened("chat_message", `m${at}`, { id: `m${at}`, threadId: "t", fromUser: fromUser ? 1 : 0, text, status: "Done", createdAt: at++, ...extra }));
  for (let i = 0; i < 30; i++) {
    say(true, `第 ${i} 題`);
    say(false, "", { toolCalls: JSON.stringify([{ call: { id: `c${i}`, name: "list_agenda", arguments: "{}" } }]) });
    say(false, "x".repeat(500), { toolCallId: `c${i}` });
    say(false, `答 ${i}`);
  }
  const history = new Talk(rows).messages("t");
  const { sent, earlier } = windowOf(history);
  assert.equal(sent.filter((m) => m.fromUser).length, WINDOW_TURNS);
  assert.equal(sent[0].text, "第 6 題");
  assert.ok(sent.find((m) => m.toolCallId === "c6")!.text.startsWith("（較早的結果"));
  assert.equal(sent.find((m) => m.toolCallId === "c29")!.text.length, 500);
  // The questions that fell out leave the user's own words, oldest first, and none of 蓮寶's.
  assert.deepEqual(earlier, ["第 0 題", "第 1 題", "第 2 題", "第 3 題", "第 4 題", "第 5 題"]);
  const llm = toLlm(sent.slice(0, 4));
  assert.deepEqual(llm.map((m) => m.role), ["user", "assistant", "tool", "assistant"]);
  assert.equal(llm[1].content, null);
});

test("a long result of an earlier day no longer pushes today's questions out", () => {
  const rows: Opened[] = [];
  let at = 1;
  const say = (fromUser: boolean, text: string, extra: any = {}) => rows.push(opened("chat_message", `m${at}`, { id: `m${at}`, threadId: "t", fromUser: fromUser ? 1 : 0, text, status: "Done", createdAt: at++, ...extra }));
  for (let i = 0; i < 10; i++) {
    say(true, `第 ${i} 題`);
    say(false, "", { toolCalls: JSON.stringify([{ call: { id: `c${i}`, name: "read_passage", arguments: "{}" } }]) });
    say(false, "文".repeat(3_000), { toolCallId: `c${i}` });
    say(false, `答 ${i}`);
  }
  const { sent, earlier } = windowOf(new Talk(rows).messages("t"));
  assert.equal(sent.filter((m) => m.fromUser).length, 10);
  assert.deepEqual(earlier, []);
});

test("each earlier day's first question carries its date and today's does not", () => {
  const rows: Opened[] = [];
  let n = 1;
  const on = (iso: string, hour: number, fromUser: boolean, text: string) => {
    const [y, m, d] = iso.split("-").map(Number);
    rows.push(opened("chat_message", `d${n}`, {
      id: `d${n}`, threadId: "t", fromUser: fromUser ? 1 : 0, text, status: "Done",
      createdAt: new Date(y, m - 1, d, hour).getTime() + n++,
    }));
  };
  on("2026-12-05", 9, true, "初一是哪天");
  on("2026-12-05", 9, false, "是 12 月 9 日");
  on("2026-12-05", 20, true, "幫我記下");
  on("2026-12-07", 8, true, "今天呢");
  const said = toLlm(new Talk(rows).messages("t")).filter((m) => m.role === "user").map((m) => m.content);
  assert.deepEqual(said, ["（2026-12-05）\n\n初一是哪天", "幫我記下", "今天呢"]);
});

// The loop, against a stand-in model and the rows in memory.

type Turn = { text?: string; calls?: { name: string; args: object }[]; cut?: boolean };

function world(turns: Turn[]) {
  const rows = new Map<string, Opened>();
  const put = (c: Change) => {
    const k = `${c.table}|${c.key}`;
    if (c.row === null) rows.delete(k);
    else rows.set(k, opened(c.table, c.key, c.row));
  };
  const asked: { brief: any; tools: string[]; messages: any[] }[] = [];
  let n = 0;
  const model = {
    async chat(messages: any[], specs: tools.Spec[], brief: any, _turn: string | null, onText: (d: string) => void) {
      asked.push({ brief, tools: specs.map((s) => s.name), messages });
      const t = turns.shift() ?? { text: "好。" };
      if (t.text) onText(t.text);
      return { text: t.text ?? "", cut: t.cut === true, calls: (t.calls ?? []).map((c) => ({ id: `call${++n}`, name: c.name, arguments: JSON.stringify(c.args) })) };
    },
    async ask() {
      return { answer: "依文鈔[1]", sources: [{ n: 1, ref: "a1", title: "復某居士書", book: "印光大師文鈔", excerpt: "念佛之人（白话）念佛的人" }], faithful: true };
    },
  };
  const engine = new Engine({
    read: async () => ({ journal: new Journal([...rows.values()]), talk: new Talk([...rows.values()]) }),
    write: async (changes) => { for (const c of changes) put(c); },
    changed: () => {},
    model: model as any,
  });
  const talk = () => new Talk([...rows.values()]);
  const journal = () => new Journal([...rows.values()]);
  return { engine, asked, talk, journal, put };
}

test("a change waits on its card, is written only on the yes, and the model hears it was confirmed", async () => {
  const w = world([
    { calls: [{ name: "create_record", args: { type: "event", title: "共修", date: "2026-11-03", time: "19:30" } }] },
    { text: "記好了，11月3日晚上七點半共修。" },
  ]);
  const thread = await w.engine.mainThread();
  assert.equal(w.talk().mainThread, thread);
  await w.engine.send(thread, "下週二晚上七點半共修，幫我記一下好嗎");
  assert.equal(w.asked.length, 1);
  assert.equal(w.asked[0].brief.v, 4);
  assert.ok(w.asked[0].tools.includes("create_record") && !w.asked[0].tools.includes("search_corpus"));
  const open = openCalls(w.talk().messages(thread));
  assert.equal(open.length, 1);
  assert.equal(open[0].preview!.remindBefore, 30);
  assert.equal(w.journal().records.size, 0, "nothing written before the yes");

  await w.engine.respond(thread, open[0].call.id, true);
  const records = [...w.journal().records.values()];
  assert.equal(records.length, 1);
  assert.equal(records[0].title, "共修");
  assert.equal(records[0].time, 19 * 60 + 30);
  assert.equal(records[0].remindBefore, 30);
  const outcome = w.talk().messages(thread).find((m) => m.toolCallId === open[0].call.id)!;
  assert.equal(JSON.parse(outcome.text).confirmed, tools.CONFIRMED);
  // The model went on once, and its words end the turn.
  assert.equal(w.asked.length, 2);
  assert.equal(w.asked[1].messages.at(-1).role, "tool");
  assert.equal(w.talk().messages(thread).at(-1)!.text, "記好了，11月3日晚上七點半共修。");
});

test("a no writes nothing, and a new message answers a card left open", async () => {
  const w = world([
    { calls: [{ name: "create_record", args: { type: "todo", title: "買香", date: "2026-10-31" } }] },
    { text: "好，不記。" },
    { calls: [{ name: "create_record", args: { type: "todo", title: "買花", date: "2026-10-31" } }] },
    { text: "好。" },
  ]);
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "明天要買香，你看要不要記");
  const [first] = openCalls(w.talk().messages(thread));
  await w.engine.respond(thread, first.call.id, false);
  assert.equal(w.journal().records.size, 0);
  assert.equal(JSON.parse(w.talk().messages(thread).find((m) => m.toolCallId === first.call.id)!.text).status, "declined");

  await w.engine.send(thread, "那幫我記明天買花吧，謝謝你");
  const [second] = openCalls(w.talk().messages(thread));
  await w.engine.send(thread, "算了，換個話題");
  assert.equal(openCalls(w.talk().messages(thread)).length, 0);
  assert.equal(JSON.parse(w.talk().messages(thread).find((m) => m.toolCallId === second.call.id)!.text).reason, "用戶沒有確認，改說了別的");
  assert.equal(w.journal().records.size, 0);
});

test("a plain sentence is carded with no model, and the few words after it are said here too", async () => {
  const w = world([]);
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "明天下午三點看醫生");
  assert.equal(w.asked.length, 0);
  const [card] = openCalls(w.talk().messages(thread));
  assert.ok(card.onPhone);
  await w.engine.respond(thread, card.call.id, true);
  assert.equal(w.asked.length, 0);
  assert.equal(w.talk().messages(thread).at(-1)!.text, "記好了。");
  assert.equal([...w.journal().records.values()][0].title, "看醫生");
});

test("reading tools run at once and see every record of the user's; the books' sources stay unverified here", async () => {
  const w = world([
    { calls: [{ name: "list_agenda", args: { from: "2026-10-30", to: "2026-10-31" } }, { name: "ask_scripture", args: { source: "wenchao", question: "念佛" } }] },
    { text: "依文鈔[1]……" },
  ]);
  w.put({ table: "record", key: "a", row: recordRow({ id: "a", type: "todo", title: "早課", date: "2026-10-30", createdAt: 1, updatedAt: 1 }) });
  // A row written as hidden by an older device is read like any other now: what 蓮寶 knows of the
  // user is one switch (the user, 12-09), and no record decides it for itself.
  w.put({ table: "record", key: "b", row: recordRow({ id: "b", type: "event", title: "看診", date: "2026-10-30", createdAt: 1, updatedAt: 1, aiReadable: 0 }) });
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "今天有什麼安排，念佛要注意什麼");
  const outcomes = w.talk().messages(thread).filter((m) => m.toolCallId).map((m) => JSON.parse(m.text));
  assert.deepEqual(outcomes[0].map((o: any) => o.title), ["早課", "看診"]);
  assert.equal(outcomes[1].sources[0].verified, false);
  assert.equal(outcomes[1].sources[0].excerpt, "念佛之人");
  assert.equal(w.asked.length, 2);
});

test("a question asks one master's book, in one answer or across its rounds", async () => {
  const w = world([
    { calls: [{ name: "ask_scripture", args: { source: "daan", question: "念佛" } }, { name: "ask_scripture", args: { source: "wenchao", question: "念佛" } }] },
    { calls: [{ name: "ask_scripture", args: { source: "wenchao", question: "念佛" } }] },
    { text: "依大安法師[1]……" },
    { calls: [{ name: "ask_scripture", args: { source: "wenchao", question: "因果" } }] },
    { text: "依文鈔[1]……" },
  ]);
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "念佛怎麼攝心");
  const first = w.talk().messages(thread).filter((m) => m.toolCallId).map((m) => JSON.parse(m.text));
  assert.equal(first.length, 3);
  assert.ok(first[0].sources, "the first is asked");
  assert.deepEqual(first.slice(1).map((o: any) => o.status), ["error", "error"]);
  await w.engine.send(thread, "因果怎麼說");
  const later = w.talk().messages(thread).filter((m) => m.toolCallId).map((m) => JSON.parse(m.text));
  assert.ok(later[3].sources, "a new question asks again");
});

test("an unasked remember comes once, and not again after a no", async () => {
  const w = world([
    { calls: [{ name: "remember", args: { text: "早上六點做早課" } }, { name: "remember", args: { text: "住在台中" } }] },
    { text: "好。" },
    { text: "好。" },
    { calls: [{ name: "remember", args: { text: "早上六點做早課" } }] },
    { text: "好。" },
  ]);
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "我每天早上六點做早課，住在台中");
  const open = openCalls(w.talk().messages(thread));
  assert.equal(open.length, 1, "the second waits for an answer to the first");
  await w.engine.respond(thread, open[0].call.id, false);
  await w.engine.send(thread, "今天早課做完了，心裡很安");
  assert.equal(openCalls(w.talk().messages(thread)).length, 0);
  assert.equal(w.talk().memories.length, 0);
});

test("a change from a later day splits a repeating item, and a skipped day is one row", async () => {
  const w = world([
    { calls: [{ name: "update_record", args: { id: "d", time: "05:30", from: "2026-11-10" } }] },
    { text: "改好了。" },
    { calls: [{ name: "delete_record", args: { id: "d", only: "2026-11-05" } }] },
    { text: "好。" },
  ]);
  w.put({ table: "record", key: "d", row: recordRow({ id: "d", type: "todo", title: "早課", date: "2026-11-01", repeat: "Daily", time: 360, createdAt: 1, updatedAt: 1 }) });
  w.put({ table: "record_tag", key: `d${SEP}修行`, row: { recordId: "d", tag: "修行" } });
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "從11月10日起早課改到五點半");
  let [card] = openCalls(w.talk().messages(thread));
  assert.equal(card.preview!.from, "2026-11-10");
  await w.engine.respond(thread, card.call.id, true);
  const j = w.journal();
  assert.equal(j.records.get("d")!.repeatUntil, "2026-11-09");
  const fresh = [...j.records.values()].find((r) => r.id !== "d")!;
  assert.equal(fresh.time, 330);
  assert.equal(fresh.date, "2026-11-10");
  assert.ok(j.rows.some((o) => o.table === "record_tag" && o.key === `${fresh.id}${SEP}修行`));

  await w.engine.send(thread, "11月5日的早課停一次");
  [card] = openCalls(w.talk().messages(thread));
  await w.engine.respond(thread, card.call.id, true);
  const occ = w.journal().occurrences(dayOf("2026-11-04"), dayOf("2026-11-06")).map((o) => o.day - dayOf("2026-11-04"));
  assert.deepEqual(occ.sort(), [0, 2]);
});

test("an answer cut at the length ceiling says so and is written on from where it stopped", async () => {
  const w = world([
    { text: "念佛的方法，第一是", cut: true },
    { text: "實相念佛，第二是觀想念佛。" },
  ]);
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "念佛有哪幾種方法？");
  const half = w.talk().messages(thread).at(-1)!;
  assert.equal(half.status, "Done");
  assert.ok(isCut(half));

  await w.engine.carryOn(thread);
  // The rest is an answer of its own; the half answer is left as it stands.
  const list = w.talk().messages(thread);
  assert.equal(list.at(-1)!.text, "實相念佛，第二是觀想念佛。");
  assert.ok(!isCut(list.at(-1)!));
  assert.equal(list.find((m) => !m.fromUser)!.text, "念佛的方法，第一是");
  // Writing on offers no tools and says so in the brief.
  assert.equal(w.asked.length, 2);
  assert.deepEqual(w.asked[1].tools, []);
  assert.equal(w.asked[1].brief.resume, true);
  assert.equal(w.asked[1].messages.at(-1).content, "念佛的方法，第一是");
});

test("a whole answer is not written on", async () => {
  const w = world([{ text: "兩種。" }]);
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "念佛有哪幾種方法？");
  assert.ok(!isCut(w.talk().messages(thread).at(-1)!));
  await w.engine.carryOn(thread);
  assert.equal(w.asked.length, 1);
});

test("an answer cut while asking for a tool is not marked", async () => {
  const w = world([
    { text: "我幫你記下", cut: true, calls: [{ name: "create_record", args: { type: "event", title: "共修", date: "2026-11-03", time: "19:30" } }] },
  ]);
  const thread = await w.engine.mainThread();
  await w.engine.send(thread, "下週二晚上七點半共修");
  // The card is what the user answers; nothing says the words are unfinished.
  assert.ok(!isCut(w.talk().messages(thread).filter((m) => !m.fromUser && !m.toolCallId).at(-1)!));
});
