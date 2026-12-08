// The interface in simplified Chinese where the browser reads it, as the app gives a mainland phone its
// values-b+zh+Hans (docs/LANGUAGE.md). The words are written once, in traditional Chinese, and turned here exactly as
// tools/script/hans_strings.py turns the app's: first the words the mainland says differently (hans_terms.txt), then
// OpenCC's phrase and character tables (the app's assets/script/TS*.txt), both put into the page by build.mjs.
//
// Only the interface is turned, and only as it is shown: a page's own words are never rewritten where they are kept.
// What the user wrote, scripture (lettered by 經文繁簡, script.ts), 聽's titles and 蓮寶's answers stand as they are;
// a box being typed in is never touched, nor an option without its own value, so nothing turned here is ever saved.

import { ScriptTable, defaultFor, readEntries } from "./script.ts";

/** This browser's choice: its language, or always one of the two. */
export type Face = "auto" | "hant" | "hans";

export const FACES: [Face, string][] = [["auto", "跟隨瀏覽器"], ["hant", "繁體"], ["hans", "简体"]];

const KEY = "lotus.interface";

declare const LOTUS_HANS: { terms: string; t2s: string } | undefined;

export function chosenFace(): Face {
  try {
    const f = localStorage.getItem(KEY);
    if (f === "hant" || f === "hans") return f;
  } catch {
    // A browser that keeps nothing follows its language.
  }
  return "auto";
}

/** Whether a browser reading [languages] is given the simplified interface, as `ScriptMode.defaultFor` decides. */
export function hansFor(face: Face, languages: readonly string[]): boolean {
  if (face !== "auto") return face === "hans";
  // The first Chinese the browser names decides; one naming none keeps the traditional interface, as the app does.
  const zh = languages.find((l) => l.toLowerCase().startsWith("zh"));
  return zh !== undefined && defaultFor(zh) === "simplified";
}

const languages = (): readonly string[] =>
  typeof navigator === "object" ? (navigator.languages?.length ? navigator.languages : [navigator.language ?? ""]) : [];

/** The interface of this visit; a new choice takes effect on the next. */
export const HANS: boolean = typeof LOTUS_HANS === "object" && hansFor(chosenFace(), languages());

/** Keeps [face] and starts the page again in it: words already turned cannot be turned back. */
export function chooseFace(face: Face): void {
  try {
    if (face === "auto") localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, face);
  } catch {
    // Kept for this visit only: nothing to start again with.
    return;
  }
  location.reload();
}

/** hans_terms.txt keeps a value whole, spaces and all ("長按主畫面鍵	长按 Home 键"). */
export function readTerms(text: string): Map<string, string> {
  const map = new Map<string, string>();
  for (const line of text.split("\n")) {
    if (!line.trim() || line.startsWith("#")) continue;
    const tab = line.indexOf("\t");
    if (tab <= 0) continue;
    const value = line.slice(tab + 1).trim();
    if (value) map.set(line.slice(0, tab), value);
  }
  return map;
}

/** The app's two passes: the mainland's words, then OpenCC's tables, each by longest match. */
export function hansTable(terms: string, t2s: string): ScriptTable {
  return new ScriptTable(readTerms(terms), new Map(), new Map(), new ScriptTable(readEntries([t2s])));
}

let table: ScriptTable | null = null;

/** [text] as the simplified interface says it; unchanged where the interface is traditional. */
export function said(text: string): string {
  if (!HANS || !text) return text;
  table ??= hansTable(LOTUS_HANS!.terms, LOTUS_HANS!.t2s);
  return table.convert(text);
}

// The page as it is drawn.

/**
 * What stays as it was written: the user's own words, scripture and its titles (lettered by 經文繁簡), 聽's titles,
 * 蓮寶's answers, and anything marked `data-own`. Boxes are never touched.
 */
const OWN = [
  "[data-own]",
  // 手帳: what the user wrote, in the month, the week, the day, lists and search.
  ".what", ".chip", ".band .open", ".block .open", ".detail .body", ".detail blockquote",
  // 蓮寶: the conversation, the cards' titles, sources, 關於我.
  ".bubble", ".msg.mine", ".cardTitle", ".tGist", ".source", ".memText", ".memory",
  // 經書: the books, their titles and contents, notes.
  ".page", ".cover .slip", ".bookFace .name", ".bookHead h2", ".articleHead", ".set h2", ".entry", ".quote", ".myNote", ".noteRow",
  ".lookBody", ".goOn",
  // 聽: the series and their recordings.
  ".album .name", ".albumHead h2", ".episode .words", ".liveCard .words > span", ".listenBar .words",
  // 功過格: lines written, the vow, 開示.
  "span.line", ".vow", ".vowSlip", ".talks", ".oldReflection",
].join(", ");

/** Where words are being typed (or are code): their text is never touched, though a box's placeholder is the interface's. */
const BOXES = "textarea, input, [contenteditable], script, style";

const ATTRS = ["aria-label", "title", "placeholder", "alt"];
const CJK = /[\u3400-\u9fff\uf900-\ufaff]/;

function turnText(node: Text): void {
  const was = node.data;
  const el = node.parentElement;
  if (!CJK.test(was) || !el || el.closest(BOXES) || el.closest(OWN)) return;
  // An option without a value of its own is its value: turning its words would change what is chosen.
  if (el.tagName === "OPTION" && !el.hasAttribute("value")) return;
  const now = said(was);
  if (now !== was) node.data = now;
}

function turnAttrs(el: Element): void {
  for (const a of ATTRS) {
    const was = el.getAttribute(a);
    if (!was || !CJK.test(was) || el.closest(OWN)) continue;
    const now = said(was);
    if (now !== was) el.setAttribute(a, now);
  }
}

function turnTree(root: Node): void {
  if (root.nodeType === Node.TEXT_NODE) return turnText(root as Text);
  if (root.nodeType !== Node.ELEMENT_NODE && root.nodeType !== Node.DOCUMENT_NODE) return;
  if (root.nodeType === Node.ELEMENT_NODE) turnAttrs(root as Element);
  const walk = document.createTreeWalker(root, NodeFilter.SHOW_ELEMENT | NodeFilter.SHOW_TEXT);
  for (let n = walk.nextNode(); n; n = walk.nextNode()) {
    if (n.nodeType === Node.TEXT_NODE) turnText(n as Text);
    else turnAttrs(n as Element);
  }
}

/**
 * Turns the interface as it is drawn, before the browser paints it (an observer's turn comes before the frame), so a
 * simplified page never shows its traditional words first. Nothing at all happens on the traditional interface.
 */
export function watchInterface(): void {
  if (!HANS || typeof document !== "object") return;
  document.documentElement.lang = "zh-Hans";
  turnTree(document);
  new MutationObserver((records) => {
    for (const r of records) {
      if (r.type === "characterData") turnText(r.target as Text);
      else if (r.type === "attributes") turnAttrs(r.target as Element);
      else for (const n of r.addedNodes) turnTree(n);
    }
  }).observe(document.documentElement, { subtree: true, childList: true, characterData: true, attributes: true, attributeFilter: ATTRS });
}

watchInterface();
