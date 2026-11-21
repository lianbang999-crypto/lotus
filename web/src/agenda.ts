// What a change to the journal writes, worked out from the rows as they stand, as the app's feature/journal/Agenda.kt
// writes it: a save keeps a one-off to-do's tick with it when its day moves, a repeating item changed from a later
// day is split there with what was ticked and skipped from that day on going with the change, and every action's way
// back is the rows it overwrote. Pure, so web/test/agenda.test.ts holds it to the app's rules.

import { type Day, isoOf } from "./days.ts";
import type { Journal } from "./journal.ts";
import { type Change, type Row, SEP, deletionOf, doneRow, recordRow } from "./rows.ts";

/** An event with an hour is reminded this long before, as the app's `RecordTools.EVENT_REMIND_MINUTES`. */
export const EVENT_REMIND_MINUTES = 30;

/** Reminder choices, in minutes before, as the editor's `REMIND_OPTIONS`. */
export const REMIND_OPTIONS = [0, 5, 15, 30, 60, 1440];

/** An event with no end lasts this long in the hours, as the app's `BLOCK_MINUTES`. */
export const BLOCK_MINUTES = 60;

/** The reminder a new item gets when nothing was said of one, as the app's `defaultRemind`. */
export function defaultRemind(kind: string, time: number | null): number | null {
  if (time === null) return null;
  return kind === "event" ? EVENT_REMIND_MINUTES : kind === "todo" ? 0 : null;
}

/** A start moved keeps the item's length while that still ends the same day, as `keptEnd`. */
export function keptEnd(oldStart: number | null, oldEnd: number | null, newStart: number | null): number | null {
  if (oldStart === null || oldEnd === null || newStart === null) return null;
  const end = newStart + (oldEnd - oldStart);
  return oldEnd > oldStart && end < 24 * 60 ? end : null;
}

/** A stretch's last day when its first moves: as many days as before, as `keptLastDay`. */
export function keptLastDay(oldFirst: Day, oldLast: Day | null, newFirst: Day): Day | null {
  return oldLast !== null && oldLast > oldFirst ? newFirst + (oldLast - oldFirst) : null;
}

/** The rows [changes] would overwrite, as they stand: written back, they undo it. */
export function restoring(j: Journal, changes: Change[]): Change[] {
  const now = new Map(j.rows.map((o) => [`${o.table}|${o.key}`, o.row]));
  return changes.map((c) => ({ table: c.table, key: c.key, row: (now.get(`${c.table}|${c.key}`) as Row | null | undefined) ?? null }));
}

/** The row record [id] holds now, every column as it is, so a save never drops what the web does not show. */
export function rawRecord(j: Journal, id: string): Row | null {
  const o = j.rows.find((x) => x.table === "record" && x.key === id);
  return o?.row ? (o.row as Row) : null;
}

/**
 * Writes [row] (stamped [now]). A one-off to-do that is done stays done whatever day it is moved to: its tick goes
 * with it to its day, the earliest time it was ticked kept, as `Agenda.keepDone`.
 */
export function saved(j: Journal, row: Row, now: number): Change[] {
  const id = String(row.id);
  const stamped = recordRow({ ...(row as any), updatedAt: now });
  const out: Change[] = [{ table: "record", key: id, row: stamped }];
  const before = rawRecord(j, id);
  if (before && before.repeat === "None" && stamped.repeat === "None") {
    const done = doneRows(j, id);
    if (done.length && !done.every((d) => d.row.day === stamped.date)) {
      for (const d of done) out.push({ table: "record_done", key: d.key, row: null });
      const at = Math.min(...done.map((d) => Number(d.row.doneAt)));
      out.push({ table: "record_done", key: `${id}${SEP}${stamped.date}`, row: doneRow(id, String(stamped.date), at) });
    }
  }
  return out;
}

function doneRows(j: Journal, id: string): { key: string; row: Row }[] {
  return j.rows.filter((o) => o.table === "record_done" && o.row && o.key.split(SEP)[0] === id).map((o) => ({ key: o.key, row: o.row as Row }));
}

function childRows(j: Journal, table: string, id: string): { key: string; row: Row }[] {
  return j.rows.filter((o) => o.table === table && o.row && o.key.split(SEP)[0] === id).map((o) => ({ key: o.key, row: o.row as Row }));
}

/**
 * A repeating item changed from [from], the day it was opened on, as `Agenda.split`: the old one ends the day before
 * [from] (not before the new one's own day, so one moved on to a later day does not stay on the days it left), the
 * new one carries the change under an id of its own, with the old one's tags, and the ticks and skipped days from
 * [from] on go with it. [fresh] is the change as the editor made it, on the day it now starts.
 */
export function split(j: Journal, old: Row, fresh: Row, from: Day, now: number): Change[] {
  const oldId = String(old.id);
  const cut = recordRow({ ...(old as any), repeatUntil: isoOf(from - 1), updatedAt: now });
  const started = recordRow({ ...(fresh as any), id: crypto.randomUUID(), createdAt: now, updatedAt: now });
  const freshId = String(started.id);
  const out: Change[] = [
    { table: "record", key: oldId, row: cut },
    { table: "record", key: freshId, row: started },
  ];
  for (const t of childRows(j, "record_tag", oldId)) {
    out.push({ table: "record_tag", key: `${freshId}${SEP}${t.row.tag}`, row: { recordId: freshId, tag: t.row.tag } });
  }
  const fromIso = isoOf(from);
  for (const table of ["record_done", "record_skip"]) {
    for (const r of childRows(j, table, oldId)) {
      if (String(r.row.day) < fromIso) continue;
      out.push({ table, key: r.key, row: null });
      out.push({ table, key: `${freshId}${SEP}${r.row.day}`, row: { ...r.row, recordId: freshId } });
    }
  }
  return out;
}

/** What one action writes: its changes, what to say, what ↶ writes back, and vault files whose last row it deletes. */
export type Plan = { changes: Change[]; said: string; before: Change[]; files?: string[]; back?: (j: Journal) => Plan | null };

/** ↶ on something just added: it goes with whatever was put with it since (a tick, a photo). */
export function takeBack(id: string): (j: Journal) => Plan | null {
  return (j) => (j.records.has(id) ? { changes: deletionOf(id, j.rows), said: "復原了", before: [] } : null);
}

/** Record [id] deleted with all that goes with it, at once; ↶ puts every row back as it was. */
export function deleting(j: Journal, id: string, said = "刪了"): Plan | null {
  if (!j.records.has(id)) return null;
  const changes = deletionOf(id, j.rows);
  const before = restoring(j, changes);
  const files = before.filter((x) => x.table === "file" && typeof x.row?.id === "string").map((x) => String(x.row!.id));
  return { changes, said, before, files };
}

/** One day of a repeating item taken away (只刪這一次), as `DeleteScope.Only`. */
export function skipping(j: Journal, id: string, day: Day): Plan | null {
  if (!j.records.has(id)) return null;
  const iso = isoOf(day);
  const key = `${id}${SEP}${iso}`;
  return { changes: [{ table: "record_skip", key, row: { recordId: id, day: iso } }], said: "這一次刪了", before: [{ table: "record_skip", key, row: null }] };
}
