// Pure rules of the proxy: tokens, days, turns and what a request may ask for.
// No Cloudflare bindings here, so they run under `node --test` as well.

export const DEFAULT_MODEL = "deepseek-ai/DeepSeek-V3";
export const MAX_TOKENS = 2048;

/** The models the project pays for. Anything else is answered by the default. */
export const MODELS = [DEFAULT_MODEL, "Qwen/Qwen3-32B"];

const encoder = new TextEncoder();

function base64url(bytes: ArrayBuffer): string {
  let s = "";
  for (const b of new Uint8Array(bytes)) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

async function hmac(secret: string, text: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", encoder.encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return base64url(await crypto.subtle.sign("HMAC", key, encoder.encode(text)));
}

export async function sha256(text: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", encoder.encode(text));
  return [...new Uint8Array(digest)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** A new install's id and the token it sends from then on: `<id>.<signature>`. */
export async function newDevice(secret: string): Promise<{ device: string; token: string }> {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  const device = [...bytes].map((b) => b.toString(16).padStart(2, "0")).join("");
  return { device, token: `${device}.${await hmac(secret, device)}` };
}

/** The install a token belongs to, or null when it was not signed here. */
export async function deviceOf(token: string | null, secret: string): Promise<string | null> {
  if (!token) return null;
  const [device, sig] = token.split(".");
  if (!device || !sig || !/^[0-9a-f]{32}$/.test(device)) return null;
  const expected = await hmac(secret, device);
  if (expected.length !== sig.length) return null;
  let diff = 0;
  for (let i = 0; i < sig.length; i++) diff |= expected.charCodeAt(i) ^ sig.charCodeAt(i);
  return diff === 0 ? device : null;
}

/** The day a request counts against, in UTC+8, where most users live. */
export function dayOf(now: number): string {
  return new Date(now + 8 * 3600_000).toISOString().slice(0, 10);
}

type Message = { role?: unknown; content?: unknown };

/**
 * One question from the user, however many tool rounds it takes. Every round
 * resends the conversation, so the turn is known by how many user messages
 * there are and what the last one says.
 */
export async function turnOf(messages: Message[]): Promise<string | null> {
  const users = messages.filter((m) => m?.role === "user");
  const last = users[users.length - 1];
  if (!last) return null;
  const text = typeof last.content === "string" ? last.content : JSON.stringify(last.content ?? "");
  return (await sha256(`${users.length}\n${text}`)).slice(0, 32);
}

/**
 * The request sent on to the model service: only the fields a chat needs, the
 * model narrowed to [MODELS] and the answer's length capped.
 */
export function upstreamBody(body: Record<string, unknown>): Record<string, unknown> {
  const model = typeof body.model === "string" && MODELS.includes(body.model) ? body.model : DEFAULT_MODEL;
  const asked = typeof body.max_tokens === "number" ? body.max_tokens : MAX_TOKENS;
  const out: Record<string, unknown> = {
    model,
    messages: body.messages,
    stream: body.stream === true,
    max_tokens: Math.max(1, Math.min(asked, MAX_TOKENS)),
  };
  if (typeof body.temperature === "number") out.temperature = Math.max(0, Math.min(body.temperature, 1.5));
  if (Array.isArray(body.tools) && body.tools.length > 0) out.tools = body.tools;
  return out;
}

/** Where a scripture question goes, by agent; only these are answered through here. */
export const SCRIPTURE: Record<string, string> = {
  wenchao: "https://wenchao.foyue.org/api/ai",
};

/**
 * The scripture request sent on: the last six messages as plain role and text, and the
 * article a passage came from; null when there is no question. Nothing else is passed.
 */
export function scriptureBody(body: Record<string, unknown> | null): Record<string, unknown> | null {
  if (!body || !Array.isArray(body.messages)) return null;
  const messages = (body.messages as Message[])
    .filter((m) => (m?.role === "user" || m?.role === "assistant") && typeof m.content === "string")
    .slice(-6)
    .map((m) => ({ role: m.role as string, content: (m.content as string).slice(0, 4000) }));
  if (!messages.some((m) => m.role === "user" && m.content.trim())) return null;
  const out: Record<string, unknown> = { messages };
  if (typeof body.articleId === "string" && /^[\w.-]{1,120}$/.test(body.articleId)) out.articleId = body.articleId;
  return out;
}
