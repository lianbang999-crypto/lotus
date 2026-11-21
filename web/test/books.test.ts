// The books on the web, held to the app's rules: a title goes down its slip as ShelfLineTest says, a quote finds its
// paragraph as TextLocatorTest says, and 蓮寶's ask_scripture calls a source verified only where its words are found in
// the book's own text, read_passage reading a passage whole with each paragraph a source of its own.
//
//   node --experimental-strip-types --test web/test/books.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { Library, type Para, locate } from "../src/books.ts";
import { slipColumns } from "../src/reader.ts";
import { fold } from "../src/fold.ts";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { Journal } from "../src/journal.ts";
import { Talk } from "../src/talk.ts";
import * as tools from "../src/tools.ts";

test("a title goes down its slip in columns, as the app's", () => {
  assert.deepEqual(slipColumns("嘉言錄"), [["嘉", "言", "錄"]]);
  assert.deepEqual(slipColumns("增廣文鈔 · 上冊"), [["增", "廣", "文", "鈔"], ["上", "冊"]]);
  assert.deepEqual(slipColumns("佛說阿彌陀經（新加坡）"), [["佛", "說", "阿", "彌", "陀", "經"], ["新", "加", "坡"]]);
  assert.deepEqual(slipColumns("印光法師答念佛600問").flat(), [..."印光法師答念佛600問"]);
  assert.deepEqual(slipColumns("挽回劫運護國救民正本清源論").map((c) => c.length), [7, 6]);
  const parts = slipColumns("觀經四帖疏 九品往生章 第三卷（新加坡）");
  assert.equal(parts.length, 3);
  assert.equal(parts.flat().join(""), "觀經四帖疏九品往生章第三卷新加坡");
  assert.equal(slipColumns("念".repeat(40) + " 佛 陀 經").flat().at(-1), "⋯");
  assert.deepEqual(slipColumns("（）"), []);
});

test("繁體 and 簡體 fold alike, character by character, from the app's own table", () => {
  assert.equal(fold("贊淨土超勝"), fold("赞净土超胜"));
  assert.equal(fold("印光法師嘉言錄"), "印光法师嘉言录");
  assert.equal(fold("abc 念佛").length, "abc 念佛".length);
  const table = readFileSync(fileURLToPath(new URL("../../app/src/main/assets/script/TSCharacters.txt", import.meta.url)), "utf8");
  for (const line of table.split("\n").slice(0, 400)) {
    const [from, to] = line.split("\t");
    const first = to?.trim().split(" ")[0];
    if (from && first && [...from].length === 1 && [...first].length === 1 && from.length === first.length) assert.equal(fold(from), first, from);
  }
});

const paras: Para[] = [
  ["text", "诸位大德比丘、诸位居士同修："],
  ["question", "问：我在念佛号时，总是有妄念进来。怎么都抑控不了，甚至越控制反而越有。"],
  ["text", "敦伦尽分，闲邪存诚，诸恶莫作，众善奉行。", "“敦伦尽分（敦笃伦常、恪尽己分），闲邪存诚”。想学佛道来脱去平凡庸俗。"],
];

test("a quote finds its paragraph as the app's TextLocator finds it, and says nothing rather than guess", () => {
  assert.equal(locate(paras, "190念佛号时，总是有妄念进来 问：我在念佛号时，总是有妄念进来。怎么都抑控不了"), 1);
  assert.equal(locate(paras, "（白话）想学佛道来脱去平凡庸俗"), 2);
  assert.equal(locate(paras, "敦伦尽分，闲邪存诚，诸恶莫作\n（白话）不在本地的译文"), 2);
  assert.equal(locate(paras, "本地文本中完全没有的一句话，不应被定位"), null);
});

// A library served from memory, as the site serves web/dist/books.
const book = {
  id: "jy", collection: "wenchao", title: "嘉言錄", subtitle: "",
  articles: [{ id: "jy-1", ref: "jy/1.html", hash: "h1", part: "", chapter: "", title: "論念佛", translator: "", trans: true, paras, notes: [] }],
};
const index = {
  collections: [{ id: "wenchao", title: "印光大師文鈔", subtitle: "" }],
  books: [{ id: "jy", collection: "wenchao", title: "嘉言錄", subtitle: "", file: "jy-abc.json", contents: [["jy-1", "", "", "論念佛"]] }],
  refs: { "jy/1.html": ["jy", "jy-1"] },
};
let fetched: string[] = [];
globalThis.fetch = (async (url: string) => {
  fetched.push(url);
  const body = url.endsWith("library.json") ? index : url.endsWith("jy-abc.json") ? book : null;
  return { ok: body !== null, json: async () => body } as Response;
}) as typeof fetch;

const host = (library: Library | null, answer: tools.BookAnswer): tools.ToolHost => ({
  journal: new Journal([]), talk: new Talk([]), threadId: "t", library, ask: async () => answer,
});

test("a book's source is verified only where its words are found in the book itself", async () => {
  fetched = [];
  const library = new Library();
  const answer: tools.BookAnswer = { answer: "依嘉言錄[1][2][3]", faithful: true, sources: [
    { n: 1, ref: "jy/1.html", title: "論念佛", book: "嘉言錄", excerpt: "敦伦尽分，闲邪存诚，诸恶莫作（白话）想学佛道" },
    { n: 2, ref: "jy/1.html", title: "論念佛", book: "嘉言錄", excerpt: "書裡沒有的一句話，不能說是原文" },
    { n: 3, ref: "elsewhere", title: "別處", book: "別書", excerpt: "不在這裡的書" },
  ] };
  const call = { id: "c", name: tools.ASK, arguments: JSON.stringify({ source: "wenchao", question: "敦倫盡分" }) };
  const o = JSON.parse((await tools.execute(call, host(library, answer))).outcome);
  assert.deepEqual(o.sources.map((s: any) => [s.articleId ?? null, s.paragraph ?? null, s.verified]), [["jy-1", 2, true], ["jy-1", null, false], [null, null, false]]);
  assert.equal(o.sources[0].excerpt, "敦伦尽分，闲邪存诚，诸恶莫作");
  // The book is fetched once, however many sources point into it.
  assert.equal(fetched.filter((u) => u.endsWith("jy-abc.json")).length, 1);
  // Where there are no books, nothing is verified.
  const none = JSON.parse((await tools.execute(call, host(null, answer))).outcome);
  assert.ok(none.sources.every((s: any) => s.verified === false));
});

test("read_passage reads a passage whole, each paragraph a source of its own", async () => {
  const library = new Library();
  const empty: tools.BookAnswer = { answer: "", sources: [], faithful: null };
  const read = async (args: object) => JSON.parse((await tools.execute({ id: "r", name: tools.READ_PASSAGE, arguments: JSON.stringify(args) }, host(library, empty))).outcome);
  const o = await read({ article_id: "jy-1", paragraph: 1, count: 2 });
  assert.deepEqual(o.paragraphs.map((p: any) => p.paragraph), [1, 2]);
  assert.equal(o.paragraphs[1].vernacular, paras[2][2]);
  assert.deepEqual(o.sources.map((s: any) => [s.n, s.paragraph, s.verified]), [[1, 1, true], [2, 2, true]]);
  assert.equal(o.more, undefined);
  assert.equal((await read({ article_id: "jy-1" })).more, true);
  assert.equal((await read({ article_id: "nowhere" })).status, "error");
  assert.equal((await read({ article_id: "jy-1", paragraph: 9 })).status, "error");
});
