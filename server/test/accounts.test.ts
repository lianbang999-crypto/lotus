import { test } from "node:test";
import assert from "node:assert/strict";
import { codeEmail, hashPassword, loginOf, newEmailCode, newSessionToken, passwordMatches, passwordProblem } from "../src/accounts.ts";

test("a sign-in name is an email or a phone number, written one way", () => {
  assert.deepEqual(loginOf(" Foo@Example.ORG "), { kind: "email", value: "foo@example.org" });
  assert.deepEqual(loginOf("138 1234-5678"), { kind: "phone", value: "+8613812345678" });
  assert.deepEqual(loginOf("+8613812345678"), { kind: "phone", value: "+8613812345678" });
  assert.deepEqual(loginOf("+85291234567"), { kind: "phone", value: "+85291234567" });
  for (const bad of ["", "foo@", "@x.org", "a b@x.org", "12345", "23812345678", 42, null]) assert.equal(loginOf(bad), null, String(bad));
});

test("a password is long enough and not one repeated or all digits", () => {
  assert.equal(passwordProblem("lotus-2026"), null);
  assert.match(passwordProblem("short")!, /至少/);
  assert.match(passwordProblem("12345678")!, /簡單/);
  assert.match(passwordProblem("aaaaaaaa")!, /簡單/);
  assert.match(passwordProblem(undefined)!, /至少/);
});

test("a password is kept only as a salted hash, and checked against it", async () => {
  const kept = await hashPassword("lotus-2026", 1000);
  assert.ok(kept.startsWith("pbkdf2$1000$") && !kept.includes("lotus-2026"));
  assert.ok(await passwordMatches("lotus-2026", kept));
  assert.ok(!(await passwordMatches("lotus-2027", kept)));
  assert.notEqual(await hashPassword("lotus-2026", 1000), kept);
  assert.ok(!(await passwordMatches("lotus-2026", "plain")));
});

test("codes are six digits; sessions are long and random", () => {
  for (let i = 0; i < 50; i++) assert.match(newEmailCode(), /^\d{6}$/);
  const s = newSessionToken();
  assert.match(s, /^ls_[0-9a-f]{64}$/);
  assert.notEqual(newSessionToken(), s);
});

test("the email says what the code is for and nothing more", () => {
  const m = codeEmail("123456", "reset");
  assert.equal(m.subject, "蓮寶驗證碼 123456");
  assert.ok(m.text.includes("重設") && m.text.includes("10 分鐘"));
  assert.ok(m.html.includes("123456"));
});
