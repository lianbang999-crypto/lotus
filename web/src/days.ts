// Days as the app counts them: a plain local date (yyyy-mm-dd, no hour, no zone), the lunar calendar from the Hong
// Kong Observatory's table, the holy and fast days, and when a to-do or event occurs. Ported from the app's
// core/Lunar.kt, core/HolyDays.kt and core/Recurrence.kt, and held to them by web/test/days.test.ts.

/** A day as days since 1970-01-01, so that adding and comparing are plain arithmetic. */
export type Day = number;

export function dayOf(iso: string): Day {
  const [y, m, d] = iso.split("-").map(Number);
  return Math.round(Date.UTC(y, m - 1, d) / 86_400_000);
}

export function isoOf(day: Day): string {
  return new Date(day * 86_400_000).toISOString().slice(0, 10);
}

/** Today as this computer's clock and zone say. */
export function today(now = new Date()): Day {
  return Math.round(Date.UTC(now.getFullYear(), now.getMonth(), now.getDate()) / 86_400_000);
}

export function ymd(day: Day): { y: number; m: number; d: number } {
  const t = new Date(day * 86_400_000);
  return { y: t.getUTCFullYear(), m: t.getUTCMonth() + 1, d: t.getUTCDate() };
}

export function dayFrom(y: number, m: number, d: number): Day {
  return Math.round(Date.UTC(y, m - 1, d) / 86_400_000);
}

/** 1 for Monday to 7 for Sunday, as java.time counts. */
export function weekday(day: Day): number {
  return ((((day + 3) % 7) + 7) % 7) + 1;
}

export function monthLength(y: number, m: number): number {
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
}

