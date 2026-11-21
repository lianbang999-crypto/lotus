// What this browser keeps between visits, in IndexedDB: the install token and the account's session, the vault's
// keys as CryptoKeys that cannot be exported (so no script, ours included, can read their bytes out), the rows as the
// vault sent them, and the changes made here and not yet sent, both still sealed. Nothing opened is ever written:
// the words are opened in memory at each visit. On a computer the user said is not theirs, nothing is kept at all
// (`Memory`), and closing the tab ends it.

export type Keys = { row: CryptoKey; slot: CryptoKey; file: CryptoKey; fileId: CryptoKey; keyId: string };

/** One slot of the vault as last pulled: its sealed blob, its clock, and the service's order. */
export type SealedRow = { slot: string; blob: string; hlc: string; seq: number; deleted: boolean };

/**
 * A change made here and not yet sent, sealed as it will go: [at] is when it was made (its stamp is given as it is
 * sent, from that moment), [deleted] whether it is a deletion. One to a slot; a later change replaces it.
 */
export type Pending = { slot: string; blob: string; at: number; deleted: boolean };

export type Signed = { login: string; install: string; account: string };

export interface Keep {
  readonly lasting: boolean;
  signed(): Promise<Signed | null>;
  setSigned(s: Signed | null): Promise<void>;
  /** The install token survives signing out, as a phone's does. */
  install(): Promise<string | null>;
  setInstall(token: string): Promise<void>;
  keys(): Promise<Keys | null>;
  setKeys(k: Keys | null): Promise<void>;
  /** This browser's id in its clocks, made once, and the latest clock it has written or seen. */
  device(): Promise<string | null>;
  setDevice(d: string): Promise<void>;
  clock(): Promise<string | null>;
  setClock(c: string): Promise<void>;
  rows(): Promise<SealedRow[]>;
  cursor(): Promise<number>;
  /** Puts a page of pulled rows and the cursor after it, and drops the changes waiting here that they overrule. */
  putRows(rows: SealedRow[], cursor: number, overruled: string[]): Promise<void>;
  pending(): Promise<Pending[]>;
  /** Puts changes made here, all together or none: what is said to be kept is kept. */
  putPending(p: Pending[]): Promise<void>;
  /** Drops changes once sent, each only while it is the one that was sent (a later change made meanwhile stays). */
  sent(p: Pending[]): Promise<void>;
  /** The rows and the cursor only, to pull everything again; changes waiting here stay. */
  dropRows(): Promise<void>;
  /** Everything of the account: on signing out, or when the vault was begun again elsewhere. */
  forget(): Promise<void>;
}

/** Nothing written anywhere: a borrowed computer. */
export class Memory implements Keep {
  readonly lasting = false;
  private s: Signed | null = null;
  private i: string | null = null;
  private k: Keys | null = null;
  private d: string | null = null;
  private c: string | null = null;
  private r = new Map<string, SealedRow>();
  private p = new Map<string, Pending>();
  private after = 0;
  async signed() { return this.s; }
  async setSigned(s: Signed | null) { this.s = s; }
  async install() { return this.i; }
  async setInstall(t: string) { this.i = t; }
  async keys() { return this.k; }
  async setKeys(k: Keys | null) { this.k = k; }
  async device() { return this.d; }
  async setDevice(d: string) { this.d = d; }
  async clock() { return this.c; }
  async setClock(c: string) { this.c = c; }
  async rows() { return [...this.r.values()]; }
  async cursor() { return this.after; }
  async putRows(rows: SealedRow[], cursor: number, overruled: string[]) {
    for (const x of rows) this.r.set(x.slot, x);
    for (const s of overruled) this.p.delete(s);
    this.after = cursor;
  }
  async pending() { return [...this.p.values()]; }
  async putPending(p: Pending[]) { for (const x of p) this.p.set(x.slot, x); }
  async sent(p: Pending[]) {
    for (const x of p) if (this.p.get(x.slot)?.blob === x.blob) this.p.delete(x.slot);
  }
  async dropRows() {
    this.r.clear();
    this.after = 0;
  }
  async forget() {
    this.s = null;
    this.k = null;
    this.c = null;
    this.r.clear();
    this.p.clear();
    this.after = 0;
  }
}

const DB = "lotus";

