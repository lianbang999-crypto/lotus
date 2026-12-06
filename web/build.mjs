// Builds the web version into web/dist: one script and one stylesheet, each named by its hash, an index.html whose
// CSP allows only those and the service, and Cloudflare's _headers with the same CSP. Files never change under their
// names, so anyone can check that what is served is what this source builds.
//
//   node web/build.mjs                                   # for lotus-api.foyue.org
//   node web/build.mjs --service http://127.0.0.1:8787/v1   # for the service run on this machine

import { execFileSync } from "node:child_process";
import { createHash } from "node:crypto";
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const here = dirname(fileURLToPath(import.meta.url));
const at = process.argv.indexOf("--service");
const service = (at > 0 ? process.argv[at + 1] : "https://lotus-api.foyue.org/v1").replace(/\/$/, "");
const origin = new URL(service).origin;
const out = join(here, "dist");

rmSync(out, { recursive: true, force: true });
mkdirSync(out, { recursive: true });

// 經文繁簡: the app's conversion tables (OpenCC's, with its own corrections), each list merged as the app reads it,
// later files overriding earlier ones and only the first candidate kept, into one file named by what it holds.
const scriptDir = join(here, "../app/src/main/assets/script");
mkdirSync(join(out, "script"));
const merged = (name, files) => {
  const map = new Map();
  for (const f of files) {
    for (const line of readFileSync(join(scriptDir, f), "utf8").split("\n")) {
      if (!line.trim() || line.startsWith("#")) continue;
      const tab = line.indexOf("\t");
      if (tab <= 0) continue;
      const value = line.slice(tab + 1).split(" ")[0].trim();
      if (value) map.set(line.slice(0, tab), value);
    }
  }
  const text = [...map].map(([k, v]) => `${k}\t${v}`).join("\n") + "\n";
  const file = `script/${name}.${createHash("sha256").update(text).digest("hex").slice(0, 12)}.txt`;
  writeFileSync(join(out, file), text);
  return file;
};
// The same lists as web/src/script.ts (S2T_FILES, TW_FILES, T2S_FILES), held to the app's by web/test/script.test.ts.
const script = {
  s2t: merged("s2t", ["STCharacters.txt", "STPhrases.txt", "LotusSTPhrases.txt"]),
  tw: merged("tw", ["TWVariants.txt", "LotusTWVariants.txt"]),
  t2s: merged("t2s", ["TSCharacters.txt", "TSPhrases.txt"]),
};
copyFileSync(join(scriptDir, "OpenCC-LICENSE.txt"), join(out, "script/OpenCC-LICENSE.txt"));
// The simplified interface (src/hans.ts), turned as tools/script/hans_strings.py turns the app's: the mainland's own words,
// then the same t2s table. In the page itself, not fetched, so a simplified page is never painted traditional first.
const hans = { terms: readFileSync(join(here, "../tools/script/hans_terms.txt"), "utf8"), t2s: readFileSync(join(out, script.t2s), "utf8") };

// Which source it was built from, said quietly at the foot of 設定: the commit's own date and name, so that the same
// commit still builds the same bytes.
let build = "";
try {
  build = execFileSync("git", ["log", "-1", "--format=%cs %h"], { cwd: here, encoding: "utf8" }).trim();
} catch {
  // Built outside a checkout: nothing said.
}

const bundle = join(out, "app.js");
execFileSync("npx", ["--yes", "esbuild@0.24.0", join(here, "src/main.ts"), "--bundle", "--format=esm", "--target=es2022", "--minify",
  `--define:LOTUS_SERVICE=${JSON.stringify(service)}`, `--define:LOTUS_SCRIPT=${JSON.stringify(script)}`, `--define:LOTUS_BUILD=${JSON.stringify(build)}`, `--define:LOTUS_HANS=${JSON.stringify(hans)}`, `--outfile=${bundle}`, "--legal-comments=none"], { stdio: "inherit" });

const named = (path, ext) => {
  const bytes = readFileSync(path);
  const name = `${ext === "js" ? "app" : "style"}.${createHash("sha256").update(bytes).digest("hex").slice(0, 12)}.${ext}`;
  writeFileSync(join(out, name), bytes);
  return { name, sri: `sha384-${createHash("sha384").update(bytes).digest("base64")}` };
};
const js = named(bundle, "js");
rmSync(bundle);
const css = named(join(here, "style.css"), "css");
copyFileSync(join(here, "../site/assets/favicon.svg"), join(out, "favicon.svg"));
// The mark, for a page put on a home screen (which also keeps a browser from clearing what this site keeps).
for (const f of ["icon-192.png", "icon-512.png", "apple-touch-icon.png"]) copyFileSync(join(here, "../site/assets", f), join(out, f));
writeFileSync(join(out, "manifest.webmanifest"), JSON.stringify({
  name: "蓮寶", short_name: "蓮寶", lang: "zh-Hant", start_url: "./", scope: "./", display: "standalone",
  background_color: "#ffffff", theme_color: "#ffffff",
  icons: [{ src: "icon-192.png", sizes: "192x192", type: "image/png" }, { src: "icon-512.png", sizes: "512x512", type: "image/png" }],
}));
// The app's own stickers, by their keys, which never change.
mkdirSync(join(out, "stickers"));
const drawables = join(here, "../app/src/main/res/drawable-nodpi");
for (const f of readdirSync(drawables)) {
  if (f.startsWith("sticker_") && f.endsWith(".png")) copyFileSync(join(drawables, f), join(out, "stickers", f.slice("sticker_".length)));
}

