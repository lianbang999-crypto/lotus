// The account and the vault in the browser, as a phone has them (docs/SYNC.md, sync/README.md). The password is
// stretched here into the login key, which is all the service is sent, and the wrap key, which seals the data key.
// The keys made from the data key are kept as CryptoKeys that cannot be exported; the password, the master key and
// the data key itself are held only for the step that needs them and then wiped.
//
// Changes go as the phone's do: kept here first (sealed), then sent. Each sync pulls first, then sends; a row the
// vault holds a later version of than a change waiting here takes the vault's, and a change made here after the
// vault's version stands and is sent (the later change stands, not the later sync).

import * as seal from "../../sync/seal.ts";
import { Clock, msOf, newDevice } from "./clock.ts";
import type { Keep, Keys, Pending, SealedRow, Signed } from "./keep.ts";
import { type Change, SCHEMA } from "./rows.ts";
import { Refused, Service, type Json, type Session } from "./service.ts";

/** Where signing in stopped short, in words the page can show as they are. */
export class Stop extends Error {
  /** After a sign-up with an email: whether its code was sent, so the page asks for it next. */
  mailed = false;

  readonly why: "legacy" | "start" | "recovery" | "key_changed";

  constructor(why: "legacy" | "start" | "recovery" | "key_changed", message: string) {
    super(message);
    this.why = why;
  }
}

/** A row opened: its table, its key (a composite key's parts joined by U+001F), and the row or null when deleted. */
export type Opened = { table: string; key: string; row: Json | null; hlc: string; waiting: boolean };

const MIN_PASSWORD = 8;
const MAX_PASSWORD = 128;
/** Changes in one pack, and about how many characters: under the service's 500 and 4,000,000. */
const PACK_ROWS = 400;
const PACK_CHARS = 3_000_000;
/** How long a file whose row was deleted here stays in the vault, for ↶. */
const FILE_GRACE_MS = 60_000;

/** What is wrong with a new password, by the service's own rule (server/src/accounts.ts `passwordProblem`), or null. */
export function passwordProblem(p: string): string | null {
  if (p.length < MIN_PASSWORD) return `密碼至少要 ${MIN_PASSWORD} 個字`;
  if (p.length > MAX_PASSWORD) return "密碼太長了";
  if (/^\d+$/.test(p) || new Set(p).size < 4) return "密碼太簡單了，請混用字母、數字或符號";
  return null;
}

