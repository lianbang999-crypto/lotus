// 經書 on the web, as the app's shelf and reader: the books face out by set, each one drawn thread-bound cover with its
// title written down the slip by code (the app's `BookCover`, `slipColumns`); a book's contents, narrowed by a word of a
// title or of the part it stands under; an article as a printed book sets Chinese (justified, no 。or 」 to begin a
// line), 原文, 對照 or 白話 where there is 白話, the size the reader's own. A passage a source points at opens lit.
// The words are shown as the book has them (照原書); nothing here is AI-made.

import { type Article, type Book, type BookInfo, type Library, type Para } from "./books.ts";
import { fold } from "./fold.ts";
import { h } from "./ui.ts";

export type Mode = "orig" | "pair" | "trans";

export type Place = { book: string | null; article: string | null; at: number | null };

export type ReaderHost = {
  library: Library;
  place: Place;
  go(place: Place): void;
  /** 問蓮寶這一段: the passage handed to 蓮寶's conversation. */
  ask(quote: string, title: string): void;
};

const COVERS: { [collection: string]: string } = { wenchao: "blue", jing: "ochre", daan: "sage", mine: "cream" };
export const coverOf = (collection: string) => `covers/${COVERS[collection] ?? "rose"}.png`;

const SLIP_CELLS = 7;
const SLIP_COLUMNS = 3;
const SLIP_MOST = 24;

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

