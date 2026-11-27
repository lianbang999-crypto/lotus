// The week and the day as the app's Timeline: seven columns or one over a band of what has no hour, and 24 hours
// with a ruler, overlapping items side by side (`timelineBlocks`), each as long as it lasts, a line at now, and a
// tap on an empty half hour adding there. A stretch is one bar through its days in the band.

import { BLOCK_MINUTES } from "./agenda.ts";
import { type Day, isoOf, weekday, ymd } from "./days.ts";
import { type Journal, type Occurrence, clock, colorOf, lunarLabel, onShade } from "./journal.ts";
import { h } from "./ui.ts";

/** One hour's height, in px. */
export const HOUR_PX = 48;
const WEEKDAYS = ["一", "二", "三", "四", "五", "六", "日"];

export type Block = { o: Occurrence; lane: number; lanes: number };

const endOf = (o: Occurrence) => Math.min(o.item.endTime ?? o.item.time! + BLOCK_MINUTES, 24 * 60);

/**
 * Items that overlap stand side by side, each in the first place free; a run of overlapping items shares one width,
 * so that a block does not change width along its run. Only timed items. As the app's `timelineBlocks`.
 */
export function timelineBlocks(items: Occurrence[]): Block[] {
  const timed = items.filter((o) => o.item.time !== null).sort((a, b) => a.item.time! - b.item.time! || a.item.createdAt - b.item.createdAt);
  const out: Block[] = [];
  let run: { o: Occurrence; lane: number }[] = [];
  let runEnd = -Infinity;
  let laneEnds: number[] = [];
  const finish = () => {
    for (const r of run) out.push({ o: r.o, lane: r.lane, lanes: laneEnds.length });
    run = [];
    laneEnds = [];
  };
  for (const o of timed) {
    const start = o.item.time!;
    if (start >= runEnd) {
      finish();
      runEnd = start;
    }
    const end = endOf(o);
    const free = laneEnds.findIndex((e) => e <= start);
    const lane = free >= 0 ? free : laneEnds.length;
    if (free >= 0) laneEnds[free] = end;
    else laneEnds.push(end);
    run.push({ o, lane });
    runEnd = Math.max(runEnd, end);
  }
  finish();
  return out;
}

/** Where the hours open: two hours before now (not before 7), or higher, at the earliest item shown. */
export function openingHour(nowMinute: number, earliest: number | null): number {
  const atNow = Math.max(7, Math.floor(nowMinute / 60) - 2);
  return earliest !== null ? Math.min(atNow, Math.floor(earliest / 60)) : atNow;
}

export type TimelineHost = {
  today: Day;
  selected: Day;
  colorOf(o: Occurrence): string;
  onDay(d: Day): void;
  onItem(o: Occurrence): void;
  onTick(o: Occurrence): void;
  onHour(d: Day, minute: number): void;
};

function dayHead(j: Journal, d: Day, host: TimelineHost): HTMLElement {
  const t = ymd(d);
  const wd = weekday(d);
  const label = j.lunarShown ? lunarLabel(d, j.fastDays, j.lunarEveryDay) : null;
  return h("button", {
    class: ["tlDay", d === host.today ? "today" : "", d === host.selected ? "chosen" : ""].join(" ").trim(),
    "aria-label": `${t.m}月${t.d}日 週${WEEKDAYS[wd - 1]}`,
    onclick: () => host.onDay(d),
  },
  h("small", { class: wd === 7 ? "sun" : wd === 6 ? "sat" : "" }, WEEKDAYS[wd - 1]),
  h("strong", {}, String(t.d)),
  label?.text ? h("span", { class: label.holy ? "lunar holy" : "lunar" }, label.text) : null);
}

function bandItem(o: Occurrence, host: TimelineHost): HTMLElement {
  const color = host.colorOf(o);
  const title = o.item.title || "（無標題）";
  if (o.item.type === "event") {
    return h("button", { class: "band bar", style: `background:${color};color:${onShade(color)}`, onclick: () => host.onItem(o) }, title);
  }
  return h("div", { class: o.done ? "band ring done" : "band ring" },
    h("button", { class: o.done ? "mark ring ticked" : "mark ring", style: `border-color:${color}`, role: "checkbox", "aria-checked": o.done ? "true" : "false",
      "aria-label": o.done ? `${title}，做完了` : `${title}，還沒做`, onclick: () => host.onTick(o) }),
    h("button", { class: "open", onclick: () => host.onItem(o) }, title));
}

/**
 * The days [days] (seven, or one) as hours. [scroll] is where the hours stand (kept across a redraw); [onScroll]
 * hears where the user takes them.
 */
