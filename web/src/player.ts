// 聽's player and pages on the web (the app's ListenPlayer, ListenScreen): one <audio> for the whole visit, playing on
// whichever part of the page is open, with a small bar at the foot while something is on. The tab is a wall of round
// paintings by kind with 晝夜六時 first and where a series was left; a series' page holds its record and its
// recordings, each with a pale tick once heard to its end; the player holds the record turning (slowly, a turn in nine
// seconds, and not at all where motion is turned down), the place, the speed, the sleep choice and the list, or on the
// channel what is on and the watches after it. Where each series was left, the speed and the ticks are the shared
// setting `listen.memory`, written when a recording is paused, changed or left and every few minutes while it plays.
// Nothing is counted; listening is never recitation.

import {
  LISTEN_SPEEDS, LIVE_RECORD, LiveSchedule, type LiveSpot, type Memory, type Record_, type Series, WATCHES, audioUrl, chinaHour, clock, heard,
  labelUrl, length, nearEnd, paintingName, parseCatalog, placeToKeep, recordOf, resumeFrom, speedWords, watchOf, withHeard, withPlace,
} from "./listen.ts";
import { AS_PUBLISHED, type Lettering, letteringFor } from "./script.ts";
import { ask, h } from "./ui.ts";

export type Where = { at: "wall" | "series" | "player"; series: string | null };

export type ListenHost = {
  /** What 聽 remembers, as the account's rows hold it now. */
  memory(): Memory;
  /** Writes what 聽 remembers, worked out from what the rows hold when its turn comes. */
  keep(change: (m: Memory) => Memory): void;
  /** Something the page shows changed: draw it again. */
  changed(): void;
  where: Where;
  go(where: Where): void;
};

const KEEP_EVERY_MS = 3 * 60_000;
const RESUME_WITHIN_MS = 10 * 60_000;
const FADE_STEPS = 15;
const SLEEP_MINUTES = [15, 30, 60];
const AHEAD = 5;

// The catalog, read once a visit through the service.

class Catalog {
  series: Series[] | null = null;
  schedule: LiveSchedule | null = null;
  failed = false;
  private loading: Promise<void> | null = null;
  private readonly url: string;

  constructor(service: string) {
    this.url = `${service}/listen/catalog`;
  }

  load(changed: () => void): void {
    if (this.series || this.loading) return;
    this.failed = false;
    this.loading = (async () => {
      try {
        const r = await fetch(this.url);
        if (!r.ok) throw new Error(String(r.status));
        const read = parseCatalog(await r.text());
        if (!read.length) throw new Error("empty");
        this.series = read;
        this.schedule = new LiveSchedule(read);
      } catch {
        this.failed = true;
      } finally {
        this.loading = null;
        changed();
      }
    })();
  }

  find(id: string | null): Series | null {
    return this.series?.find((s) => s.id === id) ?? null;
  }
}

declare const LOTUS_SERVICE: string;
export const catalog = new Catalog(typeof LOTUS_SERVICE === "string" ? LOTUS_SERVICE : "");

// The player.

class Player {
  readonly audio = new Audio();
  host: ListenHost | null = null;
  series: Series | null = null;
  index = 0;
  /** On the channel: what it tuned in to. */
  live: LiveSpot | null = null;
  sleepEnds: number | null = null;
  stopAtEnd = false;
  /** Stopped for want of a network, since when. */
  waitingSince = 0;
  failed = false;
  private seekTo: number | null = null;
  private ours = false;
  /** When a recording last took another's place: the pause that brings is the change, not a hand. */
  private switched = 0;
  private keptAt = 0;
  private sleeping = 0;
  private fading = 0;
  private marked = new Set<string>();
  private meteredAsked = false;
  private readonly ticks = new Set<[Element, () => void]>();

