import { test } from "node:test";
import assert from "node:assert/strict";
import { addMembership, CODE_LENGTH, costMicro, usageOf, dayOf, DEFAULT_MODEL, emptyWallet, MONTH_MS, newCode, normalizeCode, settle, spend, deviceOf, MAX_TOKENS, MEMORY_MAX_TOKENS, MEMORY_MODEL, memoryBody, newDevice, SCRIPTURE, scriptureBody, turnOf, upstreamBody } from "../src/rules.ts";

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

test("with the app's id, a repeated word in a trimmed conversation is a new question", async () => {
  const window = [{ role: "user", content: "好" }, { role: "assistant", content: "…" }, { role: "user", content: "好" }];
  assert.notEqual(await turnOf(window, "m1"), await turnOf(window, "m2"));
  assert.equal(await turnOf(window, "m2"), await turnOf([...window, { role: "assistant", content: "" }], "m2"));
  // A reused id with other words is another question, not a free round.
  assert.notEqual(await turnOf(window, "m2"), await turnOf([{ role: "user", content: "另一題" }], "m2"));
  assert.equal(await turnOf(window, "bad id!"), await turnOf(window));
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

test("keeping 關於我 goes on the small model, short, without tools or thinking", () => {
  const out = memoryBody({ model: "deepseek-ai/DeepSeek-V3", messages: [{ role: "user", content: "x" }], tools: [{}], max_tokens: 9999, stream: true });
  assert.equal(out.model, MEMORY_MODEL);
  assert.equal(out.max_tokens, MEMORY_MAX_TOKENS);
  assert.equal(out.enable_thinking, false);
  assert.equal("tools" in out, false);
  assert.equal(memoryBody({ messages: [] }, "THUDM/GLM-4-9B-0414").model, "THUDM/GLM-4-9B-0414");
});

const rules = { dailyFree: 10, memberMonthly: 600 };

test("free credits are topped up each day, not added up", () => {
  let { wallet, grants } = settle(emptyWallet(), "2026-10-30", 0, rules);
  assert.equal(wallet.free, 10);
  assert.deepEqual(grants, [{ kind: "daily", delta: 10 }]);
  wallet = spend(wallet, 4)!.wallet;
  assert.equal(settle(wallet, "2026-10-30", 0, rules).wallet.free, 6);
  // A new day brings the day's amount back, whatever was left; days away earn nothing extra.
  assert.equal(settle(wallet, "2026-11-05", 0, rules).wallet.free, 10);
});

test("free credits go first, bought ones after, and not enough is not spent", () => {
  const w = { ...emptyWallet(), free: 1, freeDay: "d", paid: 5 };
  const s = spend(w, 2)!;
  assert.deepEqual([s.fromFree, s.fromPaid, s.wallet.free, s.wallet.paid], [1, 1, 0, 4]);
  assert.equal(spend({ ...w, paid: 0 }, 2), null);
});

test("a membership pays a month's credits now and each month after, then stops", () => {
  let w = addMembership({ ...emptyWallet(), freeDay: "d" }, 2, 1000);
  w = settle(w, "d", 1000, rules).wallet;
  assert.deepEqual([w.paid, w.memberLeft], [600, 1]);
  assert.equal(settle(w, "d", 1000 + MONTH_MS - 1, rules).wallet.paid, 600);
  w = settle(w, "d", 1000 + 5 * MONTH_MS, rules).wallet;
  assert.deepEqual([w.paid, w.memberLeft], [1200, 0]);
  // More months bought while one runs follow it, not restart it.
  const more = addMembership({ ...emptyWallet(), memberLeft: 1, memberNext: 9 }, 3, 5);
  assert.deepEqual([more.memberLeft, more.memberNext], [4, 9]);
});

test("a redeem code reads the same however it is typed", () => {
  const c = newCode();
  assert.match(c, /^[2-9A-HJ-NP-Z]{4}(-[2-9A-HJ-NP-Z]{4}){3}$/);
  assert.equal(normalizeCode(c.toLowerCase().replace(/-/g, " "))!.length, CODE_LENGTH);
  assert.equal(normalizeCode(c), normalizeCode(c.toLowerCase()));
  assert.equal(normalizeCode("ABCD-EFGH-IJKL-MNOP"), null); // I and O are never in a code
  assert.equal(normalizeCode(42), null);
});

test("an answer's real cost is read from its last usage, streamed or not", () => {
  const stream = [
    'data: {"choices":[{"delta":{"content":"好"}}]}',
    'data: {"choices":[],"usage":{"prompt_tokens":15000,"completion_tokens":500}}',
    "data: [DONE]",
  ].join("\n");
  assert.deepEqual(usageOf(stream), { prompt: 15000, completion: 500 });
  assert.deepEqual(usageOf('{"usage":{"prompt_tokens":10,"completion_tokens":2}}'), { prompt: 10, completion: 2 });
  assert.equal(usageOf("data: {broken"), null);
  // 15,000 in at 2 元/M and 500 out at 8 元/M: 0.034 元.
  assert.equal(costMicro("deepseek-ai/DeepSeek-V3", { prompt: 15000, completion: 500 }), 34000);
  assert.equal(costMicro("Qwen/Qwen3-8B", { prompt: 15000, completion: 500 }), 0);
});

test("a streamed question asks for its usage; a plain one does not", () => {
  assert.deepEqual(upstreamBody({ messages: [], stream: true }).stream_options, { include_usage: true });
  assert.equal("stream_options" in upstreamBody({ messages: [] }), false);
});

