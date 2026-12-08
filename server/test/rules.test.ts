import { test } from "node:test";
import assert from "node:assert/strict";
import { versionOf, daanBody, centsOf, derOf, waffoHeaders, waffoSession, waffoSigned, WAFFO_CHECKOUT_PATH, WAFFO_WEBHOOK_KEYS, payUnlock, pondStep, pondOn, emptyPond, withDays, placesOpenBy, placesOpenByFish, POND_FREE, POND_FISH_PRICES, POND_GOODS, feedbackOf, feedbackMail, isMail, FEEDBACK_MAX, whoOf, clientOf, postEdit, REPLY_MAX, refundTakes, shopItems, shopProducts, checkoutForm, payPageLanguage, stripeSigned, UNLOCKABLE, addMembership, smallTalkBody, bochaResults, noThinking, charsetOf, CODE_LENGTH, costMicro, MAX_RESULTS, pageText, publicUrl, searchBody, usageOf, dayOf, DEFAULT_MODEL, emptyWallet, MONTH_MS, newCode, normalizeCode, settle, spend, deviceOf, MAX_TOKENS, MEMORY_MAX_TOKENS, MEMORY_MODEL, memoryBody, newDevice, SCRIPTURE, scriptureBody, turnOf, upstreamBody, VISION_MODEL, MAX_IMAGES } from "../src/rules.ts";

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
  // The six it keeps never begin on an answer whose question the book cannot see.
  const half = scriptureBody({
    messages: [{ role: "assistant", content: "更早的答" }, { role: "user", content: "問一" }, { role: "assistant", content: "答一" }, { role: "user", content: "問二" }],
  })!;
  assert.deepEqual((half.messages as { content: string }[]).map((m) => m.content), ["問一", "答一", "問二"]);
  assert.equal(SCRIPTURE.wenchao, "https://wenchao.foyue.org/api/ai");
  assert.equal(SCRIPTURE.daan, "https://foyue.org/api/ask");
});

