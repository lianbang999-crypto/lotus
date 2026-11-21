// A reader's marks on the web, as the app keeps them (feature/reader/Passage.kt, data/Settings.kt), so a 劃線 drawn on
// the phone shows here and one drawn here shows on the phone:
//   a 劃線 is a reading note (`note` record) with no words, a 筆記 one with words; each names its article and
//   paragraph, keeps the marked words whole in `refQuote`, and where they lie in `data` (`PassageMark`, offsets in the
//   source text, which is what the web shows), found again by its words if the text was revised;
//   a bookmark is an article and a paragraph with its title and opening words, in the shared setting
//   `reader.bookmarks`, the newest first;
//   where the reader left an article is `reading_position`, and the articles opened on a day `reading_day`.

import type { Para } from "./books.ts";
import type { Row } from "./rows.ts";

export type Layer = "Orig" | "Trans";
export type Spot = { paragraph: number; offset: number };
export type Span = { layer: Layer; from: Spot; to: Spot };

const before = (a: Spot, b: Spot) => a.paragraph < b.paragraph || (a.paragraph === b.paragraph && a.offset < b.offset);

/** An ordered span between [a] and [b]. */
export const spanOf = (layer: Layer, a: Spot, b: Spot): Span => (before(b, a) ? { layer, from: b, to: a } : { layer, from: a, to: b });

export const isEmpty = (s: Span) => !before(s.from, s.to);

export const layerText = (p: Para | undefined, layer: Layer): string | null => (p ? (layer === "Orig" ? p[1] : p[2] ?? null) : null);

/** The part of [span] inside paragraph [index] whose text is [length] long, as [start, end), or null. */
export function within(span: Span, index: number, length: number): [number, number] | null {
  if (index < span.from.paragraph || index > span.to.paragraph) return null;
  const s = index === span.from.paragraph ? span.from.offset : 0;
  const e = index === span.to.paragraph ? span.to.offset : length;
  return e > s ? [s, e] : null;
}

/** The words of [span], one paragraph to a line (the app's `textOf`). */
export function textOf(paras: Para[], span: Span): string {
  const out: string[] = [];
  for (let i = span.from.paragraph; i <= span.to.paragraph; i++) {
    const t = layerText(paras[i], span.layer);
    if (t === null) continue;
    const r = within(span, i, t.length);
    if (r) out.push(t.slice(Math.min(r[0], t.length), Math.min(r[1], t.length)));
  }
  return out.join("\n");
}

/** Where a 劃線 or a note on part of a passage lies, as the app writes it in `Record.data`. */
export function encodeMark(s: Span): string {
  return JSON.stringify({ layer: s.layer, fp: s.from.paragraph, fo: s.from.offset, tp: s.to.paragraph, to: s.to.offset });
}

export function decodeMark(data: string | null | undefined): Span | null {
  if (!data?.trim()) return null;
  try {
    const o = JSON.parse(data) as Record<string, unknown>;
    const n = (x: unknown) => (typeof x === "number" && Number.isInteger(x) ? x : null);
    const [fp, fo, tp, to] = [n(o.fp), n(o.fo), n(o.tp), n(o.to)];
    if ((o.layer !== "Orig" && o.layer !== "Trans") || fp === null || fo === null || tp === null || to === null) return null;
    return { layer: o.layer, from: { paragraph: fp, offset: fo }, to: { paragraph: tp, offset: to } };
  } catch {
    return null;
  }
}

/**
 * Where a note's marked words lie in [paras] now (the app's `locate`): checked against the text; if the article was
 * revised and they moved, looked for in the same paragraph; if they are gone, or stand there more than once, nothing
 * is drawn rather than a mark in the wrong place (the note itself is kept).
 */
export function locateMark(data: string | null, quote: string | null, paras: Para[]): Span | null {
  const span = decodeMark(data);
  if (!span || quote === null) return null;
  if (!isEmpty(span) && span.to.paragraph < paras.length && textOf(paras, span) === quote) return span;
  if (quote.includes("\n") || !quote) return null;
  const text = layerText(paras[span.from.paragraph], span.layer);
  if (text === null) return null;
  const at = text.indexOf(quote);
  if (at < 0 || text.indexOf(quote, at + 1) >= 0) return null;
  return { layer: span.layer, from: { paragraph: span.from.paragraph, offset: at }, to: { paragraph: span.from.paragraph, offset: at + quote.length } };
}

/** A note's words kept with it: a marked run whole (so it can be found again), a whole paragraph cut to 500. */
export const EXCERPT_CHARS = 500;
export const excerpt = (text: string) => [...text].slice(0, EXCERPT_CHARS).join("");

// Bookmarks (`reader.bookmarks`).

export type Bookmark = { articleId: string; paragraph: number; title: string; words: string; at: number };

export const BOOKMARKS = "reader.bookmarks";
const BOOKMARK_WORDS = 40;

/** Bookmarks as kept: a JSON list, the newest first; anything unreadable is taken as none. */
export function readBookmarks(text: unknown): Bookmark[] {
  if (typeof text !== "string") return [];
  try {
    const list = JSON.parse(text);
    if (!Array.isArray(list)) return [];
    return list.flatMap((b): Bookmark[] =>
      typeof b?.articleId === "string" && Number.isInteger(b.paragraph)
        ? [{ articleId: b.articleId, paragraph: b.paragraph, title: String(b.title ?? ""), words: String(b.words ?? ""), at: Number(b.at ?? 0) }]
        : []);
  } catch {
    return [];
  }
}

/** A bookmark on paragraph [paragraph] of an article, known by its title and opening words. */
export const bookmarkAt = (articleId: string, paragraph: number, title: string, orig: string, at: number): Bookmark =>
  ({ articleId, paragraph, title, words: [...orig].slice(0, BOOKMARK_WORDS).join(""), at });

/** [list] with a bookmark at [b]'s place taken away if there was one there, or [b] added first if not. */
export function toggled(list: Bookmark[], b: Bookmark): Bookmark[] {
  const same = (x: Bookmark) => x.articleId === b.articleId && x.paragraph === b.paragraph;
  return list.some(same) ? list.filter((x) => !same(x)) : [b, ...list];
}

// Where the reader left an article, and the articles opened on a day.

export type Position = { articleId: string; paragraph: number; offset: number; contentHash: string; updatedAt: number };

/** A place kept here starts at its paragraph: the phone's offset is in its own pixels and means nothing on a page. */
export const positionRow = (articleId: string, paragraph: number, contentHash: string, updatedAt: number): Row =>
  ({ articleId, paragraph, offset: 0, contentHash, updatedAt });

export const readingDayRow = (day: string, articleId: string, firstAt: number, lastAt: number): Row => ({ day, articleId, firstAt, lastAt });

/** [text] cut into runs, those inside [ranges] marked by the index of the range they fall in. */
export function runs(text: string, ranges: { from: number; to: number; tag: number }[]): { text: string; tag: number | null }[] {
  const cuts = new Set<number>([0, text.length]);
  for (const r of ranges) {
    cuts.add(Math.max(0, Math.min(text.length, r.from)));
    cuts.add(Math.max(0, Math.min(text.length, r.to)));
  }
  const at = [...cuts].sort((a, b) => a - b);
  const out: { text: string; tag: number | null }[] = [];
  for (let k = 0; k + 1 < at.length; k++) {
    const [a, b] = [at[k], at[k + 1]];
    if (a === b) continue;
    // The latest range covering a run is the one it shows.
    let tag: number | null = null;
    for (const r of ranges) if (r.from <= a && r.to >= b) tag = r.tag;
    out.push({ text: text.slice(a, b), tag });
  }
  return out;
}
