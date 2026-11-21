// A diary page (or a note), as the app's DiaryEditorScreen: a title if one likes, the words, and photos as Lifebear's
// pages hold them (up to 20, three to a row under the words, a tap opens them on black, the bin takes one off). A page
// keeps the day it was opened on. Photos are byte for byte what was chosen, never made smaller; they are sealed into
// the vault when the page is saved, before its rows, so a row seen on a phone always has its file. Nothing of a page
// being written is kept on this computer: unsaved words are asked about before the page goes.

import { type Plan, deleting, rawRecord, restoring, takeBack } from "./agenda.ts";
import { type Day, dayOf, isoOf, ymd } from "./days.ts";
import type { Journal, Record } from "./journal.ts";
import { type Change, recordRow } from "./rows.ts";
import { choose, h, say, words } from "./ui.ts";
import type { Vault } from "./vault.ts";

export const MAX_PHOTOS = 20;
export const MAX_BODY = 20_000;
/** A picture larger than this is no photo of a page, as the app's `DiaryPhotos.MAX_BYTES`. */
const MAX_PHOTO_BYTES = 64 << 20;

const ENDINGS: { [type: string]: string } = {
  "image/jpeg": "jpg", "image/jpg": "jpg", "image/png": "png", "image/webp": "webp", "image/heic": "heic", "image/heif": "heif", "image/gif": "gif",
};
const TYPES: { [ending: string]: string } = { jpg: "image/jpeg", png: "image/png", webp: "image/webp", heic: "image/heic", heif: "image/heif", gif: "image/gif" };
/** A kept photo's name, as the app's `DiaryPhotos.NAME`: when, a few letters, and its kind. */
export const PHOTO_NAME = /^[0-9]{13}-[0-9a-f]{8}\.(?:jpg|png|webp|heic|heif|gif)$/;

export type DiaryHost = {
  journal(): Journal;
  vault(): Vault;
  change(plan: (j: Journal) => Plan | null): Promise<void>;
};

/** A page's photos as its rows name them, in the order added (a name begins with when). */
export function photosOf(j: Journal, id: string): { name: string; key: string; file: string; size: number }[] {
  const prefix = `photo/${id}/`;
  return j.rows
    .filter((o) => o.table === "file" && o.row && o.key.startsWith(prefix) && typeof o.row.id === "string")
    .map((o) => ({ name: o.key.slice(prefix.length), key: o.key, file: String(o.row!.id), size: Number(o.row!.size ?? 0) }))
    .filter((p) => PHOTO_NAME.test(p.name))
    .sort((a, b) => (a.name < b.name ? -1 : 1));
}

function photoName(at: number, type: string): string | null {
  const ending = ENDINGS[type.toLowerCase()];
  if (!ending) return null;
  const letters = [...crypto.getRandomValues(new Uint8Array(4))].map((b) => b.toString(16).padStart(2, "0")).join("");
  return `${String(at).padStart(13, "0")}-${letters}.${ending}`;
}

const typeOf = (name: string) => TYPES[name.split(".").pop() ?? ""] ?? "application/octet-stream";

type Shown = { name: string; file?: string; blob?: Blob; url?: string };

