#!/usr/bin/env python3
"""Build the read-only reading corpus that ships inside the app.

Sources (read-only, never modified):
  --wenchao  <dir>   wenchao `site/data` (books.json + articles/*.json)
  --daan     <dir>   foyue `public` (library.json + text/**.txt)

Output: a single SQLite file. The text is copied verbatim; the only
transformation is joining hard-wrapped lines of the plain-text lectures back
into paragraphs. Every article carries a content hash so reading positions,
notes and citations can detect when the text under them has changed.

    python3 -I tools/corpus/build_corpus.py \
        --wenchao ../../wenchao/wenchao/site/data \
        --daan    ../../../foyue/foyue01/public \
        --out     app/src/main/assets/corpus/corpus.db
"""

import argparse
import hashlib
import json
import os
import re
import sqlite3
import sys

SCHEMA_VERSION = 2

SCHEMA = """
CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE collection (
  id TEXT PRIMARY KEY, title TEXT NOT NULL, subtitle TEXT NOT NULL, sort INTEGER NOT NULL);
CREATE TABLE book (
  id TEXT PRIMARY KEY, collection_id TEXT NOT NULL, title TEXT NOT NULL,
  subtitle TEXT NOT NULL, sort INTEGER NOT NULL, article_count INTEGER NOT NULL);
CREATE TABLE article (
  id TEXT PRIMARY KEY, book_id TEXT NOT NULL, sort INTEGER NOT NULL,
  part TEXT NOT NULL, chapter TEXT NOT NULL, title TEXT NOT NULL,
  translator TEXT NOT NULL, summary TEXT NOT NULL, has_trans INTEGER NOT NULL,
  chars INTEGER NOT NULL, content_hash TEXT NOT NULL,
  source_ref TEXT NOT NULL);  -- the id the source site uses: wenchao article id or foyue text path
CREATE INDEX article_by_book ON article (book_id, sort);
CREATE UNIQUE INDEX article_by_source ON article (source_ref);
CREATE TABLE paragraph (
  article_id TEXT NOT NULL, idx INTEGER NOT NULL, kind TEXT NOT NULL,
  orig TEXT NOT NULL, trans TEXT, source TEXT,
  PRIMARY KEY (article_id, idx)) WITHOUT ROWID;
CREATE TABLE note (
  article_id TEXT NOT NULL, para_idx INTEGER NOT NULL, n INTEGER NOT NULL,
  term TEXT NOT NULL, body TEXT NOT NULL);
CREATE INDEX note_by_para ON note (article_id, para_idx);
-- A topic's name standing above a paragraph inside one long article (嘉言錄's 釋普通疑惑: 論理事, 論心性 …).
-- Kept apart from the paragraphs so that their numbering, which marks and citations hold, stays the source's.
CREATE TABLE subhead (
  article_id TEXT NOT NULL, para_idx INTEGER NOT NULL, title TEXT NOT NULL,
  PRIMARY KEY (article_id, para_idx)) WITHOUT ROWID;
"""

# Paragraph kinds understood by the reader.
TEXT, HEADING, VERSE, QUESTION, ANSWER, SOURCE = "text", "heading", "verse", "question", "answer", "source"

SENTENCE_END = set("。！？”」』：；…）)】.!?")


def sha256(*parts):
    h = hashlib.sha256()
    for p in parts:
        h.update(p.encode("utf-8"))
        h.update(b"\x1f")
    return h.hexdigest()[:16]


def clean(s):
    return s.replace("　", "　").strip()


# One printing's back cover (the publisher's contacts and website), run into the book's last
# article: 嘉言錄's 回向偈 ends "…同證無上道（包含 : 恭請法寶…".
BACK_COVER = re.compile(r"（包含\s*[:：]\s*恭请法宝.*$", re.S)


