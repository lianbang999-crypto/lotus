// The frame the web keeps as the app keeps it: five marks for its parts (at the foot on a phone, down the side on a
// computer, where 設定 stands at their foot), a bar over each page (≡ on a phone, its name, what it does), the side
// panel the ≡ opens, and LotusMenu, one rounded card that grows out of what opened it. The marks are the app's own
// ink (icons.ts, written by tools/icons/tabler.py --web).
//
// The tab bar stands outside the part of the page that is drawn again (#app), so that a mark moves only because it was
// chosen, never because a sync came in: ink comes up from its foot, and the mala's beads swell one after another.

import { INK, TAB_INK } from "./icons.ts";
import { h } from "./ui.ts";

const SVG = "http://www.w3.org/2000/svg";

function svgEl(tag: string, attrs: { [k: string]: string | number } = {}): SVGElement {
  const el = document.createElementNS(SVG, tag);
  for (const [k, v] of Object.entries(attrs)) el.setAttribute(k, String(v));
  return el;
}

/** One of the app's marks, 24 grid, in the colour of the words around it. */
export function mark(name: string, cls = "glyph"): SVGSVGElement {
  const svg = svgEl("svg", { viewBox: "0 0 24 24", "aria-hidden": "true", class: cls }) as SVGSVGElement;
  svg.append(svgEl("path", { d: INK[name] ?? "" }));
  return svg;
}

/** A button that is a mark alone: its name is said to a screen reader and shown when the pointer rests on it. */
export function inkButton(name: string, label: string, onclick: (e: MouseEvent) => void, cls = "icon ink"): HTMLButtonElement {
  const b = h("button", { type: "button", class: cls, "aria-label": label, title: label }) as HTMLButtonElement;
  b.append(mark(name));
  b.addEventListener("click", onclick);
  return b;
}

// ── The five parts ───────────────────────────────────────────────────────────────────────────────

export type Part = "lotus" | "practice" | "journal" | "read" | "listen";

const PARTS: [Part, string][] = [["lotus", "蓮寶"], ["practice", "功課"], ["journal", "手帳"], ["read", "經書"], ["listen", "聽"]];

type Mark = { svg: SVGSVGElement; day?: SVGTextElement[] };

/** A part's mark, put together as the app's TabIcon puts it: the line, and the ink that comes up when it is chosen. */
function tabMark(part: Part): Mark {
  // Its own class names: "practice" and "listen" are the pages' own.
  const svg = svgEl("svg", { viewBox: "0 0 24 24", "aria-hidden": "true", class: `tabMark tab-${part}` }) as SVGSVGElement;
  const line = svgEl("g", { class: "line" });
  const ink = svgEl("g", { class: "ink" });
  const path = (g: SVGElement, d: string) => g.append(svgEl("path", { d }));
  // What is cut out of the mark while it is chosen (the fold, the day, the spine and the slip), clean through the line
  // and the ink both, as the app clears it: a mask whose cuts show only on a chosen part (style.css, `.cut`).
  let masked: string | null = null;
  const cut = (id: string, parts: (SVGElement | string)[]) => {
    const mask = svgEl("mask", { id, maskUnits: "userSpaceOnUse", x: -1, y: -1, width: 26, height: 26 });
    mask.append(svgEl("rect", { x: -1, y: -1, width: 26, height: 26, fill: "white" }));
    for (const p of parts) {
      const el = typeof p === "string" ? svgEl("path", { d: p, fill: "black" }) : p;
      el.classList.add("cut");
      mask.append(el);
    }
    const defs = svgEl("defs");
    defs.append(mask);
    svg.append(defs);
    masked = id;
  };
  const out: Mark = { svg };
  switch (part) {
    case "lotus":
      path(line, TAB_INK.BUBBLE_LINE);
      path(ink, TAB_INK.BUBBLE_FILL);
      path(ink, TAB_INK.BUBBLE_EDGE);
      break;
    case "practice": {
      // The string of the mala: eleven beads and the guru bead, which swell one after another as it is chosen.
      for (let k = 1; k < 12; k++) {
        const a = ((90 + 30 * k) * Math.PI) / 180;
        const bead = svgEl("circle", { cx: (12 + 6.6 * Math.cos(a)).toFixed(3), cy: (9.6 + 6.6 * Math.sin(a)).toFixed(3), r: 1.3, class: "bead" });
        (bead as SVGElement).style.transitionDelay = `${Math.round(((k - 1) / 11) * 55)}ms`;
        line.append(bead);
      }
      const guru = svgEl("circle", { cx: 12, cy: 16.2, r: 1.8, class: "bead guru" });
      (guru as SVGElement).style.transitionDelay = "80ms";
      line.append(guru);
      path(line, TAB_INK.TASSEL_LINE);
      break;
    }
    case "journal": {
      path(line, TAB_INK.PAGE_LINE);
      path(line, TAB_INK.FOLD_LINE);
      const day = (fill: string) => svgEl("text", { x: 12, y: 15.2, "text-anchor": "middle", "dominant-baseline": "central", "font-weight": 600, "font-size": 9.6, fill, class: "tabDay" }) as SVGTextElement;
      const shown = day("currentColor");
      const hole = day("black");
      line.append(shown);
      path(ink, TAB_INK.PAGE_FILL);
      path(ink, TAB_INK.PAGE_EDGE);
      cut("tab-journal-cut", [svgEl("path", { d: TAB_INK.FOLD_CUT, fill: "black" }), hole]);
      out.day = [shown, hole];
      break;
    }
    case "read":
      path(line, TAB_INK.COVER_LINE);
      path(line, TAB_INK.SPINE_LINE);
      path(line, TAB_INK.SLIP_LINE);
      path(ink, TAB_INK.COVER_FILL);
      path(ink, TAB_INK.COVER_EDGE);
      cut("tab-read-cut", [TAB_INK.SPINE_CUT, TAB_INK.SLIP_FILL]);
      break;
    case "listen":
      path(line, TAB_INK.BAND_LINE);
      path(line, TAB_INK.EAR_L_LINE);
      path(line, TAB_INK.EAR_R_LINE);
      path(ink, TAB_INK.EAR_L_FILL);
      path(ink, TAB_INK.EAR_R_FILL);
      break;
  }
  const body = svgEl("g");
  if (masked) body.setAttribute("mask", `url(#${masked})`);
  body.append(line, ink);
  svg.append(body);
  return out;
}