/** Opens a page: [record] to change, or a new one of [type] on [day] with [text] already written (from quick add). */
export function openDiary(host: DiaryHost, day: Day, record?: Record, text = "", type: "diary" | "note" = "diary"): void {
  const kind = record?.type === "note" ? "note" : record ? "diary" : type;
  const date = record ? dayOf(record.date) : day;
  const kept = record ? photosOf(host.journal(), record.id) : [];
  const photos: Shown[] = kept.map((p) => ({ name: p.name, file: p.file }));
  const firstNames = kept.map((p) => p.name).join("|");
  const urls: string[] = [];

  const heading = h("input", { type: "text", class: "editTitle", placeholder: "標題（可不填）", "aria-label": "標題（可不填）", maxlength: "200" }) as HTMLInputElement;
  heading.value = record?.title ?? "";
  const body = h("textarea", { class: "diaryBody", placeholder: kind === "note" ? "想記下的…" : "今天的見聞、心得、想記下的事…", "aria-label": "內容", maxlength: String(MAX_BODY) }) as HTMLTextAreaElement;
  body.value = record?.body ?? text;
  const first = JSON.stringify([heading.value.trim(), body.value.trim()]);
  const dirty = () => JSON.stringify([heading.value.trim(), body.value.trim()]) !== first || photos.map((p) => p.name).join("|") !== firstNames;

  const grid = h("div", { class: "photos" });
  const picker = h("input", { type: "file", accept: "image/jpeg,image/png,image/webp,image/heic,image/heif,image/gif", multiple: true, class: "hidden", "aria-hidden": "true", tabindex: "-1",
    onchange: () => void addPhotos([...(picker.files ?? [])]) }) as HTMLInputElement;

  async function addPhotos(files: File[]): Promise<void> {
    picker.value = "";
    let unreadable = false;
    let full = false;
    for (const f of files) {
      if (photos.length >= MAX_PHOTOS) { full = true; break; }
      const name = photoName(Date.now() + photos.length, f.type);
      if (!name || f.size <= 0 || f.size > MAX_PHOTO_BYTES) { unreadable = true; continue; }
      photos.push({ name, blob: f });
    }
    if (full) say("一頁最多放 20 張照片");
    else if (unreadable) say("有照片讀不了，沒有放上");
    drawPhotos();
  }

  function urlOf(p: Shown, img: HTMLImageElement): void {
    if (p.url) { img.src = p.url; return; }
    const set = (b: Blob) => { p.url = URL.createObjectURL(b); urls.push(p.url); img.src = p.url; };
    if (p.blob) return set(p.blob);
    img.alt = "照片還在路上…";
    host.vault().file(p.file!, typeOf(p.name)).then(set, () => { img.alt = "這張照片打不開"; img.classList.add("broken"); });
  }

  function drawPhotos(): void {
    grid.replaceChildren(...photos.map((p, i) => {
      const img = h("img", { alt: `照片 ${i + 1}`, loading: "lazy" }) as HTMLImageElement;
      urlOf(p, img);
      return h("div", { class: "photo" },
        h("button", { class: "open", "aria-label": `照片 ${i + 1}，打開`, onclick: () => viewer(i) }, img),
        h("button", { class: "icon small bin", "aria-label": `照片 ${i + 1}，從這頁拿掉`, onclick: () => { photos.splice(i, 1); drawPhotos(); } }, "✕"));
    }));
  }

  /** The photos on black, one at a time; the arrows or ← → for the next. */
  function viewer(at: number): void {
    let i = at;
    const img = h("img", { alt: "" }) as HTMLImageElement;
    const show = () => { img.alt = `照片 ${i + 1}／${photos.length}`; urlOf(photos[i], img); };
    const turn = (by: number) => { i = (i + by + photos.length) % photos.length; show(); };
    const v = h("dialog", { class: "viewer", onclose: () => v.remove(), onkeydown: (e: Event) => {
      const k = (e as KeyboardEvent).key;
      if (k === "ArrowRight") turn(1);
      if (k === "ArrowLeft") turn(-1);
    } },
    img,
    photos.length > 1 ? h("button", { class: "icon prev", "aria-label": "上一張", onclick: () => turn(-1) }, "‹") : null,
    photos.length > 1 ? h("button", { class: "icon next", "aria-label": "下一張", onclick: () => turn(1) }, "›") : null,
    h("button", { class: "icon close", "aria-label": "關閉", onclick: () => v.close() }, "✕")) as HTMLDialogElement;
    show();
    document.body.append(v);
    v.showModal();
  }

  const saveButton = h("button", { class: "pill strong", onclick: () => void save() }, "保存") as HTMLButtonElement;
  const said = h("p", { class: "said", role: "status" });

  async function save(): Promise<void> {
    const title = heading.value.trim();
    const words0 = body.value.trim();
    if (!title && !words0 && photos.length === 0) {
      if (!record) return close();
      say("這一頁是空的；要刪掉，請按「刪除」。");
      return;
    }
    saveButton.disabled = true;
    saveButton.textContent = "請稍候…";
    said.textContent = "";
    // The new photos go into the vault first, each by what it holds.
    const sent: { name: string; id: string; size: number }[] = [];
    try {
      for (const p of photos) {
        if (p.file) continue;
        const bytes = new Uint8Array(await p.blob!.arrayBuffer());
        sent.push({ name: p.name, ...(await host.vault().putFile(bytes)) });
      }
    } catch (err) {
      saveButton.disabled = false;
      saveButton.textContent = "保存";
      said.textContent = `照片沒有送上去，這一頁還沒存：${words(err)}`;
      return;
    }
    const id = record?.id ?? crypto.randomUUID();
    const now = Date.now();
    const names = new Set(photos.map((p) => p.name));
    close();
    await host.change((j) => {
      const base = record ? rawRecord(j, record.id) : null;
      if (record && !base) return null;
      const row = base
        ? recordRow({ ...(base as any), title, body: words0, updatedAt: now })
        : recordRow({ id, type: kind, title, body: words0, date: isoOf(date), aiReadable: 0, createdAt: now, updatedAt: now });
      const changes: Change[] = [{ table: "record", key: id, row }];
      for (const p of sent) changes.push({ table: "file", key: `photo/${id}/${p.name}`, row: { id: p.id, size: p.size } });
      // Only the photos taken off here go: one that came from a phone while this page was open stays.
      const gone = kept.filter((p) => !names.has(p.name));
      for (const p of gone) changes.push({ table: "file", key: p.key, row: null });
      const before = restoring(j, changes);
      const files = gone.map((p) => p.file);
      return base
        ? { changes, said: "存好了", before, files }
        : { changes, said: "存好了", before: [], back: takeBack(id) };
    });
  }

  async function leave(): Promise<void> {
    if (!dirty()) return close();
    const answer = await choose("要保存嗎？", "保存", "不保存");
    if (answer === "yes") await save();
    else if (answer === "no") close();
  }

  const close = () => { if (dialog.open) dialog.close(); };
  const { m, d } = ymd(date);
  const dialog = h("dialog", { class: "detail editor diary", "aria-label": `${kind === "note" ? "筆記" : "日記"} · ${m}月${d}日`,
    oncancel: (e: Event) => { e.preventDefault(); void leave(); },
    onclose: () => { dialog.remove(); for (const u of urls) URL.revokeObjectURL(u); } },
  h("div", { class: "editHead" },
    h("button", { class: "icon close-left", "aria-label": "關閉", onclick: () => void leave() }, "✕"),
    h("div", { class: "kinds" }, h("strong", {}, `${kind === "note" ? "筆記" : "日記"} · ${m}月${d}日`)),
    h("button", { class: "pill", onclick: () => picker.click() }, "加照片"),
    saveButton),
  record?.refQuote ? h("blockquote", {}, record.refQuote, record.refTitle ? h("cite", {}, record.refTitle) : null) : null,
  heading, body, grid, picker, said,
  record ? h("div", { class: "answers editFoot" },
    h("span", { class: "grow" }),
    h("button", { class: "pill", onclick: () => { close(); void host.change((j) => deleting(j, record.id)); } }, "刪除")) : null,
  ) as HTMLDialogElement;
  drawPhotos();
  document.body.append(dialog);
  dialog.showModal();
  body.focus();
  body.setSelectionRange(body.value.length, body.value.length);
}