  constructor() {
    const a = this.audio;
    a.preload = "auto";
    a.addEventListener("loadedmetadata", () => {
      if (this.seekTo !== null) {
        a.currentTime = Math.min(this.seekTo, Number.isFinite(a.duration) ? Math.max(0, a.duration - 1) : this.seekTo);
        this.seekTo = null;
      }
      a.playbackRate = this.live ? 1 : this.speed();
    });
    a.addEventListener("play", () => this.changed());
    a.addEventListener("playing", () => {
      this.waitingSince = 0;
      this.failed = false;
      this.changed();
    });
    a.addEventListener("pause", () => {
      // A pause by hand keeps the place and clears the sleep choice; one of ours (the end, the timer) does its own.
      if (!this.ours && !a.ended && Date.now() - this.switched > 1_000) {
        this.keepPlace();
        this.clearSleep();
      }
      this.ours = false;
      this.changed();
    });
    a.addEventListener("timeupdate", () => {
      this.tick();
      if (!this.live && nearEnd(a.currentTime * 1000, a.duration * 1000)) this.markHeard();
      if (!a.paused && Date.now() - this.keptAt > KEEP_EVERY_MS) this.keepPlace();
    });
    a.addEventListener("ended", () => this.ended());
    a.addEventListener("error", () => {
      if (!this.series) return;
      if (!navigator.onLine) this.waitingSince = Date.now();
      else this.failed = true;
      this.changed();
    });
    window.addEventListener("online", () => {
      // Back within ten minutes, it goes on a little before where it stopped, or tunes to what is on by then.
      if (!this.waitingSince || Date.now() - this.waitingSince > RESUME_WITHIN_MS || !this.series) return;
      this.waitingSince = 0;
      if (this.live) void this.playLive();
      else void this.play(this.series, this.index, resumeFrom(this.position()));
    });
    window.addEventListener("offline", () => {
      if (this.series && !a.paused) {
        this.waitingSince = Date.now();
        this.changed();
      }
    });
    const keep = () => this.keepPlace();
    document.addEventListener("visibilitychange", () => { if (document.visibilityState === "hidden") keep(); });
    window.addEventListener("pagehide", keep);
    this.session();
  }

  get playing(): boolean {
    return !this.audio.paused && !this.audio.ended;
  }

  get episode() {
    return this.series?.episodes[this.index] ?? null;
  }

  position(): number {
    return (this.seekTo ?? this.audio.currentTime) * 1000;
  }

  duration(): number {
    const d = this.audio.duration;
    return Number.isFinite(d) ? d * 1000 : (this.episode?.dur ?? 0) * 1000;
  }

  speed(): number {
    return this.host?.memory().speed ?? 1;
  }

  private changed(): void {
    this.host?.changed();
    this.media();
  }

  /** Something that shows the place, kept up as it moves, until it leaves the page. */
  onTick(el: Element, draw: () => void): void {
    this.ticks.add([el, draw]);
  }

  private tick(): void {
    for (const t of this.ticks) {
      if (t[0].isConnected) t[1]();
      else this.ticks.delete(t);
    }
  }

  /** Plays [index] of [series] from [startMs]; over mobile data it asks once a visit, with the size. */
  async play(series: Series, index: number, startMs = 0): Promise<void> {
    if (!(await this.mayUseData(series.episodes[index].size))) return;
    if (this.series && !this.live) this.keepPlace();
    this.live = null;
    this.start(series, index, startMs);
    this.keepPlace(true);
  }

  /** Tunes in to 晝夜六時 at whatever is on now. */
  async playLive(): Promise<void> {
    const spot = catalog.schedule?.at(Date.now());
    if (!spot) return;
    if (!(await this.mayUseData(spot.series.episodes[spot.index].size))) return;
    if (this.series && !this.live) this.keepPlace();
    this.live = spot;
    this.start(spot.series, spot.index, spot.offsetMs);
  }

  private start(series: Series, index: number, startMs: number): void {
    this.series = series;
    this.index = index;
    this.failed = false;
    this.waitingSince = 0;
    this.seekTo = startMs / 1000;
    this.switched = Date.now();
    this.audio.src = audioUrl(series.bucket, series.episodes[index].key);
    void this.audio.play().catch(() => {});
    this.changed();
  }

