// 經書 on the web, as the app's shelf and reader: the books face out by set, each one drawn thread-bound cover with its
// title written down the slip by code (the app's `BookCover`, `slipColumns`); a book's contents, narrowed by a word of a
// title or of the part it stands under, with its 劃線與筆記 and bookmarks; an article as a printed book sets Chinese
// (justified, no 。or 」 to begin a line), 原文, 對照 or 白話 where there is 白話, the size the reader's own. A passage a
// source points at opens lit. The words are lettered as the reader chose (經文繁簡: 照原書, 繁體 or 簡體, script.ts), for
// the eye only: what is quoted, kept or handed to 蓮寶 stays as the book has it. Nothing here is AI-made.
//
// What the reader keeps is the account's, as on the phone (marks.ts): words chosen on the page are drawn under (劃線)
// or given a note (筆記), a paragraph can be bookmarked, and where an article was left is kept as it is read, so the
// shelf leads back to it here or on the phone.

import { type Article, type Book, type BookInfo, type Library, type Para } from "./books.ts";
import { fold } from "./fold.ts";
import type { Record } from "./journal.ts";
import { type Bookmark, type Layer, type Position, type Span, bookmarkAt, excerpt, layerText, locateMark, runs, spanOf, textOf, within } from "./marks.ts";
import { type Lettering, type Mapped, SCRIPT_MODES, chooseMode, chosenMode, ready } from "./script.ts";
import { h } from "./ui.ts";

export type Mode = "orig" | "pair" | "trans";

export type Place = { book: string | null; article: string | null; at: number | null };

/** A new reading note: a 劃線 when [body] is empty. [span] is null for a note on a whole paragraph. */
export type NewNote = { articleId: string; paragraph: number; title: string; quote: string; hash: string; span: Span | null; body: string };

export type ReaderHost = {
  library: Library;
  place: Place;
  go(place: Place): void;
  /** 問蓮寶這一段: the passage handed to 蓮寶's conversation. */
  ask(quote: string, title: string): void;
  /** Every reading note the account holds (records of type note that name an article). */
  notes(): Record[];
  bookmarks(): Bookmark[];
  toggleBookmark(b: Bookmark): void;
  addNote(n: NewNote): void;
  editNote(id: string, body: string): void;
  deleteNote(id: string): void;
  position(articleId: string): Position | null;
  /** Where the reader was last, in any book, here or on the phone. */
  latest(): Position | null;
  keepPosition(articleId: string, paragraph: number, hash: string): void;
  /** An article was opened today (`reading_day`). */
  opened(articleId: string): void;
};

const COVERS: { [collection: string]: string } = { wenchao: "blue", jing: "ochre", daan: "sage", mine: "cream" };
export const coverOf = (collection: string) => `covers/${COVERS[collection] ?? "rose"}.png`;

const SLIP_CELLS = 7;
const SLIP_COLUMNS = 3;
const SLIP_MOST = 24;
const KEEP_EVERY_MS = 2 * 60_000;

/** A title as it is written down a slip, a column to each part of it (the app's `slipColumns`). */
export function slipColumns(title: string): string[][] {
  const parts = title.split(/[（）()·・ 　：:]/).map((p) => [...p].filter((c) => /[\p{L}\p{N}]/u.test(c))).filter((p) => p.length);
  const columns = parts.flatMap((p) => {
    if (p.length <= SLIP_CELLS) return [p];
    const n = Math.ceil(p.length / 2);
    return [p.slice(0, n), p.slice(n)];
  });
  if (columns.length <= SLIP_COLUMNS) return columns;
  const all = parts.flat();
  const kept = all.length <= SLIP_MOST ? all : [...all.slice(0, SLIP_MOST - 1), "⋯"];
  const size = Math.ceil(kept.length / SLIP_COLUMNS);
  const out: string[][] = [];
  for (let i = 0; i < kept.length; i += size) out.push(kept.slice(i, i + size));
  return out;
}