export type FrameHost = {
  go(part: Part): void;
  settings(): void;
  home(): void;
};

let nav: HTMLElement | null = null;
const items = new Map<Part, { button: HTMLButtonElement; mark: Mark }>();
let settingsButton: HTMLButtonElement | null = null;

/**
 * The parts' marks, made once and kept while signed in; [part] is the one shown (null for 設定, which stands at the
 * rail's foot on a computer and in the side panel on a phone).
 */
export function frame(host: FrameHost, part: Part | null, settingsOpen: boolean): void {
  if (!nav || !nav.isConnected) {
    items.clear();
    nav = h("nav", { id: "frame-nav", class: "tabbar", "aria-label": "蓮寶、功課、手帳、經書、聽" });
    const brand = h("button", { type: "button", class: "brand", "aria-label": "蓮寶", title: "蓮寶", onclick: () => host.home() },
      h("img", { src: "favicon.svg", alt: "", width: "32", height: "32" }));
    const list = h("div", { class: "parts" });
    for (const [p, label] of PARTS) {
      const m = tabMark(p);
      const button = h("button", { type: "button", class: "part", "aria-label": label, title: label }) as HTMLButtonElement;
      button.append(m.svg, h("span", { class: "label" }, label));
      // As the app's tabs: chosen as the finger lands, not on letting go; a second press goes to the part's start.
      button.addEventListener("pointerdown", (e) => {
        if (e.button !== 0) return;
        e.preventDefault();
        host.go(p);
      });
      button.addEventListener("click", (e) => {
        // A keyboard or a screen reader presses without a pointer landing first.
        if ((e as PointerEvent).pointerType === "" || e.detail === 0) host.go(p);
      });
      items.set(p, { button, mark: m });
      list.append(button);
    }
    settingsButton = h("button", { type: "button", class: "part settings", "aria-label": "設定", title: "設定", onclick: () => host.settings() }) as HTMLButtonElement;
    settingsButton.append(mark("Settings", "tabMark"), h("span", { class: "label" }, "設定"));
    nav.append(brand, list, settingsButton);
    document.body.classList.add("framed");
    document.getElementById("app")!.before(nav);
  }
  const day = String(new Date().getDate());
  for (const [p, { button, mark: m }] of items) {
    const on = p === part;
    button.classList.toggle("on", on);
    if (on) button.setAttribute("aria-current", "page");
    else button.removeAttribute("aria-current");
    for (const t of m.day ?? []) {
      if (t.textContent !== day) {
        t.textContent = day;
        t.setAttribute("font-size", day.length > 1 ? "8.6" : "9.6");
      }
    }
  }
  settingsButton?.classList.toggle("on", settingsOpen);
}