class Corpus:
    def __init__(self, path):
        if os.path.exists(path):
            os.remove(path)
        os.makedirs(os.path.dirname(os.path.abspath(path)), exist_ok=True)
        self.db = sqlite3.connect(path)
        self.db.executescript(SCHEMA)
        self.stats = {}

    def collection(self, cid, title, subtitle, sort):
        self.db.execute("INSERT INTO collection VALUES (?,?,?,?)", (cid, title, subtitle, sort))

    def book(self, bid, cid, title, subtitle, sort, count):
        self.db.execute("INSERT INTO book VALUES (?,?,?,?,?,?)", (bid, cid, title, subtitle, sort, count))

    def article(self, aid, book_id, sort, part, chapter, title, translator, summary, paras, source_ref, notes=(), subheads=()):
        """paras: list of (kind, orig, trans|None, source|None)."""
        if not paras:
            raise ValueError(f"{aid}: no paragraphs")
        has_trans = any(p[2] for p in paras)
        chars = sum(len(p[1]) for p in paras)
        digest = sha256(title, *(f"{p[0]}|{p[1]}|{p[2] or ''}" for p in paras))
        self.db.execute(
            "INSERT INTO article VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
            (aid, book_id, sort, part, chapter, title, translator, summary, int(has_trans), chars, digest, source_ref),
        )
        self.db.executemany(
            "INSERT INTO paragraph VALUES (?,?,?,?,?,?)",
            [(aid, i, k, o, t, s) for i, (k, o, t, s) in enumerate(paras)],
        )
        self.db.executemany("INSERT INTO note VALUES (?,?,?,?,?)", [(aid, *n) for n in notes])
        self.db.executemany("INSERT INTO subhead VALUES (?,?,?)", [(aid, *h) for h in subheads])
        self.stats[book_id] = self.stats.get(book_id, 0) + 1

    def finish(self, sources):
        self.db.execute("INSERT INTO meta VALUES ('schema_version', ?)", (str(SCHEMA_VERSION),))
        self.db.execute("INSERT INTO meta VALUES ('sources', ?)", (json.dumps(sources, ensure_ascii=False),))
        content = self.db.execute("SELECT group_concat(content_hash, '') FROM (SELECT content_hash FROM article ORDER BY id)").fetchone()[0]
        self.db.execute("INSERT INTO meta VALUES ('content_version', ?)", (sha256(content),))
        self.db.commit()
        self.db.execute("VACUUM")
        self.db.close()


# ---------------------------------------------------------------- 印光大師文鈔

# The three a newcomer reads first stand first on the shelf (the user, 11-21): 白話精選, then 600問, then 嘉言錄.
# Placed before the others rather than renumbering them, so no downloadable pack's sort changes.
WENCHAO_FIRST = ["jx", "q600", "jy"]


def shelf_sort(book_id, bsort):
    if book_id in WENCHAO_FIRST:
        return WENCHAO_FIRST.index(book_id) - len(WENCHAO_FIRST) + 1
    return bsort


# 嘉言錄's pieces that do not read on a phone (the user, 11-21): its 東林佛號 score lost every sign of the notation,
# and the note on a 《文鈔》 reading list stands without the list it introduces.
LEFT_OUT = {"jy-032", "jy-005"}
# A title that says what is under it: 「附」 holds five letters, 示柴也愚書 first.
RETITLED = {"jy-030": "附：示柴也愚书等五书"}

# 「（內分理事、心性 … 諸類）」 at an article's head names the topics it is divided into.
TOPICS = re.compile(r"[（(]内分(.+?)诸类[）)]")


def topics_of(segments):
    first = "".join(segments[0]["orig"]) if segments else ""
    m = TOPICS.search(first)
    return ["论" + t.strip() for t in m.group(1).split("、")] if m else []


def split_topic(text, topics):
    """(text, topic) with a topic's name taken off the end of [text], where one was glued there."""
    if not text or not topics:
        return text, None
    for t in sorted(topics, key=len, reverse=True):
        if text.endswith(t):
            return text[: -len(t)].rstrip(), t
    return text, None


