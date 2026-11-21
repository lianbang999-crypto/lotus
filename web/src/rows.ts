// Rows as the phone holds them (sync/README.md): a row is every column of its table as SQLite keeps it (text,
// integer, real, null; a boolean as 0 or 1, an enum by its name), keyed by its primary key's parts joined by U+001F.
// The phone puts a row it is sent column by column, inserting it when it is new, so a row the web writes must carry
// every column a NOT NULL constraint asks for: these shapes are held to the app's exported schema by
// web/test/rows.test.ts.

export type Row = Record<string, string | number | null>;
export type Change = { table: string; key: string; row: Row | null };

/** The app's database version these rows follow; the vault turns away a pack from an older one. */
export const SCHEMA = 13;

export const SEP = "\u001f";

/** Each synced table's key, in the order of the app's `SyncSchema.TABLES`. */
export const KEYS: { [table: string]: string[] } = {
  record: ["id"],
  record_tag: ["recordId", "tag"],
  record_done: ["recordId", "day"],
  record_skip: ["recordId", "day"],
  category: ["id"],
  sticker: ["id"],
  memory: ["id"],
  chat_thread: ["id"],
  chat_message: ["id"],
  reading_position: ["articleId"],
  reading_day: ["day", "articleId"],
  recitation_session: ["id"],
  recitation_part: ["session", "device"],
};

export function keyOf(table: string, row: Row): string {
  return KEYS[table].map((c) => String(row[c])).join(SEP);
}

/** Every column of `record` at version 13, in the schema's order, with what a new one holds. */
export function recordRow(r: Partial<Row> & { id: string; type: string; date: string; createdAt: number; updatedAt: number }): Row {
  return {
    id: r.id,
    type: r.type,
    title: r.title ?? "",
    body: r.body ?? "",
    date: r.date,
    time: r.time ?? null,
    repeat: r.repeat ?? "None",
    repeatUntil: r.repeatUntil ?? null,
    remindBefore: r.remindBefore ?? null,
    data: r.data ?? null,
    refArticle: r.refArticle ?? null,
    refParagraph: r.refParagraph ?? null,
    refQuote: r.refQuote ?? null,
    refTitle: r.refTitle ?? null,
    refHash: r.refHash ?? null,
    aiReadable: r.aiReadable ?? 1,
    category: r.category ?? null,
    createdAt: r.createdAt,
    updatedAt: r.updatedAt,
    endTime: r.endTime ?? null,
    endDate: r.endDate ?? null,
    undated: r.undated ?? 0,
  };
}

export function doneRow(recordId: string, day: string, doneAt: number): Row {
  return { recordId, day, doneAt };
}

export function skipRow(recordId: string, day: string): Row {
  return { recordId, day };
}

/** Types that start hidden from 蓮寶, as the app's `RecordType.privateByDefault`. */
const PRIVATE = new Set(["diary", "reflection", "merit", "fault"]);

/** A fresh record of [type] on [day], private if its type starts private, as the app's `Agenda.create`. */
export function newRecord(type: string, day: string, now: number, fields: Partial<Row> = {}): Row {
  return recordRow({ id: crypto.randomUUID(), type, date: day, aiReadable: PRIVATE.has(type) ? 0 : 1, createdAt: now, updatedAt: now, ...fields });
}

/** The tables whose rows go with a record: its tags, ticks and skipped days (foreign keys ON DELETE CASCADE). */
export const CHILDREN = ["record_tag", "record_done", "record_skip"];

/**
 * What deleting record [id] deletes, as the phone's cascade would: the record, every row of [CHILDREN] that names it,
 * and the rows of its photos (`file`, `photo/<id>/…`). [all] is every row this device holds, as (table, key).
 */
export function deletionOf(id: string, all: Iterable<{ table: string; key: string }>): Change[] {
  const out: Change[] = [{ table: "record", key: id, row: null }];
  for (const o of all) {
    if (CHILDREN.includes(o.table) && o.key.split(SEP)[0] === id) out.push({ table: o.table, key: o.key, row: null });
    if (o.table === "file" && o.key.startsWith(`photo/${id}/`)) out.push({ table: "file", key: o.key, row: null });
  }
  return out;
}

/** A sticker put on [date] at ([x], [y]), the fractions of its cell, as the app's `Agenda.addSticker`. */
export function stickerRow(id: string, date: string, key: string, x: number, y: number, createdAt: number): Row {
  const clamp = (v: number) => Math.min(1, Math.max(0, v));
  return { id, date, key, x: clamp(x), y: clamp(y), createdAt };
}

/** A category of the user's own, its name at most 12 characters, as the app's `Agenda.addCategory`. */
export function categoryRow(id: string, name: string, color: string, sortOrder: number, createdAt: number): Row {
  return { id, name: name.trim().slice(0, 12), color, sortOrder, createdAt };
}

/** A conversation, as the app's `ChatThread`: 蓮寶's is agent "baolian", its id never changing. */
export function threadRow(id: string, agent: string, title: string, createdAt: number, updatedAt: number, memoryUntil = 0): Row {
  return { id, agent, title, createdAt, updatedAt, memoryUntil };
}

/** One message, every column of `chat_message` at version 13, as the app's `ChatMessage`. */
export function messageRow(m: Partial<Row> & { id: string; threadId: string; fromUser: number; createdAt: number }): Row {
  return {
    id: m.id,
    threadId: m.threadId,
    fromUser: m.fromUser,
    text: m.text ?? "",
    quote: m.quote ?? null,
    citations: m.citations ?? null,
    status: m.status ?? "Done",
    error: m.error ?? null,
    faithful: m.faithful ?? null,
    createdAt: m.createdAt,
    toolCalls: m.toolCalls ?? null,
    toolCallId: m.toolCallId ?? null,
  };
}

/** One thing in 關於我, as the app's `Memory`: at most 200 characters, its spaces made one. */
export function memoryRow(id: string, text: string, source: "user" | "assistant", createdAt: number, updatedAt: number, threadId: string | null = null, kind: string | null = null): Row {
  return { id, text: text.trim().replace(/\s+/g, " ").slice(0, 200), source, createdAt, updatedAt, kind, threadId };
}

/** A setting the account's devices share (`Settings.SHARED`), its value tagged as the app's `SyncEngine.textOf` tags it. */
export function settingChange(name: string, value: string | boolean | number | null): Change {
  if (value === null) return { table: "setting", key: name, row: null };
  const v = typeof value === "string" ? { s: value } : typeof value === "boolean" ? { b: value } : Number.isInteger(value) ? { l: value } : { f: value };
  return { table: "setting", key: name, row: { v } as unknown as Row };
}
