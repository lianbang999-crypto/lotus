// What every page of the web version is made with: elements by textContent alone (the CSP parses no markup or style
// attribute from the data), one question asked in the page's own words, and one quiet line that goes by itself.

import { INK } from "./icons.ts";
import { Refused, Unreachable } from "./service.ts";
import { Stop } from "./vault.ts";

type Attrs = { [k: string]: string | boolean | ((e: Event) => void) | undefined };
type Child = Node | string | null | undefined | false;

export function h(tag: string, attrs: Attrs = {}, ...children: Child[]): HTMLElement {
  const el = document.createElement(tag);
  for (const [k, v] of Object.entries(attrs)) {
    if (v === undefined || v === false) continue;
    if (typeof v === "function") el.addEventListener(k.slice(2), v as EventListener);
    // Through the CSSOM: the CSP lets no style attribute be parsed, and a category's colour is the only style set here.
    else if (k === "style") el.style.cssText = String(v);
    else if (v === true) el.setAttribute(k, "");
    else el.setAttribute(k, v);
  }
  const glyph = tag === "button" && children.length === 1 && typeof children[0] === "string" ? GLYPHS[children[0]] : undefined;
  if (glyph) {
    el.append(inked(glyph));
    return el;
  }
  for (const c of children) if (c !== null && c !== undefined && c !== false) el.append(c);
  return el;
}

/**
 * The few buttons once written as a letter (✕ ‹ › ✎ ↶), drawn in the app's own pen instead, as every other mark of the
 * page is: a letter's shape is the font's and differs from one computer to the next. Their names stay as they were.
 */
const GLYPHS: { [letter: string]: string } = { "✕": "Close", "‹": "ChevronLeft", "›": "ChevronRight", "✎": "Pencil", "↶": "Undo" };

function inked(name: string): SVGSVGElement {
  const ns = "http://www.w3.org/2000/svg";
  const svg = document.createElementNS(ns, "svg");
  svg.setAttribute("viewBox", "0 0 24 24");
  svg.setAttribute("aria-hidden", "true");
  svg.setAttribute("class", "glyph");
  const path = document.createElementNS(ns, "path");
  path.setAttribute("d", INK[name] ?? "");
  svg.append(path);
  return svg;
}

const root = () => document.getElementById("app")!;

/** What a box holds and whether it is being typed in, to carry across a redraw. */
type Held = { value: string; focused: boolean; start: number | null; end: number | null };

/** A box's name across redraws: what it is for, not where it stands. */
function keyOf(el: HTMLInputElement | HTMLTextAreaElement): string {
  return el.dataset.keep ?? `${el.name}|${el.getAttribute("aria-label") ?? el.placeholder}`;
}

/** Puts [nodes] in place of the page: another page, with nothing of the last one carried over. */
export function show(...nodes: Node[]): void {
  // The way in has no frame: the parts' marks and the side panel are the signed-in page's (shell.ts).
  document.getElementById("frame-nav")?.remove();
  document.body.classList.remove("framed");
  document.querySelector("dialog.panel")?.remove();
  root().replaceChildren(...nodes);
}

/**
 * The same page drawn again (a sync came in, a view was chosen). It never takes away what is being typed: every box
 * keeps its words, the one with focus keeps it and its cursor, and a section left open stays open.
 */
export function redraw(...nodes: Node[]): void {
  const page = root();
  const held = new Map<string, Held>();
  for (const el of page.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>("input:not([type=checkbox]), textarea")) {
    held.set(keyOf(el), { value: el.value, focused: document.activeElement === el, start: el.selectionStart, end: el.selectionEnd });
  }
  const open = new Set([...page.querySelectorAll("details[open] > summary")].map((x) => x.textContent));
  page.replaceChildren(...nodes);
  for (const el of page.querySelectorAll<HTMLInputElement | HTMLTextAreaElement>("input:not([type=checkbox]), textarea")) {
    const h = held.get(keyOf(el));
    if (!h) continue;
    el.value = h.value;
    if (h.focused) {
      el.focus();
      if (h.start !== null) el.setSelectionRange(h.start, h.end);
    }
  }
  for (const d of page.querySelectorAll("details")) if (open.has(d.querySelector("summary")?.textContent ?? null)) d.setAttribute("open", "");
}

/** What went wrong, in words for the user: the service's own, or ours. */
export function words(err: unknown): string {
  if (err instanceof Refused || err instanceof Unreachable || err instanceof Stop) return err.message;
  if (err instanceof Error && err.name === "OperationError") return "鑰匙打不開服務上那份，請確認密碼。";
  return "出了點問題，請再試一次。";
}