def build_wenchao(corpus, root):
    books = json.load(open(os.path.join(root, "books.json"), encoding="utf-8"))
    corpus.collection("wenchao", "印光大師文鈔", "嘉言錄 · 白話精選 · 增廣 · 續編 · 三編 · 念佛六百問", 1)
    for bsort, b in enumerate(books):
        items = []
        for juan in b["juans"]:
            for cat in juan["cats"]:
                for item in cat["items"]:
                    if item["id"] not in LEFT_OUT:
                        items.append((juan["name"], "" if cat["name"] == "正文" else cat["name"], item["id"]))
        corpus.book(b["id"], "wenchao", b["name"], b.get("group", ""), shelf_sort(b["id"], bsort), len(items))
        for sort, (part, chapter, aid) in enumerate(items):
            a = json.load(open(os.path.join(root, "articles", aid + ".json"), encoding="utf-8"))
            paras, notes, subheads = [], [], []
            topics, pending = topics_of(a["segments"]), None
            for seg in a["segments"]:
                orig = "\n".join(clean(x) for x in (BACK_COVER.sub("", y) for y in seg["orig"]) if clean(x))
                trans = "\n".join(clean(x) for x in seg.get("trans", []) if clean(x)) or None
                if not orig and not trans:
                    continue
                # A topic's name came glued to the end of the paragraph before it (「…啊！論宗教」).
                orig, o_head = split_topic(orig, topics)
                trans, t_head = split_topic(trans, topics)
                if pending:
                    subheads.append((len(paras), pending))
                pending = o_head or t_head
                for n in seg.get("notes", []):
                    notes.append((len(paras), n["n"], n["term"], n["text"]))
                paras.append((TEXT, orig, trans, seg.get("src")))
            corpus.article(aid, b["id"], sort, part, chapter, RETITLED.get(aid, a["title"]), a.get("translator", ""),
                           a.get("summary", ""), paras, source_ref=aid, notes=notes, subheads=subheads)


# ---------------------------------------------------------- 大安法師文庫 / 淨土五經

def join_wrapped(lines):
    """Rejoin lines that were hard-wrapped mid-sentence in the source documents.

    A line is treated as a wrap when it is long and ends without sentence
    punctuation; short unterminated lines are headings and stay separate.
    """
    out = []
    for line in lines:
        if out and len(out[-1]) >= 30 and out[-1][-1] not in SENTENCE_END and not is_verse(out[-1]):
            out[-1] += line
        else:
            out.append(line)
    return out


def is_verse(line):
    """Gatha lines separate their phrases with ideographic spaces or tabs."""
    parts = [x for x in re.split(r"[　\t]+", line) if x]
    return len(parts) >= 2 and len(line) <= 64 and all(len(x) <= 14 for x in parts)


def classify(line):
    if line.startswith("问：") or line.startswith("問："):
        return QUESTION
    if re.match(r"^(大安法师|法师)答[：:]", line):
        return ANSWER
    if line.startswith("----") or line.startswith("——"):
        return SOURCE
    if is_verse(line):
        return VERSE
    if len(line) <= 24 and line[-1] not in SENTENCE_END and not line.endswith("，"):
        return HEADING
    return TEXT


def text_article(path, title):
    raw = open(path, encoding="utf-8").read().replace("\r\n", "\n")
    lines = [clean(l) for l in raw.split("\n")]
    lines = [l for l in lines if l]
    # The first line repeats the title (sometimes prefixed with a number).
    if lines and re.sub(r"^\d+", "", lines[0]).strip("《》 ") in (title.strip("《》 "), re.sub(r"^\d+", "", title)):
        lines = lines[1:]
    translator = ""
    if lines and lines[0].endswith("译") and len(lines[0]) <= 30:
        translator, lines = lines[0], lines[1:]
    paras = []
    for line in join_wrapped(lines):
        kind = classify(line)
        if kind == SOURCE:
            paras.append((SOURCE, line.lstrip("-—").strip(), None, None))
        else:
            paras.append((kind, line, None, None))
    return translator, paras


