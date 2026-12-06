// 蓮寶 on the web (docs/SYNC.md, 網頁版; web/README.md): the way in (gate.ts), the journal, and 帳號 (account.ts).
// What is written here is kept in this browser first, sealed, then sent, as the phone does; on a computer that is not
// the user's, nothing is kept, so a change is said to be kept only once the service has it.

// First of all: the simplified interface, where it is the browser's, turns the page before anything is drawn.
import "./hans.ts";
import { accountView } from "./account.ts";
import { Library } from "./books.ts";
import { fold } from "./fold.ts";
import { type ChatContext, afterChatDraw, chatPage, handOver } from "./chat.ts";
import { type PracticeHost, leavePractice, practicePage, vowDialog } from "./counter.ts";
import { ledgerOn, moduleChanges } from "./ledger.ts";
import { type LedgerHost, leaveLedger, ledgerPage, ledgerToday, openLedgerOn } from "./ledgerPage.ts";
import { Counter, sittingsOf } from "./practice.ts";
import { type Plan, defaultRemind, deleting, rawRecord, restoring, saved, takeBack } from "./agenda.ts";
import { type Day, buddhistYear, dayFrom, dayOf, isoOf, lunarMonthName, lunarOf, monthLength, today, weekday, ymd } from "./days.ts";
import { openDiary, photosOf } from "./diary.ts";
import { type Preset, REPEATS, openEditor, remindLabel } from "./editor.ts";
import { signInPage, type Way } from "./gate.ts";
import { Journal, type Occurrence, type Record, clock, colorOf, isoDay, lunarLabel, lunarLine, onShade } from "./journal.ts";
import { Lasting, Memory, type Keep } from "./keep.ts";
import { Engine, Model } from "./lotus.ts";
import { type Guess, parse } from "./quick.ts";
import { type Change, type Row, SEP, categoryRow, doneRow, newRecord, recordRow, settingChange, stickerRow } from "./rows.ts";
import { LISTEN_MEMORY, type Memory as Heard, readMemory, writeMemory } from "./listen.ts";
import { type ListenHost, type Where, listenBar, listenPage, player } from "./player.ts";
import { Refused, Service } from "./service.ts";
import { STICKERS, STICKER_PACKS, stickerUrl } from "./stickers.ts";
import { Talk } from "./talk.ts";
import { type NewNote, type Place, type ReaderHost, leave, readerPage } from "./reader.ts";
import { BOOKMARKS, type Bookmark, encodeMark, positionRow, readBookmarks, readingDayRow, toggled } from "./marks.ts";
import { SETTINGS_TITLES, type SettingsHost, type SettingsPage, creditsOf, settingsPage } from "./settings.ts";
import { type FrameHost, type MenuRow, type Part, frame, inkButton, menuButton, openPanel, topBar } from "./shell.ts";
import { timeline } from "./timeline.ts";
import { ask, h, redraw, say, words } from "./ui.ts";
import { Stop, Vault } from "./vault.ts";

declare const LOTUS_SERVICE: string;

const WEEKDAYS = ["一", "二", "三", "四", "五", "六", "日"];
const SYNC_EVERY_MS = 3 * 60_000;
/** A burst of writes goes as one, a few seconds after the last, as on the phone. */
const SEND_AFTER_MS = 3_000;

type Module = "counter" | "ledger";

/** Which part of 功課 is open: the counter or the 功過格, as this browser last left it. */
function keptModule(): Module {
  try {
    return localStorage.getItem("lotus.module") === "ledger" ? "ledger" : "counter";
  } catch {
    return "counter";
  }
}

let practiceModule: Module = keptModule();

function openModule(m: Module): void {
  practiceModule = m;
  if (m === "ledger") ledgerToday();
  try {
    localStorage.setItem("lotus.module", m);
  } catch {
    // Kept for this visit only.
  }
  state.view = "practice";
  rememberView("practice");
  render();
  window.scrollTo(0, 0);
}

let keep!: Keep;
let vault!: Vault;

const way: Way = {
  async start(borrowed) {
    keep = borrowed || !("indexedDB" in window) ? new Memory() : await Lasting.open();
    // On the user's own computer, asks the browser not to clear what is kept here (sealed rows not yet sent among it)
    // when it runs short of room; on a borrowed one nothing is kept to ask about.
    if (keep.lasting) void navigator.storage?.persist?.().catch(() => false);
    vault = new Vault(new Service(LOTUS_SERVICE), keep);
    return vault;
  },
  current: () => vault,
  enter: () => journalPage(),
};

// The journal

type View = "lotus" | "practice" | "month" | "week" | "day" | "todos" | "search" | "read" | "listen" | "settings";
const CALENDARS: View[] = ["month", "week", "day"];
/** The views a reload comes back to. */
const KEPT_VIEWS: View[] = ["lotus", "practice", "read", "listen", ...CALENDARS];
const JOURNAL: View[] = [...CALENDARS, "todos", "search"];

const state = {
  view: "month" as View,
  month: { y: 0, m: 0 },
  selected: today(),
  journal: null as Journal | null,
  talk: null as Talk | null,
  trouble: "",
  waiting: 0,
  showDone: false,
  login: "",
  query: "",
  /** Where the hours stand in the week or day, kept across a redraw; null opens them afresh. */
  hours: null as number | null,
  tray: false,
  /** Where 經書 stands: the shelf, a book's contents, or an article (lit at a paragraph). */
  place: { book: null, article: null, at: null } as Place,
  /** Where 聽 stands: the wall, a series, or the player. */
  where: { at: "wall", series: null } as Where,
  /** Which page of 設定 is open: its list (null) or one behind it. */
  settings: null as SettingsPage | null,
};

const library = new Library();

/** A per-browser convenience: the view last used. Nothing of the journal is ever kept outside the vault's rows. */
function rememberedView(): View {
  try {
    const v = localStorage.getItem("lotus.view") as View | null;
    return v && KEPT_VIEWS.includes(v) ? v : "month";
  } catch {
    return "month";
  }
}

function rememberView(v: View): void {
  try {
    if (KEPT_VIEWS.includes(v)) localStorage.setItem("lotus.view", v);
    if (CALENDARS.includes(v)) localStorage.setItem("lotus.calendar", v);
  } catch {
    // A browser that keeps nothing opens on the month.
  }
}

let timer = 0;

async function journalPage(): Promise<void> {
  const t = ymd(today());
  state.month = { y: t.y, m: t.m };
  state.selected = today();
  state.view = rememberedView();
  state.hours = null;
  state.login = (await vault.login()) ?? "";
  myDevice = await vault.device();
  counter = new Counter(counterHost);
  await reopen();
  startTalk();
  render();
  void sync();
  clearInterval(timer);
  timer = window.setInterval(() => { if (document.visibilityState === "visible") void sync(); }, SYNC_EVERY_MS);
}

async function reopen(): Promise<void> {
  const rows = await vault.open();
  state.journal = new Journal(rows);
  state.talk = new Talk(rows);
  state.waiting = await vault.waiting();
  if (chat) Object.assign(chat, { journal: state.journal, talk: state.talk, thread: chat.thread || state.talk.mainThread });
  document.dispatchEvent(new Event("lotus:memories"));
}

// 蓮寶's conversation (chat.ts, lotus.ts): one engine for the page, its writes kept as the journal's are.

let engine!: Engine;
let chat: ChatContext | null = null;
let drawing = 0;