test("a question for 大安 goes on as one short question and the last six turns", () => {
  const history = Array.from({ length: 8 }, (_, i) => ({ role: i % 2 ? "assistant" : "user", content: `第${i}句`.padEnd(900, "。") }));
  const out = daanBody({ q: `  ${"問".repeat(400)}  `, history: [...history, { role: "system", content: "x" }], model: "x" })!;
  assert.equal(out.q.length, 300);
  assert.equal(out.history.length, 6);
  assert.equal(out.history[0].content.startsWith("第2句"), true);
  assert.equal(out.history.every((m) => m.content.length <= 800), true);
  assert.equal("model" in out, false);
  assert.deepEqual(daanBody({ q: "念佛", history: "x" }), { q: "念佛", history: [] });
  // As above: a history that begins on an answer begins at the question after it.
  const half = daanBody({ q: "再說細一點", history: [{ role: "assistant", content: "更早的答" }, { role: "user", content: "問一" }, { role: "assistant", content: "答一" }] })!;
  assert.deepEqual(half.history.map((m) => m.content), ["問一", "答一"]);
  assert.equal(daanBody({ q: "  " }), null);
  assert.equal(daanBody(null), null);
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


test("a search sends only the words, a known freshness and a few results", () => {
  assert.deepEqual(searchBody({ query: "  印光大師   生平 ", freshness: "oneWeek", count: 50, extra: "x" }), { query: "印光大師 生平", freshness: "oneWeek", count: MAX_RESULTS, summary: true });
  assert.equal(searchBody({ query: "a", freshness: "always" })!.freshness, "noLimit");
  assert.equal(searchBody({ query: "   " }), null);
  assert.equal(searchBody(null), null);
});

test("Bocha's pages become results; anything not http(s) is dropped", () => {
  const r = bochaResults({ data: { webPages: { value: [
    { name: "淨土宗", url: "https://example.org/a", summary: "摘要  一", siteName: "例", datePublished: "2026-10-01T08:00:00+08:00" },
    { name: "壞的", url: "javascript:alert(1)", snippet: "x" },
    { name: "只有摘錄", url: "http://example.org/b", snippet: "摘錄" },
  ] } } });
  assert.deepEqual(r.map((x) => [x.title, x.snippet, x.date]), [["淨土宗", "摘要 一", "2026-10-01"], ["只有摘錄", "摘錄", null]]);
  assert.deepEqual(bochaResults({ code: 403 }), []);
});

test("only public pages may be read", () => {
  assert.ok(publicUrl("https://www.foyue.org/a?b=1"));
  assert.ok(publicUrl("http://8.8.8.8/"));
  for (const bad of [
    "file:///etc/passwd", "ftp://example.org/", "http://localhost/", "http://127.0.0.1/", "http://10.0.0.5/", "http://192.168.1.1/",
    "http://172.20.0.1/", "http://169.254.169.254/latest/meta-data", "http://100.64.0.1/", "http://[::1]/", "http://2130706433/",
    "http://0x7f.0.0.1/", "http://router.lan/", "http://box.internal/", "http://user:pw@example.org/", "http://example.org:8080/", "not a url", 42,
  ]) assert.equal(publicUrl(bad), null, String(bad));
});

test("a page's charset comes from its header, else its meta, else utf-8", () => {
  assert.equal(charsetOf("text/html; charset=GBK", ""), "gbk");
  assert.equal(charsetOf("text/html", '<meta charset="gb2312">'), "gb2312");
  assert.equal(charsetOf(null, ""), "utf-8");
});

test("a page's words leave out scripts and menus and keep the article", () => {
  const html = `<html><head><title>念佛 &amp; 往生</title><script>var x = "<p>no</p>";</script></head><body>
    <nav><a>首頁</a></nav><header>網站名</header>
    <article><h1>標題</h1><p>第一段，${"字".repeat(200)}</p><p>第二段&nbsp;有&#x5B57;</p></article>
    <footer>版權</footer></body></html>`;
  const p = pageText(html);
  assert.equal(p.title, "念佛 & 往生");
  assert.ok(p.text.startsWith("標題\n第一段"));
  assert.ok(p.text.endsWith("第二段 有字"));
  for (const gone of ["首頁", "網站名", "版權", "var x", "no"]) assert.ok(!p.text.includes(gone), gone);
  assert.equal(pageText(`<p>${"a".repeat(50)}</p>`, 10).cut, true);
});

test("a deployment's own model answers, straight away, without thinking first", () => {
  const sent = upstreamBody({ model: "deepseek-ai/DeepSeek-V3", messages: [] }, "deepseek-ai/DeepSeek-V4.1-Flash");
  assert.equal(sent.model, "deepseek-ai/DeepSeek-V4.1-Flash");
  assert.equal(sent.enable_thinking, false);
  assert.equal(upstreamBody({ model: "deepseek-ai/DeepSeek-V3", messages: [] }).model, "deepseek-ai/DeepSeek-V3");
  assert.deepEqual(noThinking("deepseek-ai/DeepSeek-V3"), {});
  assert.equal(memoryBody({ messages: [] }).enable_thinking, false);
});

test("small talk goes to the small model, short, without tools or thinking", () => {
  const sent = smallTalkBody({ model: "deepseek-ai/DeepSeek-V3", messages: [{ role: "user", content: "謝謝" }], tools: [{}], stream: true }, "Qwen/Qwen3-8B");
  assert.equal(sent.model, "Qwen/Qwen3-8B");
  assert.equal(sent.tools, undefined);
  assert.equal(sent.enable_thinking, false);
  assert.ok((sent.max_tokens as number) <= 300);
  assert.deepEqual(sent.stream_options, { include_usage: true });
});

test("a picture goes to the model that sees, even on a deployment that names its own", () => {
  const picture = { type: "image_url", image_url: { url: "data:image/jpeg;base64,AAAA" } };
  const messages = [{ role: "user", content: [{ type: "text", text: "這是什麼字？" }, picture] }];
  assert.equal(upstreamBody({ messages }, "deepseek-ai/DeepSeek-V4.1-Flash").model, VISION_MODEL);
  assert.equal(upstreamBody({ messages: [{ role: "user", content: "你好" }] }).model, DEFAULT_MODEL);
});

test("only the newest pictures are sent on", () => {
  const picture = (n: number) => ({ type: "image_url", image_url: { url: `data:image/jpeg;base64,${n}` } });
  const old = { role: "user", content: [{ type: "text", text: "舊" }, picture(0), picture(1)] };
  const now = { role: "user", content: [{ type: "text", text: "新" }, ...Array.from({ length: MAX_IMAGES }, (_, i) => picture(i + 2))] };
  const sent = upstreamBody({ messages: [old, { role: "assistant", content: "好" }, now] }).messages as { content: unknown }[];
  assert.deepEqual(sent[0].content, [{ type: "text", text: "舊" }]);
  assert.equal((sent[2].content as unknown[]).length, MAX_IMAGES + 1);
});

test("the small model reads the words, not the pictures", () => {
  const messages = [{ role: "user", content: [{ type: "text", text: "謝謝" }, { type: "image_url", image_url: { url: "x" } }] }];
  assert.deepEqual(smallTalkBody({ messages }).messages, [{ role: "user", content: "謝謝" }]);
  assert.deepEqual(memoryBody({ messages }).messages, [{ role: "user", content: "謝謝" }]);
});

test("an unlock is paid once, from any credits, today's free ones first, and asking again charges nothing", () => {
  const w = { free: 30, freeDay: "2026-11-06", paid: 500, memberLeft: 0, memberNext: 0 };
  const first = payUnlock(w, 450, false)!;
  assert.equal(first.charged, 450);
  assert.deepEqual(first.wallet, { ...w, free: 0, paid: 80 });
  const again = payUnlock(first.wallet, 450, true)!;
  assert.equal(again.charged, 0);
  assert.deepEqual(again.wallet, first.wallet);
  // Credits are one kind: thirty given today make up what was bought short.
  assert.deepEqual(payUnlock({ ...w, paid: 420 }, 450, false)!.wallet, { ...w, free: 0, paid: 0 });
  assert.equal(payUnlock({ ...w, paid: 419 }, 450, false), null);
  assert.ok(UNLOCKABLE.includes("lotus"));
  assert.ok(UNLOCKABLE.includes("lotus_bibs"));
  // Neither a set of fish (sold one by one at the pond's market since 11-13) nor a place.
  assert.ok(!UNLOCKABLE.includes("fish_koi") && !UNLOCKABLE.includes("place_jewel"));
  // The pond itself is never sold.
  assert.ok(!UNLOCKABLE.includes("pond"));
});

test("every pack is the same rate, smallest first, nonsense left out", () => {
  const p = shopProducts(50, " 30,10,abc,10,0,100 ");
  assert.deepEqual(p.map((x) => [x.id, x.credits, x.amount]), [["credits-500", 500, 1000], ["credits-1500", 1500, 3000], ["credits-5000", 5000, 10000]]);
  assert.deepEqual(shopProducts(0, "10"), []);
});

test("a checkout carries who bought what, and returns to the site", () => {
  const f = new URLSearchParams(checkoutForm(shopProducts(50, "10")[0], "u:abc", "https://lotus.foyue.org/"));
  assert.equal(f.get("metadata[owner]"), "u:abc");
  assert.equal(f.get("metadata[credits]"), "500");
  assert.equal(f.get("line_items[0][price_data][unit_amount]"), "1000");
  assert.equal(f.get("success_url"), "https://lotus.foyue.org/paid");
  assert.equal(f.get("locale"), "auto");
  assert.equal(new URLSearchParams(checkoutForm(shopProducts(50, "10")[0], "u:abc", "https://lotus.foyue.org/", "zh-Hant-HK")).get("locale"), "zh-HK");
});

test("the payment page speaks the phone's language as far as it has it, Chinese told apart as the app's interface is", () => {
  const w = (tag: unknown) => payPageLanguage(tag)?.waffo ?? null;
  // Simplified: a mainland or Singapore phone, or Hans said outright, even in Hong Kong.
  assert.equal(w("zh-CN"), "zh-Hans");
  assert.equal(w("zh-Hans-CN"), "zh-Hans");
  assert.equal(w("zh_SG"), "zh-Hans");
  assert.equal(w("zh-Hans-HK"), "zh-Hans");
  assert.equal(w("zh"), "zh-Hans");
  // Traditional: Taiwan's, Hong Kong's, Macau's, or Hant said outright.
  assert.equal(w("zh-TW"), "zh-Hant-TW");
  assert.equal(w("zh-Hant-TW"), "zh-Hant-TW");
  assert.equal(w("zh-Hant"), "zh-Hant-TW");
  assert.equal(w("zh-HK"), "zh-Hant-HK");
  assert.equal(w("zh-Hant-MO"), "zh-Hant-HK");
  // Others the page has, and any it has not given the app's own Traditional.
  assert.equal(w("en-US"), "en");
  assert.equal(w("en-GB"), "en");
  assert.equal(w("ja-JP"), "ja-JP");
  assert.equal(w("pt-PT"), "pt-BR");
  assert.equal(w("fr-FR"), "zh-Hant-TW");
  // The first of the phone's languages that the page has, as Android picks the app's interface from the list.
  assert.equal(w("fr-FR,zh-CN"), "zh-Hans");
  assert.equal(w("zh-TW, en-US"), "zh-Hant-TW");
  assert.equal(w("de-DE,ja-JP,en-US"), "ja-JP");
  assert.equal(payPageLanguage("ko-KR")?.stripe, "ko");
  // An app from before says nothing, and nothing is said.
  assert.equal(w(undefined), null);
  assert.equal(w(""), null);
  assert.equal(w(42), null);
  assert.equal(w("<script>"), null);
});

test("only Stripe's own fresh signature is taken", async () => {
  const secret = "whsec_test", body = '{"type":"x"}', t = 1_800_000_000;
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = [...new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(`${t}.${body}`)))].map((b) => b.toString(16).padStart(2, "0")).join("");
  assert.equal(await stripeSigned(`t=${t},v1=${sig}`, body, secret, t * 1000), true);
  assert.equal(await stripeSigned(`t=${t},v1=${sig}`, body + " ", secret, t * 1000), false);
  assert.equal(await stripeSigned(`t=${t},v1=${sig}`, body, secret, (t + 301) * 1000), false);
  assert.equal(await stripeSigned(null, body, secret, t * 1000), false);
});

