// Which pages may call the service from a browser, and which of its doors: the site (lotus.foyue.org), the web
// version (app.foyue.org), and for each only what it needs.

/** Where the site is served; only it may send feedback from a browser. */
export const SITE_ORIGINS = ["https://lotus.foyue.org", "http://127.0.0.1:5591", "http://localhost:5591", "http://127.0.0.1:5596", "http://localhost:5596"];

/**
 * Where the web version is served (docs/SYNC.md, 網頁版), and the doors it may call from a browser: an install token,
 * the account, the vault, and 蓮寶's conversation (its question, the books it asks, what is left of the day's credits).
 * Every other door stays closed to pages, as before.
 */
// The web version stands alone on app.foyue.org (the user, 11-21), where nothing but its own two files runs.
export const WEB_ORIGINS = ["https://app.foyue.org", "http://127.0.0.1:5598", "http://localhost:5598"];
export const WEB_DOORS = /^\/v1\/(install|account\/[a-z/]+|vault(\/.*)?|lotus\/chat\/completions|ask\/(wenchao|daan)|quota|listen\/catalog)$/;

/**
 * The site's page a poster's QR code opens (site/s.html, docs/SHARE.md) lists a series' recordings, so it may read the
 * catalog, and nothing else: no install, no account, no credits.
 */
const SITE_DOORS = /^\/v1\/listen\/catalog$/;

export function webCors(request: Request): Record<string, string> | null {
  const origin = request.headers.get("origin") ?? "";
  const path = new URL(request.url).pathname;
  if (SITE_ORIGINS.includes(origin) && SITE_DOORS.test(path) && !WEB_ORIGINS.includes(origin)) {
    return { "access-control-allow-origin": origin, "access-control-allow-methods": "GET, OPTIONS", "access-control-max-age": "86400", vary: "origin" };
  }
  if (!WEB_ORIGINS.includes(origin) || !WEB_DOORS.test(path)) return null;
  return {
    "access-control-allow-origin": origin,
    "access-control-allow-methods": "GET, POST, PUT, DELETE, OPTIONS",
    "access-control-allow-headers": "content-type, authorization, x-lotus-account, x-lotus-key, x-lotus-turn, x-lotus-purpose",
    "access-control-max-age": "86400",
    vary: "origin",
  };
}