export function timeline(j: Journal, days: Day[], host: TimelineHost, scroll: number | null, onScroll: (top: number) => void): HTMLElement {
  const first = days[0];
  const last = days[days.length - 1];
  const occ = j.occurrences(first, last);
  const cols = days.length;

  // The band: stretches as one bar each, on lanes of their own, then each day's untimed items under them.
  const band = h("div", { class: "tlBand", style: `grid-template-columns:repeat(${cols},1fr)` });
  const stretches = new Map<string, { o: Occurrence; a: number; b: number }>();
  const untimed: Occurrence[] = [];
  for (const o of occ) {
    if (o.item.endDate) {
      const s = stretches.get(o.item.id);
      const i = o.day - first;
      if (s) s.b = Math.max(s.b, i);
      else stretches.set(o.item.id, { o, a: i, b: i });
    } else if (o.item.time === null) untimed.push(o);
  }
  const laneEnds: number[] = [];
  let lanes = 0;
  for (const s of [...stretches.values()].sort((x, y) => x.a - y.a || y.b - x.b)) {
    let lane = laneEnds.findIndex((e) => e < s.a);
    if (lane < 0) { lane = laneEnds.length; laneEnds.push(s.b); } else laneEnds[lane] = s.b;
    lanes = Math.max(lanes, lane + 1);
    const el = bandItem(s.o, host);
    el.style.cssText += `;grid-column:${s.a + 1} / ${s.b + 2};grid-row:${lane + 1}`;
    band.append(el);
  }
  const perDay = new Map<number, number>();
  for (const o of untimed) {
    const i = o.day - first;
    const k = perDay.get(i) ?? 0;
    perDay.set(i, k + 1);
    const el = bandItem(o, host);
    el.style.cssText += `;grid-column:${i + 1};grid-row:${lanes + k + 1}`;
    band.append(el);
  }
  if (band.childElementCount === 0) band.append(h("span", { class: "tlEmpty", style: `grid-column:1 / ${cols + 1}` }));

  // The hours.
  const ruler = h("div", { class: "tlRuler" }, ...Array.from({ length: 24 }, (_, hr) => h("span", { style: `top:${hr * HOUR_PX}px` }, hr === 0 ? "" : `${hr}:00`)));
  const now = new Date();
  const nowMinute = now.getHours() * 60 + now.getMinutes();
  const columns = days.map((d) => {
    const col = h("div", { class: d === host.today ? "tlCol today" : "tlCol", role: "group", "aria-label": `${ymd(d).m}月${ymd(d).d}日的時間`,
      onclick: (e: Event) => {
        if (e.target !== col) return;
        const y = (e as MouseEvent).offsetY;
        host.onHour(d, Math.max(0, Math.min(23 * 60 + 30, Math.floor(y / (HOUR_PX / 2)) * 30)));
      } });
    for (const b of timelineBlocks(occ.filter((o) => o.day === d && !o.item.endDate))) {
      const o = b.o;
      const start = o.item.time!;
      const end = endOf(o);
      const color = host.colorOf(o);
      const title = o.item.title || "（無標題）";
      const style = `top:${(start / 60) * HOUR_PX}px;height:${Math.max(20, ((end - start) / 60) * HOUR_PX - 2)}px;` +
        `left:calc(${(b.lane / b.lanes) * 100}% + 1px);width:calc(${100 / b.lanes}% - 2px);` +
        (o.item.type === "event" ? `background:${color};color:${onShade(color)}` : `border-color:${color}`);
      col.append(h("div", { class: o.item.type === "event" ? "block event" : o.done ? "block todo done" : "block todo", style },
        o.item.type === "todo" ? h("button", { class: o.done ? "mark ring ticked" : "mark ring", style: `border-color:${color}`, role: "checkbox",
          "aria-checked": o.done ? "true" : "false", "aria-label": o.done ? `${title}，做完了` : `${title}，還沒做`, onclick: () => host.onTick(o) }) : null,
        h("button", { class: "open", "aria-label": `${clock(start)}${o.item.endTime !== null ? `–${clock(end)}` : ""}，${title}`, onclick: () => host.onItem(o) },
          h("span", { class: "time" }, clock(start)), " ", title)));
    }
    if (d === host.today) col.append(h("div", { class: "nowLine", style: `top:${(nowMinute / 60) * HOUR_PX}px`, "aria-hidden": "true" }));
    return col;
  });
  const hours = h("div", { class: "tlHours", style: `height:${24 * HOUR_PX}px;grid-template-columns:40px repeat(${cols},1fr)` }, ruler, ...columns);
  const pane = h("div", { class: "tlScroll", onscroll: () => onScroll(pane.scrollTop) }, hours);
  const earliest = occ.filter((o) => o.item.time !== null && !o.item.endDate).map((o) => o.item.time!).reduce<number | null>((m, t) => (m === null || t < m ? t : m), null);
  requestAnimationFrame(() => {
    pane.scrollTop = scroll ?? Math.max(0, openingHour(nowMinute, earliest) * HOUR_PX - 12);
  });
  return h("section", { class: cols === 1 ? "timeline one" : "timeline", "aria-label": cols === 1 ? `${ymd(first).m}月${ymd(first).d}日` : `${isoOf(first)} 起的一週` },
    h("div", { class: "tlHead", style: `grid-template-columns:40px repeat(${cols},1fr)` }, h("span", {}), ...days.map((d) => dayHead(j, d, host))),
    h("div", { class: "tlBandRow" }, h("span", { class: "tlBandLabel" }), band),
    pane);
}
