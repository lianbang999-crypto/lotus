// The editor of a to-do or an event, as the app's ItemEditorScreen: it shows only what is set (an end, a repeat, a
// reminder, a category stand as rows once set, and until then as one strip), a start moved keeps the item's length,
// a new item given an hour is reminded as any new item is, a repeating item changed from a later day changes from
// that day on, and leaving with something unsaved asks 保存 or 不保存. A delete goes at once, with ↶.

import {
  type Plan, REMIND_OPTIONS, defaultRemind, deleting, keptEnd, keptLastDay, rawRecord, restoring, saved, skipping, split, takeBack,
} from "./agenda.ts";
import { type Day, type Repeat, dayOf, isoOf, nextOnOrAfter, ymd } from "./days.ts";
import { type Journal, type Occurrence, type Record, colorOf } from "./journal.ts";
import { recordRow } from "./rows.ts";
import { choose, h, say } from "./ui.ts";

export type Host = {
  journal(): Journal;
  change(plan: (j: Journal) => Plan | null): Promise<void>;
  tick(o: Occurrence): Promise<void>;
  categories(closed: () => void): void;
};

export type Preset = {
  kind?: "todo" | "event";
  title?: string;
  body?: string;
  date?: Day | null;
  time?: number | null;
  endTime?: number | null;
  endDate?: Day | null;
  undated?: boolean;
  remind?: number | null;
  category?: string | null;
  repeat?: Repeat;
};

export const REPEATS: [Repeat, string][] = [
  ["None", "不重複"], ["Daily", "每天"], ["Weekly", "每週"], ["Monthly", "每月"], ["Yearly", "每年"],
  ["LunarMonthly", "每農曆月"], ["LunarTwiceMonthly", "初一十五"], ["LunarYearly", "每農曆年"],
];

export function remindLabel(m: number): string {
  if (m === 0) return "準時";
  if (m < 60) return `提前 ${m} 分鐘`;
  if (m < 1440) return `提前 ${m / 60} 小時`;
  return `提前 ${m / 1440} 天`;
}

