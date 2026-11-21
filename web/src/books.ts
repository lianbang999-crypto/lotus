// The books on the web: the index the build makes from the app's corpus (web/books.mjs) and each book fetched from this
// site as it is opened, kept in memory for the visit. Original text and 白話 stay apart, as in the database; nothing
// AI-made is in them. A source the services cite is found by the id they know it by (`refs`, as the app's
// `CorpusStore.articleIdForSource`), and a quote's paragraph by its words (the app's `TextLocator`).

export type Collection = { id: string; title: string; subtitle: string };

/** One article in a book's contents: id, part, chapter, title. */
export type Entry = [string, string, string, string];

export type BookInfo = { id: string; collection: string; title: string; subtitle: string; file: string; contents: Entry[] };

/** One paragraph: its kind (text, heading, verse, question, answer, source), the original, and its 白話 if it has one. */
export type Para = [string, string] | [string, string, string];

export type Article = {
  /** [hash] is the text's version (`content_hash`), which a reading note and a place keep, as on the phone. */
  id: string; ref: string; hash: string; part: string; chapter: string; title: string; translator: string; trans: boolean;
  paras: Para[];
  /** [paragraph, n, term, body] */
  notes: [number, number, string, string][];
};

export type Book = { id: string; collection: string; title: string; subtitle: string; articles: Article[] };

type Index = { collections: Collection[]; books: BookInfo[]; refs: { [ref: string]: [string, string] } };

export class Library {
  private index: Promise<Index> | null = null;
  private readonly books = new Map<string, Promise<Book>>();
  private bookOf: Map<string, string> | null = null;
  private readonly base: string;
  private readonly indexUrl: string;

  constructor(base = "books/", indexUrl = "library.json") {
    this.base = base;
    this.indexUrl = indexUrl;
  }

  private load(): Promise<Index> {
    if (!this.index) {
      this.index = fetch(this.indexUrl, { cache: "no-cache" }).then((r) => {
        if (!r.ok) throw new Error("經書的目錄沒有取到，請稍後再試。");
        return r.json() as Promise<Index>;
      });
      this.index.catch(() => { this.index = null; });
    }
    return this.index;
  }

  async collections(): Promise<Collection[]> {
    return (await this.load()).collections;
  }

  async shelf(): Promise<BookInfo[]> {
    return (await this.load()).books;
  }

  async info(id: string): Promise<BookInfo | null> {
    return (await this.load()).books.find((b) => b.id === id) ?? null;
  }

  async book(id: string): Promise<Book> {
    let got = this.books.get(id);
    if (!got) {
      got = (async () => {
        const info = await this.info(id);
        if (!info) throw new Error("沒有這部書。");
        const r = await fetch(this.base + info.file);
        if (!r.ok) throw new Error("這部書沒有取到，請稍後再試。");
        return (await r.json()) as Book;
      })();
      this.books.set(id, got);
      got.catch(() => this.books.delete(id));
    }
    return got;
  }

  /** The book an article stands in. */
  async bookIdOf(articleId: string): Promise<string | null> {
    if (!this.bookOf) {
      const m = new Map<string, string>();
      for (const b of (await this.load()).books) for (const e of b.contents) m.set(e[0], b.id);
      this.bookOf = m;
    }
    return this.bookOf.get(articleId) ?? null;
  }

  async article(articleId: string): Promise<{ book: Book; article: Article } | null> {
    const bookId = await this.bookIdOf(articleId);
    if (!bookId) return null;
    const book = await this.book(bookId);
    const article = book.articles.find((a) => a.id === articleId);
    return article ? { book, article } : null;
  }

  /** An article's book and its row in that book's contents, from the index alone (no book fetched). */
  async entry(articleId: string): Promise<{ book: BookInfo; entry: Entry } | null> {
    const bookId = await this.bookIdOf(articleId);
    const book = bookId ? await this.info(bookId) : null;
    const entry = book?.contents.find((e) => e[0] === articleId);
    return book && entry ? { book, entry } : null;
  }

  /** The article a service's source id names, or null. */
  async articleIdForSource(ref: string): Promise<string | null> {
    if (!ref) return null;
    return (await this.load()).refs[ref]?.[1] ?? null;
  }
}

// Finding a quote's paragraph (the app's TextLocator).

const PROBE = 14;
const VERNACULAR_MARK = "（白话）";

export const normalize = (s: string) => s.replace(/\s/g, "");

function probes(s: string): string[] {
  const chars = [...s];
  if (chars.length <= PROBE) return [s];
  const last = chars.length - PROBE;
  const starts = [...new Set([0, Math.floor(chars.length / 3), Math.floor((chars.length * 2) / 3), last].map((x) => Math.min(x, last)))];
  return starts.map((x) => chars.slice(x, x + PROBE).join(""));
}

/**
 * The paragraph that holds [excerpt], or null. Several probes from different parts of it are tried, so a heading or a
 * number the service kept (and the text dropped) at its start does not defeat the match.
 */
export function locate(paras: Para[], excerpt: string): number | null {
  const normalized = paras.map((p) => [normalize(p[1]), normalize(p[2] ?? "")]);
  const parts = excerpt.split(VERNACULAR_MARK).map(normalize).filter((p) => [...p].length >= 6);
  for (const part of parts) {
    for (const probe of probes(part)) {
      const hit = normalized.findIndex(([o, t]) => o.includes(probe) || t.includes(probe));
      if (hit >= 0) return hit;
    }
  }
  return null;
}

/** The 文言 of an excerpt that carries its 白話 after a mark; the whole of one that does not. */
export function original(excerpt: string): string {
  const orig = excerpt.split(VERNACULAR_MARK)[0].trim();
  return orig || excerpt.replaceAll(VERNACULAR_MARK, "").trim();
}