/** One question, asked once, with its two answers in words; resolves true for [yes]. */
export function ask(question: string, yes: string, no = "取消"): Promise<boolean> {
  return new Promise((answer) => {
    let said = false;
    const dialog = h("dialog", { class: "detail ask", onclose: () => { dialog.remove(); if (!said) answer(false); } },
      h("p", {}, question),
      h("div", { class: "answers" },
        h("button", { class: "pill", onclick: () => dialog.close() }, no),
        h("button", { class: "pill strong", onclick: () => { said = true; answer(true); dialog.close(); } }, yes)),
    ) as HTMLDialogElement;
    document.body.append(dialog);
    dialog.showModal();
  });
}

/** One question with two answers and a way back out: "yes", "no", or null when it was closed (Esc, 回去). */
export function choose(question: string, yes: string, no: string, back = "回去"): Promise<"yes" | "no" | null> {
  return new Promise((answer) => {
    let said: "yes" | "no" | null = null;
    const dialog = h("dialog", { class: "detail ask", onclose: () => { dialog.remove(); answer(said); } },
      h("p", {}, question),
      h("div", { class: "answers" },
        h("button", { class: "pill", onclick: () => dialog.close() }, back),
        h("button", { class: "pill", onclick: () => { said = "no"; dialog.close(); } }, no),
        h("button", { class: "pill strong", onclick: () => { said = "yes"; dialog.close(); } }, yes)),
    ) as HTMLDialogElement;
    document.body.append(dialog);
    dialog.showModal();
  });
}

let wordTimer = 0;

/**
 * One quiet line at the foot that goes by itself, with ↶ when what was just done can be taken back. It stays while
 * the pointer rests on it or it holds the keyboard's focus, so ↶ is never taken away from someone reaching for it.
 */
export function say(text: string, undo?: () => void, ms = 8000): void {
  document.querySelector(".word")?.remove();
  clearTimeout(wordTimer);
  const later = () => {
    clearTimeout(wordTimer);
    wordTimer = window.setTimeout(() => line.remove(), ms);
  };
  const hold = () => clearTimeout(wordTimer);
  const line = h("div", { class: "word", role: "status", onpointerenter: hold, onpointerleave: later, onfocusin: hold, onfocusout: later },
    h("span", {}, text),
    undo ? h("button", { class: "undo", "aria-label": "復原", onclick: () => { line.remove(); undo(); } }, "↶") : null);
  document.body.append(line);
  later();
}

/** A field of a form: a box with its label as its placeholder and its accessible name. */
export function field(name: string, label: string, type = "text", auto = "off"): HTMLInputElement {
  return h("input", { type, name, autocomplete: auto, placeholder: label, "aria-label": label, required: true }) as HTMLInputElement;
}

/** A password box with an eye that shows it. */
export function passwordBox(label: string, auto: "current-password" | "new-password", keep?: string): { box: HTMLElement; input: HTMLInputElement } {
  const input = field(auto === "new-password" ? "new-password" : "password", label, "password", auto);
  // Two boxes of one page that read alike keep their own words across a redraw.
  if (keep) input.dataset.keep = keep;
  const eye = h("button", { type: "button", class: "eye", "aria-label": "顯示密碼", onclick: () => {
    const shown = input.type === "text";
    input.type = shown ? "password" : "text";
    eye.setAttribute("aria-label", shown ? "顯示密碼" : "隱藏密碼");
    eye.classList.toggle("on", !shown);
  } });
  return { box: h("label", { class: "pw" }, input, eye), input };
}

/** A form whose button says 請稍候… while [run] works, and whose line says what went wrong. */
export function form(label: string, fields: Node[], run: () => Promise<void>, extra: Node[] = []): { form: HTMLElement; said: HTMLElement } {
  const said = h("p", { class: "said", role: "status" });
  const button = h("button", { type: "submit", class: "primary" }, label) as HTMLButtonElement;
  const f = h("form", { class: "signin", onsubmit: async (e: Event) => {
    e.preventDefault();
    button.disabled = true;
    button.textContent = "請稍候…";
    said.textContent = "";
    try {
      await run();
    } catch (err) {
      said.textContent = words(err);
    }
    button.disabled = false;
    button.textContent = label;
  } }, ...fields.map((x) => (x instanceof HTMLInputElement ? h("label", {}, x) : x)), button, said, ...extra);
  return { form: f, said };
}