/** Draws the page again at the next frame, however many times it is asked for meanwhile (the words of an answer). */
function soon(): void {
  if (drawing) return;
  drawing = requestAnimationFrame(() => {
    drawing = 0;
    render();
  });
}

function startTalk(): void {
  engine = new Engine({
    read: async () => {
      const rows = await vault.open();
      return { journal: new Journal(rows), talk: new Talk(rows) };
    },
    write: (changes) => quiet(changes),
    changed: soon,
    model: new Model(new Service(LOTUS_SERVICE), () => vault.session()),
    library,
  });
  chat = {
    journal: state.journal!, talk: state.talk!, engine, thread: state.talk!.mainThread,
    openDay: (d) => {
      state.view = rememberedCalendar();
      state.hours = null;
      select(d);
      render();
    },
    write: async (changes, said) => {
      await quiet(changes);
      say(said);
    },
    changed: () => render(),
    openPassage: (articleId, paragraph) => {
      void library.bookIdOf(articleId).then((book) => {
        state.view = "read";
        state.place = { book, article: articleId, at: paragraph };
        render();
      });
    },
  };
}

/** The calendar view last used, for a day opened from the conversation. */
function rememberedCalendar(): View {
  try {
    const v = localStorage.getItem("lotus.calendar") as View | null;
    return v && CALENDARS.includes(v) ? v : "month";
  } catch {
    return "month";
  }
}

/** Keeps [changes] here (sealed, all together), shows them, and sends them soon; nothing said, as a message is not a deed. */
function quiet(changes: Change[]): Promise<void> {
  // Run after whatever came before it, kept or not: one write failing must not leave the next one unwritten.
  const run = async () => {
    await vault.write(changes);
    await reopen();
    soon();
    clearTimeout(sendTimer);
    sendTimer = window.setTimeout(() => void sync(), keep.lasting ? SEND_AFTER_MS : 0);
  };
  writes = writes.then(run, run);
  return writes;
}

let syncing: Promise<void> | null = null;
let again = false;

/** One sync at a time; one asked for meanwhile runs after it. Resolves once what was waiting has had its turn. */
function sync(): Promise<void> {
  if (!state.journal) return Promise.resolve();
  if (syncing) {
    again = true;
    return syncing;
  }
  syncing = (async () => {
    do {
      again = false;
      try {
        await vault.sync();
        state.trouble = "";
      } catch (err) {
        if (err instanceof Stop || (err instanceof Refused && err.status === 401)) {
          stopped(err);
          return;
        }
        state.trouble = words(err);
      }
      await reopen();
      render();
    } while (again);
  })().finally(() => { syncing = null; });
  return syncing;
}

function stopped(err: Error): void {
  clearInterval(timer);
  state.journal = null;
  player.close();
  leavePractice();
  leaveLedger();
  for (const d of document.querySelectorAll("dialog")) (d as HTMLDialogElement).close();
  void vault.signOut().catch(() => {});
  signInPage(way, err instanceof Refused ? "請重新登入。" : err.message);
}

let sendTimer = 0;
let writes: Promise<void> = Promise.resolve();

/**
 * Runs one action: [plan] works out its changes from the rows as they stand when its turn comes (not as the page
 * showed them when it was opened, which may be a write behind), one action at a time. The changes are kept here and
 * sent soon; ↶ writes back what it took. On a borrowed computer they are sent at once, and said to be kept only once
 * the service has them.
 */
function change(plan: (j: Journal) => Plan | null): Promise<void> {
  writes = writes.then(() => apply(plan), () => apply(plan));
  return writes;
}

async function apply(plan: (j: Journal) => Plan | null): Promise<void> {
  let p: Plan | null;
  try {
    p = plan(new Journal(await vault.open()));
    if (!p || p.changes.length === 0) return;
    await vault.write(p.changes, p.files ?? []);
  } catch (err) {
    say(`沒有存好：${words(err)}`);
    return;
  }
  await reopen();
  render();
  const { said, before, back } = p;
  const undo = back ? () => void change(back) : before.length ? () => void change(() => ({ changes: before, said: "復原了", before: [] })) : undefined;
  clearTimeout(sendTimer);
  if (keep.lasting) {
    say(said, undo);
    sendTimer = window.setTimeout(() => void sync(), SEND_AFTER_MS);
    return;
  }
  await sync();
  say(state.waiting > 0 ? "還沒送到服務：這台電腦不留東西，連上網以前請別關掉這一頁。" : said, undo);
}

const editorHost = {
  journal: () => state.journal!,
  change,
  tick: (o: Occurrence) => tick(o),
  categories: (closed: () => void) => categoriesDialog(closed),
};

const diaryHost = { journal: () => state.journal!, vault: () => vault, change };

/** Opens what [r] is: the editor of a to-do or event, the page of a diary or note. The 功過格 is the phone's. */
function openRecord(r: Record, day: Day | null): void {
  if (r.type === "todo" || r.type === "event") openEditor(editorHost, day ?? dayOf(r.date), r);
  // A reading note opens its passage, as on the phone; a free note its page.
  else if (r.type === "note" && r.refArticle) {
    const article = r.refArticle;
    void library.bookIdOf(article).then((book) => {
      if (!book) return openDiary(diaryHost, dayOf(r.date), r);
      state.view = "read";
      state.place = { book, article, at: r.refParagraph };
      rememberView("read");
      render();
    });
  } else if (r.type === "diary" || r.type === "note") openDiary(diaryHost, dayOf(r.date), r);
}

let drawnView: View | null = null;

function render(): void {
  const j = state.journal;
  if (!j) return;
  // Leaving 經書 keeps where the article was left, as turning the page away does on the phone.
  if (drawnView === "read" && state.view !== "read") leave(readerHost);
  drawnView = state.view;
  frame(frameHost, partOf(state.view), state.view === "settings");
  const journal = JOURNAL.includes(state.view);
  const header = topBar({
    title: journal ? titleOf() : state.view === "settings" ? (state.settings ? SETTINGS_TITLES[state.settings] : "設定") : nameOf(state.view),
    back: state.view === "settings" && state.settings ? () => openSettings(null) : undefined,
    panel: openSidePanel,
    right: journal ? [viewTabs(), viewMenu()] : state.view === "practice" ? [inkButton("Plus", "安排", () => arrange())] : [],
    below: state.view === "practice" ? practiceNav(j) : null,
  });
  let body: HTMLElement;
  switch (state.view) {
    case "lotus": body = chatPage(chat!); break;
    case "practice": body = practiceModule === "ledger" && ledgerOn(j.settings) ? ledgerPage(ledgerHost) : practicePage(practiceHost); break;
    case "read": body = readerPage(readerHost); break;
    case "listen": body = listenPage(listenHost); break;
    case "month": body = h("div", { class: "split" }, monthGrid(j), dayPanel(j, state.selected)); break;
    case "week": body = h("div", { class: "split" }, hoursOf(j, weekOf(state.selected)), dayPanel(j, state.selected)); break;
    case "day": body = h("div", { class: "split" }, hoursOf(j, [state.selected]), dayPanel(j, state.selected)); break;
    case "todos": body = todosPage(j); break;
    case "search": body = searchPage(j); break;
    default: body = settingsPage(settingsHost, state.settings);
  }
  const foot = h("footer", { class: "foot" },
    state.trouble ? h("span", { class: "trouble" }, state.trouble + (state.waiting ? "　寫下的留在這裡，連上就送。" : "")) : null,
    keep.lasting || state.view === "settings" ? null : h("span", {}, "這台電腦不留下任何東西，關掉分頁就沒了。"),
  );
  const bar = state.view === "listen" && state.where.at === "player" ? null : listenBar(listenHost);
  redraw(header, body, ...(bar ? [bar] : []), foot);
  if (state.view === "lotus") afterChatDraw();
}