function isLeapYear(y: number): boolean {
  return (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0;
}

// The lunar calendar

export type LunarDate = { year: number; month: number; day: number; leap: boolean };
export type LunarMonth = { month: number; leap: boolean; first: Day; length: number };

const MONTHS = ["正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二"];
const DAYS = [
  "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
  "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
  "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
];

export function lunarMonthName(d: LunarDate): string {
  return (d.leap ? "閏" : "") + MONTHS[d.month - 1] + "月";
}

export function lunarDayName(d: LunarDate): string {
  return DAYS[d.day - 1];
}

export const FIRST_YEAR = 1900;
export const LAST_YEAR = 2100;

/**
 * Per lunar year from 1900: bit i set when the i-th month in order has 30 days; bits 13–16 the number of the month
 * the leap month follows (0 for none). The same table as the app's `Lunar.YEARS`.
 */
export const YEARS = [
  0x116d2, 0x00752, 0x00ea5, 0x0b64a, 0x0064b, 0x00a9b, 0x09556, 0x0056a, 0x00b59, 0x05752,
  0x00752, 0x0db25, 0x00b25, 0x00a4b, 0x0b4ab, 0x002ad, 0x0056b, 0x04b69, 0x00da9, 0x0fd92,
  0x00e92, 0x00d25, 0x0ba4d, 0x00a56, 0x002b6, 0x095b5, 0x006d4, 0x00ea9, 0x05e92, 0x00e92,
  0x0cd26, 0x0052b, 0x00a57, 0x0b2b6, 0x00b5a, 0x006d4, 0x06ec9, 0x00749, 0x0f693, 0x00a93,
  0x0052b, 0x0ca5b, 0x00aad, 0x0056a, 0x09b55, 0x00ba4, 0x00b49, 0x05a93, 0x00a95, 0x0f52d,
  0x00536, 0x00aad, 0x0b5aa, 0x005b2, 0x00da5, 0x07d4a, 0x00d4a, 0x10a95, 0x00a97, 0x00556,
  0x0cab5, 0x00ad5, 0x006d2, 0x08ea5, 0x00ea5, 0x0064a, 0x06c97, 0x00a9b, 0x0f55a, 0x0056a,
  0x00b69, 0x0b752, 0x00b52, 0x00b25, 0x0964b, 0x00a4b, 0x114ab, 0x002ad, 0x0056d, 0x0cb69,
  0x00da9, 0x00d92, 0x09d25, 0x00d25, 0x15a4d, 0x00a56, 0x002b6, 0x0c5b5, 0x006d5, 0x00ea9,
  0x0be92, 0x00e92, 0x00d26, 0x06a56, 0x00a57, 0x114d6, 0x0035a, 0x006d5, 0x0b6c9, 0x00749,
  0x00693, 0x0952b, 0x0052b, 0x00a5b, 0x0555a, 0x0056a, 0x0fb55, 0x00ba4, 0x00b49, 0x0ba93,
  0x00a95, 0x0052d, 0x08aad, 0x00ab5, 0x135aa, 0x005d2, 0x00da5, 0x0dd4a, 0x00d4a, 0x00c95,
  0x0952e, 0x00556, 0x00ab5, 0x055b2, 0x006d2, 0x0cea5, 0x00725, 0x0064b, 0x0ac97, 0x00cab,
  0x0055a, 0x06ad6, 0x00b69, 0x17752, 0x00b52, 0x00b25, 0x0da4b, 0x00a4b, 0x004ab, 0x0a55b,
  0x005ad, 0x00b6a, 0x05b52, 0x00d92, 0x0fd25, 0x00d25, 0x00a55, 0x0b4ad, 0x004b6, 0x005b5,
  0x06daa, 0x00ec9, 0x11e92, 0x00e92, 0x00d26, 0x0ca56, 0x00a57, 0x00556, 0x086d5, 0x00755,
  0x00749, 0x06e93, 0x00693, 0x0f52b, 0x0052b, 0x00a5b, 0x0b55a, 0x0056a, 0x00b65, 0x0974a,
  0x00b4a, 0x11a95, 0x00a95, 0x0052d, 0x0caad, 0x00ab5, 0x005aa, 0x08ba5, 0x00da5, 0x00d4a,
  0x07c95, 0x00c96, 0x0f94e, 0x00556, 0x00ab5, 0x0b5b2, 0x006d2, 0x00ea5, 0x08e4a, 0x0068b,
  0x10c97, 0x004ab, 0x0055b, 0x0cad6, 0x00b6a, 0x00752, 0x09725, 0x00b45, 0x00a8b, 0x0549b,
  0x004ab,
];

const monthCount = (i: number) => (YEARS[i] >> 13 !== 0 ? 13 : 12);

/** 正月初一 of each year from 1900, and the day after the table's end. */
const STARTS: Day[] = (() => {
  const s = [dayFrom(1900, 1, 31)];
  for (let i = 0; i < YEARS.length; i++) {
    let n = 0;
    for (let k = 0; k < monthCount(i); k++) n += (YEARS[i] >> k) & 1 ? 30 : 29;
    s.push(s[i] + n);
  }
  return s;
})();

const made: (LunarMonth[] | undefined)[] = [];

/** The months of lunar [year] in order, leap month included; empty outside the table. */
export function lunarMonths(year: number): LunarMonth[] {
  const i = year - FIRST_YEAR;
  if (i < 0 || i >= YEARS.length) return [];
  const known = made[i];
  if (known) return known;
  const leap = YEARS[i] >> 13;
  let first = STARTS[i];
  const out: LunarMonth[] = [];
  for (let k = 0; k < monthCount(i); k++) {
    const isLeap = leap !== 0 && k === leap;
    const number = leap !== 0 && k >= leap ? k : k + 1;
    const length = (YEARS[i] >> k) & 1 ? 30 : 29;
    out.push({ month: number, leap: isLeap, first, length });
    first += length;
  }
  made[i] = out;
  return out;
}

/** The lunar date of [day], or null outside 1900–2100. */
export function lunarOf(day: Day): (LunarDate & { length: number }) | null {
  if (day < STARTS[0] || day >= STARTS[STARTS.length - 1]) return null;
  let lo = 0;
  let hi = STARTS.length - 1;
  while (hi - lo > 1) {
    const mid = (lo + hi) >> 1;
    if (STARTS[mid] <= day) lo = mid;
    else hi = mid;
  }
  const months = lunarMonths(FIRST_YEAR + lo);
  let m = months[0];
  for (const x of months) if (x.first <= day) m = x;
  return { year: FIRST_YEAR + lo, month: m.month, day: day - m.first + 1, leap: m.leap, length: m.length };
}

/** Day [day] of lunar [month] of [year]; a 30th asked of a 29-day month gives its last day. Null when there is no such month. */
export function lunarToDay(year: number, month: number, day: number, leap = false): Day | null {
  const m = lunarMonths(year).find((x) => x.month === month && x.leap === leap);
  return m ? m.first + Math.min(day, m.length) - 1 : null;
}

// Holy days and fast days

export type HolyDay = { name: string; short: string };

const HOLY = new Map<string, HolyDay>([
  ["1-1", { name: "彌勒菩薩聖誕", short: "彌勒聖誕" }],
  ["1-6", { name: "定光佛聖誕", short: "定光佛誕" }],
  ["2-8", { name: "釋迦牟尼佛出家日", short: "釋迦出家" }],
  ["2-15", { name: "釋迦牟尼佛涅槃日", short: "釋迦涅槃" }],
  ["2-19", { name: "觀世音菩薩聖誕", short: "觀音聖誕" }],
  ["2-21", { name: "普賢菩薩聖誕", short: "普賢聖誕" }],
  ["3-16", { name: "準提菩薩聖誕", short: "準提聖誕" }],
  ["4-4", { name: "文殊菩薩聖誕", short: "文殊聖誕" }],
  ["4-8", { name: "釋迦牟尼佛聖誕（浴佛節）", short: "浴佛節" }],
  ["4-28", { name: "藥王菩薩聖誕", short: "藥王聖誕" }],
  ["5-13", { name: "伽藍菩薩聖誕", short: "伽藍聖誕" }],
  ["6-3", { name: "韋馱菩薩聖誕", short: "韋馱聖誕" }],
  ["6-19", { name: "觀世音菩薩成道日", short: "觀音成道" }],
  ["7-13", { name: "大勢至菩薩聖誕", short: "勢至聖誕" }],
  ["7-15", { name: "盂蘭盆節（佛歡喜日）", short: "盂蘭盆" }],
  ["7-24", { name: "龍樹菩薩聖誕", short: "龍樹聖誕" }],
  ["7-30", { name: "地藏菩薩聖誕", short: "地藏聖誕" }],
  ["8-22", { name: "燃燈佛聖誕", short: "燃燈佛誕" }],
  ["9-19", { name: "觀世音菩薩出家日", short: "觀音出家" }],
  ["9-30", { name: "藥師佛聖誕", short: "藥師佛誕" }],
  ["10-5", { name: "達摩祖師聖誕", short: "達摩祖誕" }],
  ["11-4", { name: "印光大師往生紀念日", short: "印祖往生" }],
  ["11-17", { name: "阿彌陀佛聖誕", short: "彌陀聖誕" }],
  ["12-8", { name: "釋迦牟尼佛成道日（臘八）", short: "釋迦成道" }],
  ["12-12", { name: "印光大師誕辰", short: "印祖誕辰" }],
  ["12-23", { name: "監齋菩薩聖誕", short: "監齋聖誕" }],
  ["12-29", { name: "華嚴菩薩聖誕", short: "華嚴聖誕" }],
]);

/** The holy day on [day], if any: in the regular month only, a 30th kept on the 29th of a short month. */
export function holyDayOn(day: Day): HolyDay | null {
  const d = lunarOf(day);
  if (!d || d.leap) return null;
  const own = HOLY.get(`${d.month}-${d.day}`);
  if (own) return own;
  return d.length === 29 && d.day === 29 ? (HOLY.get(`${d.month}-30`) ?? null) : null;
}

export type FastDays = "None" | "Six" | "Ten";

export function isFastDay(day: Day, kind: FastDays): boolean {
  if (kind === "None") return false;
  const d = lunarOf(day);
  if (!d) return false;
  const fromEnd = d.length - d.day;
  if (kind === "Six") return [8, 14, 15, 23].includes(d.day) || fromEnd <= 1;
  return [1, 8, 14, 15, 18, 23, 24].includes(d.day) || fromEnd <= 2;
}

/** 佛曆, as Chinese Buddhist calendars print it. */
export function buddhistYear(year: number): number {
  return year + 544;
}

// When a to-do or event occurs

export type Repeat = "None" | "Daily" | "Weekly" | "Monthly" | "Yearly" | "LunarMonthly" | "LunarTwiceMonthly" | "LunarYearly";

export type Schedule = { start: Day; repeat: Repeat; until: Day | null };

/** The first occurrence on or after [day], or null. A monthly 31st skips short months; a yearly 29 February waits for a leap year. */
export function nextOnOrAfter(s: Schedule, day: Day): Day | null {
  const from = Math.max(day, s.start);
  let next: Day | null = null;
  switch (s.repeat) {
    case "None":
      next = s.start >= from ? s.start : null;
      break;
    case "Daily":
      next = from;
      break;
    case "Weekly":
      next = from + ((weekday(s.start) - weekday(from) + 7) % 7);
      break;
    case "Monthly": {
      const st = ymd(s.start);
      let { y, m } = ymd(from);
      for (let i = 0; i < 13 && next === null; i++) {
        if (st.d <= monthLength(y, m)) {
          const d = dayFrom(y, m, st.d);
          if (d >= from) next = d;
        }
        m++;
        if (m > 12) {
          m = 1;
          y++;
        }
      }
      break;
    }
    case "Yearly": {
      const st = ymd(s.start);
      const fy = ymd(from).y;
      for (let y = fy; y <= fy + 8; y++) {
        if (st.m === 2 && st.d === 29 && !isLeapYear(y)) continue;
        const d = dayFrom(y, st.m, st.d);
        if (d >= from) {
          next = d;
          break;
        }
      }
      break;
    }
    case "LunarMonthly": {
      const sl = lunarOf(s.start);
      const fl = lunarOf(from);
      if (!sl || !fl) break;
      // Lunar months in order from the one holding [from], leap months included; three are enough.
      const months: LunarMonth[] = [];
      for (let y = fl.year; y <= LAST_YEAR && months.length < 3; y++) {
        for (const m of lunarMonths(y)) if (m.first + m.length - 1 >= from && months.length < 3) months.push(m);
      }
      for (const m of months) {
        const d = m.first + Math.min(sl.day, m.length) - 1;
        if (d >= from) {
          next = d;
          break;
        }
      }
      break;
    }
    case "LunarTwiceMonthly": {
      // 初一十五 keeps the two days themselves, whatever day of the month it was written on.
      const fl = lunarOf(from);
      if (!fl) break;
      const months: LunarMonth[] = [];
      for (let y = fl.year; y <= LAST_YEAR && months.length < 3; y++) {
        for (const m of lunarMonths(y)) if (m.first + m.length - 1 >= from && months.length < 3) months.push(m);
      }
      for (const m of months) {
        const d = m.first >= from ? m.first : m.first + 14 >= from ? m.first + 14 : null;
        if (d !== null) {
          next = d;
          break;
        }
      }
      break;
    }
    case "LunarYearly": {
      const sl = lunarOf(s.start);
      const fl = lunarOf(from);
      if (!sl || !fl) break;
      for (const y of [fl.year, fl.year + 1]) {
        const d = lunarToDay(y, sl.month, sl.day);
        if (d !== null && d >= from) {
          next = d;
          break;
        }
      }
      break;
    }
  }
  return next !== null && (s.until === null || next <= s.until) ? next : null;
}

/** Every occurrence from [from] to [to], inclusive. */
export function occurrences(s: Schedule, from: Day, to: Day): Day[] {
  const out: Day[] = [];
  let d = nextOnOrAfter(s, from);
  while (d !== null && d <= to) {
    out.push(d);
    d = nextOnOrAfter(s, d + 1);
  }
  return out;
}

// The 二十四節氣, the day each falls on in China's time (jjonline/calendar.js's sTermInfo, as the app's
// core/SolarTerms.kt keeps it, copied from that file; web/test/days.test.ts checks they are the same).

const TERM_NAMES = [
  "小寒", "大寒", "立春", "雨水", "驚蟄", "春分", "清明", "穀雨", "立夏", "小滿", "芒種", "夏至",
  "小暑", "大暑", "立秋", "處暑", "白露", "秋分", "寒露", "霜降", "立冬", "小雪", "大雪", "冬至",
];

export const TERMS = [
  "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bcf97c3598082c95f8c965cc920f", "97bd0b06bdb0722c965ce1cfcc920f", "b027097bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e",
  "97bcf97c359801ec95f8c965cc920f", "97bd0b06bdb0722c965ce1cfcc920f", "b027097bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bcf97c359801ec95f8c965cc920f", "97bd0b06bdb0722c965ce1cfcc920f",
  "b027097bd097c36b0b6fc9274c91aa", "9778397bd19801ec9210c965cc920e", "97b6b97bd19801ec95f8c965cc920f", "97bd09801d98082c95f8e1cfcc920f", "97bd097bd097c36b0b6fc9210c8dc2", "9778397bd197c36c9210c9274c91aa",
  "97b6b97bd19801ec95f8c965cc920e", "97bd09801d98082c95f8e1cfcc920f", "97bd097bd097c36b0b6fc9210c8dc2", "9778397bd097c36c9210c9274c91aa", "97b6b97bd19801ec95f8c965cc920e", "97bcf97c3598082c95f8e1cfcc920f",
  "97bd097bd097c36b0b6fc9210c8dc2", "9778397bd097c36c9210c9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bcf97c3598082c95f8c965cc920f", "97bd097bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa",
  "97b6b97bd19801ec9210c965cc920e", "97bcf97c3598082c95f8c965cc920f", "97bd097bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bcf97c359801ec95f8c965cc920f",
  "97bd097bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bcf97c359801ec95f8c965cc920f", "97bd097bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa",
  "97b6b97bd19801ec9210c965cc920e", "97bcf97c359801ec95f8c965cc920f", "97bd097bd07f595b0b6fc920fb0722", "9778397bd097c36b0b6fc9210c8dc2", "9778397bd19801ec9210c9274c920e", "97b6b97bd19801ec95f8c965cc920f",
  "97bd07f5307f595b0b0bc920fb0722", "7f0e397bd097c36b0b6fc9210c8dc2", "9778397bd097c36c9210c9274c920e", "97b6b97bd19801ec95f8c965cc920f", "97bd07f5307f595b0b0bc920fb0722", "7f0e397bd097c36b0b6fc9210c8dc2",
  "9778397bd097c36c9210c9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bd07f1487f595b0b0bc920fb0722", "7f0e397bd097c36b0b6fc9210c8dc2", "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e",
  "97bcf7f1487f595b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bcf7f1487f595b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc920fb0722",
  "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e", "97bcf7f1487f531b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c965cc920e",
  "97bcf7f1487f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa", "97b6b97bd19801ec9210c9274c920e", "97bcf7f0e47f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722",
  "9778397bd097c36b0b6fc9210c91aa", "97b6b97bd197c36c9210c9274c920e", "97bcf7f0e47f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722", "9778397bd097c36b0b6fc9210c8dc2", "9778397bd097c36c9210c9274c920e",
  "97b6b7f0e47f531b0723b0b6fb0722", "7f0e37f5307f595b0b0bc920fb0722", "7f0e397bd097c36b0b6fc9210c8dc2", "9778397bd097c36b0b70c9274c91aa", "97b6b7f0e47f531b0723b0b6fb0721", "7f0e37f1487f595b0b0bb0b6fb0722",
  "7f0e397bd097c35b0b6fc9210c8dc2", "9778397bd097c36b0b6fc9274c91aa", "97b6b7f0e47f531b0723b0b6fb0721", "7f0e27f1487f595b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa",
  "97b6b7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa", "97b6b7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722",
  "7f0e397bd097c35b0b6fc920fb0722", "9778397bd097c36b0b6fc9274c91aa", "97b6b7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722", "9778397bd097c36b0b6fc9274c91aa",
  "97b6b7f0e47f531b0723b0787b0721", "7f0e27f0e47f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722", "9778397bd097c36b0b6fc9210c91aa", "97b6b7f0e47f149b0723b0787b0721", "7f0e27f0e47f531b0723b0b6fb0722",
  "7f0e397bd07f595b0b0bc920fb0722", "9778397bd097c36b0b6fc9210c8dc2", "977837f0e37f149b0723b0787b0721", "7f07e7f0e47f531b0723b0b6fb0722", "7f0e37f5307f595b0b0bc920fb0722", "7f0e397bd097c35b0b6fc9210c8dc2",
  "977837f0e37f14998082b0787b0721", "7f07e7f0e47f531b0723b0b6fb0721", "7f0e37f1487f595b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc9210c8dc2", "977837f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721",
  "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc920fb0722", "977837f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e397bd097c35b0b6fc920fb0722",
  "977837f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722", "977837f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721",
  "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722", "977837f0e37f14998082b0787b06bd", "7f07e7f0e47f149b0723b0787b0721", "7f0e27f0e47f531b0b0bb0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722",
  "977837f0e37f14998082b0723b06bd", "7f07e7f0e37f149b0723b0787b0721", "7f0e27f0e47f531b0723b0b6fb0722", "7f0e397bd07f595b0b0bc920fb0722", "977837f0e37f14898082b0723b02d5", "7ec967f0e37f14998082b0787b0721",
  "7f07e7f0e47f531b0723b0b6fb0722", "7f0e37f1487f595b0b0bb0b6fb0722", "7f0e37f0e37f14898082b0723b02d5", "7ec967f0e37f14998082b0787b0721", "7f07e7f0e47f531b0723b0b6fb0722", "7f0e37f1487f531b0b0bb0b6fb0722",
  "7f0e37f0e37f14898082b0723b02d5", "7ec967f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721", "7f0e37f1487f531b0b0bb0b6fb0722", "7f0e37f0e37f14898082b072297c35", "7ec967f0e37f14998082b0787b06bd",
  "7f07e7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e37f0e37f14898082b072297c35", "7ec967f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722",
  "7f0e37f0e366aa89801eb072297c35", "7ec967f0e37f14998082b0787b06bd", "7f07e7f0e47f149b0723b0787b0721", "7f0e27f1487f531b0b0bb0b6fb0722", "7f0e37f0e366aa89801eb072297c35", "7ec967f0e37f14998082b0723b06bd",
  "7f07e7f0e47f149b0723b0787b0721", "7f0e27f0e47f531b0723b0b6fb0722", "7f0e37f0e366aa89801eb072297c35", "7ec967f0e37f14998082b0723b06bd", "7f07e7f0e37f14998083b0787b0721", "7f0e27f0e47f531b0723b0b6fb0722",
  "7f0e37f0e366aa89801eb072297c35", "7ec967f0e37f14898082b0723b02d5", "7f07e7f0e37f14998082b0787b0721", "7f07e7f0e47f531b0723b0b6fb0722", "7f0e36665b66aa89801e9808297c35", "665f67f0e37f14898082b0723b02d5",
  "7ec967f0e37f14998082b0787b0721", "7f07e7f0e47f531b0723b0b6fb0722", "7f0e36665b66a449801e9808297c35", "665f67f0e37f14898082b0723b02d5", "7ec967f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721",
  "7f0e36665b66a449801e9808297c35", "665f67f0e37f14898082b072297c35", "7ec967f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721", "7f0e26665b66a449801e9808297c35", "665f67f0e37f1489801eb072297c35",
  "7ec967f0e37f14998082b0787b06bd", "7f07e7f0e47f531b0723b0b6fb0721", "7f0e27f1487f531b0b0bb0b6fb0722",
];

const termDays = new Map<number, number[]>();

function termsOf(year: number): number[] | null {
  const row = TERMS[year - 1900];
  if (!row) return null;
  const known = termDays.get(year);
  if (known) return known;
  const out: number[] = [];
  for (let i = 0; i < 6; i++) {
    const chunk = String(parseInt(row.slice(i * 5, i * 5 + 5), 16));
    out.push(Number(chunk.slice(0, 1)), Number(chunk.slice(1, 3)), Number(chunk.slice(3, 4)), Number(chunk.slice(4, 6)));
  }
  termDays.set(year, out);
  return out;
}

/** The 節氣 that falls on [day], if any. */
export function solarTermOn(day: Day): string | null {
  const { y, m, d } = ymd(day);
  const t = termsOf(y);
  if (!t) return null;
  const k = (m - 1) * 2;
  return d === t[k] ? TERM_NAMES[k] : d === t[k + 1] ? TERM_NAMES[k + 1] : null;
}