test("a refund takes back what that part bought, once, whatever Stripe sends", () => {
  assert.equal(refundTakes(500, 1000, 1000, 0), 500);
  assert.equal(refundTakes(500, 1000, 400, 0), 200);
  assert.equal(refundTakes(500, 1000, 1000, 200), 300);
  assert.equal(refundTakes(500, 1000, 1000, 500), 0);
  assert.equal(refundTakes(500, 1000, 5000, 0), 500);
});

test("only what can be unlocked is on sale, each once", () => {
  assert.deepEqual(shopItems(undefined), ["lotus"]);
  assert.deepEqual(shopItems("lotus,fish_koi"), ["lotus"]);
  assert.deepEqual(shopItems(" lotus, nonsense ,lotus,lotus_bibs"), ["lotus", "lotus_bibs"]);
  assert.deepEqual(shopItems(""), []);
});

test("feedback keeps a known kind and some words, cut to size, a log only with a problem", () => {
  assert.equal(feedbackOf({ kind: "praise", text: "hi" }, "app"), null);
  assert.equal(feedbackOf({ kind: "idea", text: "   " }, "site"), null);
  const f = feedbackOf({ kind: "idea", text: " 想要一個 ", log: "trace", contact: "a@b.co", version: "x".repeat(99) }, "site")!;
  assert.equal(f.text, "想要一個");
  assert.equal(f.log, "");
  assert.equal(f.version.length, 40);
  assert.equal(feedbackOf({ kind: "bug", text: "", log: "java.lang.X" }, "app")!.log, "java.lang.X");
  assert.equal(feedbackOf({ kind: "bug", text: "x".repeat(9000) }, "app")!.text.length, FEEDBACK_MAX);
});