/** The part of the app a view belongs to, whose mark is shown chosen; 設定 is none of them. */
function partOf(v: View): Part | null {
  if (JOURNAL.includes(v)) return "journal";
  return v === "settings" ? null : v as Part;
}

function nameOf(v: View): string {
  return v === "lotus" ? "蓮寶" : v === "practice" ? "功課" : v === "read" ? "經書" : v === "listen" ? "聽" : "設定";
}

/**
 * One of the five parts chosen, as the app's tabs: at once; chosen again, its first page and then its start (the
 * shelf, the wall, today in the calendar, today's bowl).
 */
function goPart(p: Part): void {
  const on = partOf(state.view) === p;
  if (p === "journal") {
    if (on) {
      if (state.view === "todos" || state.view === "search") state.view = rememberedCalendar();
      else return backToToday();
    } else state.view = rememberedCalendar();
  } else {
    if (on && p === "read") state.place = { book: null, article: null, at: null };
    if (on && p === "listen") state.where = { at: "wall", series: null };
    if (p === "practice") ledgerToday();
    state.view = p;
  }
  state.hours = null;
  rememberView(state.view);
  render();
  window.scrollTo(0, 0);
}

const frameHost: FrameHost = {
  go: goPart,
  settings: () => openSettings(null),
  home: () => goPart("lotus"),
};

/** 設定, at its list or one of the pages behind it; it opens from the side panel (on a computer, the rail's foot). */
function openSettings(page: SettingsPage | null): void {
  state.view = "settings";
  state.settings = page;
  render();
  window.scrollTo(0, 0);
}

/** The side panel, as the app's: 蓮寶 first, and at its foot 設定; who is signed in said quietly over it. */
function openSidePanel(): void {
  openPanel(
    [{ mark: "Chat", image: "favicon.svg", label: "蓮寶", on: state.view === "lotus", act: () => goPart("lotus") }],
    [{ mark: "Settings", label: "設定", on: state.view === "settings", act: () => openSettings(null) }],
    [state.login, keep.lasting ? "" : "這台電腦不留下任何東西，關掉分頁就沒了。"].filter((q) => q));
}

const settingsHost: SettingsHost = {
  journal: () => state.journal!,
  talk: () => state.talk!,
  write: (changes) => quiet(changes),
  credits: async () => creditsOf(await new Service(LOTUS_SERVICE).call("GET", "/quota", await vault.session())),
  account: () => accountView(way, state.login, signOut),
  login: () => state.login,
  lasting: () => keep.lasting,
  open: (page) => openSettings(page),
  redraw: () => render(),
};

/** The journal's views side by side, where a computer has the room for them. */
function viewTabs(): HTMLElement {
  return h("nav", { class: "views sub viewTabs", "aria-label": "手帳的看法" },
    tab("月", "month"), tab("週", "week"), tab("日", "day"), tab("待辦", "todos"), tab("搜尋", "search"));
}

const VIEW_MARKS: [View, string, string][] = [["month", "月", "ViewMonth"], ["week", "週", "ViewWeek"], ["day", "日", "ViewDay"], ["todos", "待辦", "ClipboardList"], ["search", "搜尋", "Search"]];

/** On a phone, as the app's: one mark at the top right, the view in use, opening the menu of them. */
function viewMenu(): HTMLElement {
  const now = VIEW_MARKS.find(([v]) => v === state.view) ?? VIEW_MARKS[0];
  const b = menuButton(now[2], "看法", () => {
    const rows: MenuRow[] = VIEW_MARKS.slice(0, 3).map(([v, label, m]) => ({ label, mark: m, checked: state.view === v, act: () => chooseView(v) }));
    rows.push("rule", ...VIEW_MARKS.slice(3).map(([v, label, m]) => ({ label, mark: m, checked: state.view === v, act: () => chooseView(v) })));
    return rows;
  });
  b.classList.add("viewMenu");
  return b;
}

function chooseView(view: View): void {
  if (state.view === view && CALENDARS.includes(view)) return backToToday();
  state.view = view;
  state.hours = null;
  rememberView(view);
  render();
  if (view === "search") (document.querySelector('input[data-keep="search"]') as HTMLInputElement | null)?.focus();
}

function titleOf(): HTMLElement {
  const { y, m } = state.month;
  const arrows = (label: string, by: number) => h("button", { class: "icon", "aria-label": label, onclick: () => move(by) }, by < 0 ? "‹" : "›");
  const back = awayFromToday() ? h("button", { class: "pill", onclick: backToToday }, "今天") : null;
  switch (state.view) {
    case "month":
      return h("div", { class: "when" }, arrows("上個月", -1),
        h("div", { class: "title" }, h("small", {}, `${y}　佛曆${buddhistYear(y)}`), h("strong", {}, `${m}月`)), arrows("下個月", 1), back);
    case "week": {
      const w = weekOf(state.selected);
      const a = ymd(w[0]);
      const b = ymd(w[6]);
      return h("div", { class: "when" }, arrows("上一週", -1),
        h("div", { class: "title" }, h("small", {}, `${a.y}　佛曆${buddhistYear(a.y)}`), h("strong", {}, `${a.m}月${a.d}日–${a.m === b.m ? "" : `${b.m}月`}${b.d}日`)), arrows("下一週", 1), back);
    }
    case "day": {
      const t = ymd(state.selected);
      return h("div", { class: "when" }, arrows("前一天", -1),
        h("div", { class: "title" }, h("small", {}, `${t.y}　佛曆${buddhistYear(t.y)}`), h("strong", {}, dayTitle(state.selected))), arrows("後一天", 1), back);
    }
    default:
      return h("div", { class: "when" }, h("div", { class: "title" }, h("strong", {},
        state.view === "search" ? "搜尋" : state.view === "todos" ? (state.showDone ? "已完成" : "待辦") : nameOf(state.view))));
  }
}

/**
 * 聽's place in the account: `listen.memory`, the setting every device shares, read from the rows as they stand and
 * written as the journal's changes are (sealed here, sent soon). A borrowed computer writes it as well, as the place
 * is the account's.
 */
const listenHost: ListenHost = {
  memory: () => readMemory(state.journal?.settings.get(LISTEN_MEMORY)),
  keep: (change: (m: Heard) => Heard) => {
    if (!state.journal) return;
    writes = writes.then(async () => {
      const now = readMemory(new Journal(await vault.open()).settings.get(LISTEN_MEMORY));
      const next = writeMemory(change(now));
      if (next === writeMemory(now)) return;
      await vault.write([settingChange(LISTEN_MEMORY, next)]);
      await reopen();
      soon();
      clearTimeout(sendTimer);
      sendTimer = window.setTimeout(() => void sync(), keep.lasting ? SEND_AFTER_MS : 0);
    }).catch(() => {});
  },
  changed: () => soon(),
  get where() { return state.where; },
  go: (where: Where) => {
    state.where = where;
    state.view = "listen";
    rememberView("listen");
    render();
    window.scrollTo(0, 0);
  },
};

/**
 * 經書's marks are the account's, written as the journal's changes are: a 劃線 or 筆記 is a reading note (with ↶), a
 * bookmark the shared setting `reader.bookmarks`; where an article was left and the day it was opened go quietly.
 */
