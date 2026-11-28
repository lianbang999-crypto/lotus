// Which pages may call which doors from a browser (src/origins.ts).
import { test } from "node:test";
import assert from "node:assert/strict";
import { webCors } from "../src/origins.ts";

const ask = (origin: string, path: string) =>
  webCors(new Request("https://lotus-api.foyue.org" + path, { headers: { origin } }));

test("the site's poster page may read the catalog of recordings, and nothing else", () => {
  const catalog = ask("https://lotus.foyue.org", "/v1/listen/catalog");
  assert.equal(catalog?.["access-control-allow-origin"], "https://lotus.foyue.org");
  assert.equal(catalog?.["access-control-allow-methods"], "GET, OPTIONS");
  for (const path of ["/v1/install", "/v1/quota", "/v1/vault/pull", "/v1/lotus/chat/completions", "/v1/ask/wenchao", "/v1/shop"]) {
    assert.equal(ask("https://lotus.foyue.org", path), null, path);
  }
});

test("the web version keeps its doors, and no other page has any", () => {
  assert.equal(ask("https://app.foyue.org", "/v1/vault/pull")?.["access-control-allow-origin"], "https://app.foyue.org");
  assert.equal(ask("https://app.foyue.org", "/v1/listen/catalog")?.["access-control-allow-methods"], "GET, POST, PUT, DELETE, OPTIONS");
  assert.equal(ask("https://evil.example", "/v1/listen/catalog"), null);
  assert.equal(ask("", "/v1/listen/catalog"), null);
});