# 淨土五經 as five books, in the order of 印光大師's edition. Its other pieces go with the sutra
# they belong to: the edition's notes, preface and opening rite before the first, the 讚 after
# the 阿彌陀經, each sutra's companion from the same scripture (楞嚴, 華嚴) after it, and the
# closing rite and colophon at the end of the last. Articles keep the ids they had as one book
# (jing-NN), so notes, marks and reading places made before the split still find them.
JING_BOOKS = [
    ("jing-amtj", "佛說阿彌陀經", "姚秦 鳩摩羅什譯", [1, 2, 3, 4, 5]),
    ("jing-gj", "佛說觀無量壽佛經", "劉宋 畺良耶舍譯", [6]),
    ("jing-wlsj", "佛說無量壽經", "曹魏 康僧鎧譯", [7, 8]),
    ("jing-ytz", "大勢至菩薩念佛圓通章", "唐 般剌密諦譯", [9, 12]),
    ("jing-xyp", "普賢菩薩行願品", "唐 般若譯", [10, 11, 13, 14]),
]


def build_jing(corpus, series, text_root):
    chapters = {ch["n"]: ch for ch in series["chapters"]}
    placed = [n for *_, ns in JING_BOOKS for n in ns]
    if sorted(placed) != sorted(chapters):
        raise ValueError(f"淨土五經: chapters {sorted(chapters)} but books place {sorted(placed)}")
    for sort, (bid, title, subtitle, ns) in enumerate(JING_BOOKS, 1):
        corpus.book(bid, "jing", title, subtitle, sort, len(ns))
        for n in ns:
            ch = chapters[n]
            translator, paras = text_article(os.path.join(text_root, ch["path"]), ch["title"])
            corpus.article(f"jing-{n:02d}", bid, n, "", "", ch["title"], translator, "", paras, source_ref=ch["path"])


def build_daan(corpus, root):
    lib = json.load(open(os.path.join(root, "library.json"), encoding="utf-8"))
    text_root = os.path.join(root, "text")

    corpus.collection("jing", "淨土五經", "印光大師校訂本", 2)
    corpus.collection("daan", "大安法師文庫", "講記 · 開示 · 問答", 3)

    sort = 0
    for s in lib["series"]:
        if s["id"] == "jing":
            build_jing(corpus, s, text_root)
            continue
        bid = "da-" + s["id"]
        title = s["title"].replace(" （", "（").strip()
        corpus.book(bid, "daan", title, "", (sort := sort + 1), len(s["chapters"]))
        for ch in s["chapters"]:
            translator, paras = text_article(os.path.join(text_root, ch["path"]), ch["title"])
            aid = f"{bid}-{ch['n']:02d}"
            corpus.article(aid, bid, ch["n"], "", "", ch["title"], translator, "", paras, source_ref=ch["path"])

    qa = lib["qa"]
    corpus.book("da-qa", "daan", "大安法師問答", f"{len(qa)} 問", sort + 1, len(qa))
    for q in qa:
        _, paras = text_article(os.path.join(text_root, q["path"]), q["title"])
        corpus.article(f"da-qa-{q['n']:03d}", "da-qa", q["n"], "", "", q["title"], "", "", paras, source_ref=q["path"])


def tree_hash(root, pattern):
    h = hashlib.sha256()
    for dirpath, _, files in sorted(os.walk(root)):
        for f in sorted(files):
            if re.search(pattern, f):
                p = os.path.join(dirpath, f)
                h.update(os.path.relpath(p, root).encode())
                h.update(open(p, "rb").read())
    return h.hexdigest()[:16]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--wenchao", required=True)
    ap.add_argument("--daan", required=True)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()

    corpus = Corpus(args.out)
    build_wenchao(corpus, args.wenchao)
    build_daan(corpus, args.daan)
    corpus.finish({
        "wenchao": tree_hash(args.wenchao, r"\.json$"),
        "daan": tree_hash(os.path.join(args.daan, "text"), r"\.txt$") + "+" + tree_hash(args.daan, r"^library\.json$"),
    })
    total = sum(corpus.stats.values())
    print(f"{total} articles in {len(corpus.stats)} books -> {args.out} ({os.path.getsize(args.out) / 1e6:.1f} MB)")


if __name__ == "__main__":
    sys.exit(main())