function cover(info: { collection: string; title: string }, L: Lettering, big = false): HTMLElement {
  return h("span", { class: big ? "cover big" : "cover", "aria-hidden": "true" },
    h("img", { src: coverOf(info.collection), alt: "" }),
    h("span", { class: "slip" }, ...slipColumns(L.text(info.title)).map((c) => h("span", {}, c.join("")))));
}

// What the reader chose, kept in this browser alone (a convenience, as the phone keeps its own).

type Look = { mode: Mode; size: number };
const SIZES = [15, 16, 17, 18, 20, 22, 24, 27, 30];

function look(): Look {
  try {
    const o = JSON.parse(localStorage.getItem("lotus.reader") ?? "{}");
    return { mode: ["orig", "pair", "trans"].includes(o.mode) ? o.mode : "orig", size: SIZES.includes(o.size) ? o.size : 18 };
  } catch {
    return { mode: "orig", size: 18 };
  }
}

function keepLook(l: Look): void {
  try {
    localStorage.setItem("lotus.reader", JSON.stringify(l));
  } catch {
    // A browser that keeps nothing opens at the usual size.
  }
}

// The page, built once for each place and kept across a redraw, so a sync coming in neither refetches nor scrolls it;
// when the marks change it is built again where it stands.

let shown: { key: string; marks: string; el: HTMLElement } | null = null;
/** The article being read and the paragraph at the top of the window, kept as it changes. */
let reading: { articleId: string; hash: string; paragraph: number; keptAt: number; kept: number } | null = null;

const marksOf = (host: ReaderHost) => JSON.stringify([host.notes().map((n) => [n.id, n.updatedAt, n.body.length]), host.bookmarks().map((b) => [b.articleId, b.paragraph])]);

export function readerPage(host: ReaderHost): HTMLElement {
  installOnce(host);
  const p = host.place;
  const l = look();
  const key = JSON.stringify([p.book, p.article, p.at, l.mode, l.size, chosenMode()]);
  const marks = marksOf(host);
  if (shown?.key === key && shown.marks === marks) return shown.el;
  const again = shown?.key === key;
  if (!again) {
    leave(host);
    reading = null;
  }
  const el = again ? shown!.el : h("section", { class: "reader" }, h("p", { class: "hint loading" }, "……"));
  shown = { key, marks, el };
  const fill = async () => {
    const y = window.scrollY;
    try {
      const L = await ready();
      if (p.article) {
        const got = await host.library.article(p.article);
        if (!got) throw new Error("這一篇不在書裡了。");
        el.replaceChildren(...articleView(host, got.book, got.article, l, L));
        if (again) window.scrollTo(0, y);
        else {
          host.opened(got.article.id);
          // A passage opens where it is asked for; an article otherwise where it was left, here or on the phone.
          const kept = host.position(got.article.id);
          const at = p.at ?? (kept && kept.paragraph > 0 && kept.paragraph < got.article.paras.length ? kept.paragraph : null);
          reading = { articleId: got.article.id, hash: got.article.hash, paragraph: at ?? 0, keptAt: Date.now(), kept: kept?.paragraph ?? -1 };
          if (at !== null) {
            requestAnimationFrame(() => {
              // A passage opens in the middle of the page, or at its top where it is taller than the page (a whole letter).
              const to = el.querySelector(`[data-i="${at}"]`);
              const tall = !to || to.getBoundingClientRect().height > innerHeight * 0.8 || p.at === null;
              to?.scrollIntoView({ block: tall ? "start" : "center" });
            });
          } else window.scrollTo(0, 0);
        }
      } else if (p.book) {
        const info = await host.library.info(p.book);
        if (!info) throw new Error("沒有這部書。");
        el.replaceChildren(...bookView(host, info, L).filter((x): x is HTMLElement => x !== null));
        window.scrollTo(0, again ? y : 0);
      } else {
        el.replaceChildren(...(await shelfView(host, L)));
        window.scrollTo(0, again ? y : 0);
      }
    } catch (e) {
      el.replaceChildren(h("p", { class: "trouble" }, (e as Error).message || "書沒有取到，請稍後再試。"),
        h("button", { class: "pill", onclick: () => { shown = null; host.go({ ...p }); } }, "再試一次"));
    }
  };
  void fill();
  return el;
}

