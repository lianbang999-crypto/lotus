// A Durable Object's `ctx.storage.sql` over node's SQLite, so the objects' production methods run in tests as written.
import { DatabaseSync } from "node:sqlite";

export function sqlStorage() {
  const db = new DatabaseSync(":memory:");
  const sql = {
    exec(query: string, ...args: any[]) {
      // A constructor makes its whole schema in one script, as the Workers runtime allows without bindings.
      if (query.includes("CREATE TABLE")) {
        db.exec(query);
        return { toArray: () => [] };
      }
      const rows = db.prepare(query).all(...args);
      return { toArray: () => rows };
    },
  };
  return { db, sql, ctx: { storage: { sql } } as any };
}
