// A reader's marks on the web held to the app's PassageTest and its bookmark rules: a 劃線 or a note's place in the
// app's own JSON, found where it was made, following its words when the text moved, and not drawn at all where they
// are gone or stand twice; bookmarks toggled as the app toggles them, newest first.
//
//   node --experimental-strip-types --test web/test/marks.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import type { Para } from "../src/books.ts";
import { bookmarkAt, decodeMark, encodeMark, locateMark, readBookmarks, runs, spanOf, textOf, toggled } from "../src/marks.ts";

const para = (orig: string, trans?: string): Para => (trans === undefined ? ["text", orig] : ["text", orig, trans]);

test("a span orders its ends", () => {
  const s = spanOf("Trans", { paragraph: 3, offset: 1 }, { paragraph: 1, offset: 5 });
  assert.deepEqual(s.from, { paragraph: 1, offset: 5 });
  assert.deepEqual(s.to, { paragraph: 3, offset: 1 });
});

test("a mark goes through the app's JSON and back, and what cannot be read is none", () => {
  const s = spanOf("Trans", { paragraph: 2, offset: 3 }, { paragraph: 4, offset: 1 });
  assert.equal(encodeMark(s), `{"layer":"Trans","fp":2,"fo":3,"tp":4,"to":1}`);
  assert.deepEqual(decodeMark(encodeMark(s)), s);
  // As kotlinx writes it on the phone.
  assert.deepEqual(decodeMark(`{"layer":"Orig","fp":0,"fo":2,"tp":0,"to":6}`), spanOf("Orig", { paragraph: 0, offset: 2 }, { paragraph: 0, offset: 6 }));
  assert.equal(decodeMark(null), null);
  assert.equal(decodeMark("not json"), null);
  assert.equal(decodeMark(`{"layer":"Side","fp":0,"fo":0,"tp":0,"to":1}`), null);
});

const at = (fp: number, fo: number, tp: number, to: number) => encodeMark(spanOf("Orig", { paragraph: fp, offset: fo }, { paragraph: tp, offset: to }));

test("a mark is found where it was made, follows its words when the text moved, and is not guessed at", () => {
  assert.deepEqual(locateMark(at(0, 2, 0, 6), "阿彌陀佛", [para("南無阿彌陀佛。")]), decodeMark(at(0, 2, 0, 6)));
  assert.deepEqual(locateMark(at(0, 2, 0, 6), "阿彌陀佛", [para("一心南無阿彌陀佛。")]), decodeMark(at(0, 4, 0, 8)));
  assert.equal(locateMark(at(0, 2, 0, 6), "阿彌陀佛", [para("信願念佛。")]), null);
  assert.deepEqual(locateMark(at(0, 7, 0, 9), "念佛", [para("一心念佛，常時念佛。")]), decodeMark(at(0, 7, 0, 9)));
  assert.equal(locateMark(at(0, 7, 0, 9), "念佛", [para("勸人一心念佛，常時念佛。")]), null);
  // Across paragraphs, one to a line; once moved, a run of two paragraphs is not looked for.
  const two = [para("一心念佛。"), para("求生西方。")];
  assert.equal(textOf(two, decodeMark(at(0, 2, 1, 2))!), "念佛。\n求生");
  assert.deepEqual(locateMark(at(0, 2, 1, 2), "念佛。\n求生", two), decodeMark(at(0, 2, 1, 2)));
  assert.equal(locateMark(at(0, 2, 1, 2), "念佛。\n求生", [para("勸人一心念佛。"), para("求生西方。")]), null);
  // The 白話 is a layer of its own.
  const both = [para("原文在此。", "這是白話文。")];
  const trans = spanOf("Trans", { paragraph: 0, offset: 2 }, { paragraph: 0, offset: 4 });
  assert.equal(textOf(both, trans), "白話");
  assert.deepEqual(locateMark(encodeMark(trans), "白話", both), trans);
});

test("bookmarks toggle as the app's, the newest first, and a list that cannot be read is none", () => {
  const a = bookmarkAt("jy-1", 3, "論念佛", "念".repeat(60), 1);
  assert.equal(a.words.length, 40);
  const b = bookmarkAt("jy-2", 0, "論信願", "信願", 2);
  const list = toggled(toggled([], a), b);
  assert.deepEqual(list.map((x) => x.articleId), ["jy-2", "jy-1"]);
  assert.deepEqual(toggled(list, { ...a, at: 9 }).map((x) => x.articleId), ["jy-2"]);
  // As kotlinx writes the list on the phone.
  assert.deepEqual(readBookmarks(`[{"articleId":"jy-1","paragraph":3,"title":"論念佛","words":"念佛","at":17}]`), [
    { articleId: "jy-1", paragraph: 3, title: "論念佛", words: "念佛", at: 17 },
  ]);
  assert.deepEqual(readBookmarks("nope"), []);
  assert.deepEqual(readBookmarks(undefined), []);
});

test("text is cut into runs where marks begin and end, the latest mark showing where two meet", () => {
  assert.deepEqual(runs("南無阿彌陀佛", [{ from: 2, to: 6, tag: 0 }]), [{ text: "南無", tag: null }, { text: "阿彌陀佛", tag: 0 }]);
  assert.deepEqual(runs("一心念佛", [{ from: 0, to: 3, tag: 0 }, { from: 2, to: 4, tag: 1 }]),
    [{ text: "一心", tag: 0 }, { text: "念", tag: 1 }, { text: "佛", tag: 1 }]);
  assert.deepEqual(runs("abc", []), [{ text: "abc", tag: null }]);
});