// 蓮寶 itself, as the site draws it (its lotus, palms together; its face beside what it says), for the way in and the
// conversation.
mkdirSync(join(out, "art"));
for (const f of ["lotus-palms.png", "lotus-bust.png"]) copyFileSync(join(here, "../site/assets/lotus", f), join(out, "art", f));

// The app's paintings: each watch of 晝夜六時 (ListenDaily's WATCH_MURALS) and each lunar month's flower with the mask
// that lifts it off its paper (MonthPainting's MONTH_MURALS), by names that never change.
mkdirSync(join(out, "murals"));
for (const f of readdirSync(drawables)) {
  const watch = f.match(/^listen_mural_([a-z]+)\.jpg$/);
  const month = f.match(/^daily_mural_(\d\d)(_mask)?\.(jpg|png)$/);
  if (watch) copyFileSync(join(drawables, f), join(out, "murals", `listen_${watch[1]}.jpg`));
  else if (month) copyFileSync(join(drawables, f), join(out, "murals", `month_${month[1]}${month[2] ?? ""}.${month[3]}`));
}

// 聽's records: the painted labels, one to each kind of series and to each sutra lecture (the app's `record_label_*`).
mkdirSync(join(out, "labels"));
for (const f of readdirSync(drawables)) {
  if (f.startsWith("record_label_") && f.endsWith(".jpg")) copyFileSync(join(drawables, f), join(out, "labels", f.slice("record_label_".length)));
}

// The books, from the app's corpus (web/books.mjs), and the drawn covers they stand in. The corpus is generated and never
// in the repository, so where it was not built (CI, a fresh clone) the site is built without its books, said once: that
// build checks the code and is never the one put up.
const corpus = [join(here, "../build/corpus/corpus.db"), join(here, "../app/src/main/assets/corpus/corpus.db")];
if (corpus.some((f) => existsSync(f))) {
  execFileSync(process.execPath, ["--experimental-sqlite", "--no-warnings", join(here, "books.mjs"), out], { stdio: "inherit" });
} else {
  console.warn("No corpus here (tools/corpus builds it): the site is built without its books.");
}
mkdirSync(join(out, "covers"));
for (const f of readdirSync(drawables)) {
  if (f.startsWith("book_") && f.endsWith(".png")) copyFileSync(join(drawables, f), join(out, "covers", f.slice("book_".length)));
}

const csp = [
  "default-src 'none'",
  "script-src 'self'",
  "style-src 'self'",
  "img-src 'self' data: blob:",
  `connect-src 'self' ${origin}`,
  // 聽's recordings, played from foyue.org itself (the catalog comes through the service).
  "media-src https://foyue.org",
  "manifest-src 'self'",
  "base-uri 'none'",
  "form-action 'none'",
].join("; ");
// A page may not be framed by another; only a header can say so, not the page's own meta.
const headerCsp = `${csp}; frame-ancestors 'none'`;

writeFileSync(join(out, "index.html"), `<!doctype html>
<html lang="zh-Hant">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta http-equiv="Content-Security-Policy" content="${csp}">
<meta name="referrer" content="no-referrer">
<meta name="color-scheme" content="light dark">
<title>蓮寶</title>
<link rel="icon" href="favicon.svg" type="image/svg+xml">
<link rel="apple-touch-icon" href="apple-touch-icon.png">
<link rel="manifest" href="manifest.webmanifest">
<meta name="theme-color" content="#ffffff" media="(prefers-color-scheme: light)">
<meta name="theme-color" content="#121212" media="(prefers-color-scheme: dark)">
<link rel="stylesheet" href="${css.name}" integrity="${css.sri}">
<script type="module" src="${js.name}" integrity="${js.sri}"></script>
</head>
<body>
<div id="app"></div>
<noscript><p>蓮寶的網頁版要打開 JavaScript 才能用。</p></noscript>
</body>
</html>
`);

writeFileSync(join(out, "_headers"), `/*
  Content-Security-Policy: ${headerCsp}
  X-Content-Type-Options: nosniff
  Referrer-Policy: no-referrer
  Permissions-Policy: camera=(), microphone=(), geolocation=()
  Cross-Origin-Opener-Policy: same-origin
/index.html
  Cache-Control: no-cache
/
  Cache-Control: no-cache
/*.js
  Cache-Control: public, max-age=31536000, immutable
/*.css
  Cache-Control: public, max-age=31536000, immutable
/stickers/*
  Cache-Control: public, max-age=86400
/covers/*
  Cache-Control: public, max-age=86400
/labels/*
  Cache-Control: public, max-age=86400
/art/*
  Cache-Control: public, max-age=86400
/murals/*
  Cache-Control: public, max-age=86400
/books/*
  Cache-Control: public, max-age=31536000, immutable
/script/*
  Cache-Control: public, max-age=31536000, immutable
/library.json
  Cache-Control: no-cache
`);

console.log(`built web/dist for ${service}: ${js.name}, ${css.name}`);
