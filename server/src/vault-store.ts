// One account's vault: the latest sealed version of every row its devices have written, in its own Durable Object
// (one per account, apart from Quota, which is one for everyone). The files themselves are in R2; this keeps their
// ids and sizes. Nothing here can be opened without the data key, which only the account's devices hold.

import { DurableObject } from "cloudflare:workers";
import { aheadOf, MAX_PULL_CHARS, MAX_VAULT_CHARS, newer, PACK_KEEP_MS, type Pack, TOMBSTONE_KEEP_MS } from "./vault";

export type Pushed =
  | { ok: true; stale: string[]; schema: number }
  | { ok: false; reason: "update_app" | "clock" | "full"; schema: number };

export type PulledChange = { seq: number; slot: string; hlc: string; deleted: boolean; blob: string };

/**
 * What came after a place. [reset]: deletions the device had not yet seen were let go of, so it should start again
 * from 0 and, once it has everything, drop each row it had sent before that the vault no longer holds.
 */
export type Pulled = { changes: PulledChange[]; next: number; more: boolean; schema: number; reset: boolean };

export type Usage = { schema: number; rows: number; chars: number; files: number; fileBytes: number };

type Row = { seq: number; slot: string; hlc: string; deleted: number; blob: string; pack: string };

export class Vault extends DurableObject<unknown> {
  constructor(ctx: DurableObjectState, env: unknown) {
    super(ctx, env);
    ctx.storage.sql.exec(`
      CREATE TABLE IF NOT EXISTS changes (
        seq INTEGER PRIMARY KEY AUTOINCREMENT, slot TEXT NOT NULL UNIQUE, hlc TEXT NOT NULL, deleted INTEGER NOT NULL,
        blob TEXT NOT NULL, pack TEXT NOT NULL, at INTEGER NOT NULL
      );
      CREATE INDEX IF NOT EXISTS changes_gone ON changes (deleted, at);
      CREATE TABLE IF NOT EXISTS packs (id TEXT PRIMARY KEY, result TEXT NOT NULL, at INTEGER NOT NULL);
      CREATE INDEX IF NOT EXISTS packs_at ON packs (at);
      CREATE TABLE IF NOT EXISTS files (id TEXT PRIMARY KEY, size INTEGER NOT NULL, at INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS meta (name TEXT PRIMARY KEY, n INTEGER NOT NULL);
    `);
  }

  private sql<T extends Record<string, SqlStorageValue>>(query: string, ...args: unknown[]): T[] {
    return this.ctx.storage.sql.exec<T>(query, ...args).toArray();
  }

  private meta(name: string): number {
    return Number(this.sql<{ n: number }>("SELECT n FROM meta WHERE name = ?", name)[0]?.n ?? 0);
  }

  private setMeta(name: string, n: number): void {
    this.sql("INSERT INTO meta (name, n) VALUES (?, ?) ON CONFLICT (name) DO UPDATE SET n = excluded.n", name, n);
  }

  /**
   * Keeps each change that is later than what the vault holds for its slot and passes over the rest (named in
   * [Pushed.stale]: a later version is there, and the device will have it at its next pull). A pack sent again is
   * answered as it was the first time and changes nothing.
   */
  push(pack: Pack, now: number): Pushed {
    const done = this.sql<{ result: string }>("SELECT result FROM packs WHERE id = ?", pack.id)[0];
    if (done) return JSON.parse(done.result) as Pushed;
    const schema = this.meta("schema");
    // A device on an older database would write rows without what a newer one added; it waits for the update.
    if (pack.schema < schema) return { ok: false, reason: "update_app", schema };
    if (aheadOf(pack, now)) return { ok: false, reason: "clock", schema };
    let chars = this.meta("chars");
    if (chars + pack.changes.reduce((n, c) => n + c.blob.length, 0) > MAX_VAULT_CHARS) return { ok: false, reason: "full", schema };

    const stale: string[] = [];
    for (const c of pack.changes) {
      const held = this.sql<{ hlc: string; size: number }>("SELECT hlc, length(blob) AS size FROM changes WHERE slot = ?", c.slot)[0];
      if (held && !newer(c.hlc, held.hlc)) {
        if (held.hlc !== c.hlc) stale.push(c.slot);
        continue;
      }
      if (held) {
        this.sql("DELETE FROM changes WHERE slot = ?", c.slot);
        chars -= held.size;
      }
      this.sql(
        "INSERT INTO changes (slot, hlc, deleted, blob, pack, at) VALUES (?, ?, ?, ?, ?, ?)",
        c.slot, c.hlc, c.deleted ? 1 : 0, c.blob, pack.id, now,
      );
      chars += c.blob.length;
    }
    chars -= this.forget(now);
    this.setMeta("chars", chars);
    const result: Pushed = { ok: true, stale, schema: Math.max(schema, pack.schema) };
    if (pack.schema > schema) this.setMeta("schema", pack.schema);
    this.sql("DELETE FROM packs WHERE at < ?", now - PACK_KEEP_MS);
    this.sql("INSERT INTO packs (id, result, at) VALUES (?, ?, ?)", pack.id, JSON.stringify(result), now);
    return result;
  }