function cover(info: { collection: string; title: string }, big = false): HTMLElement {
  return h("span", { class: big ? "cover big" : "cover", "aria-hidden": "true" },
    h("img", { src: coverOf(info.collection), alt: "" }),
    h("span", { class: "slip" }, ...slipColumns(info.title).map((c) => h("span", {}, c.join("")))));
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

// The page, built once for each place and kept across a redraw, so a sync coming in neither refetches nor scrolls it.

let shown: { key: string; el: HTMLElement } | null = null;

export function readerPage(host: ReaderHost): HTMLElement {
  const p = host.place;
  const l = look();
  const key = JSON.stringify([p.book, p.article, p.at, l.mode, l.size]);
  if (shown?.key === key) return shown.el;
  const el = h("section", { class: "reader" }, h("p", { class: "hint loading" }, "……"));
  shown = { key, el };
  const fill = async () => {
    try {
      if (p.article) {
        const got = await host.library.article(p.article);
        if (!got) throw new Error("這一篇不在書裡了。");
        el.replaceChildren(...articleView(host, got.book, got.article, l));
        // A passage opens in the middle of the page, or at its top where it is taller than the page (a whole letter).
        if (p.at !== null) requestAnimationFrame(() => {
          const at = el.querySelector(`[data-i="${p.at}"]`);
          at?.scrollIntoView({ block: at.getBoundingClientRect().height > innerHeight * 0.8 ? "start" : "center" });
        });
        else window.scrollTo(0, 0);
      } else if (p.book) {
        const info = await host.library.info(p.book);
        if (!info) throw new Error("沒有這部書。");
        el.replaceChildren(...bookView(host, info));
        window.scrollTo(0, 0);
      } else el.replaceChildren(...(await shelfView(host)));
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

async function shelfView(host: ReaderHost): Promise<HTMLElement[]> {
  const [collections, books] = await Promise.all([host.library.collections(), host.library.shelf()]);
  return collections.map((c) => {
    const mine = books.filter((b) => b.collection === c.id);
    if (!mine.length) return null;
    return h("div", { class: "set" },
      h("h2", {}, c.title, c.subtitle ? h("small", {}, c.subtitle) : null),
      h("div", { class: "plank" }, ...mine.map((b) => h("button", { class: "bookFace", "aria-label": b.title, onclick: () => host.go({ book: b.id, article: null, at: null }) },
        cover(b), h("span", { class: "name" }, b.title)))));
  }).filter((x): x is HTMLElement => x !== null);
}

function bookView(host: ReaderHost, info: BookInfo): HTMLElement[] {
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
      const head = [p, chapter].filter((x) => x).join(" · ");
      if (head !== part) {
        part = head;
        if (head) rows.push(h("h3", {}, head));
      }
      rows.push(h("button", { class: "entry", onclick: () => host.go({ book: info.id, article: id, at: null }) }, title || "（無題）"));
    }
    list.replaceChildren(...(rows.length ? rows : [h("p", { class: "empty" }, "沒有找到。")]));
  };
  filter.addEventListener("input", draw);
  draw();
  return [
    h("div", { class: "readBar" }, h("button", { class: "pill", onclick: () => host.go({ book: null, article: null, at: null }) }, "‹ 書架")),
    h("div", { class: "bookHead" }, cover(info, true), h("div", {}, h("h2", {}, info.title), info.subtitle ? h("p", { class: "hint" }, info.subtitle) : null,
      h("p", { class: "hint" }, `${info.contents.length} 篇`))),
    filter,
    list,
  ];
}

function articleView(host: ReaderHost, book: Book, a: Article, l: Look): HTMLElement[] {
  const i = book.articles.findIndex((x) => x.id === a.id);
  const before = book.articles[i - 1];
  const after = book.articles[i + 1];
  const mode: Mode = a.trans ? l.mode : "orig";
  const set = (next: Partial<Look>) => {
    keepLook({ ...l, ...next });
    rebuild(host);
  };
  const sizeAt = SIZES.indexOf(l.size);
  const modes = a.trans ? h("div", { class: "views small", role: "group", "aria-label": "原文或白話" },
    ...([["orig", "原文"], ["pair", "對照"], ["trans", "白話"]] as [Mode, string][]).map(([m, label]) =>
      h("button", { class: mode === m ? "tab on" : "tab", "aria-pressed": String(mode === m), onclick: () => set({ mode: m }) }, label))) : null;
  const notes = new Map<number, [number, number, string, string][]>();
  for (const n of a.notes) notes.set(n[0], [...(notes.get(n[0]) ?? []), n]);
  const text = h("div", { class: "page", style: `font-size:${l.size}px` },
    ...a.paras.map((p, k) => para(host, a, book, p, k, mode, notes.get(k) ?? [])));
  return [
    h("div", { class: "readBar" },
      h("button", { class: "pill", onclick: () => host.go({ book: book.id, article: null, at: null }) }, "‹ 目錄"),
      h("span", { class: "grow" }),
      modes,
      h("button", { class: "icon small", "aria-label": "字小一點", disabled: sizeAt <= 0, onclick: () => set({ size: SIZES[sizeAt - 1] }) }, "A−"),
      h("button", { class: "icon small", "aria-label": "字大一點", disabled: sizeAt >= SIZES.length - 1, onclick: () => set({ size: SIZES[sizeAt + 1] }) }, "A＋")),
    h("header", { class: "articleHead" },
      h("p", { class: "hint" }, [book.title, a.part, a.chapter].filter((x) => x).join(" · ")),
      h("h2", {}, a.title),
      a.translator ? h("p", { class: "hint" }, a.translator) : null),
    text,
    h("nav", { class: "turn", "aria-label": "前後篇" },
      before ? h("button", { class: "pill", onclick: () => host.go({ book: book.id, article: before.id, at: null }) }, `‹ ${before.title}`) : h("span", {}),
      after ? h("button", { class: "pill", onclick: () => host.go({ book: book.id, article: after.id, at: null }) }, `${after.title} ›`) : h("span", {})),
  ];
}

function para(host: ReaderHost, a: Article, book: Book, p: Para, k: number, mode: Mode, notes: [number, number, string, string][]): HTMLElement {
  const [kind, orig, trans] = p;
  const lit = host.place.at === k;
  const shown: HTMLElement[] = [];
  if (mode === "trans" && trans) shown.push(h("p", { class: "trans only" }, trans));
  else {
    const o = orig.split("\n");
    const t = trans?.split("\n") ?? [];
    if (mode === "pair" && trans && o.length === t.length) {
      // Paired line for line where the source pairs them, each 白話 under its sentence (the app's `Paired`).
      o.forEach((line, i) => {
        if (line.trim()) shown.push(h("p", { class: "orig" }, line));
        if (t[i].trim()) shown.push(h("p", { class: "trans" }, t[i]));
      });
    } else {
      shown.push(h("p", { class: "orig" }, orig));
      if (mode === "pair" && trans) shown.push(h("p", { class: "trans" }, trans));
    }
  }
  const tools = h("div", { class: "paraTools" },
    h("button", { class: "pill small", onclick: () => host.ask(orig, `${book.title} · ${a.title}`) }, "問蓮寶"),
    h("button", { class: "pill small", onclick: () => void navigator.clipboard?.writeText(mode === "trans" && trans ? trans : orig) }, "複製"));
  return h("div", { class: `para ${kind}${lit ? " lit" : ""}`, "data-i": String(k), tabindex: "-1" },
    ...shown,
    notes.length ? h("details", { class: "notes" }, h("summary", {}, `註 ${notes.length}`),
      ...notes.map(([, n, term, body]) => h("p", {}, h("strong", {}, `${n}. ${term}`), `　${body}`))) : null,
    tools);
}