async function importKeys(data: Uint8Array): Promise<Keys> {
  const d = await seal.dataKeys(data);
  const aes = (k: Uint8Array) => crypto.subtle.importKey("raw", k, "AES-GCM", false, ["encrypt", "decrypt"]);
  const mac = (k: Uint8Array) => crypto.subtle.importKey("raw", k, { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const keys = { row: await aes(d.row), slot: await mac(d.slot), file: await aes(d.file), fileId: await mac(d.fileId), keyId: d.keyId };
  for (const k of [d.row, d.slot, d.file, d.fileId]) k.fill(0);
  return keys;
}

const nonce = () => crypto.getRandomValues(new Uint8Array(12));

/** A new account's stretching: a fresh salt and the rounds every device uses now. */
async function freshLogin(password: string): Promise<{ master: Uint8Array; kdf: { name: string; salt: string; iterations: number } }> {
  const salt = seal.hex(crypto.getRandomValues(new Uint8Array(16)));
  return { master: await seal.masterKey(password, salt, seal.KDF_ITERATIONS), kdf: { name: seal.KDF_NAME, salt, iterations: seal.KDF_ITERATIONS } };
}

/** Signed in, the vault not yet open: what the next step needs, held in memory only. */
type Between = { signed: Signed; wrapKey: Uint8Array; vault: Json | null };

/** A recovery code made and shown, not yet kept by the service. */
type Shown = { data: Uint8Array; code: Uint8Array; replaces: string | null; keyId: string; wrapKey: Uint8Array };

export class Vault {
  private between: Between | null = null;
  private shown: Shown | null = null;
  private clock: Clock | null = null;
  /** Rows opened, by slot, while their sealed form is the same: a sync opens only what changed. */
  private openedCache = new Map<string, { blob: string; opened: Opened | null }>();
  /**
   * Files whose last row went from here, by when: deleted from the vault once that is sent and a minute has passed
   * (so ↶ still finds the file), if no row names them then.
   */
  private filesGoing = new Map<string, number>();

  readonly service: Service;
  readonly keep: Keep;

  constructor(service: Service, keep: Keep) {
    this.service = service;
    this.keep = keep;
  }

  private async installToken(): Promise<string> {
    const kept = await this.keep.install();
    if (kept) return kept;
    const token = await this.service.install();
    await this.keep.setInstall(token);
    return token;
  }

  /**
   * Runs [run] as this browser's install, once more with a new token if the service no longer knows the one kept
   * (its secret changed, or the token was never its own): nothing is done before the first call is answered.
   */
  private async asInstall<T>(run: (install: string) => Promise<T>): Promise<T> {
    try {
      return await run(await this.installToken());
    } catch (e) {
      if (!(e instanceof Refused) || e.code !== "unauthorized") throw e;
      const token = await this.service.install();
      await this.keep.setInstall(token);
      return run(token);
    }
  }

  async session(): Promise<Session | null> {
    const s = await this.keep.signed();
    return s ? { install: s.install, account: s.account } : null;
  }

  async login(): Promise<string | null> {
    return (await this.keep.signed())?.login ?? null;
  }

  // Signing in, signing up, and opening

  /** Signs in with [password] and opens the vault, or throws [Stop] where the page must ask something first. */
  signIn(login: string, password: string): Promise<void> {
    return this.asInstall((install) => this.signInAs(install, login, password));
  }

  private async signInAs(install: string, login: string, password: string): Promise<void> {
    const pre = await this.service.call("POST", "/account/prelogin", { install }, { login });
    if (pre.legacy || !pre.kdf) throw new Stop("legacy", "這個帳號還沒有換成新的登入方式。請先在手機上的蓮寶登入一次，再回到這裡。");
    const master = await seal.masterKey(password, pre.kdf.salt, pre.kdf.iterations);
    const signed = await this.service.call("POST", "/account/login", { install }, { login, key: await seal.loginKey(master) });
    await this.signedIn({ login, install, account: signed.session as string }, master);
  }

  /**
   * Makes an account (a phone number or an email, and a password checked here), signed in. A new account has no
   * vault, so this always ends in [Stop] "start", carrying whether a code went to the email.
   */
  async register(login: string, password: string): Promise<void> {
    const problem = passwordProblem(password);
    if (problem) throw new Refused(400, "weak_password", problem);
    const { master, kdf } = await freshLogin(password);
    const key = await seal.loginKey(master);
    let install = "";
    const signed = await this.asInstall((token) => {
      install = token;
      return this.service.call("POST", "/account/register", { install: token }, { login, key, kdf });
    });
    try {
      await this.signedIn({ login, install, account: signed.session as string }, master);
    } catch (e) {
      if (e instanceof Stop) e.mailed = signed.mailed === true;
      throw e;
    }
  }

  /** Sends a code to reset the password; the service answers the same whether or not the email has an account. */
  async askReset(email: string): Promise<void> {
    await this.asInstall((install) => this.service.call("POST", "/account/email/code", { install }, { email, purpose: "reset" }));
  }

  /**
   * A new password by the emailed code. This browser holds no data key, so a vault sealed with the old password
   * then waits for the recovery code (or a phone that still holds the key), as a phone without the key does.
   */
  async resetPassword(email: string, code: string, password: string): Promise<void> {
    const problem = passwordProblem(password);
    if (problem) throw new Refused(400, "weak_password", problem);
    const { master, kdf } = await freshLogin(password);
    const key = await seal.loginKey(master);
    let install = "";
    const signed = await this.asInstall((token) => {
      install = token;
      return this.service.call("POST", "/account/password/reset", { install: token }, { email, code: code.trim(), key, kdf });
    });
    await this.signedIn({ login: email, install, account: signed.session as string }, master);
  }

  /** After the service took the login key: the vault opened, or the step that must come first. */
  private async signedIn(signed: Signed, master: Uint8Array): Promise<void> {
    const wrapKey = await seal.wrapKey(master);
    master.fill(0);
    const v = await this.service.call("GET", "/vault", { install: signed.install, account: signed.account });
    this.between = { signed, wrapKey, vault: v.keys ?? null };
    if (!v.keys) throw new Stop("start", "");
    if (!v.keys.current) throw new Stop("recovery", "密碼是用郵箱重新設的，服務上那份還鎖在舊密碼下。請輸入開同步時抄下的恢復碼。");
    const data = await seal.unwrap(wrapKey, v.keys.wrap);
    await this.opened(data, v.keys.keyId);
  }

  /** The account's email still to prove, after signing up with one. */
  async verifyEmail(email: string, code: string): Promise<void> {
    const s = this.between?.signed ?? (await this.keep.signed());
    if (!s) throw new Refused(401, "signed_out", "請先登入");
    await this.service.call("POST", "/account/email/verify", { install: s.install, account: s.account }, { email, code: code.trim() });
  }

  /**
   * Begins sync for an account that has none: a data key and a recovery code made here, the code to be shown.
   * Nothing is sent until [keepCode], once the user has written the code down.
   */
  beginSync(): string {
    const b = this.between;
    if (!b) throw new Error("not signed in");
    const data = crypto.getRandomValues(new Uint8Array(32));
    const code = crypto.getRandomValues(new Uint8Array(20));
    this.shown = { data, code, replaces: null, keyId: "", wrapKey: b.wrapKey };
    return seal.recoveryCode(code);
  }

  /**
   * The code was written down: the data key, sealed with the password and with the code, goes to the service. If
   * another device began sync meanwhile, its key is opened instead and this code is let go.
   */
  async keepCode(): Promise<void> {
    const s = this.shown;
    if (!s) throw new Error("no code shown");
    const signed = this.between?.signed ?? (await this.keep.signed());
    if (!signed) throw new Refused(401, "signed_out", "請重新登入");
    const as = { install: signed.install, account: signed.account };
    const keyId = s.replaces ? s.keyId : (await seal.dataKeys(s.data)).keyId;
    const body: Json = {
      wrap: await seal.wrap(s.wrapKey, s.data, nonce()),
      rwrap: await seal.wrap(await seal.recoveryKey(s.code), s.data, nonce(), seal.RWRAP_AAD),
      keyId,
    };
    if (s.replaces) body.replaces = s.replaces;
    try {
      await this.service.call("POST", "/vault/keys", as, body);
    } catch (e) {
      if (e instanceof Refused && e.code === "taken" && e.body.keys && !s.replaces) {
        this.shown = null;
        s.code.fill(0);
        if (!e.body.keys.current) throw new Stop("recovery", "同步剛在別的裝置上打開了，鑰匙鎖在另一個密碼下。請輸入那時抄下的恢復碼。");
        await this.opened(await seal.unwrap(s.wrapKey, e.body.keys.wrap), e.body.keys.keyId);
        return;
      }
      throw e;
    }
    this.shown = null;
    s.code.fill(0);
    if (s.replaces) {
      s.data.fill(0);
      s.wrapKey.fill(0);
      return;
    }
    await this.opened(s.data, keyId);
  }

  /** Opens a vault sealed under an earlier password with the recovery code, and seals it again with this one. */
  async openWithRecovery(typed: string): Promise<void> {
    const b = this.between;
    if (!b || !b.vault) throw new Error("nothing waits for a recovery code");
    const bytes = seal.recoveryBytes(typed);
    if (!bytes) throw new Refused(400, "bad_code", "恢復碼是 32 個字母和數字，請再看一遍。");
    let data: Uint8Array;
    try {
      data = await seal.unwrap(await seal.recoveryKey(bytes), b.vault.rwrap, seal.RWRAP_AAD);
    } catch {
      throw new Refused(400, "wrong_code", "恢復碼不對，請再看一遍。");
    }
    const wrap = await seal.wrap(b.wrapKey, data, nonce());
    await this.service.call("POST", "/vault/keys", { install: b.signed.install, account: b.signed.account }, { wrap, keyId: b.vault.keyId, replaces: b.vault.wrap });
    await this.opened(data, b.vault.keyId);
  }

  /** Signed in and the vault open: what was kept here for another account goes, and the keys are kept. */
  private async opened(data: Uint8Array, keyId: string): Promise<void> {
    const b = this.between;
    if (!b) throw new Error("not signed in");
    const keys = await importKeys(data);
    data.fill(0);
    if (keys.keyId !== keyId) throw new Refused(409, "key_changed", "打開的鑰匙不是這個帳號的。請再登入一次。");
    const before = await this.keep.signed();
    const sameVault = before?.login === b.signed.login && (await this.keep.keys())?.keyId === keyId;
    if (!sameVault) await this.keep.forget();
    await this.keep.setSigned(b.signed);
    await this.keep.setKeys(keys);
    b.wrapKey.fill(0);
    this.between = null;
    this.openedCache.clear();
  }

  /** Lets go of a step half done (the recovery code put off), signing out of the session it began. */
  async giveUp(): Promise<void> {
    const b = this.between;
    this.between = null;
    this.shown = null;
    if (b) await this.service.call("POST", "/account/logout", { install: b.signed.install, account: b.signed.account }, {}).catch(() => {});
  }

  // The account, from the page of its own

  private async passwordKeys(password: string): Promise<{ master: Uint8Array; login: string; as: Session }> {
    const s = await this.keep.signed();
    if (!s) throw new Refused(401, "signed_out", "請重新登入");
    const pre = await this.service.call("POST", "/account/prelogin", { install: s.install }, { login: s.login });
    if (!pre.kdf) throw new Refused(400, "legacy", "請先在手機上的蓮寶登入一次。");
    return { master: await seal.masterKey(password, pre.kdf.salt, pre.kdf.iterations), login: s.login, as: { install: s.install, account: s.account } };
  }

  /** The data key, opened by the password, from the vault's sealing; wrong password, wrong answer. */
  private async dataByPassword(master: Uint8Array, as: Session): Promise<{ data: Uint8Array; vault: Json }> {
    const v = await this.service.call("GET", "/vault", as);
    if (!v.keys) throw new Refused(409, "no_keys", "這個帳號還沒有打開同步。");
    if (!v.keys.current) throw new Refused(409, "not_current", "服務上那份還鎖在舊密碼下，請先用恢復碼打開。");
    try {
      return { data: await seal.unwrap(await seal.wrapKey(master), v.keys.wrap), vault: v.keys };
    } catch {
      throw new Refused(401, "wrong_password", "密碼不對");
    }
  }

  /** A new recovery code, the password proving it is the owner; shown first, kept by [keepCode]. */
  async newRecoveryCode(password: string): Promise<string> {
    const { master, as } = await this.passwordKeys(password);
    const { data, vault } = await this.dataByPassword(master, as);
    const wrapKey = await seal.wrapKey(master);
    master.fill(0);
    const code = crypto.getRandomValues(new Uint8Array(20));
    this.shown = { data, code, replaces: vault.wrap, keyId: vault.keyId, wrapKey };
    return seal.recoveryCode(code);
  }

  /** A new password, the old one proving it; the data key sealed again with it in the same step. */
  async changePassword(old: string, next: string): Promise<void> {
    const problem = passwordProblem(next);
    if (problem) throw new Refused(400, "weak_password", problem);
    const { master, login, as } = await this.passwordKeys(old);
    const oldKey = await seal.loginKey(master);
    const v = await this.service.call("GET", "/vault", as);
    let data: Uint8Array | null = null;
    if (v.keys?.current) {
      try {
        data = await seal.unwrap(await seal.wrapKey(master), v.keys.wrap);
      } catch {
        throw new Refused(401, "wrong_password", "原來的密碼不對");
      }
    }
    master.fill(0);
    const fresh = await freshLogin(next);
    const body: Json = { oldKey, key: await seal.loginKey(fresh.master), kdf: fresh.kdf };
    if (data) body.wrap = await seal.wrap(await seal.wrapKey(fresh.master), data, nonce());
    fresh.master.fill(0);
    data?.fill(0);
    const signed = await this.service.call("POST", "/account/password/change", as, body);
    await this.keep.setSigned({ login, install: as.install, account: signed.session as string });
  }

  /** Empties the vault on the service; this browser's copy goes with it, the phones keep theirs. */
  async eraseVault(): Promise<void> {
    const as = await this.session();
    if (!as) return;
    for (let i = 0; i < 50; i++) {
      const r = await this.service.call("DELETE", "/vault", as);
      if (r.done) break;
    }
    await this.signOut();
  }

  /** Deletes the account, the password proving it: its credits, pond and vault go; the phones keep their data. */
  async deleteAccount(password: string): Promise<void> {
    const { master, as } = await this.passwordKeys(password);
    const key = await seal.loginKey(master);
    master.fill(0);
    for (let i = 0; i < 50; i++) {
      const r = await this.service.call("POST", "/account/delete", as, { key });
      if (r.done) break;
    }
    this.between = null;
    await this.keep.forget();
  }

  /** Signs out here: the session ended on the service, and everything of the account gone from this browser. */
  async signOut(): Promise<void> {
    const who = await this.keep.signed();
    if (who) await this.service.call("POST", "/account/logout", { install: who.install, account: who.account }, {}).catch(() => {});
    this.between = null;
    this.shown = null;
    this.openedCache.clear();
    await this.keep.forget();
  }

  // Changes

  private async theClock(): Promise<Clock> {
    if (this.clock) return this.clock;
    let device = await this.keep.device();
    if (!device) {
      device = newDevice();
      await this.keep.setDevice(device);
    }
    this.clock = new Clock(device, await this.keep.clock());
    return this.clock;
  }

  /** This browser's device id, the one its changes are stamped with and its part of a sitting is kept under. */
  async device(): Promise<string> {
    return (await this.theClock()).device;
  }

  /**
   * Keeps [changes] here, sealed, all together or none, to be sent at the next sync. [files] are vault files whose
   * last row these changes delete, to be deleted from the vault once that is sent.
   */
  async write(changes: Change[], files: string[] = []): Promise<void> {
    const keys = await this.keep.keys();
    if (!keys || changes.length === 0) return;
    const at = Date.now();
    const out: Pending[] = [];
    for (const c of changes) {
      const slot = await seal.slotOf(keys.slot, c.table, c.key);
      const payload = c.row === null ? { t: c.table, k: c.key, d: true } : { t: c.table, k: c.key, r: c.row };
      const blob = await seal.sealRow(keys.row, slot, new TextEncoder().encode(JSON.stringify(payload)), nonce(), seal.DEFLATED);
      out.push({ slot, blob, at, deleted: c.row === null });
    }
    await this.keep.putPending(out);
    for (const f of files) this.filesGoing.set(f, at);
  }

  /** How many changes made here are waiting to be sent. */
  async waiting(): Promise<number> {
    return (await this.keep.pending()).length;
  }

  /** Pulls, then sends what waits here. Throws [Stop] when the vault is no longer this browser's to open. */
  async sync(): Promise<void> {
    const keys = await this.keep.keys();
    const session = await this.session();
    if (!keys || !session) return;
    const clock = await this.theClock();
    try {
      await this.pull(keys, session, clock);
      await this.push(keys, session, clock);
    } catch (e) {
      if (e instanceof Refused && (e.code === "key_changed" || e.code === "no_keys")) {
        await this.keep.forget();
        throw new Stop("key_changed", "同步在別的裝置上重新開始了，或服務上那份刪了。請再登入一次。");
      }
      throw e;
    } finally {
      if (clock.last) await this.keep.setClock(clock.last);
    }
  }

  private async pull(keys: Keys, session: Session, clock: Clock): Promise<void> {
    let after = await this.keep.cursor();
    for (let turn = 0; turn < 1000; turn++) {
      const page = await this.service.call("GET", `/vault/pull?after=${after}&limit=500&key=${keys.keyId}`, session);
      if (page.reset) {
        // The vault let go of old deletions this browser had not seen: everything again from the start.
        await this.keep.dropRows();
        this.openedCache.clear();
        after = 0;
        continue;
      }
      const waiting = new Map((await this.keep.pending()).map((p) => [p.slot, p]));
      const rows: SealedRow[] = [];
      const overruled: string[] = [];
      for (const c of page.changes as Json[]) {
        clock.seen(c.hlc);
        rows.push({ slot: c.slot, blob: c.blob, hlc: c.hlc, seq: c.seq, deleted: !!c.deleted });
        const mine = waiting.get(c.slot);
        // A change waiting here stands only when it was made after the vault's version.
        if (mine && mine.at <= msOf(c.hlc)) overruled.push(c.slot);
      }
      await this.keep.putRows(rows, page.next as number, overruled);
      after = page.next as number;
      if (!page.more) return;
    }
  }

  private async push(keys: Keys, session: Session, clock: Clock): Promise<void> {
    for (let turn = 0; turn < 100; turn++) {
      const waiting = (await this.keep.pending()).sort((a, b) => a.at - b.at);
      if (waiting.length === 0) break;
      const going: Pending[] = [];
      let chars = 0;
      for (const p of waiting) {
        if (going.length >= PACK_ROWS || (going.length > 0 && chars + p.blob.length > PACK_CHARS)) break;
        going.push(p);
        chars += p.blob.length;
      }
      const changes = going.map((p) => ({ slot: p.slot, hlc: clock.next(p.at), deleted: p.deleted, blob: p.blob }));
      const id = seal.b64url(crypto.getRandomValues(new Uint8Array(12)));
      await this.service.call("POST", "/vault/push", session, { id, schema: SCHEMA, key: keys.keyId, changes });
      // Kept, or a later version is in the vault and comes with the next pull: either way it went.
      await this.keep.putRows(changes.map((c) => ({ slot: c.slot, blob: c.blob, hlc: c.hlc, seq: 0, deleted: c.deleted })), await this.keep.cursor(), []);
      await this.keep.sent(going);
      if (going.length === waiting.length) break;
    }
    await this.dropFiles(session);
  }

  /** Deletes from the vault the files no row names any more, once their last row's deletion has gone. */
  private async dropFiles(session: Session): Promise<void> {
    if (this.filesGoing.size === 0 || (await this.keep.pending()).length > 0) return;
    const named = new Set<string>();
    for (const o of await this.open()) if (o.table === "file" && o.row && typeof o.row.id === "string") named.add(o.row.id);
    const now = Date.now();
    for (const [id, at] of this.filesGoing) {
      if (now - at < FILE_GRACE_MS) continue;
      if (!named.has(id)) await this.service.call("DELETE", `/vault/file/${id}`, session).catch(() => {});
      this.filesGoing.delete(id);
    }
  }

  // Files: photos of diaries and notes, sealed into the vault by what they hold (docs/SYNC.md 檔案)

  private fileCache = new Map<string, Promise<Uint8Array>>();

  /**
   * The file [id] from the vault, opened and checked to be what its name says; kept for the page's life so a page
   * opened again does not fetch it twice. [type] is what it is shown as.
   */
  async file(id: string, type: string): Promise<Blob> {
    return new Blob([await this.fileBytes(id)], { type });
  }

  private fileBytes(id: string): Promise<Uint8Array> {
    let got = this.fileCache.get(id);
    if (!got) {
      got = (async () => {
        const keys = await this.keep.keys();
        const session = await this.session();
        if (!keys || !session) throw new Stop("start", "這台電腦還沒打開同步。");
        const r = await this.service.raw("GET", `/vault/file/${id}`, session);
        const plain = await seal.openFile(keys.file, id, new Uint8Array(await r.arrayBuffer()));
        if ((await seal.fileIdOf(keys.fileId, plain)) !== id) throw new Error("not this file");
        return plain;
      })();
      got.catch(() => this.fileCache.delete(id));
      this.fileCache.set(id, got);
    }
    return got;
  }

  /**
   * Seals [bytes] into the vault, unless it is there already (one photo on two pages is one file), and gives its id
   * and size for the row that names it. The file goes first, so a row seen elsewhere always has its file.
   */
  async putFile(bytes: Uint8Array): Promise<{ id: string; size: number }> {
    const keys = await this.keep.keys();
    const session = await this.session();
    if (!keys || !session) throw new Stop("start", "這台電腦還沒打開同步。");
    const id = await seal.fileIdOf(keys.fileId, bytes);
    const sealed = await seal.sealFile(keys.file, id, bytes, crypto.getRandomValues(new Uint8Array(7)));
    try {
      await this.service.raw("PUT", `/vault/file/${id}`, session, sealed, { "x-lotus-key": keys.keyId });
    } catch (e) {
      if (e instanceof Refused && (e.code === "key_changed" || e.code === "no_keys")) {
        await this.keep.forget();
        throw new Stop("key_changed", "同步在別的裝置上重新開始了，或服務上那份刪了。請再登入一次。");
      }
      throw e;
    }
    this.fileCache.set(id, Promise.resolve(bytes));
    return { id, size: bytes.length };
  }

  // Reading

  /**
   * Every row as this browser holds it, opened: the vault's, with the changes waiting here over them. A row that does
   * not open, or lies under another's slot, is passed over.
   */
  async open(): Promise<Opened[]> {
    const keys = await this.keep.keys();
    if (!keys) return [];
    const bySlot = new Map<string, { blob: string; hlc: string; waiting: boolean }>();
    for (const r of await this.keep.rows()) bySlot.set(r.slot, { blob: r.blob, hlc: r.hlc, waiting: false });
    for (const p of await this.keep.pending()) bySlot.set(p.slot, { blob: p.blob, hlc: "", waiting: true });
    const out: Opened[] = [];
    for (const [slot, r] of bySlot) {
      const cached = this.openedCache.get(slot);
      let opened: Opened | null;
      if (cached && cached.blob === r.blob) opened = cached.opened;
      else {
        opened = await this.openOne(keys, slot, r.blob);
        this.openedCache.set(slot, { blob: r.blob, opened });
      }
      if (opened) out.push({ ...opened, hlc: r.hlc, waiting: r.waiting });
    }
    return out;
  }

  private async openOne(keys: Keys, slot: string, blob: string): Promise<Opened | null> {
    try {
      const p = (await seal.openRowJson(keys.row, slot, blob)) as Json;
      if ((await seal.slotOf(keys.slot, p.t, p.k)) !== slot) return null;
      return { table: p.t, key: p.k, row: p.d ? null : p.r, hlc: "", waiting: false };
    } catch {
      // Sealed with another key or by a newer format: it waits for a newer page, and nothing is shown wrong.
      return null;
    }
  }
}