  /** Lets go of deletions older than half a year, noting how far, so a device that missed them starts again. */
  private forget(now: number): number {
    const old = this.sql<{ last: number | null; size: number | null }>(
      "SELECT MAX(seq) AS last, SUM(length(blob)) AS size FROM changes WHERE deleted = 1 AND at < ?", now - TOMBSTONE_KEEP_MS,
    )[0];
    if (!old?.last) return 0;
    this.sql("DELETE FROM changes WHERE deleted = 1 AND at < ?", now - TOMBSTONE_KEEP_MS);
    this.setMeta("forgotten", Math.max(this.meta("forgotten"), old.last));
    return old.size ?? 0;
  }

  /**
   * What came after [after], in order, at most [limit] rows or about [MAX_PULL_CHARS] characters, and always the
   * whole of the last pack it reaches into, so a device applies what one transaction changed together.
   */
  pull(after: number, limit: number): Pulled {
    const schema = this.meta("schema");
    if (after > 0 && after < this.meta("forgotten")) return { changes: [], next: 0, more: true, schema, reset: true };
    const rows = this.sql<Row>(
      "SELECT seq, slot, hlc, deleted, blob, pack FROM changes WHERE seq > ? ORDER BY seq LIMIT ?", after, limit,
    );
    const taken: Row[] = [];
    let chars = 0;
    for (const r of rows) {
      if (taken.length > 0 && chars + r.blob.length > MAX_PULL_CHARS) break;
      taken.push(r);
      chars += r.blob.length;
    }
    const last = taken[taken.length - 1];
    // A pack's rows are written in one go, so what is left of it lies right after; a row replaced since is later.
    if (last) taken.push(...this.sql<Row>("SELECT seq, slot, hlc, deleted, blob, pack FROM changes WHERE seq > ? AND pack = ? ORDER BY seq", last.seq, last.pack));
    const next = taken[taken.length - 1]?.seq ?? after;
    const more = this.sql<{ n: number }>("SELECT COUNT(*) AS n FROM changes WHERE seq > ?", next)[0].n > 0;
    return {
      changes: taken.map((r) => ({ seq: r.seq, slot: r.slot, hlc: r.hlc, deleted: r.deleted === 1, blob: r.blob })),
      next,
      more,
      schema,
      reset: false,
    };
  }

  usage(): Usage {
    const files = this.sql<{ n: number; size: number | null }>("SELECT COUNT(*) AS n, SUM(size) AS size FROM files")[0];
    return {
      schema: this.meta("schema"),
      rows: this.sql<{ n: number }>("SELECT COUNT(*) AS n FROM changes")[0].n,
      chars: this.meta("chars"),
      files: files.n,
      fileBytes: files.size ?? 0,
    };
  }

  /** Whether a file of [size] bytes may be put under [id]: there already, room for it, or not. */
  mayKeepFile(id: string, size: number, limit: number): "ok" | "there" | "full" {
    if (this.sql("SELECT 1 FROM files WHERE id = ?", id).length > 0) return "there";
    const held = Number(this.sql<{ size: number | null }>("SELECT SUM(size) AS size FROM files")[0].size ?? 0);
    return held + size > limit ? "full" : "ok";
  }

  keptFile(id: string, size: number, now: number): void {
    this.sql("INSERT INTO files (id, size, at) VALUES (?, ?, ?) ON CONFLICT (id) DO UPDATE SET size = excluded.size", id, size, now);
  }

  droppedFile(id: string): void {
    this.sql("DELETE FROM files WHERE id = ?", id);
  }

  /**
   * Empties the vault. A device that had pulled from it starts again at its next pull, as from one that let go of
   * deletions: the place it holds is behind where the vault now begins.
   */
  clear(): void {
    // A row replaced always leaves a later one, so the last place ever given is the latest row's or a forgotten deletion's.
    const held = Number(this.sql<{ seq: number | null }>("SELECT MAX(seq) AS seq FROM changes")[0]?.seq ?? 0);
    const last = Math.max(held, this.meta("forgotten"));
    this.sql("DELETE FROM changes");
    this.sql("DELETE FROM packs");
    this.sql("DELETE FROM files");
    this.sql("DELETE FROM meta");
    this.setMeta("forgotten", last + 1);
  }
}