const readerHost: ReaderHost = {
  library,
  get place() { return state.place; },
  go: (place: Place) => {
    state.place = place;
    render();
  },
  ask: (quote: string, title: string) => {
    handOver(`「${quote.length > 300 ? quote.slice(0, 300) + "……" : quote}」（${title}）\n`);
    state.view = "lotus";
    rememberView("lotus");
    render();
  },
  notes: () => [...(state.journal?.records.values() ?? [])].filter((r) => r.type === "note" && r.refArticle !== null),
  bookmarks: () => readBookmarks(state.journal?.settings.get(BOOKMARKS)),
  toggleBookmark: (b: Bookmark) => void change((j) => {
    const was = j.settings.get(BOOKMARKS);
    const now = readBookmarks(was);
    const next = toggled(now, b);
    const added = next.length > now.length;
    return {
      changes: [settingChange(BOOKMARKS, JSON.stringify(next))],
      said: added ? "放了書籤" : "拿掉了書籤",
      before: [settingChange(BOOKMARKS, typeof was === "string" ? was : null)],
    };
  }),
  addNote: (n: NewNote) => void change(() => {
    const row = newRecord("note", isoOf(today()), Date.now(), {
      body: n.body, refArticle: n.articleId, refParagraph: n.paragraph, refTitle: n.title, refQuote: n.quote, refHash: n.hash,
      data: n.span ? encodeMark(n.span) : null,
    });
    const id = String(row.id);
    return { changes: [{ table: "record", key: id, row }], said: n.body ? "筆記存好了" : "劃好了", before: [], back: takeBack(id) };
  }),
  editNote: (id: string, body: string) => void change((j) => {
    const raw = rawRecord(j, id);
    if (!raw) return null;
    const changes = saved(j, { ...raw, body }, Date.now());
    return { changes, said: "改好了", before: restoring(j, changes) };
  }),
  deleteNote: (id: string) => void change((j) => deleting(j, id, "拿掉了")),
  position: (articleId: string) => state.journal?.positions.get(articleId) ?? null,
  latest: () => [...(state.journal?.positions.values() ?? [])].reduce((a, b) => (!a || b.updatedAt > a.updatedAt ? b : a), null as null | ReturnType<ReaderHost["latest"]>),
  keepPosition: (articleId: string, paragraph: number, hash: string) => {
    const kept = state.journal?.positions.get(articleId);
    if (kept && kept.paragraph === paragraph && kept.contentHash === hash) return;
    void quiet([{ table: "reading_position", key: articleId, row: positionRow(articleId, paragraph, hash, Date.now()) }]);
  },
  opened: (articleId: string) => {
    const day = isoOf(today());
    if (!state.journal || state.journal.readDays.has(`${day}${SEP}${articleId}`)) return;
    const now = Date.now();
    void quiet([{ table: "reading_day", key: `${day}${SEP}${articleId}`, row: readingDayRow(day, articleId, now, now) }]);
  },
};

// 功課 (counter.ts, practice.ts): one writer of counts for the page, writing in turn with every other change here; each
// count kept is shown at once, and the rows are read again and sent a moment after the last of a burst.

let myDevice: string | null = null;
let counter!: Counter;
let countTimer = 0;

const counterHost = {
  device: () => vault.device(),
  sittings: async () => sittingsOf(await vault.open()),
  write: (changes: Change[]) => {
    const w = writes.then(() => vault.write(changes), () => vault.write(changes));
    writes = w.catch(() => {});
    return w;
  },
  now: () => Date.now(),
  newId: () => crypto.randomUUID(),
};

/** 功課's parts: 念佛 always, the 功過格 once put on the page, and 安排 to put it on or away, as on the phone. */
/** 念佛 and the 功過格, while the 功過格 stands on the 功課 page; 安排 is the ＋ in the bar. */
function practiceNav(j: Journal): HTMLElement | null {
  if (!ledgerOn(j.settings)) return null;
  const part = (label: string, m: Module) => {
    const chosen = practiceModule === m;
    return h("button", { class: chosen ? "tab on" : "tab", "aria-pressed": chosen ? "true" : "false", onclick: () => openModule(m) }, label);
  };
  return h("nav", { class: "views sub modules", "aria-label": "功課" }, part("念佛", "counter"), part("功過格", "ledger"));
}

/** 安排: the 功過格 put on the 功課 page or away; what it kept stays, and only the phone deletes it. */
function arrange(): void {
  const j = state.journal;
  if (!j) return;
  const on = ledgerOn(j.settings);
  const dialog = h("dialog", { class: "detail arrange", "aria-label": "安排", onclose: () => dialog.remove() },
    h("h2", {}, "安排"),
    h("ul", { class: "modules" },
      h("li", {}, h("span", { class: "name" }, "念佛"), h("span", { class: "state" }, "一直在")),
      h("li", {}, h("span", { class: "name" }, "功過格"),
        h("button", { class: on ? "pill" : "pill strong", onclick: () => {
          dialog.close();
          void quiet(moduleChanges(j.settings, !on)).then(() => {
            if (!on) openModule("ledger");
            else openModule("counter");
          }, () => say("沒有存好，再試一次"));
        } }, on ? "從功課頁拿走" : "放到功課頁"))),
    on ? h("p", { class: "hint" }, "拿走以後，放下的豆子都還在，再放回來就看得到。") : null,
    h("div", { class: "answers" }, h("span", { class: "grow" }), h("button", { class: "pill", onclick: () => dialog.close() }, "好"))) as HTMLDialogElement;
  document.body.append(dialog);
  dialog.showModal();
}

const ledgerHost: LedgerHost = {
  journal: () => state.journal!,
  write: (changes) => quiet(changes),
  library,
  openArticle: (articleId) => practiceHost.openArticle(articleId),
  dedicate: () => void vowDialog(library, (id) => practiceHost.openArticle(id), null),
  recite: () => openModule("counter"),
};

const practiceHost: PracticeHost = {
  journal: () => state.journal!,
  get counter() { return counter; },
  device: () => myDevice,
  wrote: () => {
    clearTimeout(countTimer);
    countTimer = window.setTimeout(() => void reopen().then(render), 1_500);
    clearTimeout(sendTimer);
    sendTimer = window.setTimeout(() => void sync(), keep.lasting ? SEND_AFTER_MS : 0);
  },
  change: async (changes, said) => {
    await quiet(changes);
    say(said);
  },
  library,
  openArticle: (articleId) => {
    void library.bookIdOf(articleId).then((book) => {
      state.view = "read";
      state.place = { book, article: articleId, at: null };
      rememberView("read");
      render();
    });
  },
};

/** One of the parts of the page; 手帳 opens on the calendar last used, and a second tap on 經書 or 聽 is its start. */
function tab(label: string, view: View): HTMLElement {
  const on = state.view === view;
  return h("button", { class: on ? "tab on" : "tab", "aria-pressed": on ? "true" : "false", onclick: () => chooseView(view) }, label);
}

/** The week [d] stands in, Sunday first, as the month shows it. */
function weekOf(d: Day): Day[] {
  const start = d - (weekday(d) % 7);
  return Array.from({ length: 7 }, (_, i) => start + i);
}

function select(d: Day): void {
  state.selected = d;
  const t = ymd(d);
  state.month = { y: t.y, m: t.m };
}