/** Forgets the page built, so the next draw builds it again (a look changed). */
function rebuild(host: ReaderHost): void {
  shown = null;
  host.go({ ...host.place });
}

/** Leaving an article keeps where it was left. Called as the reader goes elsewhere, and as the page is hidden. */
export function leave(host: ReaderHost): void {
  const r = reading;
  if (!r) return;
  if (r.paragraph !== r.kept) {
    host.keepPosition(r.articleId, r.paragraph, r.hash);
    r.kept = r.paragraph;
  }
  r.keptAt = Date.now();
}

let installed = false;

/** What watches the whole page: the paragraph at the top as it scrolls, the words chosen, and the page being hidden. */
function installOnce(host: ReaderHost): void {
  if (installed) return;
  installed = true;
  let ticking = false;
  window.addEventListener("scroll", () => {
    if (ticking || !reading) return;
    ticking = true;
    requestAnimationFrame(() => {
      ticking = false;
      topParagraph();
      if (reading && Date.now() - reading.keptAt > KEEP_EVERY_MS) leave(current);
    });
  }, { passive: true });
  document.addEventListener("visibilitychange", () => { if (document.visibilityState === "hidden") leave(current); });
  window.addEventListener("pagehide", () => leave(current));
  document.addEventListener("selectionchange", () => selectionMoved());
  current = host;
}

let current!: ReaderHost;

function topParagraph(): void {
  if (!reading) return;
  const page = document.querySelector(`.reader .page[data-article="${reading.articleId}"]`);
  if (!page) return;
  const top = (document.querySelector(".top")?.getBoundingClientRect().bottom ?? 0) + 8;
  for (const el of page.querySelectorAll<HTMLElement>(".para")) {
    if (el.getBoundingClientRect().bottom > top) {
      reading.paragraph = Number(el.dataset.i ?? 0);
      return;
    }
  }
}

// The shelf.

async function shelfView(host: ReaderHost, L: Lettering): Promise<HTMLElement[]> {
  const [collections, books] = await Promise.all([host.library.collections(), host.library.shelf()]);
  const out: HTMLElement[] = [];
  const latest = host.latest();
  const where = latest ? await host.library.entry(latest.articleId) : null;
  if (latest && where) {
    out.push(h("button", { class: "goOn reading", onclick: () => host.go({ book: where.book.id, article: latest.articleId, at: null }) },
      cover(where.book, L),
      h("span", { class: "words" }, h("small", {}, "接著讀"), h("strong", {}, L.text(where.entry[3] || where.book.title)), h("span", {}, L.text(where.book.title)))));
  }
  for (const c of collections) {
    const mine = books.filter((b) => b.collection === c.id);
    if (!mine.length) continue;
    out.push(h("div", { class: "set" },
      h("h2", {}, L.text(c.title), c.subtitle ? h("small", {}, L.text(c.subtitle)) : null),
      h("div", { class: "plank" }, ...mine.map((b) => h("button", { class: "bookFace", "aria-label": L.text(b.title), onclick: () => host.go({ book: b.id, article: null, at: null }) },
        cover(b, L), h("span", { class: "name" }, L.text(b.title)))))));
  }
  return out;
}

// A book: its contents and what was marked in it.

