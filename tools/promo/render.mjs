// Seeks promo.html frame by frame in headless Chrome and writes each frame as a JPEG, plus cues.json (the sounds).
//   node tools/promo/render.mjs <staged dir> <frames dir> [only: seconds,comma,separated]
// Needs Google Chrome and Node 22 (its built-in WebSocket); nothing to install.
import { spawn } from "node:child_process";
import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { pathToFileURL } from "node:url";

const [dir, frames, only] = process.argv.slice(2);
const CHROME = process.env.CHROME || "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome";
const PORT = 9300 + Math.floor(Math.random() * 500);
mkdirSync(frames, { recursive: true });
const profile = join(frames, "..", "chrome-profile");

const chrome = spawn(CHROME, [
  "--headless=new", `--remote-debugging-port=${PORT}`, `--user-data-dir=${profile}`, "--hide-scrollbars",
  "--window-size=1080,1920", "--force-device-scale-factor=1", "--no-first-run", "--no-default-browser-check",
  "--allow-file-access-from-files", "about:blank",
], { stdio: "ignore" });

const sleep = ms => new Promise(r => setTimeout(r, ms));
let target;
for (let i = 0; i < 100 && !target; i++) {
  await sleep(150);
  try { target = (await (await fetch(`http://127.0.0.1:${PORT}/json/list`)).json()).find(t => t.type === "page"); } catch {}
}
if (!target) { chrome.kill(); throw new Error("Chrome did not start"); }

const ws = new WebSocket(target.webSocketDebuggerUrl);
await new Promise(r => ws.addEventListener("open", r, { once: true }));
let id = 0;
const waiting = new Map();
ws.addEventListener("message", e => {
  const m = JSON.parse(e.data);
  if (m.id && waiting.has(m.id)) { waiting.get(m.id)(m); waiting.delete(m.id); }
});
const send = (method, params = {}) => new Promise((ok, no) => {
  const n = ++id;
  waiting.set(n, m => m.error ? no(new Error(`${method}: ${m.error.message}`)) : ok(m.result));
  ws.send(JSON.stringify({ id: n, method, params }));
});
const evaluate = async expr => {
  const r = await send("Runtime.evaluate", { expression: expr, awaitPromise: true, returnByValue: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description || r.exceptionDetails.text);
  return r.result.value;
};

try {
  await send("Page.enable");
  await send("Emulation.setDeviceMetricsOverride", { width: 1080, height: 1920, deviceScaleFactor: 1, mobile: false });
  await send("Page.navigate", { url: pathToFileURL(join(dir, "index.html")).href + "?record" });
  for (let i = 0; i < 200; i++) { await sleep(100); if (await evaluate("document.readyState === 'complete' && !!window.ready").catch(() => false)) break; }
  await evaluate("window.ready");
  const { DURATION, FPS, CUES } = await evaluate("({ DURATION: window.DURATION, FPS: window.FPS, CUES: window.CUES })");
  writeFileSync(join(frames, "..", "cues.json"), JSON.stringify({ fps: FPS, duration: DURATION, cues: CUES }));
  const times = only ? only.split(",").map(Number) : Array.from({ length: Math.round(DURATION * FPS) }, (_, i) => i / FPS);
  const started = Date.now();
  for (let i = 0; i < times.length; i++) {
    await evaluate(`window.seek(${times[i]})`);
    const shot = await send("Page.captureScreenshot", { format: "jpeg", quality: 92, captureBeyondViewport: false });
    const name = only ? `t${times[i]}.jpg` : `${String(i).padStart(5, "0")}.jpg`;
    writeFileSync(join(frames, name), Buffer.from(shot.data, "base64"));
    if (i % 150 === 0) console.log(`frame ${i}/${times.length} (${((Date.now() - started) / 1000).toFixed(0)} s)`);
  }
  console.log(`done: ${times.length} frames`);
} finally {
  ws.close();
  chrome.kill();
}
