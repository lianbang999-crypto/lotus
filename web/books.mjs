// The books for the web version, from the same corpus the app carries (tools/corpus): one file a book, named by what
// it holds so it is cached for good, and an index of the collections, the books and where each source the services
// cite lies (`source_ref`, as the app's `CorpusStore.articleIdForSource` finds it). Original text and 白話 are kept
// apart as they are in the database; nothing AI-made is in it.
//
//   node --experimental-sqlite web/books.mjs <out dir>
//
// It reads the whole corpus (build/corpus/corpus.db) where it was built, otherwise what the APK carries
// (app/src/main/assets/corpus/corpus.db) and the download packs beside it (build/books/*.db.gz).

import { createHash } from "node:crypto";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { DatabaseSync } from "node:sqlite";
import { gunzipSync } from "node:zlib";
import { fileURLToPath } from "node:url";

const repo = fileURLToPath(new URL("..", import.meta.url));
const out = process.argv[2];
if (!out) throw new Error("usage: books.mjs <out dir>");

const full = join(repo, "build/corpus/corpus.db");
const sources = [];
let scratch = null;
if (existsSync(full)) sources.push(full);
else {
  sources.push(join(repo, "app/src/main/assets/corpus/corpus.db"));
  const packs = join(repo, "build/books");
  if (existsSync(packs)) {
    scratch = mkdtempSync(join(tmpdir(), "lotus-books-"));
    for (const f of readdirSync(packs).filter((x) => x.endsWith(".db.gz"))) {
      const path = join(scratch, f.replace(/\.gz$/, ""));
      writeFileSync(path, gunzipSync(readFileSync(join(packs, f))));
      sources.push(path);
    }
  }
}

const collections = new Map();
const books = new Map();
for (const path of sources) {
  const db = new DatabaseSync(path, { readOnly: true });
  for (const c of db.prepare("SELECT id, title, subtitle, sort FROM collection").all()) collections.set(c.id, c);
  for (const b of db.prepare("SELECT id, collection_id, title, subtitle, sort FROM book").all()) {
    const articles = db.prepare("SELECT id, part, chapter, title, translator, has_trans, source_ref, content_hash FROM article WHERE book_id = ? ORDER BY sort").all(b.id);
    if (!articles.length) continue;
    const paras = db.prepare("SELECT kind, orig, trans FROM paragraph WHERE article_id = ? ORDER BY idx");
    const notes = db.prepare("SELECT para_idx, n, term, body FROM note WHERE article_id = ? ORDER BY para_idx, n");
    books.set(b.id, {
      id: b.id, collection: b.collection_id, title: b.title, subtitle: b.subtitle, sort: b.sort,
      articles: articles.map((a) => ({
        id: a.id, ref: a.source_ref, hash: a.content_hash, part: a.part, chapter: a.chapter, title: a.title, translator: a.translator, trans: a.has_trans === 1,
        paras: paras.all(a.id).map((p) => (p.trans === null ? [p.kind, p.orig] : [p.kind, p.orig, p.trans])),
        notes: notes.all(a.id).map((n) => [n.para_idx, n.n, n.term, n.body]),
      })),
    });
  }
  db.close();
}
if (scratch) rmSync(scratch, { recursive: true, force: true });

const dir = join(out, "books");
mkdirSync(dir, { recursive: true });
const index = {
  collections: [...collections.values()].sort((a, b) => a.sort - b.sort).map((c) => ({ id: c.id, title: c.title, subtitle: c.subtitle })),
  books: [],
  refs: {},
};
for (const b of [...books.values()].sort((x, y) => x.sort - y.sort || (x.id < y.id ? -1 : 1))) {
  const text = JSON.stringify(b);
  const file = `${b.id}-${createHash("sha256").update(text).digest("hex").slice(0, 12)}.json`;
  writeFileSync(join(dir, file), text);
  index.books.push({
    id: b.id, collection: b.collection, title: b.title, subtitle: b.subtitle, file,
    contents: b.articles.map((a) => [a.id, a.part, a.chapter, a.title]),
  });
  for (const a of b.articles) if (a.ref) index.refs[a.ref] = [b.id, a.id];
}
// The index stands apart from the books (library.json), as each book is cached for good and the index never.
writeFileSync(join(out, "library.json"), JSON.stringify(index));
console.log(`books: ${index.books.length} books, ${Object.keys(index.refs).length} sources, from ${sources.length} file(s)`);