/** Signed out: nothing of the frame stays. */
export function leaveFrame(): void {
  nav?.remove();
  nav = null;
  items.clear();
  document.body.classList.remove("framed");
  document.querySelector("dialog.panel")?.remove();
}

// ── The bar over a page ──────────────────────────────────────────────────────────────────────────

/**
 * The bar over each page, as the app's TabTopBar: on the left ≡ for the side panel (on a phone; a computer has the
 * rail) or ← on a page opened from another, the page's name, and on the right what the page does.
 */
export function topBar(o: { title: Node | string; back?: () => void; panel: () => void; right?: (Node | null)[]; below?: Node | null }): HTMLElement {
  const left = o.back ? inkButton("ArrowLeft", "回去", () => o.back!(), "icon ink") : inkButton("Menu", "打開側欄", () => o.panel(), "icon ink phoneOnly");
  return h("header", { class: "top" },
    h("div", { class: "bar" },
      h("div", { class: "barSide" }, left),
      typeof o.title === "string" ? h("h1", { class: "pageTitle" }, o.title) : o.title,
      h("div", { class: "barSide right" }, ...(o.right ?? []))),
    o.below ?? null);
}

// ── The side panel ───────────────────────────────────────────────────────────────────────────────

export type PanelRow = { mark: string; label: string; act: () => void; on?: boolean; image?: string };

/**
 * The side panel, as the app's: 蓮寶 first, and at its foot 設定; the parts are not repeated there. It slides in from
 * the left over the page; a click outside it, Esc or a choice puts it away.
 */
export function openPanel(top: PanelRow[], foot: PanelRow[], quiet: string[]): void {
  document.querySelector("dialog.panel")?.remove();
  const close = () => {
    if (!dialog.open || dialog.classList.contains("closing")) return;
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) return dialog.close();
    dialog.classList.add("closing");
    dialog.addEventListener("animationend", () => dialog.close(), { once: true });
  };
  const row = (r: PanelRow) => {
    const b = h("button", { type: "button", class: r.on ? "panelRow on" : "panelRow", onclick: () => { close(); r.act(); } }) as HTMLButtonElement;
    if (r.image) b.append(h("span", { class: "face" }, h("img", { src: r.image, alt: "" })));
    else b.append(h("span", { class: "face bare" }, mark(r.mark)));
    b.append(h("span", { class: "name" }, r.label));
    if (r.on) b.setAttribute("aria-current", "page");
    return b;
  };
  const dialog = h("dialog", { class: "panel", "aria-label": "側欄", onclose: () => dialog.remove() },
    h("div", { class: "panelTop" }, ...top.map(row)),
    h("div", { class: "panelFoot" },
      ...quiet.map((q) => h("p", { class: "panelQuiet" }, q)),
      h("div", { class: "panelFootRow" }, ...foot.map(row)))) as HTMLDialogElement;
  dialog.addEventListener("click", (e) => {
    // The scrim is the dialog's own box outside its content.
    if (e.target === dialog) {
      const r = dialog.getBoundingClientRect();
      if (e.clientX > r.right || e.clientX < r.left || e.clientY < r.top || e.clientY > r.bottom) close();
    }
  });
  dialog.addEventListener("cancel", (e) => {
    e.preventDefault();
    close();
  });
  document.body.append(dialog);
  dialog.showModal();
}

// ── LotusMenu ────────────────────────────────────────────────────────────────────────────────────

export type MenuRow = { label: string; mark?: string; checked?: boolean; act: () => void } | "rule";

let openOne: { close: (then?: () => void) => void; anchor: HTMLElement } | null = null;

/**
 * One rounded card that grows out of [anchor] in 150 ms and folds back into it in 120 ms. A row with `checked` wears a
 * tick. It goes at a choice, a click outside it, Esc, or the page moving under it.
 */