  private async mayUseData(bytes: number): Promise<boolean> {
    const net = (navigator as unknown as { connection?: { type?: string } }).connection;
    if (net?.type !== "cellular" || this.meteredAsked) return true;
    const yes = await ask(`正在用流動數據。這一集大約 ${Math.max(1, Math.round(bytes / 1_048_576))} MB。`, "繼續", "不了");
    if (yes) this.meteredAsked = true;
    return yes;
  }

  toggle(): void {
    const a = this.audio;
    if (!this.series) return;
    if (this.playing) {
      a.pause();
      return;
    }
    // The channel does not wait: stopped, it is taken up again at whatever is on by then.
    if (this.live) void this.playLive();
    else if (this.failed || this.waitingSince) void this.play(this.series, this.index, resumeFrom(this.position()));
    else void a.play().catch(() => {});
  }

  seek(ms: number): void {
    if (this.live || !this.series) return;
    this.audio.currentTime = Math.max(0, ms / 1000);
    this.tick();
  }

  next(): void {
    if (this.live || !this.series || this.index + 1 >= this.series.episodes.length) return;
    void this.play(this.series, this.index + 1);
  }

  previous(): void {
    if (this.live || !this.series || this.index === 0) return;
    void this.play(this.series, this.index - 1);
  }

  setSpeed(speed: number): void {
    if (this.live) return;
    this.audio.playbackRate = speed;
    this.host?.keep((m) => ({ ...m, speed }));
  }

  /** Stops when the recording that is on ends; it takes the place of a timer, as either one is how it ends. */
  setStopAtEnd(on: boolean): void {
    this.clearSleep();
    this.stopAtEnd = on;
    this.changed();
  }

  /** Stops after [minutes], the last seconds fading; null turns it off. */
  setSleep(minutes: number | null): void {
    this.clearSleep();
    this.stopAtEnd = false;
    if (minutes !== null) {
      const total = minutes * 60_000;
      this.sleepEnds = Date.now() + total;
      this.sleeping = window.setTimeout(() => this.fade(), total - FADE_STEPS * 1000);
    }
    this.changed();
  }

  private fade(): void {
    let step = FADE_STEPS;
    this.fading = window.setInterval(() => {
      step -= 1;
      this.audio.volume = Math.max(0, step / FADE_STEPS);
      if (step > 0) return;
      this.ours = true;
      this.audio.pause();
      this.keepPlace();
      this.clearSleep();
      this.changed();
    }, 1000);
  }

  private clearSleep(): void {
    clearTimeout(this.sleeping);
    clearInterval(this.fading);
    this.audio.volume = 1;
    this.sleepEnds = null;
  }

  /** Ends it: the place is kept, and the bar goes. */
  close(): void {
    this.keepPlace();
    this.clearSleep();
    this.ours = true;
    this.audio.pause();
    this.audio.removeAttribute("src");
    this.audio.load();
    this.series = null;
    this.live = null;
    this.stopAtEnd = false;
    this.waitingSince = 0;
    this.failed = false;
    this.changed();
  }

  private ended(): void {
    const s = this.series;
    if (!s) return;
    this.markHeard();
    if (this.stopAtEnd) {
      this.stopAtEnd = false;
      this.keepPlace();
      this.changed();
      return;
    }
    if (this.live) {
      void this.playLive();
      return;
    }
    // A series plays on through its recordings; heard to its end, its place is the next one's start.
    if (this.index + 1 < s.episodes.length) {
      this.start(s, this.index + 1, 0);
      this.keepPlace(true);
    } else {
      this.keepPlace();
      this.changed();
    }
  }

  /** Where the series was left, written to the account's memory (the channel keeps no place). */
  private keepPlace(now = false): void {
    const s = this.series;
    const e = this.episode;
    if (this.live || !s || !e || !this.host) return;
    this.keptAt = Date.now();
    const pos = now ? (this.seekTo ?? 0) * 1000 : this.position();
    const dur = this.duration();
    const following = s.episodes[this.index + 1];
    const [key, at] = nearEnd(pos, dur) && following ? [following.key, 0] : [e.key, placeToKeep(pos, dur)];
    const kept = this.host.memory().places[s.id];
    if (kept && kept.key === key && Math.abs(kept.at - at) < 1_000 && this.host.memory().last === s.id) return;
    this.host.keep((m) => withPlace(m, s.id, key, at));
  }