function bookView(host: ReaderHost, info: BookInfo, L: Lettering): (HTMLElement | null)[] {
  const ids = new Map(info.contents.map((e, k) => [e[0], k]));
  const marked = new Set(host.bookmarks().filter((b) => ids.has(b.articleId)).map((b) => b.articleId));
  const list = h("div", { class: "contents" });
  const filter = h("input", { type: "search", class: "filter", placeholder: "找篇名", "aria-label": "找篇名", "data-keep": `contents-${info.id}` }) as HTMLInputElement;
  // Each row folded once into one script, with the part it stands under, as the app's `foldedContents`.
  const folded = info.contents.map(([, p, chapter, title]) => fold(`${title}\u0000${p} ${chapter}`.toLowerCase()));
  const draw = () => {
    const words = fold(filter.value.trim().toLowerCase());
    const rows: HTMLElement[] = [];
    let part = "";
    for (const [k, [id, p, chapter, title]] of info.contents.entries()) {
      if (words && !folded[k].includes(words)) continue;
      const head = L.text([p, chapter].filter((x) => x).join(" · "));
      if (head !== part) {
        part = head;
        if (head) rows.push(h("h3", {}, head));
      }
      rows.push(h("button", { class: marked.has(id) ? "entry ribboned" : "entry", onclick: () => host.go({ book: info.id, article: id, at: null }) },
        L.text(title) || "（無題）"));
    }
    list.replaceChildren(...(rows.length ? rows : [h("p", { class: "empty" }, "沒有找到。")]));
  };
  filter.addEventListener("input", draw);
  draw();
  return [
    h("div", { class: "readBar" }, h("button", { class: "pill", onclick: () => host.go({ book: null, article: null, at: null }) }, "‹ 書架")),
    h("div", { class: "bookHead" }, cover(info, L, true), h("div", {}, h("h2", {}, L.text(info.title)), info.subtitle ? h("p", { class: "hint" }, L.text(info.subtitle)) : null,
      h("p", { class: "hint" }, `${info.contents.length} 篇`))),
    notesOfBook(host, info, ids, L),
    filter,
    list,
  ];
}

/** 劃線與筆記: the book's bookmarks first, then what was marked, in the book's order. */
function notesOfBook(host: ReaderHost, info: BookInfo, ids: Map<string, number>, L: Lettering): HTMLElement | null {
  const title = (id: string) => L.text(info.contents[ids.get(id)!]?.[3] ?? "");
  const bookmarks = host.bookmarks().filter((b) => ids.has(b.articleId));
  const notes = host.notes().filter((n) => n.refArticle && ids.has(n.refArticle)).sort((a, b) =>
    ids.get(a.refArticle!)! - ids.get(b.refArticle!)! || (a.refParagraph ?? 0) - (b.refParagraph ?? 0) || a.createdAt - b.createdAt);
  if (!bookmarks.length && !notes.length) return null;
  const go = (id: string, at: number | null) => host.go({ book: info.id, article: id, at });
  return h("details", { class: "bookNotes" },
    h("summary", {}, `劃線與筆記 · ${bookmarks.length + notes.length}`),
    ...bookmarks.map((b) => h("button", { class: "noteRow ribboned", onclick: () => go(b.articleId, b.paragraph) },
      h("small", {}, `書籤 · ${title(b.articleId) || L.text(b.title)}`), h("span", { class: "quote" }, L.text(b.words)))),
    ...notes.map((n) => h("button", { class: "noteRow", onclick: () => go(n.refArticle!, n.refParagraph) },
      h("small", {}, `${n.body ? "筆記" : "劃線"} · ${title(n.refArticle!) || L.text(n.refTitle ?? "")}`),
      n.refQuote ? h("span", { class: "quote" }, L.text(n.refQuote)) : null,
      n.body ? h("span", { class: "body" }, n.body) : null)));
}

// An article.

