// The project's service, as the app talks to it (server/README.md): an install token for this browser, an account
// session on top, and the vault. Nothing here holds a password or a key; those stay in vault.ts.

export type Json = Record<string, any>;

/** What the service said when it said no: its code and its own words, which are the user's to read. */
export class Refused extends Error {
  readonly status: number;
  readonly code: string;
  readonly body: Json;

  constructor(status: number, code: string, message: string, body: Json = {}) {
    super(message);
    this.status = status;
    this.code = code;
    this.body = body;
  }
}

/** The service could not be reached at all. */
export class Unreachable extends Error {}

export type Session = { install: string; account?: string };

export class Service {
  readonly base: string;

  constructor(base: string) {
    this.base = base;
  }

  async call(method: string, path: string, session: Session | null, body?: unknown, extra: Record<string, string> = {}): Promise<Json> {
    const headers: Record<string, string> = { ...extra };
    if (body !== undefined) headers["content-type"] = "application/json";
    if (session) headers.authorization = `Bearer ${session.install}`;
    if (session?.account) headers["x-lotus-account"] = session.account;
    let r: Response;
    try {
      r = await fetch(this.base + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body), cache: "no-store" });
    } catch {
      throw new Unreachable("連不上蓮寶的服務，請看看網絡。");
    }
    const o = (await r.json().catch(() => ({}))) as Json;
    if (!r.ok) {
      const e = (o.error ?? {}) as Json;
      throw new Refused(r.status, String(e.code ?? r.status), String(e.message ?? "服務沒有答應，請稍後再試。"), o);
    }
    return o;
  }

  /** A file's bytes, sealed, to or from the vault: the answer itself, its error said as [call]'s are. */
  async raw(method: string, path: string, session: Session | null, body?: Uint8Array, extra: Record<string, string> = {}): Promise<Response> {
    const headers: Record<string, string> = { ...extra };
    if (body !== undefined) headers["content-type"] = "application/octet-stream";
    if (session) headers.authorization = `Bearer ${session.install}`;
    if (session?.account) headers["x-lotus-account"] = session.account;
    let r: Response;
    try {
      r = await fetch(this.base + path, { method, headers, body });
    } catch {
      throw new Unreachable("連不上蓮寶的服務，請看看網絡。");
    }
    if (!r.ok) {
      const o = (await r.json().catch(() => ({}))) as Json;
      const e = (o.error ?? {}) as Json;
      throw new Refused(r.status, String(e.code ?? r.status), String(e.message ?? "服務沒有答應，請稍後再試。"), o);
    }
    return r;
  }

  /** A new install token for this browser, as each phone has its own. */
  async install(): Promise<string> {
    return (await this.call("POST", "/install", null, {})).token as string;
  }
}