  private markHeard(): void {
    const s = this.series;
    const e = this.episode;
    if (this.live || !s || !e || !this.host || !this.marked.add(`${s.id}/${e.key}`)) return;
    if (heard(this.host.memory(), s.id, e.key)) return;
    this.host.keep((m) => withHeard(m, s.id, e.key));
  }

  // The browser's own controls (lock screen, keyboard, headset).

  private session(): void {
    const ms = navigator.mediaSession;
    if (!ms) return;
    ms.setActionHandler("play", () => this.toggle());
    ms.setActionHandler("pause", () => this.toggle());
    ms.setActionHandler("nexttrack", () => (this.live ? void this.playLive() : this.next()));
    ms.setActionHandler("previoustrack", () => this.previous());
    try {
      ms.setActionHandler("seekto", (d) => { if (d.seekTime !== undefined) this.seek(d.seekTime * 1000); });
    } catch {
      // A browser without seeking from its controls seeks on the page.
    }
  }

  private media(): void {
    const ms = navigator.mediaSession;
    const s = this.series;
    const e = this.episode;
    if (!ms) return;
    if (!s || !e) {
      ms.metadata = null;
      return;
    }
    const record = this.live ? LIVE_RECORD : recordOf(s.id, s.cat);
    const art = new URL(labelUrl(record.label), location.href).href;
    ms.metadata = new MediaMetadata({ title: t(e.title), artist: t(s.title), album: this.live ? "晝夜六時" : "蓮寶 · 聽", artwork: [{ src: art, sizes: "512x512", type: "image/jpeg" }] });
    ms.playbackState = this.playing ? "playing" : "paused";
  }
}

export const player = new Player();

// The record: black vinyl drawn by the page, the painted label at its middle turned its own way, the light on it still.

const discs = new Map<string, HTMLElement>();

function disc(record: Record_, size: number, place: string, turning: boolean): HTMLElement {
  const key = `${place}:${record.label}:${size}`;
  let el = discs.get(key);
  if (!el) {
    el = h("span", { class: "disc", style: `--size:${size}px`, "aria-hidden": "true" },
      h("span", { class: "spin" }, h("span", { class: "grooves" }),
        h("img", { class: "label", src: labelUrl(record.label), alt: "", style: `transform:rotate(${record.turn}deg)` })),
      h("span", { class: "sheen" }));
    discs.set(key, el);
  }
  el.firstElementChild!.classList.toggle("on", turning);
  return el;
}

const isOn = (s: Series) => !player.live && player.series?.id === s.id;

// Titles of series and recordings lettered as the reader chose for scripture (經文繁簡), as the app's 聽 letters them.
let L: Lettering = AS_PUBLISHED;
const t = (x: string) => L.text(x);

// The pages.

export function listenPage(host: ListenHost): HTMLElement {
  player.host = host;
  L = letteringFor(host.changed);
  catalog.load(host.changed);
  const all = catalog.series;
  if (!all) {
    return h("section", { class: "listen" }, catalog.failed
      ? h("div", { class: "empty" }, h("p", {}, "連不上網，等一下再試試。"), h("button", { class: "pill", onclick: () => catalog.load(host.changed) }, "重試"))
      : h("p", { class: "hint loading" }, "……"));
  }
  const w = host.where;
  if (w.at === "player" && player.series) return playerView(host);
  const series = w.at === "series" ? catalog.find(w.series) : null;
  return series ? seriesView(host, series) : wallView(host, all);
}