export function openMenu(anchor: HTMLElement, rows: MenuRow[]): HTMLElement {
  openOne?.close();
  const card = h("div", { class: "menu", role: "menu" });
  const buttons: HTMLButtonElement[] = [];
  for (const r of rows) {
    if (r === "rule") {
      card.append(h("div", { class: "menuRule", role: "separator" }));
      continue;
    }
    const b = h("button", { type: "button", class: r.checked ? "menuRow on" : "menuRow", role: r.checked === undefined ? "menuitem" : "menuitemradio" }) as HTMLButtonElement;
    if (r.checked !== undefined) b.setAttribute("aria-checked", String(r.checked));
    b.append(r.mark ? mark(r.mark) : h("span", { class: "markRoom" }), h("span", { class: "menuLabel" }, r.label), r.checked ? mark("Check", "glyph tick") : h("span", { class: "markRoom" }));
    b.addEventListener("click", () => close(r.act));
    buttons.push(b);
    card.append(b);
  }
  // Where it stands: under its button, kept inside the window, growing from the button's corner.
  const at = anchor.getBoundingClientRect();
  document.body.append(card);
  const w = card.offsetWidth;
  const hgt = card.offsetHeight;
  const rightSide = at.left + w > innerWidth - 8;
  const left = rightSide ? Math.max(8, at.right - w) : Math.max(8, at.left);
  const below = at.bottom + 4 + hgt <= innerHeight - 8;
  const top = below ? at.bottom + 4 : Math.max(8, at.top - 4 - hgt);
  card.style.left = `${left}px`;
  card.style.top = `${top}px`;
  card.style.transformOrigin = `${rightSide ? "right" : "left"} ${below ? "top" : "bottom"}`;
  anchor.setAttribute("aria-expanded", "true");
  const outside = (e: PointerEvent) => {
    if (!card.contains(e.target as Node) && !anchor.contains(e.target as Node)) close();
  };
  const keys = (e: KeyboardEvent) => {
    if (e.key === "Escape") {
      e.preventDefault();
      close();
      anchor.focus();
    } else if (e.key === "ArrowDown" || e.key === "ArrowUp") {
      e.preventDefault();
      const i = buttons.indexOf(document.activeElement as HTMLButtonElement);
      const n = buttons.length;
      buttons[(i + (e.key === "ArrowDown" ? 1 : n - 1) + n) % n]?.focus();
    } else if (e.key === "Tab") close();
  };
  const away = () => close();
  let gone = false;
  function close(then?: () => void): void {
    if (gone) return;
    gone = true;
    openOne = null;
    anchor.setAttribute("aria-expanded", "false");
    document.removeEventListener("pointerdown", outside, true);
    document.removeEventListener("keydown", keys, true);
    removeEventListener("resize", away);
    removeEventListener("scroll", away, true);
    if (matchMedia("(prefers-reduced-motion: reduce)").matches) card.remove();
    else {
      card.classList.add("folding");
      card.addEventListener("animationend", () => card.remove(), { once: true });
    }
    then?.();
  }
  document.addEventListener("pointerdown", outside, true);
  document.addEventListener("keydown", keys, true);
  addEventListener("resize", away);
  addEventListener("scroll", away, true);
  openOne = { close, anchor };
  (buttons.find((b) => b.classList.contains("on")) ?? buttons[0])?.focus({ preventScroll: true });
  return card;
}

/**
 * A button in a bar that opens a menu, as the app's menuPress: a finger landing opens it, slid to a row and let go
 * chooses it, let go anywhere else nothing has happened; a click still opens it for a second click, and a keyboard
 * goes through the button's own click.
 */
export function menuButton(name: string, label: string, rows: () => MenuRow[]): HTMLButtonElement {
  const b = inkButton(name, label, () => {}, "icon ink");
  b.setAttribute("aria-haspopup", "menu");
  b.setAttribute("aria-expanded", "false");
  let card: HTMLElement | null = null;
  let pressed = false;
  b.addEventListener("pointerdown", (e) => {
    if (e.button !== 0) return;
    if (openOne?.anchor === b) {
      openOne.close();
      card = null;
      return;
    }
    pressed = true;
    card = openMenu(b, rows());
    b.setPointerCapture(e.pointerId);
  });
  b.addEventListener("pointerup", (e) => {
    if (!pressed) return;
    pressed = false;
    b.releasePointerCapture(e.pointerId);
    // Let go over a row: that row is chosen. Over the button: the menu stays for a second click.
    const over = document.elementFromPoint(e.clientX, e.clientY)?.closest(".menuRow") as HTMLButtonElement | null;
    if (over && card?.contains(over)) over.click();
  });
  b.addEventListener("pointermove", (e) => {
    if (!pressed || !card) return;
    const over = document.elementFromPoint(e.clientX, e.clientY)?.closest(".menuRow") as HTMLButtonElement | null;
    if (over && card.contains(over) && document.activeElement !== over) over.focus({ preventScroll: true });
  });
  b.addEventListener("click", (e) => {
    // A keyboard's Enter or Space, or a screen reader: no pointer came down first.
    if (e.detail === 0) {
      if (openOne?.anchor === b) openOne.close();
      else card = openMenu(b, rows());
    }
  });
  return b;
}
