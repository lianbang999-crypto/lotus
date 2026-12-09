// 設定 on the web, as the app keeps it (Muse's and Lifebear's way): a short list of rows, each saying where it stands,
// with what can be changed behind a second page. What it changes is either the account's (the shared settings and
// 關於我, so the phone has it too) or this browser's own (經文繁簡), and each page says which.

import type { Journal } from "./journal.ts";
import { type Change, memoryRow, settingChange } from "./rows.ts";
import { FACES, type Face, chooseFace, chosenFace } from "./hans.ts";
import { SCRIPT_MODES, type ScriptMode, chooseMode, chosenMode } from "./script.ts";
import { mark } from "./shell.ts";
import type { Memory, Talk } from "./talk.ts";
import { h, say } from "./ui.ts";

declare const LOTUS_BUILD: string;

export type SettingsPage = "display" | "assistant" | "me" | "account";

export const SETTINGS_TITLES: { [p in SettingsPage]: string } = { display: "顯示", assistant: "蓮寶助手", me: "關於我", account: "帳號" };

/** What the service says of the day's credits (`/v1/quota`), as the app's `Quota` reads it. */
export type Credits = { total: number; left: number; usedUp: boolean };

export function creditsOf(json: { [k: string]: unknown }): Credits | null {
  const limit = Number(json.limit);
  const used = Number(json.used);
  const paid = Number(json.paid ?? 0);
  const price = Number((json.prices as { question?: number } | undefined)?.question ?? 3);
  if (!Number.isFinite(limit) || !Number.isFinite(used)) return null;
  const total = Math.max(0, limit - used) + Math.max(0, paid);
  const left = Math.floor(total / Math.max(1, price));
  return { total, left, usedUp: left === 0 };
}

export type SettingsHost = {
  journal(): Journal;
  talk(): Talk;
  /** Kept here sealed and sent soon, as every change of the journal is. */
  write(changes: Change[]): Promise<void>;
  credits(): Promise<Credits | null>;
  account(): HTMLElement;
  login(): string;
  lasting(): boolean;
  open(page: SettingsPage | null): void;
  redraw(): void;
};

const COMMUNITY_URL = "https://lotus.foyue.org/community.html";
const SITE_URL = "https://lotus.foyue.org/";

const LENGTHS: [string, string][] = [["Short", "簡短"], ["Usual", "適中"], ["Long", "詳細"]];
const FASTS: [string, string][] = [["None", "不標示"], ["Six", "六齋日"], ["Ten", "十齋日"]];

let credits: Credits | null = null;
let creditsAsked = 0;

export function settingsPage(host: SettingsHost, page: SettingsPage | null): HTMLElement {
  const body = page === "display" ? display(host)
    : page === "assistant" ? assistant(host)
    : page === "me" ? aboutMe(host)
    : page === "account" ? [host.account()]
    : list(host);
  return h("section", { class: page ? `settings ${page}` : "settings" }, ...body);
}

// ── The list ─────────────────────────────────────────────────────────────────────────────────────

function list(host: SettingsHost): HTMLElement[] {
  // How much is left comes first, as in Muse; asked again at most once a minute while the page is opened and redrawn.
  if (Date.now() - creditsAsked > 60_000) {
    creditsAsked = Date.now();
    void host.credits().then((c) => {
      if (c && (c.total !== credits?.total || c.left !== credits?.left)) {
        credits = c;
        host.redraw();
      }
    }, () => {});
  }
  const s = host.journal().settings;
  const length = LENGTHS.find(([k]) => k === s.get("assistant.answerLength"))?.[1] ?? "適中";
  const points = s.get("assistant.answerPoints") === true ? "分點" : "段落";
  const script = SCRIPT_MODES.find(([m]) => m === chosenMode())?.[1] ?? "";
  const face = chosenFace();
  const shown = face === "auto" ? script : `介面${FACES.find(([f]) => f === face)?.[1] ?? ""} · 經文${script}`;
  return [
    credits ? h("div", { class: "usage" },
      h("div", { class: "usageHead" }, h("strong", {}, "積分"), h("span", {}, String(credits.total))),
      h("p", {}, credits.usedUp ? "積分用完了 · 每天送的積分午夜補足" : `還可以問 ${credits.left} 題 · 每天送的積分午夜補足`)) : h("div", { class: "usage waiting", "aria-hidden": "true" }),
    h("div", { class: "rows" },
      row("顯示", shown, () => host.open("display")),
      row("蓮寶助手", `${length} · ${points}`, () => host.open("assistant")),
      row("關於我", null, () => host.open("me")),
      row("帳號", host.login(), () => host.open("account"))),
    h("div", { class: "rows" },
      link("意見回饋", "大家的心願、建議和我們的回覆，在網站上", COMMUNITY_URL),
      link("手機版蓮寶", "Android 的 App，在網站上下載", SITE_URL)),
    h("p", { class: "versionLine" }, `蓮寶網頁版 · ${typeof LOTUS_BUILD === "string" ? LOTUS_BUILD : ""}`),
    h("p", { class: "versionLine" }, host.lasting() ? "這台電腦記得你，寫下的封存在這裡。" : "這台電腦不留下任何東西，關掉分頁就沒了。"),
  ];
}