test("the mail says what kind, where from, and how to answer", () => {
  const m = feedbackMail(feedbackOf({ kind: "bug", text: "手帳打不開", contact: "a@b.co", version: "0.9", os: "Android 15" }, "app")!, 7);
  assert.match(m.subject, /問題 · 手帳打不開/);
  assert.match(m.text, /#7 · 問題 · App/);
  assert.match(m.text, /聯絡：a@b.co/);
  assert.equal(isMail("a@b.co"), true);
  assert.equal(isMail("line: abc"), false);
});

test("a wish can be opened to 蓮友園地, only when asked and only with words", () => {
  assert.equal(feedbackOf({ kind: "wish", text: "想要念佛小組" }, "site")!.kind, "wish");
  assert.equal(feedbackOf({ kind: "wish", text: "想要" }, "site")!.open, false);
  assert.equal(feedbackOf({ kind: "wish", text: "想要", open: true }, "site")!.open, true);
  assert.equal(feedbackOf({ kind: "wish", text: "想要", open: "yes" }, "site")!.open, false);
  assert.equal(feedbackOf({ kind: "bug", text: "", log: "trace", open: true }, "app")!.open, false);
  const m = feedbackMail(feedbackOf({ kind: "wish", text: "想要", open: true }, "site")!, 3);
  assert.match(m.text, /#3 · 許願 · 網站 · 願意公開，待審/);
});

test("a writer's name in 蓮友園地 is 蓮友 and four letters, the same for the same writer", async () => {
  const a = await whoOf("app:abc");
  assert.match(a, /^蓮友 [A-Z2-9]{4}$/);
  assert.equal(await whoOf("app:abc"), a);
  assert.notEqual(await whoOf("app:abd"), a);
});

test("a browser's id is a plain random string or nothing", () => {
  assert.equal(clientOf("abcdefghijklmnop"), "abcdefghijklmnop");
  assert.equal(clientOf("short"), null);
  assert.equal(clientOf("has space in it 123"), null);
  assert.equal(clientOf(null), null);
});

test("the project changes a post only in known ways", () => {
  assert.equal(postEdit({ id: 0, state: "shown" }), null);
  assert.equal(postEdit({ id: 4 }), null);
  assert.equal(postEdit({ id: 4, state: "deleted" }), null);
  assert.deepEqual(postEdit({ id: 4, state: "shown", status: "doing" }), { id: 4, state: "shown", status: "doing" });
  assert.deepEqual(postEdit({ id: 4, status: "" }), { id: 4, status: "" });
  assert.equal(postEdit({ id: 4, reply: "x".repeat(5000) })!.reply!.length, REPLY_MAX);
  assert.deepEqual(postEdit({ id: 4, version: " 0.2.4 " }), { id: 4, version: "0.2.4" });
});

const RSA = { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" } as const;
const b64 = (bytes: ArrayBuffer) => Buffer.from(bytes).toString("base64");

async function rsaPair() {
  const pair = await crypto.subtle.generateKey({ ...RSA, modulusLength: 2048, publicExponent: new Uint8Array([1, 0, 1]) }, true, ["sign", "verify"]);
  return {
    pair,
    privatePem: `-----BEGIN PRIVATE KEY-----\n${b64(await crypto.subtle.exportKey("pkcs8", pair.privateKey))}\n-----END PRIVATE KEY-----`,
    publicB64: b64(await crypto.subtle.exportKey("spki", pair.publicKey)),
  };
}

test("a request to Waffo is signed over method, path, seconds and the body's hash", async () => {
  const { pair, privatePem } = await rsaPair();
  const body = JSON.stringify({ productId: "PROD_1" });
  const now = Date.parse("2026-11-12T00:00:00Z");
  // The key may come as PEM or as bare base64 in quotes, as the dashboard's .env gives it.
  for (const key of [privatePem, `"${privatePem.replace(/-----[^-]+-----|\n/g, "")}"`]) {
    const h = await waffoHeaders("POST", WAFFO_CHECKOUT_PATH, body, "MER_x", key, now);
    assert.equal(h["x-merchant-id"], "MER_x");
    assert.equal(h["x-timestamp"], String(now / 1000));
    const hash = b64(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(body)));
    const signed = new TextEncoder().encode(`POST\n${WAFFO_CHECKOUT_PATH}\n${now / 1000}\n${hash}`);
    assert.equal(await crypto.subtle.verify(RSA, pair.publicKey, derOf(h["x-signature"]), signed), true);
  }
});

test("a Waffo webhook is believed only with its key, its body as sent and a fresh t", async () => {
  const { pair, publicB64 } = await rsaPair();
  const payload = JSON.stringify({ eventType: "order.completed", mode: "prod" });
  const t = Date.parse("2026-11-12T00:00:00Z");
  const sig = b64(await crypto.subtle.sign(RSA, pair.privateKey, new TextEncoder().encode(`${t}.${payload}`)));
  const header = `t=${t},v1=${sig}`;
  assert.equal(await waffoSigned(header, payload, publicB64, t), true);
  // Retries keep the first t for a while.
  assert.equal(await waffoSigned(header, payload, publicB64, t + 44 * 60_000), true);
  assert.equal(await waffoSigned(header, payload, publicB64, t + 46 * 60_000), false);
  assert.equal(await waffoSigned(header, payload, publicB64, t - 2 * 60_000), false);
  assert.equal(await waffoSigned(header, payload + " ", publicB64, t), false);
  assert.equal(await waffoSigned(header, payload, WAFFO_WEBHOOK_KEYS.prod, t), false);
  assert.equal(await waffoSigned(null, payload, publicB64, t), false);
  assert.equal(await waffoSigned("t=1,v1=not base64!", payload, publicB64, t), false);
});

test("Waffo's built-in webhook keys are RSA public keys", async () => {
  for (const k of Object.values(WAFFO_WEBHOOK_KEYS)) await crypto.subtle.importKey("spki", derOf(k), RSA, false, ["verify"]);
});

test("amounts are read as fen, and a pack's session carries its own price and owner", () => {
  assert.equal(centsOf("10.00"), 1000);
  assert.equal(centsOf("98.5"), 9850);
  assert.equal(centsOf(30), 3000);
  assert.ok(Number.isNaN(centsOf("abc")));
  assert.ok(Number.isNaN(centsOf(undefined)));
  const [pack] = shopProducts(50, "30");
  assert.equal(pack.methods, undefined);
  const s = waffoSession(pack, "PROD_1", "dev1", "https://lotus.foyue.org/", "order-1") as Record<string, any>;
  assert.equal(s.productId, "PROD_1");
  assert.equal(s.currency, "CNY");
  assert.deepEqual(s.priceSnapshot, { amount: "30.00", taxCategory: "digital_goods" });
  assert.equal(s.successUrl, "https://lotus.foyue.org/paid");
  assert.equal(s.orderMerchantExternalId, "order-1");
  assert.deepEqual(s.metadata, { owner: "dev1", product: "credits-1500" });
  assert.equal("includePaymentMethods" in s, false);
  assert.equal("language" in s, false);
  const zh = waffoSession(pack, "PROD_1", "dev1", "https://lotus.foyue.org/", "order-1", "zh-Hans-CN") as Record<string, any>;
  assert.equal(zh.language, "zh-Hans");
});

test("a pack under 10 元 is paid by WeChat Pay alone, at the same rate as the rest", () => {
  const packs = shopProducts(50, "6,30");
  assert.deepEqual(packs.map((p) => [p.credits, p.amount, p.methods ?? null]), [[300, 600, ["wechat"]], [1500, 3000, null]]);
  const s = waffoSession(packs[0], "PROD_1", "dev1", "https://lotus.foyue.org", "o") as Record<string, any>;
  assert.deepEqual(s.includePaymentMethods, ["wechat"]);
  assert.deepEqual(s.priceSnapshot, { amount: "6.00", taxCategory: "digital_goods" });
});

test("the pond gives three pails and three handfuls a day, then what was bought, and a new day gives them again", () => {
  const w = { free: 50, freeDay: "2026-11-13", paid: 0, memberLeft: 0, memberNext: 0 };
  const prices = { pail: 5, food: 1 };
  let s = emptyPond("2026-11-13");
  for (let k = 0; k < POND_FREE; k++) s = pondStep(s, { id: `p${k}`, kind: "pail" }, w, prices).state;
  assert.equal(pondStep(s, { id: "x", kind: "pail" }, w, prices).result, "none");
  const bought = pondStep(s, { id: "b", kind: "buy_pail" }, w, prices);
  assert.equal(bought.result, "ok");
  assert.equal(bought.wallet.free, 45);
  assert.equal(bought.state.boughtPails, 1);
  const used = pondStep(bought.state, { id: "u", kind: "pail" }, bought.wallet, prices);
  assert.equal(used.state.boughtPails, 0);
  // Too little to buy with.
  assert.equal(pondStep(s, { id: "c", kind: "buy_food" }, { ...w, free: 0 }, prices).result, "not_enough");
  // A new day: the free ones again, what was bought kept.
  const next = pondOn({ ...s, boughtFood: 2, released: 40 }, "2026-11-14");
  assert.deepEqual(next, { day: "2026-11-14", pails: 0, feeds: 0, boughtPails: 0, boughtFood: 2, released: 40, waiting: [], countedToday: 0, fishToday: 0, foodToday: 0, days: 3, opened: 2 });
});

test("one creature is bought at its own price, waits for the pail, and a pail holds no more than five", () => {
  const w = { free: 3, freeDay: "2026-11-13", paid: 10, memberLeft: 0, memberNext: 0 };
  const prices = { pail: 5, food: 1 };
  let s = emptyPond("2026-11-13");
  const snail = pondStep(s, { id: "a", kind: "buy_fish", look: "sn" }, w, prices);
  assert.equal(snail.result, "ok");
  assert.equal(snail.charged, POND_FISH_PRICES.sn);
  assert.deepEqual(snail.state.waiting, ["sn"]);
  const turtle = pondStep(snail.state, { id: "b", kind: "buy_fish", look: "st" }, snail.wallet, prices);
  assert.equal(turtle.charged, 5);
  // Free credits first, then bought ones.
  assert.equal(turtle.wallet.free, 0);
  assert.equal(turtle.wallet.paid, 7);
  // Each kind its own price: a sea turtle above a snail.
  assert.ok(POND_FISH_PRICES.st > POND_FISH_PRICES.sn);
  // An invasive kind, or anything not listed, is never sold.
  assert.equal(pondStep(s, { id: "c", kind: "buy_fish", look: "brazil" }, w, prices).result, "bad");
  assert.equal(pondStep(s, { id: "c", kind: "buy_fish" }, w, prices).result, "bad");
  // Too few credits takes nothing.
  assert.equal(pondStep(s, { id: "d", kind: "buy_fish", look: "st" }, { ...w, free: 0, paid: 4 }, prices).result, "not_enough");
  // Taken into the pail, it waits no more; one not waiting cannot be taken.
  const taken = pondStep(turtle.state, { id: "e", kind: "take_fish", look: "sn" }, turtle.wallet, prices);
  assert.deepEqual(taken.state.waiting, ["st"]);
  assert.equal(pondStep(taken.state, { id: "f", kind: "take_fish", look: "sn" }, w, prices).result, "none");
  // Five waiting is a full pail.
  s = { ...s, waiting: ["sn", "sn", "sn", "sn", "sn"] };
  assert.equal(pondStep(s, { id: "g", kind: "buy_fish", look: "sn" }, { ...w, paid: 99 }, prices).result, "full");
});

test("a set of fish is sold no more", () => {
  for (const set of POND_GOODS) assert.ok(!UNLOCKABLE.includes(set));
  assert.deepEqual(shopItems(undefined), ["lotus"]);
});

test("what was let go is counted only in believable amounts", () => {
  const w = { free: 0, freeDay: "2026-11-13", paid: 0, memberLeft: 0, memberNext: 0 };
  const s = emptyPond("2026-11-13");
  assert.equal(pondStep(s, { id: "r", kind: "released", n: 5 }, w, { pail: 5, food: 1 }).state.released, 5);
  assert.equal(pondStep(s, { id: "r", kind: "released", n: 500 }, w, { pail: 5, food: 1 }).result, "bad");
  assert.equal(pondStep(s, { id: "r", kind: "launch" }, w, { pail: 5, food: 1 }).result, "bad");
});

test("every creature let go counts toward the places, bought or given alike, and a place opens as the water before is full", () => {
  let s = emptyPond("2026-11-28");
  const w = { free: 50, paid: 0, memberLeft: 0, memberNext: 0 } as any;
  const prices = { pail: 5, food: 1 };
  for (let k = 0; k < 4; k++) s = pondStep(s, { id: `r${k}`, kind: "released", n: 5 }, w, prices).state;
  assert.equal(s.released, 20);
  assert.equal(s.opened, 1);
  // The small pond holds 360: the 河 opens with the 360th, the 湖 600 later.
  s = { ...s, released: 355 };
  s = pondStep(s, { id: "x", kind: "released", n: 5 }, w, prices).state;
  assert.equal(s.opened, 2);
  assert.equal(placesOpenByFish(959), 2);
  assert.equal(placesOpenByFish(960), 3);
  assert.equal(placesOpenByFish(4860), 6);
});

test("a day of letting go counts once, when its first whole pail is let go", () => {
  const w = { free: 50, paid: 0, memberLeft: 0, memberNext: 0 } as any;
  const prices = { pail: 5, food: 1 };
  let s = pondOn(emptyPond("2026-11-21"), "2026-11-21");
  assert.equal(s.days, 0);
  assert.equal(s.opened, 1);
  // Four let go is not yet a pail; the fifth makes the day; the rest of the day adds nothing.
  s = pondStep(s, { id: "a", kind: "released", n: 4 }, w, prices).state;
  assert.equal(s.days, 0);
  s = pondStep(s, { id: "b", kind: "released", n: 1 }, w, prices).state;
  assert.equal(s.days, 1);
  s = pondStep(s, { id: "c", kind: "released", n: 10 }, w, prices).state;
  assert.equal(s.days, 1);
  // Days need not follow one another; since 11-28 they open nothing (the water filling does), but are still kept.
  for (const day of ["2026-11-23", "2026-11-30"]) {
    s = pondOn(s, day);
    s = pondStep(s, { id: `r${day}`, kind: "released", n: 5 }, w, prices).state;
  }
  assert.equal(s.days, 3);
  assert.equal(s.opened, 1);
  assert.equal(placesOpenBy(48), 6);
  assert.equal(placesOpenBy(47), 5);
});

test("a pond kept before the days were counted keeps every place it had opened", () => {
  // 250 let go opened the sea under the earlier rule; as days that is only 17, yet the sea stays open.
  const s = withDays({ ...emptyPond("2026-11-20"), released: 250 });
  assert.equal(s.days, 17);
  assert.equal(s.opened, 5);
  // And a later day's letting-go never closes it.
  const next = pondStep(pondOn(s, "2026-11-21"), { id: "x", kind: "released", n: 5 }, { free: 0, paid: 0, memberLeft: 0, memberNext: 0 } as any, { pail: 5, food: 1 }).state;
  assert.equal(next.days, 18);
  assert.equal(next.opened, 5);
});

test("creatures and handfuls are bought with no daily ceiling, only as the credits and the pail allow", () => {
  let s = emptyPond("2026-11-14");
  let w = { free: 0, paid: 500, memberLeft: 0, memberNext: 0 } as any;
  const prices = { pail: 5, food: 1 };
  for (let k = 0; k < 40; k++) {
    const step = pondStep(s, { id: `f${k}`, kind: "buy_fish", look: "sn" }, w, prices);
    assert.equal(step.result, "ok");
    s = { ...step.state, waiting: [] };
    w = step.wallet;
  }
  for (let k = 0; k < 40; k++) {
    const step = pondStep(s, { id: `h${k}`, kind: "buy_food" }, w, prices);
    assert.equal(step.result, "ok");
    s = step.state;
    w = step.wallet;
  }
  assert.equal(s.boughtFood, 40);
  // The pail still holds five, those waiting for it included.
  for (let k = 0; k < 5; k++) s = pondStep(s, { id: `p${k}`, kind: "buy_fish", look: "sn" }, w, prices).state;
  assert.equal(pondStep(s, { id: "p6", kind: "buy_fish", look: "sn" }, w, prices).result, "full");
  // And too few credits is said as ever.
  const poor = { free: 0, paid: 0, memberLeft: 0, memberNext: 0 } as any;
  assert.equal(pondStep(emptyPond("2026-11-14"), { id: "q", kind: "buy_food" }, poor, prices).result, "not_enough");
});

test("an app's version is kept only as three plain numbers", () => {
  assert.equal(versionOf("0.2.5"), "0.2.5");
  assert.equal(versionOf("10.20.300"), "10.20.300");
  assert.equal(versionOf(null), "");
  assert.equal(versionOf("0.2.5-debug"), "");
  assert.equal(versionOf("<script>"), "");
  assert.equal(versionOf("1.2"), "");
});