function move(by: number): void {
  if (state.view === "month") {
    let { y, m } = state.month;
    m += by;
    if (m < 1) { m = 12; y--; }
    if (m > 12) { m = 1; y++; }
    // The day chosen goes along, to the same date where the month has it.
    const t = ymd(state.selected);
    select(dayFrom(y, m, Math.min(t.d, monthLength(y, m))));
  } else {
    select(state.selected + by * (state.view === "week" ? 7 : 1));
    state.hours = null;
  }
  render();
}

function awayFromToday(): boolean {
  const t = ymd(today());
  return state.month.y !== t.y || state.month.m !== t.m || state.selected !== today();
}

function backToToday(): void {
  select(today());
  state.hours = null;
  render();
}

async function signOut(): Promise<void> {
  await sync();
  const left = await vault.waiting();
  const question = left
    ? `還有 ${left} 項改動沒送到服務，登出就沒了。先連上網，等它送出再登出比較好。`
    : "登出這台電腦？這裡留著的手帳會一起清掉；手機和服務上的都不受影響。";
  if (!(await ask(question, left ? "仍然登出" : "登出"))) return;
  player.close();
  leavePractice();
  leaveLedger();
  clearInterval(timer);
  state.journal = null;
  await vault.signOut();
  signInPage(way);
}

function categoryColor(r: Record): string {
  const c = r.category ? state.journal?.categories.get(r.category) : undefined;
  return colorOf(c ? c.color : null);
}

function dayTitle(d: Day): string {
  const t = ymd(d);
  return `${t.m}月${t.d}日　週${WEEKDAYS[weekday(d) - 1]}`;
}

// The month

function monthGrid(j: Journal): HTMLElement {
  const { y, m } = state.month;
  const first = dayFrom(y, m, 1);
  // Weeks start on Sunday, as a Chinese wall calendar and the app on a Chinese phone do.
  const start = first - (weekday(first) % 7);
  const last = dayFrom(y, m, monthLength(y, m));
  const end = last + (6 - (weekday(last) % 7));
  const occ = j.occurrences(start, end);
  const byDay = new Map<Day, Occurrence[]>();
  const now = today();
  for (const o of occ) {
    // What repeats every day shows only in today's cell, as the app does by default.
    if (o.item.repeat === "Daily" && o.day !== now) continue;
    byDay.set(o.day, [...(byDay.get(o.day) ?? []), o]);
  }
  const written = j.writtenDays(start, end);
  const stickers = j.stickersBetween(start, end);
  const head = h("div", { class: "week head" }, ...[7, 1, 2, 3, 4, 5, 6].map((w) => h("div", { class: w === 7 ? "sun" : w === 6 ? "sat" : "" }, WEEKDAYS[w - 1])));
  const weeks: HTMLElement[] = [];
  for (let w = start; w <= end; w += 7) {
    const cells: HTMLElement[] = [];
    for (let d = w; d < w + 7; d++) {
      const inMonth = ymd(d).m === m;
      const label = j.lunarShown ? lunarLabel(d, j.fastDays, j.lunarEveryDay) : null;
      const items = byDay.get(d) ?? [];
      const wd = weekday(d);
      cells.push(h("button", {
        class: ["day", inMonth ? "" : "out", d === now ? "today" : "", d === state.selected ? "chosen" : ""].join(" ").trim(),
        "aria-label": `${ymd(d).m}月${ymd(d).d}日${items.length ? `，${items.length} 項` : ""}`,
        onclick: () => { select(d); render(); },
        ondblclick: () => openEditor(editorHost, d),
      },
        h("div", { class: "num" },
          h("span", { class: wd === 7 ? "n sun" : wd === 6 ? "n sat" : "n" }, String(ymd(d).d)),
          label?.text ? h("span", { class: label.holy ? "lunar holy" : "lunar" }, label.text) : null,
          label?.fast ? h("span", { class: "fast", title: "齋日" }) : null),
        ...items.slice(0, 4).map((o) => chip(o)),
        items.length > 4 ? h("span", { class: "more" }, `+${items.length - 4}`) : null,
        written.has(d) || j.hasLedger(d) ? h("span", { class: "wrote", title: "這天寫了東西" }) : null,
        ...(stickers.get(d) ?? []).map((s) => stickerImg(s.key, `left:${s.x * 100}%;top:${s.y * 100}%`)),
      ));
    }
    weeks.push(h("div", { class: "week" }, ...cells));
  }
  return h("section", { class: "month", "aria-label": `${y}年${m}月` }, head, ...weeks);
}

function stickerImg(key: string, style: string): HTMLElement | null {
  const art = STICKERS.find((s) => s.key === key);
  return art ? h("img", { class: "sticker", src: stickerUrl(art.key), alt: art.label, style, draggable: "false" }) : null;
}

function chip(o: Occurrence): HTMLElement {
  const color = categoryColor(o.item);
  if (o.item.type === "event") {
    return h("span", { class: "chip bar", style: `background:${color};color:${onShade(color)}` }, o.item.title || "（無標題）");
  }
  return h("span", { class: o.done ? "chip ring done" : "chip ring" }, h("i", { style: `border-color:${color}` }), o.item.title || "（無標題）");
}

// The week and the day

function hoursOf(j: Journal, days: Day[]): HTMLElement {
  return timeline(j, days, {
    today: today(),
    selected: state.selected,
    colorOf: (o) => categoryColor(o.item),
    onDay: (d) => { select(d); render(); },
    onItem: (o) => openRecord(o.item, o.day),
    onTick: (o) => void tick(o),
    onHour: (d, minute) => {
      select(d);
      render();
      openEditor(editorHost, d, undefined, { kind: "event", date: d, time: minute, remind: defaultRemind("event", minute) });
    },
  }, state.hours, (top) => { state.hours = top; });
}

// A day

function dayPanel(j: Journal, d: Day): HTMLElement {
  const items = j.occurrences(d, d);
  const written = j.writtenOn(d);
  const line = lunarLine(d, j.fastDays);
  const rows: HTMLElement[] = [...items.map((o) => occurrenceRow(o)), ...written.map((r) => writtenRow(r))];
  // Only that the day holds beans, and only while the 功過格 stands on the 功課 page.
  if (j.hasLedger(d) && ledgerOn(j.settings)) {
    rows.push(h("li", { class: "row ledger" }, h("button", { class: "rowButton", onclick: () => {
      openModule("ledger");
      openLedgerOn(isoDay(d));
    } }, h("span", { class: "mark bean" }), h("span", { class: "what" }, "功過格"))));
  }
  const stickers = j.stickersBetween(d, d).get(d) ?? [];
  return h("aside", { class: "dayPanel", "aria-live": "polite" },
    h("div", { class: "panelHead" },
      h("h2", {}, dayTitle(d)),
      h("button", { class: "icon", "aria-label": "寫日記", title: "寫日記", onclick: () => openDiary(diaryHost, d) }, "✎"),
      h("button", { class: state.tray ? "icon on" : "icon", "aria-label": "貼紙", title: "貼紙", "aria-expanded": state.tray ? "true" : "false", onclick: () => { state.tray = !state.tray; render(); } }, "✿")),
    line ? h("p", { class: "lunarLine" }, line) : null,
    stickers.length ? h("div", { class: "placed" }, ...stickers.map((s) => {
      const art = STICKERS.find((a) => a.key === s.key);
      return art ? h("button", { class: "stickerChip", "aria-label": `${art.label}，拿掉`, title: `拿掉「${art.label}」`, onclick: () => void removeSticker(s.id, art.label) },
        h("img", { src: stickerUrl(art.key), alt: "" })) : null;
    })) : null,
    state.tray ? stickerTray(d) : null,
    rows.length ? h("ul", { class: "rows" }, ...rows) : h("p", { class: "empty" }, "這天沒有記下什麼。"),
    quickAdd(d),
    monthPainting(d),
  );
}