function wallView(host: ListenHost, all: Series[]): HTMLElement {
  const memory = host.memory();
  const rows: (HTMLElement | null)[] = [liveCard(host)];
  // Where a series was left, unless that very series is on (the bar holds it).
  const left = catalog.find(memory.last);
  const place = left ? memory.places[left.id] : undefined;
  const index = place && left ? left.episodes.findIndex((e) => e.key === place.key) : -1;
  if (left && place && index >= 0 && !isOn(left)) {
    const r = recordOf(left.id, left.cat);
    rows.push(h("button", { class: "goOn", onclick: () => void player.play(left, index, resumeFrom(place.at)) },
      disc(r, 48, `go:${left.id}`, false),
      h("span", { class: "words" }, h("small", {}, "接著聽"), h("strong", {}, t(left.title)),
        h("span", {}, `${t(left.episodes[index].title)}${place.at > 0 ? `　聽到 ${clock(place.at)}` : ""}`))));
  }
  const kinds = new Map<string, Series[]>();
  for (const s of all) kinds.set(s.cat, [...(kinds.get(s.cat) ?? []), s]);
  for (const [kind, members] of kinds) {
    rows.push(h("h2", { class: "kind" }, t(kind) || "其他"));
    rows.push(h("div", { class: "albums" }, ...members.map((s) => {
      const r = recordOf(s.id, s.cat);
      return h("button", { class: "album", onclick: () => host.go({ at: "series", series: s.id }) },
        h("img", { class: "round", src: labelUrl(r.label), alt: "", style: `transform:rotate(${r.turn}deg)` }),
        h("span", { class: "name" }, t(s.title)),
        h("span", { class: "meta" }, `${s.episodes.length} 集 · ${length(s.totalDur)}`));
    })));
  }
  return h("section", { class: "listen" }, ...rows);
}

/** Each watch's painting of the birds of 晝夜六時, in the order of WATCHES (the app's `listen_mural_*`). */
const WATCH_MURALS = ["dawn", "noon", "dusk", "evening", "midnight", "late"];

/** 晝夜六時, the channel that is always on: which watch of the day it is and what is on; a tap tunes in. */
function liveCard(host: ListenHost): HTMLElement | null {
  const spot = catalog.schedule?.at(Date.now());
  if (!spot) return null;
  const on = player.live !== null;
  const now = h("span", {}, `${t(spot.series.title)} · ${t(spot.series.episodes[spot.index].title)}`);
  const card = h("button", { class: "liveCard", onclick: () => {
    if (on) host.go({ at: "player", series: null });
    else void player.playLive().then(() => { if (player.live) host.go({ at: "player", series: null }); });
  } },
    // The watch's own painting, as the app's channel has it (ListenDaily's WATCH_MURALS): behind the words, faded to them.
    h("img", { class: "liveMural", src: `murals/listen_${WATCH_MURALS[spot.watch]}.jpg`, alt: "", decoding: "async" }),
    disc(LIVE_RECORD, 72, "live:card", on && player.playing),
    h("span", { class: "words" }, h("small", {}, "晝夜六時 · 24 小時"), h("strong", {}, WATCHES[spot.watch]), now));
  return card;
}

function seriesView(host: ListenHost, s: Series): HTMLElement {
  const memory = host.memory();
  const r = recordOf(s.id, s.cat);
  const place = memory.places[s.id];
  const rows = s.episodes.map((e, i) => {
    const on = isOn(s) && player.index === i;
    const kept = place && place.key === e.key && place.at > 0 && !on ? place.at : null;
    const mark = on ? h("span", { class: "state" }, player.playing ? "❚❚" : "▶") : heard(memory, s.id, e.key) ? h("span", { class: "heard", title: "聽完了" }, "✓") : null;
    return h("li", {}, h("button", { class: on ? "episode on" : "episode", "aria-current": on ? "true" : "false", onclick: () => {
      if (on) player.toggle();
      else void player.play(s, i, kept !== null ? resumeFrom(kept) : 0);
    } },
      h("span", { class: "words" }, h("strong", {}, t(e.title)), h("small", {}, kept !== null ? `聽到 ${clock(kept)}` : length(e.dur))),
      mark));
  });
  const list = h("ol", { class: "episodes" }, ...rows);
  // A series already begun opens on the recording it was left at.
  const at = place ? s.episodes.findIndex((e) => e.key === place.key) : -1;
  if (at > 2) requestAnimationFrame(() => list.children[at]?.scrollIntoView({ block: "center" }));
  return h("section", { class: "listen" },
    h("div", { class: "readBar" }, h("button", { class: "pill", onclick: () => host.go({ at: "wall", series: null }) }, "‹ 聽")),
    h("div", { class: "albumHead" },
      disc(r, 200, `series:${s.id}`, isOn(s) && player.playing),
      h("h2", {}, t(s.title)),
      h("p", { class: "hint" }, `${paintingName(r.label)}　·　${s.episodes.length} 集 · ${length(s.totalDur)}`)),
    list);
}

