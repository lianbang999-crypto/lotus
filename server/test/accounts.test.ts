import { test } from "node:test";
import assert from "node:assert/strict";
import {
  codeEmail, hashPassword, kdfFromText, kdfOf, kdfText, loginKeyOf, loginOf, newEmailCode, newSessionToken, passwordMatches, passwordProblem, standInKdf,
} from "../src/accounts.ts";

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

test("how a password is made into keys is checked, and kept and read back the same", () => {
  const kdf = { name: "pbkdf2-sha256", iterations: 600_000, salt: "00112233445566778899aabbccddeeff" };
  assert.deepEqual(kdfOf(kdf), kdf);
  assert.equal(kdfText(kdfOf(kdf)!), "pbkdf2-sha256$600000$00112233445566778899aabbccddeeff");
  assert.deepEqual(kdfFromText(kdfText(kdfOf(kdf)!)), kdf);
  assert.equal(kdfFromText(null), null);
  // Too few rounds, another function, a short or upper-case salt: refused, so no phone makes a weak key.
  for (const bad of [{ ...kdf, iterations: 100_000 }, { ...kdf, iterations: 600_000.5 }, { ...kdf, name: "argon2id" }, { ...kdf, salt: "0011" }, { ...kdf, salt: kdf.salt.toUpperCase() }, null, "x"]) {
    assert.equal(kdfOf(bad), null, JSON.stringify(bad));
  }
});

test("a login key is 32 bytes in lowercase hex", () => {
  const key = "ab".repeat(32);
  assert.equal(loginKeyOf(key), key);
  for (const bad of ["ab".repeat(31), "AB".repeat(32), "lotus-2026", 42, undefined]) assert.equal(loginKeyOf(bad), null, String(bad));
});

test("a name with no account gets a stand-in salt, the same each time and different for each name", async () => {
  const a = await standInKdf("secret", "foo@example.org");
  assert.deepEqual(await standInKdf("secret", "foo@example.org"), a);
  assert.notDeepEqual(await standInKdf("secret", "bar@example.org"), a);
  assert.notDeepEqual(await standInKdf("other", "foo@example.org"), a);
  assert.deepEqual(kdfOf(a), a);
});