/** One line of the list: what it is, where it stands, and an arrow to its page. */
function row(title: string, value: string | null, onclick: () => void): HTMLElement {
  const b = h("button", { type: "button", class: "settingRow", onclick },
    h("span", { class: "rowTitle" }, title),
    value ? h("span", { class: "rowValue" }, value) : null);
  b.append(mark("ChevronRight", "glyph chev"));
  return b;
}

/** A row that leaves for the website, in a tab of its own. */
function link(title: string, subtitle: string, href: string): HTMLElement {
  const a = h("a", { class: "settingRow", href, target: "_blank", rel: "noopener" },
    h("span", { class: "rowText" }, h("span", { class: "rowTitle" }, title), h("small", {}, subtitle)));
  a.append(mark("ExternalLink", "glyph chev"));
  return a;
}

// ── What each page holds ─────────────────────────────────────────────────────────────────────────

/** Two or three choices side by side, the chosen one washed; one click chooses, with no 確定. */
function choices(label: string, options: [string, string][], current: string, pick: (v: string) => void): HTMLElement {
  return h("div", { class: "settingChoices", role: "radiogroup", "aria-label": label },
    ...options.map(([v, text]) => h("button", { type: "button", role: "radio", "aria-checked": String(v === current), class: v === current ? "pill on" : "pill", onclick: () => {
      if (v !== current) pick(v);
    } }, text)));
}

/** A switch: the row is the button, its state said to a screen reader and drawn as a bead along a slot. */
function switchRow(title: string, subtitle: string | null, on: boolean, change: (on: boolean) => void): HTMLElement {
  return h("button", { type: "button", role: "switch", "aria-checked": String(on), class: "switchRow", onclick: () => change(!on) },
    h("span", { class: "rowText" }, h("span", { class: "rowTitle" }, title), subtitle ? h("small", {}, subtitle) : null),
    h("span", { class: on ? "switch on" : "switch", "aria-hidden": "true" }, h("span", { class: "knob" })));
}

function shared(host: SettingsHost, name: string, value: string | boolean | null): void {
  void host.write([settingChange(name, value)]).catch(() => say("沒有存好，再試一次"));
}

function display(host: SettingsHost): HTMLElement[] {
  const s = host.journal().settings;
  const lunar = s.get("journal.lunar") !== false;
  const daily = s.get("journal.lunarDaily") === true;
  const fast = String(s.get("journal.fastDays") ?? "Ten");
  return [
    h("h2", {}, "介面文字"),
    choices("介面文字", FACES, chosenFace(), (f) => chooseFace(f as Face)),
    h("p", { class: "hint" }, "跟隨瀏覽器：瀏覽器用簡體中文時，介面就用简体。換了以後頁面會重新打開。這是這台電腦自己的選擇。"),
    h("h2", {}, "經文繁簡"),
    choices("經文繁簡", SCRIPT_MODES, chosenMode(), (m) => void chooseMode(m as ScriptMode).then(() => host.redraw())),
    h("p", { class: "hint" }, "照原書：每本書用它出版時的字。複製和分享也照這裡選的。這是這台電腦自己的選擇。"),
    h("h2", {}, "手帳"),
    switchRow("顯示農曆與佛菩薩聖誕", null, lunar, (on) => shared(host, "journal.lunar", on)),
    lunar ? switchRow("每天都標農曆", "關著時只標初一、十五、齋日與聖誕", daily, (on) => shared(host, "journal.lunarDaily", on)) : null,
    lunar ? h("p", { class: "choiceTitle" }, "齋日") : null,
    lunar ? choices("齋日", FASTS, fast, (v) => shared(host, "journal.fastDays", v)) : null,
    h("p", { class: "hint" }, "手帳的這幾項，和手機上的蓮寶是同一份。"),
  ].filter((x): x is HTMLElement => x !== null);
}

function assistant(host: SettingsHost): HTMLElement[] {
  const s = host.journal().settings;
  const length = String(s.get("assistant.answerLength") ?? "Usual");
  const points = s.get("assistant.answerPoints") === true;
  return [
    h("h2", {}, "說話方式"),
    choices("回答的長短", LENGTHS, LENGTHS.some(([k]) => k === length) ? length : "Usual", (v) => shared(host, "assistant.answerLength", v)),
    choices("回答的樣子", [["prose", "段落"], ["points", "分點"]], points ? "points" : "prose", (v) => shared(host, "assistant.answerPoints", v === "points")),
    h("p", { class: "hint" }, "只改蓮寶回答的長短和樣子。和手機上的蓮寶是同一份。"),
  ];
}