/** The flower of each lunar month, as the painting's caption (the app's MONTH_FLOWERS). */
const MONTH_FLOWERS = ["梅花", "杏花", "桃花", "牡丹", "石榴", "荷花", "蜀葵", "桂花", "菊花", "芙蓉", "山茶", "水仙"];

/**
 * The day's lunar month in one fragment of a wall (the app's MonthPainting, 十二月花: its flower and one everyday scene,
 * lifted off its paper by its mask), quiet at the foot of the day on a computer, where the panel has room; a leap month
 * keeps the painting of the month it follows. Nothing moves and nothing is counted.
 */
function monthPainting(d: Day): HTMLElement | null {
  const l = lunarOf(d);
  if (!l) return null;
  const n = String(l.month).padStart(2, "0");
  const mask = `url(murals/month_${n}_mask.png)`;
  return h("figure", { class: "monthPainting", "aria-hidden": "true" },
    h("img", { src: `murals/month_${n}.jpg`, alt: "", loading: "lazy", decoding: "async", style: `-webkit-mask-image:${mask};mask-image:${mask}` }),
    h("figcaption", {}, `${lunarMonthName(l)} · ${MONTH_FLOWERS[l.month - 1]}`));
}

/**
 * Quick add, as the app's: one line, what it heard said in one grey line under it (kind · day · time · reminder), the
 * return key keeping it and leaving the box for the next, ✎ opening the editor with what was heard. A diary is written
 * on a page, not in a line: its words open the diary page.
 */
function quickAdd(d: Day, undated = false): HTMLElement {
  const input = h("input", { type: "text", class: "add", "data-keep": undated ? "add-undated" : `add-${d}`, placeholder: undated ? "記一件哪天都行的待辦…" : "記一件事…", "aria-label": undated ? "記一件哪天都行的待辦" : `在${dayTitle(d)}記一件事`, maxlength: "2000", enterkeyhint: "done", autocomplete: "off" }) as HTMLInputElement;
  const heard = h("p", { class: "heard", "aria-live": "polite" });
  const guess = (): Guess | null => {
    const text = input.value.trim();
    if (!text) return null;
    const g = parse(text, today());
    if (undated && g.kind !== "diary") return { ...g, kind: "todo", date: null, time: null, endTime: null, endDate: null, remind: null, undated: true };
    return g;
  };
  const presetOf = (g: Guess): Preset => ({
    kind: g.kind === "event" ? "event" : "todo",
    title: g.title,
    date: g.date ?? d,
    time: g.time,
    endTime: g.endTime,
    endDate: g.endDate,
    undated: g.undated,
    remind: g.remind ?? defaultRemind(g.kind, g.time),
    repeat: g.endDate === null && !g.undated ? g.repeat : "None",
  });
  const hear = () => {
    const g = guess();
    if (!g) return heard.replaceChildren();
    const parts: string[] = [g.kind === "diary" ? "日記" : g.kind === "event" ? "日程" : "待辦"];
    if (g.kind === "diary") parts.push(`${ymd(d).m}月${ymd(d).d}日`, "按 Enter 打開日記頁");
    else {
      if (g.undated) parts.push("不定日子");
      else {
        const day = g.date ?? d;
        parts.push(g.endDate !== null ? `${ymd(day).m}/${ymd(day).d}–${ymd(g.endDate).m}/${ymd(g.endDate).d}` : `${ymd(day).m}月${ymd(day).d}日`);
      }
      if (g.repeat !== "None" && !g.undated) parts.push(REPEATS.find(([v]) => v === g.repeat)?.[1] ?? "");
      if (g.time !== null) parts.push(g.endTime !== null ? `${clock(g.time)}–${clock(g.endTime)}` : clock(g.time));
      const remind = g.remind ?? defaultRemind(g.kind, g.time);
      if (remind !== null && g.time !== null) parts.push(remindLabel(remind));
      if (g.remind !== null && g.time === null) parts.push("要提醒，請在編輯裡選個時間");
      if (g.unsure) parts.push("有些時間沒看懂，留在標題裡");
    }
    heard.replaceChildren(...[h("span", {}, parts.join(" · ")),
      g.kind !== "diary" ? h("button", { type: "button", class: "icon small", "aria-label": "打開編輯", title: "打開編輯", onclick: () => {
        input.value = "";
        heard.replaceChildren();
        openEditor(editorHost, d, undefined, presetOf(g));
      } }, "✎") : null].filter((x): x is HTMLElement => x !== null));
  };
  input.addEventListener("input", hear);
  // Drawn again after a sync with the words kept: what they say is heard again.
  queueMicrotask(hear);
  return h("form", { class: "addForm", onsubmit: async (e: Event) => {
    e.preventDefault();
    const g = guess();
    if (!g) return;
    input.value = "";
    heard.replaceChildren();
    if (g.kind === "diary") return openDiary(diaryHost, d, undefined, g.title);
    const p = presetOf(g);
    const id = crypto.randomUUID();
    const now = Date.now();
    const row = recordRow({
      id, type: p.kind!, title: p.title!, date: isoDay(g.undated ? today() : p.date!), undated: g.undated ? 1 : 0,
      time: p.time ?? null, repeat: p.repeat ?? "None", endTime: p.endTime ?? null, endDate: p.endDate !== null && p.endDate !== undefined ? isoDay(p.endDate) : null,
      remindBefore: p.time !== null && p.time !== undefined ? p.remind ?? null : null, aiReadable: 1, createdAt: now, updatedAt: now,
    });
    await change(() => ({ changes: [{ table: "record", key: id, row }], said: "記下了", before: [], back: takeBack(id) }));
  } }, input, heard);
}

function ring(o: Occurrence): HTMLElement {
  const color = categoryColor(o.item);
  return h("button", {
    class: o.done ? "mark ring ticked" : "mark ring",
    style: `border-color:${color}`,
    role: "checkbox",
    "aria-checked": o.done ? "true" : "false",
    "aria-label": o.done ? `${o.item.title}，做完了` : `${o.item.title}，還沒做`,
    onclick: (e: Event) => { e.stopPropagation(); void tick(o); },
  });
}

/** Ticks or unticks a to-do on its day, as the app's `setDoneNow`: a one-off untick clears every mark it has. */
async function tick(o: Occurrence): Promise<void> {
  const r = o.item;
  const day = r.repeat === "None" ? r.date : isoDay(o.day);
  const key = `${r.id}\u001f${day}`;
  // What the row showed is what the user meant to turn over: ticking it twice in a hurry ticks it once.
  const tickIt = !o.done;
  await change((j) => {
    if (!j.records.has(r.id)) return null;
    if (tickIt) {
      if (j.isDone(r.id, day)) return null;
      return { changes: [{ table: "record_done", key, row: doneRow(r.id, day, Date.now()) }], said: "做完了", before: [{ table: "record_done", key, row: null }] };
    }
    const keys = r.repeat === "None" ? j.doneKeysOf(r.id) : [key];
    const before = j.rows.filter((x) => x.table === "record_done" && keys.includes(x.key) && x.row).map((x) => ({ table: x.table, key: x.key, row: x.row as Row }));
    return { changes: before.map((x) => ({ table: x.table, key: x.key, row: null })), said: "還沒做", before };
  });
}