function playerView(host: ListenHost): HTMLElement {
  const s = player.series!;
  const e = player.episode!;
  const live = player.live;
  const r = live ? LIVE_RECORD : recordOf(s.id, s.cat);
  const back = () => host.go(live ? { at: "wall", series: null } : { at: "series", series: s.id });
  const state = player.waitingSince ? h("p", { class: "hint" }, "網絡斷了，回來就接著播。")
    : player.failed ? h("p", { class: "trouble" }, "沒有播出來。", h("button", { class: "pill small", onclick: () => player.toggle() }, "重試")) : null;
  const playButton = h("button", { class: "play", "aria-label": player.playing ? "暫停" : "播放", onclick: () => player.toggle() }, player.playing ? "❚❚" : "▶");
  const parts: (HTMLElement | null)[] = [
    h("div", { class: "readBar" }, h("button", { class: "pill", onclick: back }, live ? "‹ 聽" : `‹ ${t(s.title)}`), h("span", { class: "grow" }),
      h("button", { class: "icon small", "aria-label": "關閉播放", onclick: () => { player.close(); back(); } }, "✕")),
    h("div", { class: "albumHead" },
      disc(r, 240, live ? "live:player" : `series:${s.id}`, player.playing),
      live ? h("p", { class: "hint" }, `晝夜六時 · ${WATCHES[watchOf(chinaHour(Date.now()))]}`) : null,
      h("h2", {}, t(e.title)),
      h("p", { class: "hint" }, t(s.title))),
    state,
  ];
  if (live) {
    parts.push(h("div", { class: "controls" }, playButton));
    parts.push(timetable());
  } else {
    parts.push(timelineOf(), h("div", { class: "controls" },
      h("button", { class: "icon", "aria-label": "上一集", disabled: player.index === 0, onclick: () => player.previous() }, "⏮"),
      playButton,
      h("button", { class: "icon", "aria-label": "下一集", disabled: player.index + 1 >= s.episodes.length, onclick: () => player.next() }, "⏭")));
    parts.push(h("div", { class: "choices" },
      h("div", { class: "views small", role: "group", "aria-label": "播放速度" }, ...LISTEN_SPEEDS.map((v) => {
        const on = player.speed() === v;
        return h("button", { class: on ? "tab on" : "tab", "aria-pressed": String(on), onclick: () => player.setSpeed(v) }, speedWords(v));
      }))));
  }
  parts.push(h("div", { class: "choices" }, sleepChoice()));
  if (!live) parts.push(h("h3", {}, "全部集數"), recordings(s));
  return h("section", { class: "listen player" }, ...parts);
}

/** The place: a line to draw along, the time gone and the time it lasts, kept up as it plays. */
function timelineOf(): HTMLElement {
  const range = h("input", { type: "range", min: "0", step: "1", "aria-label": "播放位置", class: "place" }) as HTMLInputElement;
  const at = h("span", {});
  const total = h("span", {});
  let held = false;
  const draw = () => {
    const d = player.duration();
    range.max = String(Math.max(1, Math.floor(d / 1000)));
    if (!held) range.value = String(Math.floor(player.position() / 1000));
    at.textContent = clock(held ? Number(range.value) * 1000 : player.position());
    total.textContent = clock(d);
  };
  range.addEventListener("input", () => {
    held = true;
    at.textContent = clock(Number(range.value) * 1000);
  });
  range.addEventListener("change", () => {
    held = false;
    player.seek(Number(range.value) * 1000);
  });
  const el = h("div", { class: "timeline" }, range, h("div", { class: "times" }, at, total));
  draw();
  player.onTick(el, draw);
  return el;
}