function articleView(host: ReaderHost, book: Book, a: Article, l: Look, L: Lettering): HTMLElement[] {
  const i = book.articles.findIndex((x) => x.id === a.id);
  const before = book.articles[i - 1];
  const after = book.articles[i + 1];
  const mode: Mode = a.trans ? l.mode : "orig";
  const set = (next: Partial<Look>) => {
    keepLook({ ...l, ...next });
    rebuild(host);
  };
  const modes = a.trans ? h("div", { class: "views small", role: "group", "aria-label": "原文或白話" },
    ...([["orig", "原文"], ["pair", "對照"], ["trans", "白話"]] as [Mode, string][]).map(([m, label]) =>
      h("button", { class: mode === m ? "tab on" : "tab", "aria-pressed": String(mode === m), onclick: () => set({ mode: m }) }, label))) : null;
  const glosses = new Map<number, [number, number, string, string][]>();
  for (const n of a.notes) glosses.set(n[0], [...(glosses.get(n[0]) ?? []), n]);
  // The user's notes and marks on this article, each where its words lie now.
  const mine = host.notes().filter((n) => n.refArticle === a.id);
  const spans = mine.map((n) => ({ note: n, span: n.data ? locateMark(n.data, n.refQuote, a.paras) : null }));
  const bookmarked = new Set(host.bookmarks().filter((b) => b.articleId === a.id).map((b) => b.paragraph));
  const ctx: Ctx = { host, book, a, mode, spans, bookmarked, L };
  // Kept for the selection bar, which stands outside the page's own drawing.
  lastCtx = ctx;
  const text = h("div", { class: "page", style: `font-size:${l.size}px`, "data-article": a.id },
    ...a.paras.map((p, k) => para(ctx, p, k, glosses.get(k) ?? [])));
  return [
    h("div", { class: "readBar" },
      h("button", { class: "pill", onclick: () => host.go({ book: book.id, article: null, at: null }) }, "‹ 目錄"),
      h("span", { class: "grow" }),
      modes,
      h("button", { class: "icon small", "aria-label": "字號與繁簡", "aria-haspopup": "dialog", onclick: () => lookDialog(host, l) }, "Aa")),
    h("header", { class: "articleHead" },
      h("p", { class: "hint" }, L.text([book.title, a.part, a.chapter].filter((x) => x).join(" · "))),
      h("h2", {}, L.text(a.title)),
      a.translator ? h("p", { class: "hint" }, L.text(a.translator)) : null),
    text,
    h("nav", { class: "turn", "aria-label": "前後篇" },
      before ? h("button", { class: "pill", onclick: () => host.go({ book: book.id, article: before.id, at: null }) }, `‹ ${L.text(before.title)}`) : h("span", {}),
      after ? h("button", { class: "pill", onclick: () => host.go({ book: book.id, article: after.id, at: null }) }, `${L.text(after.title)} ›`) : h("span", {})),
  ];
}

type Ctx = { host: ReaderHost; book: Book; a: Article; mode: Mode; spans: { note: Record; span: Span | null }[]; bookmarked: Set<number>; L: Lettering };

/** Each run of text set on the page with the way between what it shows and the source's offsets. */
const shownAs = new WeakMap<HTMLElement, Mapped>();

/**
 * One run of a paragraph's text, as it is set on the page: its layer and where in that layer's text it begins, so
 * words chosen in it are known by the offsets the app keeps (in the source, however it is lettered); the user's marks
 * drawn in it.
 */
function textRun(ctx: Ctx, k: number, layer: Layer, from: number, text: string, cls: string): HTMLElement {
  const shown = ctx.L.mapped(text);
  const marks = ctx.spans.flatMap((s, tag) => {
    if (!s.span || s.span.layer !== layer) return [];
    const full = layerText(ctx.a.paras[k], layer) ?? "";
    const r = within(s.span, k, full.length);
    return r ? [{ from: shown.toDisplay(r[0] - from), to: shown.toDisplay(r[1] - from), tag }] : [];
  });
  const el = h("p", { class: cls, "data-layer": layer, "data-from": String(from) });
  shownAs.set(el, shown);
  for (const run of runs(shown.text, marks)) {
    if (run.tag === null) el.append(run.text);
    else {
      const n = ctx.spans[run.tag].note;
      el.append(h("mark", { class: n.body ? "noted" : "drawn", "data-note": n.id, title: n.body || "劃線", onclick: (e: Event) => markTapped(ctx, n, e) }, run.text));
    }
  }
  return el;
}

