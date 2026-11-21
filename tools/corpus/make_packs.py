#!/usr/bin/env python3
"""
Split the full corpus into what the APK carries and what users download.

    python3 -I tools/corpus/make_packs.py \
      --full build/corpus/corpus.db \
      --base app/src/main/assets/corpus/corpus.db \
      --packs build/books

The base keeps every collection (so the shelf can list what is downloadable)
but only the BUNDLED books. Every other book becomes `<packs>/<id>-<version>.db.gz`, a
database with the same schema holding that book alone, listed in
`<packs>/index.json` with its size and the SHA-256 of the uncompressed file.
A pack's version is the hash of its articles' content hashes, so it changes
only when the text does.

The index also lists the scripture agents the app does not ship with, from
`tools/corpus/agents.json` (a list of {id, name, hint, thinking, source,
collections, service, url}; service is "wenchao" or "foyue", url is https).
The app adds them to its agent registry; an empty list means none.
"""

import argparse
import gzip
import hashlib
import json
import os
import shutil
import sqlite3
import sys

# What the APK carries (2026-10-25): 印光 念佛六百問, 白話精選讀本, 嘉言錄;
# 大安法師 問答, 文昌帝君陰騭文廣義節錄; and the short 淨土五經, five books since 2026-11-11.
BUNDLED = ["q600", "jx", "jy", "da-qa", "da-s31", "jing-amtj", "jing-gj", "jing-wlsj", "jing-ytz", "jing-xyp"]

PACK_FORMAT = 1

BOOK_TABLES = [
    ("book", "id = ?"),
    ("article", "book_id = ?"),
    ("paragraph", "article_id IN (SELECT id FROM article WHERE book_id = ?)"),
    ("note", "article_id IN (SELECT id FROM article WHERE book_id = ?)"),
    ("subhead", "article_id IN (SELECT id FROM article WHERE book_id = ?)"),
]


def schema(db):
    return [sql for (sql,) in db.execute("SELECT sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%'")]


def copy_books(full, out_path, books, meta_extra):
    if os.path.exists(out_path):
        os.remove(out_path)
    out = sqlite3.connect(out_path)
    for sql in schema(full):
        out.execute(sql)
    for key, value in full.execute("SELECT key, value FROM meta"):
        out.execute("INSERT INTO meta VALUES (?, ?)", (key, value))
    for key, value in meta_extra.items():
        out.execute("INSERT OR REPLACE INTO meta VALUES (?, ?)", (key, value))
    for row in full.execute("SELECT * FROM collection"):
        out.execute(f"INSERT INTO collection VALUES ({','.join('?' * len(row))})", row)
    for book in books:
        for table, where in BOOK_TABLES:
            for row in full.execute(f"SELECT * FROM {table} WHERE {where}", (book,)):
                out.execute(f"INSERT INTO {table} VALUES ({','.join('?' * len(row))})", row)
    out.commit()
    out.execute("VACUUM")
    out.close()


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--full", required=True, help="the whole corpus, from build_corpus.py")
    ap.add_argument("--base", required=True, help="where the APK's corpus goes")
    ap.add_argument("--packs", required=True, help="directory for the packs and index.json")
    args = ap.parse_args()

    full = sqlite3.connect(f"file:{args.full}?mode=ro", uri=True)
    books = full.execute(
        "SELECT b.id, b.collection_id, b.title, b.subtitle, b.article_count, "
        "(SELECT COALESCE(SUM(chars), 0) FROM article a WHERE a.book_id = b.id), b.sort FROM book b ORDER BY b.sort"
    ).fetchall()
    ids = {b[0] for b in books}
    missing = [b for b in BUNDLED if b not in ids]
    if missing:
        sys.exit(f"bundled books not in the corpus: {missing}")

    copy_books(full, args.base, BUNDLED, {"bundled": json.dumps(BUNDLED)})
    print(f"base: {len(BUNDLED)} books, {os.path.getsize(args.base) / 1e6:.1f} MB -> {args.base}")

    os.makedirs(args.packs, exist_ok=True)
    index = []
    for book_id, collection, title, subtitle, articles, chars, sort in books:
        if book_id in BUNDLED:
            continue
        hashes = "".join(h for (h,) in full.execute("SELECT content_hash FROM article WHERE book_id = ? ORDER BY sort", (book_id,)))
        version = hashlib.sha256(hashes.encode()).hexdigest()[:16]
        db_path = os.path.join(args.packs, f"{book_id}-{version}.db")
        copy_books(full, db_path, [book_id], {"pack": book_id, "pack_version": version})
        digest = sha256_file(db_path)
        size = os.path.getsize(db_path)
        # mtime=0 so an unchanged book compresses to the same bytes every time.
        with open(db_path, "rb") as src, open(db_path + ".gz", "wb") as raw, gzip.GzipFile(fileobj=raw, mode="wb", compresslevel=9, mtime=0) as dst:
            shutil.copyfileobj(src, dst)
        os.remove(db_path)
        index.append({
            "id": book_id, "collection": collection, "title": title, "subtitle": subtitle, "sort": sort,
            "articles": articles, "chars": chars, "version": version,
            # The version is in the name, so a published pack never changes and can be cached for good.
            "file": f"{book_id}-{version}.db.gz", "bytes": os.path.getsize(db_path + ".gz"), "size": size, "sha256": digest,
        })

    content_version = full.execute("SELECT value FROM meta WHERE key = 'content_version'").fetchone()[0]
    agents_file = os.path.join(os.path.dirname(os.path.abspath(__file__)), "agents.json")
    with open(agents_file, encoding="utf-8") as f:
        agents = json.load(f)
    for a in agents:
        assert a["service"] in ("wenchao", "foyue") and a["url"].startswith("https://"), a["id"]
    with open(os.path.join(args.packs, "index.json"), "w", encoding="utf-8") as f:
        json.dump({"format": PACK_FORMAT, "content_version": content_version, "books": index, "agents": agents}, f, ensure_ascii=False, indent=1)
    total = sum(b["bytes"] for b in index)
    print(f"packs: {len(index)} books, {total / 1e6:.1f} MB compressed -> {args.packs}")


if __name__ == "__main__":
    main()
