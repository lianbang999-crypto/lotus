// What a poster's QR code leads to, for the site's page /s (s.html, docs/SHARE.md): one small file an article
// (texts/a/<id>.json, its paragraphs as the corpus has them, original and 白話 apart) and one a book (texts/b/<id>.json,
// its contents), from the same corpus the app carries (tools/corpus). Nothing AI-made is in it, and no book of anyone's
// own, as those are never in the corpus. Generated, never in the repository; run it before the site is deployed.
//
//   node --experimental-sqlite site/texts.mjs
//
// It reads the whole corpus (build/corpus/corpus.db) where it was built, otherwise what the APK carries
// (app/src/main/assets/corpus/corpus.db) and the download packs beside it (build/books/*.db.gz), as web/books.mjs does.

import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { gunzipSync } from "node:zlib";
import { fileURLToPath } from "node:url";

const repo = fileURLToPath(new URL("..", import.meta.url));
const out = join(repo, "site/texts");

const full = join(repo, "build/corpus/corpus.db");
const sources = [];
let scratch = null;
if (existsSync(full)) sources.push(full);
else {
  const bundled = join(repo, "app/src/main/assets/corpus/corpus.db");
  if (!existsSync(bundled)) throw new Error("no corpus here: build it with tools/corpus first (AGENTS.md)");
  sources.push(bundled);
  const packs = join(repo, "build/books");
  if (existsSync(packs)) {
    scratch = mkdtempSync(join(tmpdir(), "lotus-texts-"));
    for (const f of readdirSync(packs).filter((x) => x.endsWith(".db.gz"))) {
      const path = join(scratch, f.replace(/\.gz$/, ""));
      writeFileSync(path, gunzipSync(readFileSync(join(packs, f))));
      sources.push(path);
    }
  }
}

rmSync(out, { recursive: true, force: true });
mkdirSync(join(out, "a"), { recursive: true });
mkdirSync(join(out, "b"), { recursive: true });

const ID = /^[A-Za-z0-9._-]{1,80}$/;
let articles = 0;
let books = 0;
const seen = new Set();
for (const path of sources) {
  const db = new DatabaseSync(path, { readOnly: true });
  const sets = new Map(db.prepare("SELECT id, title FROM collection").all().map((c) => [c.id, c.title]));
  for (const b of db.prepare("SELECT id, collection_id, title, subtitle FROM book ORDER BY sort").all()) {
    if (seen.has(b.id) || !ID.test(b.id)) continue;
    const list = db.prepare("SELECT id, part, chapter, title, has_trans FROM article WHERE book_id = ? ORDER BY sort").all(b.id);
    if (!list.length) continue;
    seen.add(b.id);
    const book = { id: b.id, title: b.title, subtitle: b.subtitle || "", collection: b.collection_id, set: sets.get(b.collection_id) || "" };
    writeFileSync(join(out, "b", `${b.id}.json`), JSON.stringify({ ...book, contents: list.map((a) => [a.id, a.part, a.chapter, a.title]) }));
    books++;
    const paras = db.prepare("SELECT kind, orig, trans FROM paragraph WHERE article_id = ? ORDER BY idx");
    const subs = db.prepare("SELECT para_idx, title FROM subhead WHERE article_id = ? ORDER BY para_idx");
    list.forEach((a, i) => {
      if (!ID.test(a.id)) return;
      const text = {
        id: a.id, title: a.title, part: a.part, chapter: a.chapter, book,
        trans: a.has_trans === 1,
        paras: paras.all(a.id).map((p) => (p.trans == null ? [p.kind, p.orig] : [p.kind, p.orig, p.trans])),
        subs: subs.all(a.id).map((s) => [s.para_idx, s.title]),
        prev: list[i - 1] ? [list[i - 1].id, list[i - 1].title] : null,
        next: list[i + 1] ? [list[i + 1].id, list[i + 1].title] : null,
      };
      writeFileSync(join(out, "a", `${a.id}.json`), JSON.stringify(text));
      articles++;
    });
  }
  db.close();
}
if (scratch) rmSync(scratch, { recursive: true, force: true });
console.log(`texts: ${books} books, ${articles} articles, from ${sources.length} file(s), in site/texts/`);