function occurrenceRow(o: Occurrence): HTMLElement {
  const r = o.item;
  const color = categoryColor(r);
  const when = r.endDate ? `${shortDay(r.date)}–${shortDay(r.endDate)}` : r.time !== null ? (r.endTime !== null ? `${clock(r.time)}–${clock(r.endTime)}` : clock(r.time)) : "";
  return h("li", { class: o.done ? "row done" : "row" },
    r.type === "todo" ? ring(o) : null,
    h("button", { class: "open", "aria-label": [when, r.title || "（無標題）", r.repeat !== "None" ? repeatWords(r) : ""].filter(Boolean).join("，"), onclick: () => openRecord(r, o.day) },
      r.type === "event" ? h("span", { class: "mark bar", style: `background:${color}` }) : null,
      h("span", { class: "time" }, when),
      h("span", { class: "what" }, r.title || "（無標題）"),
      r.repeat !== "None" ? h("span", { class: "repeat", title: repeatWords(r) }, "↻") : null));
}

/** Thumbnails already opened, by vault file, so a redraw does not open the same photo again. */
const thumbs = new Map<string, string>();

function writtenRow(r: Record): HTMLElement {
  const kind = r.type === "diary" ? "日記" : r.type === "note" ? "筆記" : "";
  const text = r.title || r.body.split("\n")[0] || (r.refQuote ?? "");
  const photo = photosOf(state.journal!, r.id)[0];
  let thumb: HTMLImageElement | null = null;
  if (photo) {
    thumb = h("img", { class: "thumb", alt: "" }) as HTMLImageElement;
    const known = thumbs.get(photo.file);
    if (known) thumb.src = known;
    else {
      const img = thumb;
      vault.file(photo.file, "image/*").then((b) => {
        const url = URL.createObjectURL(b);
        thumbs.set(photo.file, url);
        img.src = url;
      }, () => img.remove());
    }
  }
  const at = new Date(r.createdAt);
  return h("li", { class: "row written" },
    h("button", { class: "open", "aria-label": `${kind}，${text.slice(0, 40) || "（空白）"}`, onclick: () => openRecord(r, null) },
      h("span", { class: "mark page" }),
      // A diary carries the hour it was written, as in the day's drawer on the phone.
      h("span", { class: "time" }, r.type === "diary" && r.createdAt ? clock(at.getHours() * 60 + at.getMinutes()) : kind),
      h("span", { class: "what" }, text.slice(0, 80) || (photo ? "（照片）" : "（空白）")),
      thumb));
}

function shortDay(iso: string): string {
  const [, m, d] = iso.split("-").map(Number);
  return `${m}/${d}`;
}

function repeatWords(r: Record): string {
  return REPEATS.find(([v]) => v === r.repeat)?.[1] ?? "";
}

// Stickers

function stickerTray(d: Day): HTMLElement {
  return h("div", { class: "tray", role: "group", "aria-label": "貼紙" },
    ...STICKER_PACKS.map((pack) => h("div", { class: "trayPack" },
      h("small", {}, pack.label),
      h("div", { class: "trayGrid" }, ...STICKERS.filter((s) => s.pack === pack.key).map((s) =>
        h("button", { class: "stickerChip", "aria-label": `貼上「${s.label}」`, title: s.label, onclick: () => void placeSticker(d, s.key, s.label) },
          h("img", { src: stickerUrl(s.key), alt: "" })))))));
}

async function placeSticker(d: Day, key: string, label: string): Promise<void> {
  const id = crypto.randomUUID();
  // Stickers already on the day move the new one along, so none lies on another.
  const n = state.journal?.stickersBetween(d, d).get(d)?.length ?? 0;
  const row = stickerRow(id, isoDay(d), key, [0.72, 0.5, 0.28, 0.85][n % 4], [0.7, 0.72, 0.7, 0.45][n % 4], Date.now());
  await change(() => ({ changes: [{ table: "sticker", key: id, row }], said: `已貼上「${label}」`, before: [{ table: "sticker", key: id, row: null }] }));
}

async function removeSticker(id: string, label: string): Promise<void> {
  await change((j) => {
    const c: Change[] = [{ table: "sticker", key: id, row: null }];
    const before = restoring(j, c);
    return before[0].row ? { changes: c, said: `已移除「${label}」`, before } : null;
  });
}

// Categories

/** The user's own colours, as the app's 分類 page: a name and one of the 48, added, changed, or deleted (asked once). */
function categoriesDialog(closed: () => void = () => {}): void {
  const palette = Array.from({ length: 48 }, (_, i) => `c${String(i + 1).padStart(2, "0")}`);
  // A new category takes the first of these not yet used: quiet colours first, never the black or grey that read as none.
  const fresh = ["c34", "c21", "c14", "c46", "c39", "c26", "c04", "c09", "c18", "c30", "c42", "c12", ...palette];
  const list = h("ul", { class: "catList" });
  // Which category's colours stand open, kept as the list is drawn again.
  const shown = new Set<string>();
  const saveCategory = async (id: string, fields: Partial<Row>) => {
    await change((j) => {
      const o = j.rows.find((x) => x.table === "category" && x.key === id);
      if (!o?.row) return null;
      const changes: Change[] = [{ table: "category", key: id, row: { ...(o.row as Row), ...fields } as Row }];
      return { changes, said: "改好了", before: restoring(j, changes) };
    });
    draw();
  };
  const draw = () => {
    const cats = [...state.journal!.categories.values()].sort((a, b) => a.sortOrder - b.sortOrder);
    list.replaceChildren(...cats.map((c) => {
      const name = h("input", { type: "text", maxlength: "12", "aria-label": `「${c.name}」的名稱`, onchange: () => void saveCategory(c.id, { name: name.value.trim().slice(0, 12) || c.name }) }) as HTMLInputElement;
      name.value = c.name;
      const chosen = (k: string) => colorOf(c.color) === colorOf(k);
      const colors = h("div", { class: "swatches", role: "radiogroup", "aria-label": `「${c.name}」的顏色` }, ...palette.map((k, i) =>
        h("button", { class: chosen(k) ? "swatch on" : "swatch", role: "radio", "aria-checked": chosen(k) ? "true" : "false", "aria-label": `顏色 ${i + 1}`, style: `background:${colorOf(k)}`,
          onclick: () => void saveCategory(c.id, { color: k }) })));
      return h("li", {},
        h("div", { class: "catHead" }, h("i", { style: `background:${colorOf(c.color)}` }), name,
          h("button", { class: "pill", onclick: async () => {
            if (!(await ask(`刪除「${c.name}」？這個分類的記錄會改為未分類，記錄本身不刪。`, "刪除"))) return;
            await change((now) => {
              const changes: Change[] = [{ table: "category", key: c.id, row: null }];
              for (const r of now.records.values()) {
                if (r.category !== c.id) continue;
                const raw = rawRecord(now, r.id);
                if (raw) changes.push({ table: "record", key: r.id, row: { ...raw, category: null } });
              }
              return { changes, said: `「${c.name}」刪了`, before: restoring(now, changes) };
            });
            draw();
          } }, "刪除")),
        h("details", { open: shown.has(c.id), ontoggle: (e: Event) => { if ((e.target as HTMLDetailsElement).open) shown.add(c.id); else shown.delete(c.id); } }, h("summary", {}, "顏色"), colors));
    }));
  };
  const newName = h("input", { type: "text", maxlength: "12", placeholder: "新增分類", "aria-label": "新增分類的名稱" }) as HTMLInputElement;
  const dialog = h("dialog", { class: "detail categories", "aria-label": "分類", onclose: () => { dialog.remove(); render(); closed(); } },
    h("button", { class: "icon close", "aria-label": "關閉", onclick: () => dialog.close() }, "✕"),
    h("h2", {}, "分類"),
    h("p", { class: "facts" }, "刪除分類不會刪除記錄"),
    list,
    h("form", { class: "addForm", onsubmit: async (e: Event) => {
      e.preventDefault();
      const name = newName.value.trim().slice(0, 12);
      if (!name) return;
      newName.value = "";
      await change((j) => {
        const cats = [...j.categories.values()];
        const used = new Set(cats.map((c) => colorOf(c.color)));
        const color = fresh.find((k) => !used.has(colorOf(k))) ?? "c34";
        const id = crypto.randomUUID();
        const row = categoryRow(id, name, color, Math.max(-1, ...cats.map((c) => c.sortOrder)) + 1, Date.now());
        return { changes: [{ table: "category", key: id, row }], said: `加了「${name}」`, before: [{ table: "category", key: id, row: null }] };
      });
      draw();
    } }, newName),
  ) as HTMLDialogElement;
  draw();
  document.body.append(dialog);
  dialog.showModal();
}