function hhmm(m: number | null): string {
  return m === null ? "" : `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;
}

function minutesOf(v: string): number | null {
  const m = v.match(/^(\d{1,2}):(\d{2})/);
  return m ? Number(m[1]) * 60 + Number(m[2]) : null;
}

/** How long from a start to an end, in words: 30 分鐘, 1 小時, 1.5 小時, as `lengthLabel`. */
function lengthOf(minutes: number): string {
  if (minutes < 60) return `${minutes} 分鐘`;
  if (minutes % 60 === 0) return `${minutes / 60} 小時`;
  if (minutes % 30 === 0) return `${minutes / 60} 小時`;
  return `${Math.floor(minutes / 60)} 小時 ${minutes % 60} 分`;
}

/**
 * Opens the editor over the page: [record] to change, or a new item from [preset] (what quick add heard). [opened] is
 * the day it was opened on, which for a repeating item is the day a change takes effect from.
 */
export function openEditor(host: Host, opened: Day, record?: Record, preset: Preset = {}): void {
  const isNew = !record;
  const s = {
    kind: (record ? (record.type === "event" ? "event" : "todo") : preset.kind ?? "todo") as "todo" | "event",
    title: record?.title ?? preset.title ?? "",
    body: record?.body ?? preset.body ?? "",
    date: record ? dayOf(record.date) : preset.date ?? opened,
    undated: record?.undated ?? preset.undated ?? false,
    time: record ? record.time : preset.time ?? null,
    endTime: record ? record.endTime : preset.endTime ?? null,
    endDate: record ? (record.endDate ? dayOf(record.endDate) : null) : preset.endDate ?? null,
    repeat: (record?.repeat ?? preset.repeat ?? "None") as Repeat,
    until: record?.repeatUntil ? dayOf(record.repeatUntil) : null,
    remind: record ? record.remindBefore : preset.remind ?? null,
    category: record ? record.category : preset.category ?? null,
  };
  // What is shown open as a row, though not yet set: the strip's button was pressed.
  const asked = new Set<string>();
  let remindChosen = !isNew || preset.remind !== undefined;
  const snapshot = () => JSON.stringify({ ...s, title: s.title.trim(), body: s.body.trim() });
  const first = snapshot();
  const dirty = () => snapshot() !== first;

  const occurrence: Occurrence | null = record && record.type === "todo"
    ? { item: record, day: record.repeat === "None" ? dayOf(record.date) : opened, done: host.journal().isDone(record.id, record.repeat === "None" ? record.date : isoOf(opened)) }
    : null;

  // Pickers, as the editor's: each keeps what the others imply.
  const pickTime = (m: number | null) => {
    if (isNew && !remindChosen && s.time === null && m !== null && s.remind === null) s.remind = defaultRemind(s.kind, m);
    s.endTime = keptEnd(s.time, s.endTime, m);
    s.time = m;
    if (m === null) s.remind = null;
  };
  const pickEndDate = (last: Day | null) => {
    s.endDate = last !== null && last > s.date ? last : null;
    if (s.endDate !== null) {
      pickTime(null);
      s.repeat = "None";
    }
  };
  const pickDate = (d: Day) => {
    s.endDate = keptLastDay(s.date, s.endDate, d);
    s.date = d;
    s.undated = false;
  };
  const pickNoDay = (none: boolean) => {
    s.undated = none;
    if (none) {
      pickTime(null);
      s.repeat = "None";
      s.endDate = null;
    }
  };

  const titleBox = h("input", {
    type: "text", class: "editTitle", placeholder: "標題", "aria-label": "標題", maxlength: "200", value: s.title,
    oninput: () => { s.title = titleBox.value; saveButton.disabled = s.title.trim() === ""; },
  }) as HTMLInputElement;
  titleBox.value = s.title;
  const bodyBox = h("textarea", { class: "editBody", placeholder: "備註", "aria-label": "備註", rows: "3", maxlength: "20000", oninput: () => { s.body = bodyBox.value; } }) as HTMLTextAreaElement;
  bodyBox.value = s.body;
  const rows = h("div", { class: "editRows" });
  const saveButton = h("button", { class: "pill strong", onclick: () => void save() }, "保存") as HTMLButtonElement;
  saveButton.disabled = s.title.trim() === "";

  const kindButton = (k: "todo" | "event", label: string) =>
    h("button", { class: s.kind === k ? "pill on" : "pill", "aria-pressed": s.kind === k ? "true" : "false", "data-k": `kind-${k}`, onclick: () => {
      s.kind = k;
      if (k === "event") s.undated = false;
      if (isNew && !remindChosen && s.time !== null) s.remind = defaultRemind(k, s.time);
      draw();
    } }, label);

  const dateInput = (value: Day | null, label: string, k: string, set: (d: Day | null) => void, min?: Day) => {
    const el = h("input", { type: "date", "aria-label": label, "data-k": k, min: min !== undefined ? isoOf(min) : undefined, onchange: () => { set(el.value ? dayOf(el.value) : null); draw(); } }) as HTMLInputElement;
    el.value = value !== null ? isoOf(value) : "";
    return el;
  };
  const timeInput = (value: number | null, label: string, k: string, set: (m: number | null) => void) => {
    const el = h("input", { type: "time", step: "300", "aria-label": label, "data-k": k, onchange: () => { set(minutesOf(el.value)); draw(); } }) as HTMLInputElement;
    el.value = hhmm(value);
    return el;
  };
  const clear = (label: string, k: string, run: () => void) => h("button", { class: "icon small", "aria-label": label, "data-k": k, onclick: () => { run(); draw(); } }, "✕");
  const row = (name: string, ...parts: (Node | null)[]) => h("div", { class: "editRow" }, h("span", { class: "editName" }, name), h("div", { class: "editParts" }, ...parts));

  function draw(): void {
    const focused = (document.activeElement as HTMLElement | null)?.dataset?.k;
    const timed = !s.undated && s.endDate === null;
    const out: HTMLElement[] = [];
    out.push(row("日期",
      s.undated ? h("span", { class: "sep" }, "不定日子") : dateInput(s.date, "日期", "date", (d) => { if (d !== null) pickDate(d); }),
      s.kind === "todo" ? h("label", { class: "check" }, h("input", { type: "checkbox", "data-k": "undated", checked: s.undated, onchange: (e: Event) => { pickNoDay((e.target as HTMLInputElement).checked); draw(); } }), "不定日子") : null,
      s.endDate !== null ? h("span", { class: "sep" }, "到") : null,
      s.endDate !== null ? dateInput(s.endDate, "結束日期", "endDate", (d) => pickEndDate(d), s.date + 1) : null,
      s.endDate !== null ? h("span", { class: "hint" }, `${s.endDate - s.date + 1} 天`) : null,
      s.endDate !== null ? clear("清除結束", "endDate-x", () => pickEndDate(null)) : null));
    if (timed) {
      const showEnd = s.kind === "event" && s.time !== null && (s.endTime !== null || asked.has("endTime"));
      out.push(row("時間",
        timeInput(s.time, "時間", "time", (m) => pickTime(m)),
        s.time === null ? h("span", { class: "hint" }, "不定時") : null,
        showEnd ? h("span", { class: "sep" }, "到") : null,
        showEnd ? timeInput(s.endTime, "結束時間", "endTime", (m) => { s.endTime = m !== null && s.time !== null && m > s.time ? m : null; if (s.endTime === null) asked.delete("endTime"); }) : null,
        showEnd && s.endTime !== null && s.time !== null ? h("span", { class: "hint" }, lengthOf(s.endTime - s.time)) : null,
        s.time !== null ? clear(showEnd ? "清除結束" : "清除時間", showEnd ? "endTime-x" : "time-x", () => { if (showEnd) { s.endTime = null; asked.delete("endTime"); } else pickTime(null); }) : null));
    }
    if (timed && (s.repeat !== "None" || asked.has("repeat"))) {
      // A last day set stays through a change of how often, as the app's pickRepeat keeps it; only stopping the repeat takes it away.
      const select = h("select", { "aria-label": "重複", "data-k": "repeat", onchange: () => { s.repeat = select.value as Repeat; if (s.repeat === "None") { s.until = null; asked.delete("repeat"); } draw(); } },
        ...REPEATS.map(([v, label]) => h("option", { value: v, selected: v === s.repeat }, label))) as HTMLSelectElement;
      out.push(row("重複", select,
        s.repeat !== "None" ? h("span", { class: "sep" }, "到") : null,
        s.repeat !== "None" ? dateInput(s.until, "重複到哪天（可不填）", "until", (d) => { s.until = d !== null && d >= s.date ? d : null; }, s.date) : null));
    }
    if (s.time !== null && timed && (s.remind !== null || asked.has("remind"))) {
      const select = h("select", { "aria-label": "提醒", "data-k": "remind", onchange: () => { s.remind = select.value === "" ? null : Number(select.value); remindChosen = true; if (s.remind === null) asked.delete("remind"); draw(); } },
        h("option", { value: "", selected: s.remind === null }, "不提醒"),
        ...REMIND_OPTIONS.map((m) => h("option", { value: String(m), selected: m === s.remind }, remindLabel(m)))) as HTMLSelectElement;
      out.push(row("提醒", select, h("span", { class: "hint" }, "由手機上的蓮寶提醒")));
    }
    if (s.category !== null || asked.has("category")) out.push(row("分類", categoryChips()));
    // The strip: what can be set and is not yet.
    const strip: HTMLElement[] = [];
    const add = (label: string, k: string, run: () => void) => strip.push(h("button", { class: "pill faint", "data-k": k, onclick: () => { run(); draw(); } }, label));
    if (s.kind === "event" && timed && s.time !== null && s.endTime === null && !asked.has("endTime")) add("＋結束時間", "add-endTime", () => asked.add("endTime"));
    if (s.kind === "event" && s.time === null && s.repeat === "None" && s.endDate === null && !s.undated) add("＋結束日期", "add-endDate", () => pickEndDate(s.date + 1));
    if (timed && s.repeat === "None" && !asked.has("repeat")) add("重複", "add-repeat", () => asked.add("repeat"));
    if (timed && s.time !== null && s.remind === null && !asked.has("remind")) add("提醒", "add-remind", () => asked.add("remind"));
    if (s.category === null && !asked.has("category")) add("分類", "add-category", () => asked.add("category"));
    if (strip.length) out.push(h("div", { class: "strip" }, ...strip));
    rows.replaceChildren(...out);
    head.replaceChildren(...headParts());
    if (focused) (dialog.querySelector(`[data-k="${focused}"]`) as HTMLElement | null)?.focus();
  }

  function categoryChips(): HTMLElement {
    const cats = [...host.journal().categories.values()].sort((a, b) => a.sortOrder - b.sortOrder);
    const chip = (id: string | null, name: string, color: string | null) => h("button", {
      class: s.category === id ? "cat on" : "cat", "aria-pressed": s.category === id ? "true" : "false", "data-k": `cat-${id ?? "none"}`,
      onclick: () => { s.category = id; if (id === null) asked.delete("category"); draw(); },
    }, color ? h("i", { style: `background:${color}` }) : null, name);
    return h("div", { class: "cats" },
      chip(null, "未分類", null),
      ...cats.map((c) => chip(c.id, c.name, colorOf(c.color))),
      h("button", { class: "link", onclick: () => host.categories(draw) }, "管理分類…"));
  }

  function headParts(): Node[] {
    return [
      h("button", { class: "icon close-left", "aria-label": "關閉", onclick: () => void leave() }, "✕"),
      h("div", { class: "kinds" }, kindButton("todo", "待辦"), kindButton("event", "日程")),
      saveButton,
    ];
  }

  /** As `fromDay`: a repeating item opened on a later day and changed is split there. */
  function splitting(base: Record): boolean {
    if (base.repeat === "None" || opened <= dayOf(base.date)) return false;
    const moved = s.date !== dayOf(base.date);
    if (moved && s.date < opened) return false;
    return dirty();
  }

  async function save(): Promise<void> {
    if (s.title.trim() === "") {
      say("還沒有標題，保存不了");
      titleBox.focus();
      return;
    }
    const none = s.undated && s.kind === "todo";
    const now = Date.now();
    const id = record?.id ?? crypto.randomUUID();
    const repeat: Repeat = none ? "None" : s.repeat;
    const fields = {
      type: s.kind,
      title: s.title.trim(),
      body: s.body.trim(),
      date: isoOf(s.date),
      undated: none ? 1 : 0,
      time: none ? null : s.time,
      endTime: s.kind === "event" && s.time !== null && s.endTime !== null && s.endTime > s.time ? s.endTime : null,
      endDate: s.kind === "event" && s.time === null && repeat === "None" && s.endDate !== null && s.endDate > s.date ? isoOf(s.endDate) : null,
      repeat,
      repeatUntil: repeat !== "None" && s.until !== null && s.until >= s.date ? isoOf(s.until) : null,
      remindBefore: s.time !== null && !none ? s.remind : null,
      category: s.category,
    };
    const wasSplit = record ? splitting(record) : false;
    close();
    await host.change((j) => {
      if (!record) {
        const row = recordRow({ id, createdAt: now, updatedAt: now, aiReadable: 1, ...fields });
        return { changes: [{ table: "record", key: id, row }], said: "記下了", before: [], back: takeBack(id) };
      }
      const base = rawRecord(j, record.id);
      if (!base) return null;
      const row = recordRow({ ...(base as any), ...fields });
      if (wasSplit) {
        const moved = s.date !== dayOf(record.date);
        const start = moved ? s.date : nextOnOrAfter({ start: dayOf(record.date), repeat: record.repeat, until: record.repeatUntil ? dayOf(record.repeatUntil) : null }, opened) ?? opened;
        const changes = split(j, base, { ...row, date: isoOf(start) }, opened, now);
        const { m, d } = ymd(opened);
        return { changes, said: `「${fields.title}」${m}月${d}日起已改`, before: restoring(j, changes) };
      }
      const changes = saved(j, row, now);
      return { changes, said: "改好了", before: restoring(j, changes) };
    });
  }

  async function leave(): Promise<void> {
    if (!dirty()) return close();
    const answer = await choose("要保存嗎？", "保存", "不保存");
    if (answer === "yes") await save();
    else if (answer === "no") close();
  }

  const close = () => { if (dialog.open) dialog.close(); };
  const head = h("div", { class: "editHead" });
  const repeating = record && record.repeat !== "None";
  const foot = record ? h("div", { class: "answers editFoot" },
    occurrence ? h("label", { class: "check" }, h("input", { type: "checkbox", checked: occurrence.done, onchange: (e: Event) => {
      const box = e.target as HTMLInputElement;
      void host.tick({ ...occurrence, done: !box.checked });
      occurrence.done = box.checked;
    } }), "做完了") : null,
    h("span", { class: "grow" }),
    repeating && opened >= dayOf(record.date) ? h("button", { class: "pill", onclick: () => { close(); void host.change((j) => skipping(j, record.id, opened)); } }, `只刪${ymd(opened).m}月${ymd(opened).d}日這一次`) : null,
    h("button", { class: "pill", onclick: () => { close(); void host.change((j) => deleting(j, record.id)); } }, repeating ? "全部刪除" : "刪除"),
  ) : null;
  const dialog = h("dialog", { class: "detail editor", "aria-label": isNew ? "新增安排" : "編輯安排",
    oncancel: (e: Event) => { e.preventDefault(); void leave(); },
    onclose: () => dialog.remove() },
  head, titleBox, rows, bodyBox, foot) as HTMLDialogElement;
  draw();
  document.body.append(dialog);
  dialog.showModal();
  if (isNew) titleBox.focus();
}