function para(ctx: Ctx, p: Para, k: number, glosses: [number, number, string, string][]): HTMLElement {
  const { host, a, book, mode } = ctx;
  const [kind, orig, trans] = p;
  const lit = host.place.at === k;
  const shown: HTMLElement[] = [];
  if (mode === "trans" && trans) shown.push(textRun(ctx, k, "Trans", 0, trans, "trans only"));
  else {
    const o = orig.split("\n");
    const t = trans?.split("\n") ?? [];
    if (mode === "pair" && trans && o.length === t.length) {
      // Paired line for line where the source pairs them, each 白話 under its sentence (the app's `Paired`).
      let of = 0;
      let tf = 0;
      o.forEach((line, i) => {
        if (line.trim()) shown.push(textRun(ctx, k, "Orig", of, line, "orig"));
        if (t[i].trim()) shown.push(textRun(ctx, k, "Trans", tf, t[i], "trans"));
        of += line.length + 1;
        tf += t[i].length + 1;
      });
    } else {
      shown.push(textRun(ctx, k, "Orig", 0, orig, "orig"));
      if (mode === "pair" && trans) shown.push(textRun(ctx, k, "Trans", 0, trans, "trans"));
    }
  }
  const title = `${book.title} · ${a.title}`;
  const marked = ctx.bookmarked.has(k);
  // The user's notes with words, under the paragraph they stand on.
  const written = ctx.spans.filter((s) => s.note.body && (s.span ? s.span.from.paragraph === k : s.note.refParagraph === k));
  const tools = h("div", { class: "paraTools" },
    h("button", { class: "pill small", onclick: () => host.ask(orig, title) }, "問蓮寶"),
    h("button", { class: "pill small", onclick: () => noteDialog(ctx, null, { paragraph: k, quote: excerpt(mode === "trans" && trans ? trans : orig), span: null }) }, "筆記"),
    h("button", { class: marked ? "pill small on" : "pill small", "aria-pressed": String(marked), onclick: () => host.toggleBookmark(bookmarkAt(a.id, k, a.title, orig, Date.now())) },
      marked ? "取消書籤" : "書籤"),
    h("button", { class: "pill small", onclick: () => void navigator.clipboard?.writeText(ctx.L.text(mode === "trans" && trans ? trans : orig)) }, "複製"));
  return h("div", { class: `para ${kind}${lit ? " lit" : ""}${marked ? " ribboned" : ""}`, "data-i": String(k), tabindex: "-1" },
    ...shown,
    ...written.map((s) => h("button", { class: "myNote", onclick: () => noteDialog(ctx, s.note, null) },
      s.span ? h("span", { class: "quote" }, ctx.L.text(s.note.refQuote ?? "")) : null, h("span", { class: "body" }, s.note.body))),
    glosses.length ? h("details", { class: "notes" }, h("summary", {}, `註 ${glosses.length}`),
      ...glosses.map(([, n, term, body]) => h("p", {}, h("strong", {}, `${n}. ${ctx.L.text(term)}`), `　${ctx.L.text(body)}`))) : null,
    tools);
}

/** A mark tapped: a 劃線 can be rubbed out; a note opens. */
function markTapped(ctx: Ctx, n: Record, e: Event): void {
  if (!window.getSelection()?.isCollapsed) return;
  e.stopPropagation();
  if (n.body) return noteDialog(ctx, n, null);
  const target = e.currentTarget as HTMLElement;
  floating(target.getBoundingClientRect(), [
    ["擦掉", () => ctx.host.deleteNote(n.id)],
    ["筆記", () => noteDialog(ctx, n, null)],
  ]);
}