// 待辦

function todosPage(j: Journal): HTMLElement {
  const now = today();
  const list = state.showDone ? j.doneTodos() : j.undoneTodos(now);
  const rows = list.map((o) => {
    const r = o.item;
    return h("li", { class: o.done ? "row done" : "row" },
      ring(o),
      h("button", { class: "open", "aria-label": `${r.undated ? "不定日子" : shortDay(isoDay(o.day))}，${r.title || "（無標題）"}`, onclick: () => openRecord(r, r.undated ? null : o.day) },
        h("span", { class: "time" }, r.undated ? "" : shortDay(isoDay(o.day))),
        h("span", { class: "what" }, r.title || "（無標題）")));
  });
  return h("section", { class: "todos" },
    h("div", { class: "todoHead" },
      h("button", { class: state.showDone ? "pill on" : "pill", "aria-pressed": state.showDone ? "true" : "false", onclick: () => { state.showDone = !state.showDone; render(); } }, "已完成")),
    rows.length ? h("ul", { class: "rows" }, ...rows) : h("p", { class: "empty" }, state.showDone ? "還沒有做完的。" : "沒有待辦。"),
    state.showDone ? null : quickAdd(now, true),
  );
}

// 搜尋

/** Every record whose title, words or quoted passage hold every word asked for, the latest first. Not the 功過格. */
function searchPage(j: Journal): HTMLElement {
  const box = h("input", { type: "search", class: "add", "data-keep": "search", placeholder: "搜尋手帳…", "aria-label": "搜尋手帳", autocomplete: "off",
    oninput: () => { state.query = box.value; drawResults(); } }) as HTMLInputElement;
  box.value = state.query;
  const results = h("div", { "aria-live": "polite" });
  const drawResults = () => {
    // 繁體 and 簡體 alike, as the app's search.
    const terms = fold(state.query.trim().toLowerCase()).split(/\s+/).filter(Boolean);
    if (!terms.length) return results.replaceChildren();
    const found = [...j.records.values()]
      .filter((r) => !["merit", "fault", "reflection"].includes(r.type))
      .filter((r) => {
        const text = fold(`${r.title}\n${r.body}\n${r.refQuote ?? ""}`.toLowerCase());
        return terms.every((t) => text.includes(t));
      })
      .sort((a, b) => (a.date < b.date ? 1 : a.date > b.date ? -1 : b.createdAt - a.createdAt))
      .slice(0, 200);
    if (!found.length) return results.replaceChildren(h("p", { class: "empty" }, "沒有找到。"));
    results.replaceChildren(h("ul", { class: "rows" }, ...found.map((r) => {
      const text = [r.title, r.body, r.refQuote ?? ""].find((t) => terms.some((x) => fold(t.toLowerCase()).includes(x))) ?? r.title;
      const first = Math.min(...terms.map((t) => { const i = fold(text.toLowerCase()).indexOf(t); return i < 0 ? Infinity : i; }));
      const at = Number.isFinite(first) ? Math.max(0, first - 12) : 0;
      const excerpt = (at > 0 ? "…" : "") + text.slice(at, at + 80);
      return h("li", { class: "row" },
        h("button", { class: "open", onclick: () => { if (!r.undated) select(dayOf(r.date)); openRecord(r, null); } },
          h("span", { class: "time" }, r.undated ? "不定日子" : r.date.replace(/^(\d+)-0?(\d+)-0?(\d+)$/, "$1/$2/$3")),
          h("span", { class: "what" }, ...highlight(excerpt, terms))));
    })));
  };
  drawResults();
  return h("section", { class: "todos search" }, h("form", { class: "addForm", onsubmit: (e: Event) => e.preventDefault() }, box), results);
}

/** [text] with the words sought set in bold. */
function highlight(text: string, terms: string[]): Node[] {
  const out: Node[] = [];
  const low = fold(text.toLowerCase());
  let i = 0;
  while (i < text.length) {
    let hit = -1;
    let len = 0;
    for (const t of terms) {
      const k = low.indexOf(t, i);
      if (k >= 0 && (hit < 0 || k < hit)) { hit = k; len = t.length; }
    }
    if (hit < 0) { out.push(document.createTextNode(text.slice(i))); break; }
    if (hit > i) out.push(document.createTextNode(text.slice(i, hit)));
    out.push(h("b", {}, text.slice(hit, hit + len)));
    i = hit + len;
  }
  return out;
}

// Starting

document.addEventListener("visibilitychange", () => { if (document.visibilityState === "visible") void sync(); });
window.addEventListener("online", () => void sync());
// Changes waiting here go before the page does, when they can.
window.addEventListener("pagehide", () => { if (state.waiting) void sync(); });
window.addEventListener("beforeunload", (e) => {
  // On a computer that keeps nothing, what has not reached the service would be lost with the tab; and an editor open
  // with words in it asks before the page goes.
  if ((keep && !keep.lasting && state.waiting) || document.querySelector("dialog.editor[open]")) e.preventDefault();
  // An answer still being written would stop where it is.
  if (chat?.thread && engine?.isRunning(chat.thread)) e.preventDefault();
});

document.addEventListener("lotus:redraw", () => render());

/**
 * The calendar from the keyboard on a computer, as its arrows and 今天 do: ← and → the month, week or day before and
 * after, T today. Only on the calendar itself: never while typing, in a dialog or a menu, or with a modifier held.
 */
document.addEventListener("keydown", (e) => {
  if (!CALENDARS.includes(state.view) || !state.journal || e.defaultPrevented || e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) return;
  const at = e.target as HTMLElement | null;
  if (at?.closest("input, textarea, select, [contenteditable], dialog, [role=menu]") || document.querySelector("dialog[open]")) return;
  if (e.key === "ArrowLeft" || e.key === "ArrowRight") move(e.key === "ArrowLeft" ? -1 : 1);
  else if ((e.key === "t" || e.key === "T") && awayFromToday()) backToToday();
  else return;
  e.preventDefault();
});

(async () => {
  try {
    if (await Lasting.exists()) {
      await way.start(false);
      if ((await keep.signed()) && (await keep.keys())) return journalPage();
    }
  } catch {
    // A browser that keeps nothing (a private window) simply begins at signing in.
  }
  signInPage(way);
})();
