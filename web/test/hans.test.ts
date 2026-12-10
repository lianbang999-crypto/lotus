// The simplified interface held to the app's: every line of the app's interface, turned here, is the line
// tools/script/hans_strings.py wrote into values-b+zh+Hans, and the browser's language chooses as the phone's does.
//
//   node --experimental-strip-types --test web/test/hans.test.ts

import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { hansFor, hansTable, readTerms } from "../src/hans.ts";

const read = (path: string) => readFileSync(new URL(`../../${path}`, import.meta.url), "utf8");
const script = "app/src/main/assets/script";

test("the interface is turned exactly as the app's simplified strings were", () => {
  const table = hansTable(read("tools/script/hans_terms.txt"), read(`${script}/TSCharacters.txt`) + "\n" + read(`${script}/TSPhrases.txt`));
  const hant = read("app/src/main/res/values/strings.xml").split("\n");
  const hans = read("app/src/main/res/values-b+zh+Hans/strings.xml").split("\n");
  assert.equal(hant.length, hans.length);
  let checked = 0;
  // The header says where the file comes from, the script's own name differs by design, and a language's
  // own name is copied as written, as `KEEP` in tools/script/hans_strings.py copies it.
  const kept = ['name="interface_script"', 'name="language_traditional"', 'name="language_simplified"', 'name="language_english"'];
  for (let i = 0; i < hant.length; i++) {
    if (i === 1 || kept.some((k) => hant[i].includes(k))) continue;
    assert.equal(table.convert(hant[i]), hans[i], `line ${i + 1}`);
    checked++;
  }
  assert.ok(checked > 500);
});

test("a term keeps its value whole, spaces and all", () => {
  assert.equal(readTerms("# note\n長按主畫面鍵\t长按 Home 键\n").get("長按主畫面鍵"), "长按 Home 键");
});

test("the browser's first Chinese chooses, as the app follows the phone", () => {
  assert.equal(hansFor("auto", ["zh-CN"]), true);
  assert.equal(hansFor("auto", ["zh-Hans-SG", "en"]), true);
  assert.equal(hansFor("auto", ["zh"]), true);
  assert.equal(hansFor("auto", ["zh-TW"]), false);
  assert.equal(hansFor("auto", ["zh-HK"]), false);
  assert.equal(hansFor("auto", ["zh-Hant"]), false);
  // A browser in another language first, Chinese after: its Chinese decides.
  assert.equal(hansFor("auto", ["en-US", "zh-CN"]), true);
  // No Chinese at all: the traditional interface, as a phone in another language gets.
  assert.equal(hansFor("auto", ["en-US", "ja"]), false);
  assert.equal(hansFor("hans", ["zh-TW"]), true);
  assert.equal(hansFor("hant", ["zh-CN"]), false);
});
