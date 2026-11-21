// 經文繁簡 on the web held to the app's ChineseScriptTest and PassageTest, against the app's own tables
// (app/src/main/assets/script), read in the same order the build merges them.
//
//   node --experimental-strip-types --test web/test/script.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { AS_PUBLISHED, Lettering, S2T_FILES, ScriptTable, T2S_FILES, TW_FILES, defaultFor, readEntries, toSimplified, toTraditional } from "../src/script.ts";

const dir = new URL("../../app/src/main/assets/script/", import.meta.url);
const read = (files: string[]) => files.map((f) => readFileSync(new URL(f, dir), "utf8"));
const s2t = toTraditional(read(S2T_FILES), read(TW_FILES));
const t2s = toSimplified(read(T2S_FILES));
const t = (x: string) => s2t.convert(x);
const s = (x: string) => t2s.convert(x);

test("simplified to traditional follows the phrase", () => {
  assert.equal(t("南无阿弥陀佛"), "南無阿彌陀佛");
  assert.equal(t("信愿念佛，求生西方。"), "信願念佛，求生西方。");
  assert.equal(t("以后"), "以後");
  assert.equal(t("皇后"), "皇后");
  assert.equal(t("头发"), "頭髮");
  assert.equal(t("发愿"), "發願");
});

test("traditional is written in Taiwan's standard characters", () => {
  assert.equal(t("为"), "為");
  assert.equal(t("这里"), "這裡");
  assert.equal(t("众生"), "眾生");
});

test("the Buddhist words are kept as these books write them", () => {
  assert.equal(t("贪瞋痴"), "貪瞋癡");
  assert.equal(t("念佛"), "念佛");
  assert.equal(t("默念佛号"), "默念佛號");
  assert.equal(t("念经"), "念經");
  assert.equal(t("布施"), "布施");
  assert.equal(t("回向偈"), "回向偈");
  assert.equal(t("彼云法界，则包括无遗。汝云大千"), "彼云法界，則包括無遺。汝云大千");
  assert.equal(t("佛经云"), "佛經云");
  assert.equal(t("白云浮云"), "白雲浮雲");
  assert.equal(t("回向西方"), "回向西方");
  assert.equal(t("卷上 · 书"), "卷上 · 書");
  assert.equal(t("卷下 · 记"), "卷下 · 記");
  assert.equal(t("此语举世咸知，此道举世咸昧"), "此語舉世咸知，此道舉世咸昧");
  assert.equal(t("咸皆得度"), "咸皆得度");
  assert.equal(t("绝无咸水"), "絕無鹹水");
  assert.equal(t("水皆咸苦"), "水皆鹹苦");
  assert.equal(t("异咸淡劣味"), "異鹹淡劣味");
});

test("云 that says is kept, 云 that is a cloud is not", () => {
  assert.equal(t("经云："), "經云：");
  assert.equal(t("古德云，"), "古德云，");
  assert.equal(t("菩萨云：「我不敢轻于汝等」"), "菩薩云：「我不敢輕於汝等」");
  assert.equal(t("云何"), "云何");
  assert.equal(t("乌云"), "烏雲");
  assert.equal(t("云栖"), "雲棲");
  assert.equal(t("浮云，"), "浮雲，");
});

test("traditional to simplified", () => {
  assert.equal(s("南無阿彌陀佛"), "南无阿弥陀佛");
  assert.equal(s("淨土"), "净土");
  assert.equal(s("為"), "为");
});

test("what is not Chinese passes through, and a character beyond the plane is never split", () => {
  assert.equal(t("abc 123 。"), "abc 123 。");
  assert.equal(t("𠀀"), "𠀀");
  assert.equal(t(""), "");
  assert.equal(AS_PUBLISHED.text("南无阿弥陀佛"), "南无阿弥陀佛");
});

test("later dictionaries override earlier ones, and only the first candidate is taken", () => {
  const m = readEntries(["# a comment\n干\t幹 乾\n乾\t乾\n", "干\t干\n\n"]);
  assert.equal(m.get("干"), "干");
  assert.equal(m.get("乾"), "乾");
  assert.equal(m.size, 2);
});

test("offsets map one for one where the lengths agree", () => {
  const m = new Lettering("traditional", s2t).mapped("发愿");
  assert.equal(m.text, "發願");
  assert.equal(m.toDisplay(1), 1);
  assert.equal(m.toSource(2), 2);
});

test("offsets go through the phrases where one changes length", () => {
  // A table that turns one character into two, as the app's PassageTest has it.
  const m = new Lettering("traditional", new ScriptTable(new Map([["乙", "乙乙"]]))).mapped("甲乙丙");
  assert.equal(m.text, "甲乙乙丙");
  assert.equal(m.toDisplay(1), 1);
  assert.equal(m.toDisplay(2), 3);
  assert.equal(m.toDisplay(3), 4);
  assert.equal(m.toSource(3), 2);
  assert.equal(m.toSource(4), 3);
  // Two to one: the source offset inside the phrase lands at its end.
  const two = new Lettering("simplified", new ScriptTable(new Map([["乙丙", "丁"]]))).mapped("甲乙丙戊");
  assert.equal(two.text, "甲丁戊");
  assert.deepEqual([0, 1, 2, 3, 4].map((x) => two.toDisplay(x)), [0, 1, 2, 2, 3]);
  assert.equal(two.toSource(2), 2);
  assert.equal(two.toSource(3), 4);
});

test("a whole paragraph's offsets agree with converting its prefixes, as the app reckons them", () => {
  const text = "印光大师云：「念佛之人，当发愿往生。」𠀀后学头发";
  const m = new Lettering("traditional", s2t).mapped(text);
  assert.equal(m.text, t(text));
  for (let k = 0; k <= text.length; k++) {
    if (k > 0 && k < text.length && text.charCodeAt(k - 1) >= 0xd800 && text.charCodeAt(k - 1) <= 0xdbff) continue;
    assert.equal(m.toDisplay(k), t(text.slice(0, k)).length, `at ${k}`);
  }
});

test("until chosen, scripture follows the browser's language", () => {
  assert.equal(defaultFor("zh-CN"), "simplified");
  assert.equal(defaultFor("zh-Hans-SG"), "simplified");
  assert.equal(defaultFor("zh"), "simplified");
  assert.equal(defaultFor("zh-TW"), "traditional");
  assert.equal(defaultFor("zh-HK"), "traditional");
  assert.equal(defaultFor("zh-Hant"), "traditional");
  assert.equal(defaultFor("en-US"), "traditional");
  assert.equal(defaultFor(""), "traditional");
});