/** A note's words written or put right; the passage it is on stands over the box. */
function noteDialog(ctx: Ctx, note: Record | null, fresh: { paragraph: number; quote: string; span: Span | null } | null): void {
  const quote = note?.refQuote ?? fresh?.quote ?? "";
  const box = h("textarea", { class: "noteBox", "aria-label": "筆記", placeholder: "寫下想記的…", rows: "5" }) as HTMLTextAreaElement;
  box.value = note?.body ?? "";
  const save = () => {
    const body = box.value.trim();
    if (note) {
      if (body !== note.body) ctx.host.editNote(note.id, body);
    } else if (fresh && body) {
      ctx.host.addNote({ articleId: ctx.a.id, paragraph: fresh.paragraph, title: ctx.a.title, quote: fresh.quote, hash: ctx.a.hash, span: fresh.span, body });
    }
    dialog.close();
  };
  const dialog = h("dialog", { class: "detail noteDialog", "aria-label": "筆記", onclose: () => dialog.remove() },
    h("div", { class: "kinds" }, h("strong", {}, "筆記")),
    quote ? h("blockquote", {}, ctx.L.text(quote), h("cite", {}, ctx.L.text(ctx.a.title))) : null,
    box,
    h("div", { class: "answers" },
      note ? h("button", { class: "pill", onclick: () => { ctx.host.deleteNote(note.id); dialog.close(); } }, "刪除") : null,
      h("span", { class: "grow" }),
      h("button", { class: "pill", onclick: () => dialog.close() }, "取消"),
      h("button", { class: "pill strong", onclick: save }, "保存")),
  ) as HTMLDialogElement;
  document.body.append(dialog);
  dialog.showModal();
  box.focus();
}

/** Aa: the size of the words and how scripture is lettered, as the app's Aa sheet holds them. */
function lookDialog(host: ReaderHost, l: Look): void {
  let look = l;
  const body = h("div", { class: "lookBody" });
  const draw = () => {
    const at = SIZES.indexOf(look.size);
    const mode = chosenMode();
    body.replaceChildren(
      h("p", { class: "hint" }, "字號"),
      h("div", { class: "sizes" },
        h("button", { class: "icon small", "aria-label": "字小一點", disabled: at <= 0, onclick: () => set({ size: SIZES[at - 1] }) }, "A−"),
        h("span", { class: "size", "aria-live": "polite" }, String(look.size)),
        h("button", { class: "icon small", "aria-label": "字大一點", disabled: at >= SIZES.length - 1, onclick: () => set({ size: SIZES[at + 1] }) }, "A＋")),
      h("p", { class: "hint" }, "經文"),
      h("div", { class: "views small", role: "group", "aria-label": "經文繁簡" }, ...SCRIPT_MODES.map(([m, label]) =>
        h("button", { class: mode === m ? "tab on" : "tab", "aria-pressed": String(mode === m), onclick: () => void chooseMode(m).then(() => { draw(); rebuild(host); }) }, label))),
      h("p", { class: "hint small" }, mode === "source" ? "每本書用它出版時的字。" : "只是看的字換了，摘下的、問蓮寶的都照原書。"));
  };
  const set = (next: Partial<Look>) => {
    look = { ...look, ...next };
    keepLook(look);
    draw();
    rebuild(host);
  };
  const dialog = h("dialog", { class: "detail lookDialog", "aria-label": "字號與繁簡", onclose: () => dialog.remove() },
    body,
    h("div", { class: "answers" }, h("span", { class: "grow" }), h("button", { class: "pill", onclick: () => dialog.close() }, "好"))) as HTMLDialogElement;
  draw();
  document.body.append(dialog);
  dialog.showModal();
}

// Words chosen on the page: a small bar over them offers 劃線, 筆記, 問蓮寶 and 複製.

let lastCtx: Ctx | null = null;
let bar: HTMLElement | null = null;
let waiting = 0;

function selectionMoved(): void {
  clearTimeout(waiting);
  waiting = window.setTimeout(() => {
    const got = chosen();
    if (!got) return hideBar();
    const { ctx, span, quote } = got;
    floating(got.rect, [
      ["劃線", () => ctx.host.addNote({ articleId: ctx.a.id, paragraph: span.from.paragraph, title: ctx.a.title, quote, hash: ctx.a.hash, span, body: "" })],
      ["筆記", () => noteDialog(ctx, null, { paragraph: span.from.paragraph, quote, span })],
      ["問蓮寶", () => ctx.host.ask(quote, `${ctx.book.title} · ${ctx.a.title}`)],
      ["複製", () => void navigator.clipboard?.writeText(ctx.L.text(quote))],
    ], true);
  }, 180);
}