function sleepChoice(): HTMLElement {
  const left = player.sleepEnds ? Math.max(1, Math.ceil((player.sleepEnds - Date.now()) / 60_000)) : null;
  const choice = (label: string, on: boolean, act: () => void) =>
    h("button", { class: on ? "tab on" : "tab", "aria-pressed": String(on), onclick: act }, label);
  return h("div", { class: "views small", role: "group", "aria-label": "定時停止" },
    choice(left ? `還有 ${left} 分鐘` : "不定時", left === null && !player.stopAtEnd, () => player.setSleep(null)),
    player.live ? null : choice("這一集播完停", player.stopAtEnd, () => player.setStopAtEnd(!player.stopAtEnd)),
    ...SLEEP_MINUTES.map((m) => choice(`${m} 分鐘`, false, () => player.setSleep(m))));
}

function recordings(s: Series): HTMLElement {
  const memory = player.host?.memory();
  return h("ol", { class: "episodes" }, ...s.episodes.map((e, i) => {
    const on = player.index === i;
    return h("li", {}, h("button", { class: on ? "episode on" : "episode", "aria-current": on ? "true" : "false", onclick: () => (on ? player.toggle() : void player.play(s, i)) },
      h("span", { class: "words" }, h("strong", {}, t(e.title)), h("small", {}, length(e.dur))),
      on ? h("span", { class: "state" }, player.playing ? "❚❚" : "▶") : memory && heard(memory, s.id, e.key) ? h("span", { class: "heard", title: "聽完了" }, "✓") : null));
  }));
}

/** The watch that is on with what is on now and what follows, then the five watches after it, each at its hour here. */
function timetable(): HTMLElement {
  const schedule = catalog.schedule;
  if (!schedule) return h("div", {});
  const now = Date.now();
  const day = schedule.ahead(now);
  const first = schedule.from(now, AHEAD);
  const at = (ms: number) => new Date(ms).toLocaleTimeString("zh-TW", { hour: "2-digit", minute: "2-digit", hour12: false });
  return h("div", { class: "timetable" },
    h("h3", {}, "時刻表"),
    h("ol", { class: "episodes" },
      ...first.map((spot, k) => h("li", { class: k === 0 ? "now" : "" }, h("span", { class: "words" },
        h("small", {}, k === 0 ? "正在播" : ""), h("strong", {}, t(spot.series.episodes[spot.index].title)), h("small", {}, t(spot.series.title))))),
      ...day.slice(1).map((w) => h("li", {}, h("span", { class: "words" },
        h("small", {}, `${at(w.from)}　${WATCHES[w.spot.watch]}`), h("strong", {}, t(w.spot.series.episodes[w.spot.index].title)), h("small", {}, t(w.spot.series.title)))))));
}

/** The small bar at the foot while something is on: its disc, what it is, play or pause, and close. */
export function listenBar(host: ListenHost): HTMLElement | null {
  player.host = host;
  L = letteringFor(host.changed);
  const s = player.series;
  const e = player.episode;
  if (!s || !e) return null;
  const r = player.live ? LIVE_RECORD : recordOf(s.id, s.cat);
  const open = () => host.go({ at: "player", series: s.id });
  return h("div", { class: "listenBar", role: "region", "aria-label": "正在播放" },
    h("button", { class: "what", onclick: open },
      disc(r, 40, player.live ? "live:bar" : `bar:${s.id}`, player.playing),
      h("span", { class: "words" }, h("strong", {}, t(e.title)), h("small", {}, player.live ? `晝夜六時 · ${t(s.title)}` : t(s.title)))),
    h("button", { class: "icon", "aria-label": player.playing ? "暫停" : "播放", onclick: () => player.toggle() }, player.playing ? "❚❚" : "▶"),
    h("button", { class: "icon small", "aria-label": "關閉播放", onclick: () => player.close() }, "✕"));
}
