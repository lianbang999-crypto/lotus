import { test } from "node:test";
import assert from "node:assert/strict";
import { dayOf, DEFAULT_MODEL, deviceOf, MAX_TOKENS, newDevice, SCRIPTURE, scriptureBody, turnOf, upstreamBody } from "../src/rules.ts";

test("a token signed here names its install; any other does not", async () => {
  const { device, token } = await newDevice("secret");
  assert.equal(await deviceOf(token, "secret"), device);
  assert.equal(await deviceOf(token, "another secret"), null);
  assert.equal(await deviceOf(`${device}.forged`, "secret"), null);
  assert.equal(await deviceOf("not-a-token", "secret"), null);
  assert.equal(await deviceOf(null, "secret"), null);
});

test("the day turns over at midnight in UTC+8", () => {
  assert.equal(dayOf(Date.parse("2026-10-25T15:59:00Z")), "2026-10-25");
  assert.equal(dayOf(Date.parse("2026-10-25T16:00:00Z")), "2026-10-26");
});

test("tool rounds of one question share its turn; the next question has its own", async () => {
  const asked = [{ role: "system", content: "…" }, { role: "user", content: "明天三點提醒我" }];
  const round2 = [...asked, { role: "assistant", content: "" }, { role: "tool", content: "{}" }];
  const next = [...round2, { role: "assistant", content: "好" }, { role: "user", content: "明天三點提醒我" }];
  assert.equal(await turnOf(asked), await turnOf(round2));
  assert.notEqual(await turnOf(asked), await turnOf(next));
  assert.equal(await turnOf([{ role: "system", content: "…" }]), null);
});

test("only a chat's fields go on, with the model narrowed and the length capped", () => {
  const out = upstreamBody({ model: "someone/expensive", messages: [], stream: true, max_tokens: 99999, n: 5, temperature: 9 });
  assert.equal(out.model, DEFAULT_MODEL);
  assert.equal(out.max_tokens, MAX_TOKENS);
  assert.equal(out.temperature, 1.5);
  assert.equal(out.stream, true);
  assert.equal("n" in out, false);
  assert.equal("tools" in out, false);
});

test("a scripture question goes on as its messages and article only", () => {
  const out = scriptureBody({
    messages: [{ role: "system", content: "x" }, { role: "user", content: "念佛如何攝心？" }, { role: "tool", content: "{}" }],
    articleId: "wc-1-2",
    model: "someone/expensive",
  });
  assert.deepEqual(out, { messages: [{ role: "user", content: "念佛如何攝心？" }], articleId: "wc-1-2" });
  assert.equal(scriptureBody({ messages: [{ role: "assistant", content: "…" }] }), null);
  assert.equal(scriptureBody(null), null);
  // An article id that is not one is dropped, the question kept.
  assert.equal("articleId" in scriptureBody({ messages: [{ role: "user", content: "問" }], articleId: "../x?y" })!, false);
  assert.equal(SCRIPTURE.wenchao, "https://wenchao.foyue.org/api/ai");
  assert.equal(SCRIPTURE.daan, undefined);
});