function request<T>(r: IDBRequest<T>): Promise<T> {
  return new Promise((ok, no) => {
    r.onsuccess = () => ok(r.result);
    r.onerror = () => no(r.error);
  });
}

function done(t: IDBTransaction): Promise<void> {
  return new Promise((ok, no) => {
    t.oncomplete = () => ok();
    t.onabort = t.onerror = () => no(t.error);
  });
}

/** This browser's own, for a computer that is the user's. */
export class Lasting implements Keep {
  readonly lasting = true;
  private db: IDBDatabase;

  private constructor(db: IDBDatabase) {
    this.db = db;
  }

  static async open(): Promise<Lasting> {
    const r = indexedDB.open(DB, 2);
    r.onupgradeneeded = (e) => {
      const db = r.result;
      if (e.oldVersion < 1) {
        db.createObjectStore("meta");
        db.createObjectStore("rows", { keyPath: "slot" });
      }
      if (e.oldVersion < 2) db.createObjectStore("pending", { keyPath: "slot" });
    };
    return new Lasting(await request(r));
  }

  /** Whether this browser has anything of ours kept, so a visit knows to open it without asking. */
  static async exists(): Promise<boolean> {
    const list = (indexedDB as any).databases ? await (indexedDB as any).databases() : null;
    return list ? list.some((d: { name?: string }) => d.name === DB) : true;
  }

  private async get<T>(key: string): Promise<T | null> {
    return ((await request(this.db.transaction("meta").objectStore("meta").get(key))) as T | undefined) ?? null;
  }

  private async put(key: string, value: unknown): Promise<void> {
    const t = this.db.transaction("meta", "readwrite");
    if (value === null) t.objectStore("meta").delete(key);
    else t.objectStore("meta").put(value, key);
    await done(t);
  }

  signed() { return this.get<Signed>("signed"); }
  setSigned(s: Signed | null) { return this.put("signed", s); }
  install() { return this.get<string>("install"); }
  setInstall(t: string) { return this.put("install", t); }
  keys() { return this.get<Keys>("keys"); }
  setKeys(k: Keys | null) { return this.put("keys", k); }
  device() { return this.get<string>("device"); }
  setDevice(d: string) { return this.put("device", d); }
  clock() { return this.get<string>("clock"); }
  setClock(c: string) { return this.put("clock", c); }
  async cursor() { return (await this.get<number>("cursor")) ?? 0; }

  async rows(): Promise<SealedRow[]> {
    return request(this.db.transaction("rows").objectStore("rows").getAll() as IDBRequest<SealedRow[]>);
  }

  async putRows(rows: SealedRow[], cursor: number, overruled: string[]): Promise<void> {
    const t = this.db.transaction(["rows", "meta", "pending"], "readwrite");
    const store = t.objectStore("rows");
    for (const x of rows) store.put(x);
    const pending = t.objectStore("pending");
    for (const s of overruled) pending.delete(s);
    t.objectStore("meta").put(cursor, "cursor");
    await done(t);
  }

  async pending(): Promise<Pending[]> {
    return request(this.db.transaction("pending").objectStore("pending").getAll() as IDBRequest<Pending[]>);
  }

  async putPending(p: Pending[]): Promise<void> {
    const t = this.db.transaction("pending", "readwrite");
    const store = t.objectStore("pending");
    for (const x of p) store.put(x);
    await done(t);
  }

  async sent(p: Pending[]): Promise<void> {
    const t = this.db.transaction("pending", "readwrite");
    const store = t.objectStore("pending");
    for (const x of p) {
      const r = store.get(x.slot);
      r.onsuccess = () => {
        if ((r.result as Pending | undefined)?.blob === x.blob) store.delete(x.slot);
      };
    }
    await done(t);
  }

  async dropRows(): Promise<void> {
    const t = this.db.transaction(["rows", "meta"], "readwrite");
    t.objectStore("rows").clear();
    t.objectStore("meta").delete("cursor");
    await done(t);
  }

  async forget(): Promise<void> {
    const t = this.db.transaction(["rows", "meta", "pending"], "readwrite");
    t.objectStore("rows").clear();
    t.objectStore("pending").clear();
    const meta = t.objectStore("meta");
    for (const k of ["signed", "keys", "cursor", "clock"]) meta.delete(k);
    await done(t);
  }
}