/** The run of one layer chosen on the article's page, by the offsets the app keeps, or null. */
function chosen(): { ctx: Ctx; span: Span; quote: string; rect: DOMRect } | null {
  const sel = window.getSelection();
  if (!sel || sel.isCollapsed || sel.rangeCount === 0 || !lastCtx) return null;
  const range = sel.getRangeAt(0);
  const a = spotOf(range.startContainer, range.startOffset);
  const b = spotOf(range.endContainer, range.endOffset);
  if (!a || !b || a.layer !== b.layer) return null;
  const ctx = lastCtx;
  if (!document.querySelector(`.page[data-article="${ctx.a.id}"]`)?.contains(range.commonAncestorContainer)) return null;
  const span = spanOf(a.layer, a.spot, b.spot);
  const quote = textOf(ctx.a.paras, span);
  if (!quote.trim()) return null;
  return { ctx, span, quote, rect: range.getBoundingClientRect() };
}

/** Where a point of a selection lies: its layer, paragraph and offset in that layer's text. */
function spotOf(node: Node, offset: number): { layer: Layer; spot: { paragraph: number; offset: number } } | null {
  const el = (node.nodeType === Node.TEXT_NODE ? node.parentElement : node as Element)?.closest<HTMLElement>("p[data-layer]");
  const para = el?.closest<HTMLElement>(".para");
  if (!el || !para) return null;
  let at = 0;
  const walker = document.createTreeWalker(el, NodeFilter.SHOW_TEXT);
  if (node.nodeType === Node.TEXT_NODE) {
    for (let t = walker.nextNode(); t && t !== node; t = walker.nextNode()) at += t.textContent?.length ?? 0;
    at += offset;
  } else {
    // A point between children: the text of the children before it.
    const stop = node.childNodes[offset] ?? null;
    for (let t = walker.nextNode(); t; t = walker.nextNode()) {
      if (stop && (stop === t || stop.contains(t) || (stop.compareDocumentPosition(t) & Node.DOCUMENT_POSITION_FOLLOWING))) break;
      at += t.textContent?.length ?? 0;
    }
  }
  // What was counted is what is shown; the offset kept is the source's.
  const source = shownAs.get(el)?.toSource(at) ?? at;
  return { layer: el.dataset.layer as Layer, spot: { paragraph: Number(para.dataset.i), offset: Number(el.dataset.from) + source } };
}

/** A small bar of choices over [rect]; it goes once one is chosen, or the words are let go. */
function floating(rect: DOMRect, choices: [string, () => void][], forSelection = false): void {
  hideBar();
  bar = h("div", { class: "selBar", role: "toolbar", "aria-label": "選取的文字" }, ...choices.map(([label, act]) =>
    h("button", { class: "pill small", onpointerdown: (e: Event) => e.preventDefault(), onclick: () => {
      act();
      hideBar();
      if (forSelection) window.getSelection()?.removeAllRanges();
    } }, label)));
  document.body.append(bar);
  const w = bar.offsetWidth;
  const top = rect.top > 60 ? rect.top - bar.offsetHeight - 8 : rect.bottom + 8;
  bar.style.left = `${Math.max(8, Math.min(innerWidth - w - 8, rect.left + rect.width / 2 - w / 2))}px`;
  bar.style.top = `${Math.max(8, top)}px`;
  if (!forSelection) setTimeout(() => document.addEventListener("pointerdown", (e) => { if (!bar?.contains(e.target as Node)) hideBar(); }, { once: true }), 0);
}

function hideBar(): void {
  bar?.remove();
  bar = null;
}