// 關於我: what 蓮寶 keeps in mind of the user, the user's own lines and 蓮寶's, written, put right or taken away here.

let editing: string | null = null;

function aboutMe(host: SettingsHost): HTMLElement[] {
  // The one switch over what 蓮寶 knows of the user, shared with the phone's 設定 › 蓮寶助手
  // (`Settings.knowsMe`, the user 2026-12-09). The older `assistant.memoryAuto` is read once as the
  // starting value, as the phone reads it, so a user who turned it off there is still off here.
  const settings = host.journal().settings;
  const knows = settings.get("assistant.knowsMe") ?? settings.get("assistant.memoryAuto") ?? true;
  const all = host.talk().memories;
  const yours = all.filter((m) => m.source !== "assistant");
  const lotus = all.filter((m) => m.source === "assistant");
  const box = h("input", { type: "text", class: "memAdd", placeholder: "例如：早上六點做早課", "aria-label": "新增一條", maxlength: "200", "data-keep": "memory-add" }) as HTMLInputElement;
  const add = () => {
    const text = box.value.trim();
    if (!text) return;
    const now = Date.now();
    const id = crypto.randomUUID();
    void host.write([{ table: "memory", key: id, row: memoryRow(id, text, "user", now, now) }]).then(() => {
      box.value = "";
    }, () => say("沒有存好，再試一次"));
  };
  box.addEventListener("keydown", (e) => {
    if (e.key === "Enter" && !e.isComposing) {
      e.preventDefault();
      add();
    }
  });
  const group = (title: string, ms: Memory[]) => ms.length
    ? [h("h2", {}, title), h("ul", { class: "memList" }, ...[...ms].reverse().map((m) => memoryLine(host, m)))]
    : [];
  return [
    h("p", { class: "hint" }, "蓮寶回答時會參考這裡的事；功過格不在這裡。和手機上的蓮寶是同一份。"),
    switchRow("讓蓮寶了解我", "讀得到你的手帳和功課，也會記下長期有用的事；關掉就都不讀", knows !== false, (on) => shared(host, "assistant.knowsMe", on)),
    h("div", { class: "addRow" }, box, h("button", { type: "button", class: "pill", onclick: add }, "新增")),
    ...group("你寫的", yours),
    ...group("蓮寶記下", lotus),
    all.length ? null : h("p", { class: "hint" }, "還沒有內容"),
  ].filter((x): x is HTMLElement => x !== null);
}

/** One line of 關於我: its words (a click puts them right), and taking it away, with ↶. */
function memoryLine(host: SettingsHost, m: Memory): HTMLElement {
  const remove = h("button", { type: "button", class: "icon ink", "aria-label": "刪除這一條", title: "刪除這一條", onclick: () => {
    const was = memoryRow(m.id, m.text, m.source === "assistant" ? "assistant" : "user", m.createdAt, m.updatedAt, m.threadId, m.kind);
    void host.write([{ table: "memory", key: m.id, row: null }]).then(
      () => say(`刪除了「${m.text.length > 16 ? `${m.text.slice(0, 16)}…` : m.text}」`, () => void host.write([{ table: "memory", key: m.id, row: was }])),
      () => say("沒有存好，再試一次"));
  } });
  remove.append(mark("Trash"));
  if (editing === m.id) {
    const box = h("input", { type: "text", class: "memEdit", value: m.text, "aria-label": "修改", maxlength: "200", "data-keep": `memory-${m.id}` }) as HTMLInputElement;
    box.value = m.text;
    const done = (keep: boolean) => {
      if (editing !== m.id) return;
      editing = null;
      const text = box.value.trim();
      // Put right by the user, a line is the user's own from then on: 蓮寶 never rewrites the user's words.
      if (keep && text && text !== m.text) {
        void host.write([{ table: "memory", key: m.id, row: memoryRow(m.id, text, "user", m.createdAt, Date.now(), m.threadId, m.kind) }]).catch(() => say("沒有存好，再試一次"));
      } else host.redraw();
    };
    box.addEventListener("keydown", (e) => {
      if (e.key === "Enter" && !e.isComposing) {
        e.preventDefault();
        done(true);
      } else if (e.key === "Escape") done(false);
    });
    box.addEventListener("blur", () => done(true));
    requestAnimationFrame(() => box.focus());
    return h("li", { class: "memLine editing" }, box, remove);
  }
  return h("li", { class: "memLine" },
    h("button", { type: "button", class: "memText", title: "修改", onclick: () => { editing = m.id; host.redraw(); } }, m.text),
    remove);
}
