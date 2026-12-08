// What a line typed into the journal most likely is, worked out in the page as it is typed: no model, no network.
// Ported from the app's core/QuickParse.kt and held to its cases by web/test/quick.test.ts; change one, change both.
//
// - A time ("8點", "下午三點半", "19:30") makes it an event at that time; a day word ("明天", "三天後", "週末",
//   "下週五", "下個月5號", "11月3日", "15號") gives its date, as do lunar days ("初一", "十五", "農曆九月十九").
// - A stretch of hours gives the event its end; a stretch of days makes it an event of those whole days.
// - Several lines, a long passage, or a short line saying how the day felt is a diary entry, kept word for word.
// - What repeats in one plain way is heard ("每天", "每晚", "每週三", "每月15號", "每月初一", "每逢十五", "初一十五",
//   "每年三月八日", "每年農曆九月十九"): [repeat] and its first day from today. Anything more ("每週一三五",
//   "隔週", "每月底") keeps its words as written ([unsure]), for the editor or 蓮寶.
// - "提醒我" asks for a reminder at the time, "提前一小時提醒我" for one that long before.
// - A to-do said to have no day ("哪天要買香", "有空打給媽媽") is on none.

import { type Day, type Repeat, dayFrom, lunarOf, lunarToDay, monthLength, weekday, ymd } from "./days.ts";

export type Kind = "todo" | "event" | "diary";

export type Guess = {
  kind: Kind;
  date: Day | null;
  time: number | null;
  title: string;
  /** Minutes before the time a reminder was asked for (0: at the time); null when none was. */
  remind: number | null;
  endTime: number | null;
  endDate: Day | null;
  undated: boolean;
  /** The words say when in a way the page did not take (a repeat, a second day, 隔週, 月底…). */
  unsure: boolean;
  /** How it repeats, when said plainly; [date] is then its first day. */
  repeat: Repeat;
};

export const DIARY_LENGTH = 40;
export const PASSAGE_LENGTH = 100;

const NUM = "\\d{1,2}|[零〇一二兩两三四五六七八九十廿]{1,3}";
const LUNAR_MONTH = "正|一|二|三|四|五|六|七|八|九|十|十一|十二|冬|臘|腊";
const LUNAR_DAY = "初[一二三四五六七八九十]|十[一二三四五六七八九]?|二十|廿[一二三四五六七八九]?|三十";
const PERIOD = "凌晨|清晨|早上|早晨|上午|中午|下午|傍晚|晚上|夜裡|夜里";

const RANGE_WORD = "(?:到|至|~|～|-|–|—)";
const DAY_WORD = "(?:今[天日]|明[天日]|大?[後后]天|下?(?:週|周|星期|禮拜|礼拜)[一二三四五六日天]|(?:\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*月\\s*(?:\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*[日號号]?|(?:\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*[日號号])";
const DAY_RANGE = new RegExp(`(${DAY_WORD})\\s*${RANGE_WORD}\\s*(${DAY_WORD})`);
const COUNTS_FROM_TODAY = /^(?:今|明|大?[後后]天|下)/;
const BARE_DAY = /^(\d{1,2}|[一二三四五六七八九十]{1,3})\s*[日號号]$/;
const SPOKEN_CLOCK = "(?:\\d{1,2}[:：]\\d{2}|(?:\\d{1,2}|[零〇一二兩两三四五六七八九十]{1,3})\\s*[點点時时](?:\\s*(?:半|一刻|三刻|(?:\\d{1,2}|[零〇一二兩两三四五六七八九十]{1,3})\\s*分?))?)";
const HOUR_RANGE = new RegExp(`(${PERIOD})?\\s*(${SPOKEN_CLOCK}|\\d{1,2})\\s*${RANGE_WORD}\\s*(${PERIOD})?\\s*(${SPOKEN_CLOCK})`);

export const AHEAD = /[，,]?\s*提前\s*(\d{1,3}|[一二兩两三四五六七八九十]{1,3}|半)\s*(?:個|个)?\s*(分鐘|分钟|分|小時|小时|鐘頭|钟头|天)\s*(?:提醒(?:我)?)?$/;
const ASKS_REMINDER = /提醒我|提醒一下/;
const NO_REMINDER = /(不用|不要|不必|無須|无须|別|别|勿)\s*提醒/;
const NO_DAY = "改天|哪天|某天|日[後后]|有空(?:的[時时]候|[時时])?|有[時时][間间](?:的[時时]候)?|找(?:個|个)?[時时][間间]|不急";
const NO_DAY_START = new RegExp(`^(?:${NO_DAY})\\s*[，,、]?\\s*(?:要|再|就|去)?`);
const NO_DAY_END = new RegExp(`[，,、\\s]*(?:${NO_DAY})(?:再|就)?(?:做|弄|處理|处理|去)?$`);
const LEFT_OVER = new RegExp(
  "每|隔(?![壁離离開开])|月底|月初|年底|下下|第[一二三四五\\d](?:個|个)?(?:週|周|星期|禮拜|礼拜)|" +
    "(?:週|周|星期|禮拜|礼拜)[一二三四五六日天]|\\d{1,2}\\s*[號号點点]|[一二三四五六七八九十]{1,3}\\s*[點点號号]|" +
    "初[一二三四五六七八九十]|十五|農曆|农历|直到|為止|为止|連續|连续",
);
const TITLE_EDGES = " 　，,。.、:：；;";
const EVERY = /每(?:天|日|週|周|星期|禮拜|礼拜|個月|个月|月|年)/;
const DIARY_WORDS = /心情|覺得|觉得|感到|開心(?!果)|开心(?!果)|難過|难过|夢見|梦见|夢到|梦到|感恩(?![節节])|慚愧|惭愧|懺悔|忏悔/;
const EVENT_WORDS = /會議|会议|開會|开会|聚會|聚会|聚餐|共修|法會|法会|佛七|講座|讲座|生日|約了|约了|看醫生|看医生|門診|门诊|面試|面试|航班|婚禮|婚礼|活動|活动/;

// Repeats. A count after them ("每週兩次") or a second day ("每週一三五") is not one plain repeat.
const NOT_AFTER = "(?!\\s*(?:[\\d一二兩两三四五六七八九十幾几]+\\s*[次回趟遍]))";
const WEEK_WORD = "(?:週|周|星期|禮拜|礼拜)";
const YEARLY_LUNAR = new RegExp(`(?:(?:農曆|农历)\\s*)?每年\\s*(?:的)?\\s*(?:(?:農曆|农历)\\s*)?(${LUNAR_MONTH})月\\s*(${LUNAR_DAY})(?![號号日\\d一二三四五六七八九十])`);
const YEARLY = new RegExp(`每年\\s*(?:的)?\\s*(${NUM})\\s*月\\s*(${NUM})\\s*[日號号]?(?![\\d一二三四五六七八九十])`);
// 初一十五: the pair as it is said, with or without 每月 / 每逢 / 農曆 before it, and with or without a
// comma between the two days. One repeat of its own, not the two records it used to take.
const TWICE_LUNAR = new RegExp(
  `(?:(?:農曆|农历)\\s*)?(?:每(?:個|个)?月|每逢|逢)?\\s*(?:的)?\\s*(?:(?:農曆|农历)\\s*)?` +
    `初一\\s*[、,，和及跟與与]?\\s*(?:(?:農曆|农历)\\s*)?十五(?![號号日\\d一二三四五六七八九十])`,
);
const MONTHLY_LUNAR = new RegExp(`(?:(?:農曆|农历)\\s*)?(?:每(?:個|个)?月|每逢)\\s*(?:的)?\\s*(?:(?:農曆|农历)\\s*)?(${LUNAR_DAY})(?![號号日\\d一二三四五六七八九十])`);
const MONTHLY = new RegExp(`每(?:個|个)?月\\s*(?:的)?\\s*(${NUM})\\s*[號号日]`);
const MONTHLY_BARE = new RegExp(`每(?:個|个)?月(?![初底中末尾\\d一二三四五六七八九十廿農农的\\s])${NOT_AFTER}`);
const WEEKLY = new RegExp(`每(?:個|个)?${WEEK_WORD}\\s*([一二三四五六日天])(?![一二三四五六日天、和及跟與与,，到至~～\\-])`);
const WEEKLY_BARE = new RegExp(`每(?:個|个)?${WEEK_WORD}(?![一二三四五六日天末\\s])${NOT_AFTER}`);
const DAILY = new RegExp(`(?:每(?:天|日)|天天|每(早|晨|晚))${NOT_AFTER}`);

const WEEKDAYS: { [c: string]: number } = { 一: 1, 二: 2, 三: 3, 四: 4, 五: 5, 六: 6, 日: 7, 天: 7 };

function trimEdges(s: string, edges = TITLE_EDGES): string {
  let a = 0;
  let b = s.length;
  while (a < b && edges.includes(s[a])) a++;
  while (b > a && edges.includes(s[b - 1])) b--;
  return s.slice(a, b);
}

/** 8, 十二, 二十五, 廿三, 兩 and the like, up to 99. */
function number(s: string): number {
  if (/^\d+$/.test(s)) return Number(s);
  const d: { [c: string]: number } = { 零: 0, 〇: 0, 一: 1, 二: 2, 兩: 2, 两: 2, 三: 3, 四: 4, 五: 5, 六: 6, 七: 7, 八: 8, 九: 9 };
  if (s.startsWith("廿")) return 20 + (s[1] !== undefined ? d[s[1]] ?? 0 : 0);
  const ten = s.indexOf("十");
  if (ten < 0) return [...s].reduce((acc, c) => acc * 10 + (d[c] ?? 0), 0);
  const tens = ten === 0 ? 1 : d[s[ten - 1]] ?? 1;
  const ones = s[ten + 1] !== undefined ? d[s[ten + 1]] ?? 0 : 0;
  return tens * 10 + ones;
}

/** Minutes after midnight, with 下午 and 晚上 moving an hour before 12 into the afternoon. */
function clockOf(period: string | null, h: number, min: number): number {
  let hour = h;
  if (period && ["下午", "傍晚", "晚上", "夜裡", "夜里"].includes(period)) hour = h >= 1 && h <= 11 ? h + 12 : h;
  else if (period === "中午") hour = h >= 1 && h <= 2 ? h + 12 : h;
  return hour * 60 + min;
}

function minutesOf(word: string, n: string): number {
  switch (word) {
    case "": return 0;
    case "半": return 30;
    case "一刻": return 15;
    case "三刻": return 45;
    default: return number(n);
  }
}

function spokenClock(period: string | null, said: string): number | null {
  const c = said.match(/^(\d{1,2})[:：](\d{2})$/);
  if (c) {
    const h = Number(c[1]);
    const min = Number(c[2]);
    return h > 24 || min > 59 ? null : clockOf(period, h % 24, min);
  }
  const m = said.match(new RegExp(`^(${NUM})(?:\\s*[點点時时](?:\\s*(半|一刻|三刻|(${NUM})\\s*分?))?)?$`));
  if (!m) return null;
  const h = number(m[1]);
  const min = minutesOf(m[2] ?? "", m[3] ?? "");
  return h < 0 || h > 24 || min < 0 || min > 59 ? null : clockOf(period, h % 24, min);
}

export function minutesAhead(m: RegExpMatchArray): number | null {
  const count = m[1];
  const unit = m[2];
  const hours = ["小時", "小时", "鐘頭", "钟头"].includes(unit);
  if (count === "半") return hours ? 30 : unit === "天" ? 720 : null;
  const n = number(count);
  const minutes = unit === "天" ? n * 1440 : hours ? n * 60 : n;
  return minutes >= 1 && minutes <= 10_080 ? minutes : null;
}

function dateOf(y: number, m: number, d: number): Day | null {
  return m >= 1 && m <= 12 && d >= 1 && d <= monthLength(y, m) ? dayFrom(y, m, d) : null;
}

/** Day [day] of this month if it is not past, else of the first month after that has it. */
function onOrAfterInMonth(today: Day, day: number): Day | null {
  if (day < 1 || day > 31) return null;
  let { y, m } = ymd(today);
  for (let i = 0; i < 3; i++) {
    if (day <= monthLength(y, m) && dayFrom(y, m, day) >= today) return dayFrom(y, m, day);
    m++;
    if (m > 12) { m = 1; y++; }
  }
  return null;
}

/** "16日" after [first]: in its month, or the next if that day has passed or is not in it. */
function sameMonthOrNext(first: Day, day: number): Day | null {
  if (day < 1 || day > 31) return null;
  let { y, m } = ymd(first);
  for (let i = 0; i < 3; i++) {
    if (day <= monthLength(y, m) && dayFrom(y, m, day) > first) return dayFrom(y, m, day);
    m++;
    if (m > 12) { m = 1; y++; }
  }
  return null;
}

function lunarMonthOf(name: string): number {
  return name === "正" ? 1 : name === "冬" ? 11 : name === "臘" || name === "腊" ? 12 : number(name);
}

/** The next day on or after [today] that is lunar [day] of [month] (any month when null), in a regular month. */
function nextLunar(today: Day, month: number | null, day: number): Day | null {
  if (day < 1 || day > 30 || (month !== null && (month < 1 || month > 12))) return null;
  const now = lunarOf(today);
  if (!now) return null;
  if (month !== null) {
    for (const y of [now.year, now.year + 1]) {
      const d = lunarToDay(y, month, day);
      if (d !== null && d >= today) return d;
    }
    return null;
  }
  let y = now.year;
  let m = now.month;
  for (let i = 0; i < 3; i++) {
    const d = lunarToDay(y, m, day);
    if (d !== null && d >= today) return d;
    if (m === 12) { y++; m = 1; } else m++;
  }
  return null;
}

function plusMonths(day: Day, n: number): { y: number; m: number } {
  const t = ymd(day);
  const k = t.y * 12 + (t.m - 1) + n;
  return { y: Math.floor(k / 12), m: (k % 12) + 1 };
}

export function parse(text: string, today: Day): Guess {
  return parseLine(text, today, true);
}

/** With [hearRepeat] off, a repeat is left in the words as before it was heard: for a line it was not sure of. */
function parseLine(text: string, today: Day, hearRepeat: boolean): Guess {
  let rest = text.trim();
  let date: Day | null = null;
  let period: string | null = null;
  let remind: number | null = null;

  // First, or its 小時 would read as an hour of the day.
  const line = rest.replace(/[。.！!]+$/, "");
  const ahead = line.match(AHEAD);
  if (ahead) {
    remind = minutesAhead(ahead);
    rest = line.slice(0, ahead.index).trim();
  }
  if (remind === null && ASKS_REMINDER.test(rest) && !NO_REMINDER.test(rest)) remind = 0;

  const take = (regex: RegExp, use: (m: RegExpMatchArray) => boolean) => {
    const m = rest.match(regex);
    if (!m || m.index === undefined) return;
    if (use(m)) rest = (rest.slice(0, m.index) + " " + rest.slice(m.index + m[0].length)).trim();
  };
  const g = (m: RegExpMatchArray, i: number) => m[i] ?? "";

  const everyWords = EVERY.test(rest);
  const wd = weekday(today);

  // A repeat said plainly: its first day from today. Taken before any day word, which it would otherwise lend one.
  let repeat: Repeat = "None";
  if (hearRepeat) {
    // 初一十五 before the rest, as it is the one repeat said as two days and names them itself.
    take(TWICE_LUNAR, () => {
      const days = [nextLunar(today, null, 1), nextLunar(today, null, 15)].filter((d): d is Day => d !== null);
      if (days.length === 0) return false;
      date = Math.min(...days);
      repeat = "LunarTwiceMonthly";
      return true;
    });
    if (repeat === "None") take(YEARLY_LUNAR, (m) => {
      const lunarWords = /[農农]/.test(m[0]) || "初廿".includes(g(m, 2)[0]) || ["正", "冬", "臘", "腊"].includes(g(m, 1));
      if (!lunarWords) return false;
      const first = nextLunar(today, lunarMonthOf(g(m, 1)), number(g(m, 2).replace(/^初/, "")));
      if (first === null) return false;
      date = first;
      repeat = "LunarYearly";
      return true;
    });
    if (repeat === "None") take(YEARLY, (m) => {
      const month = number(g(m, 1));
      const day = number(g(m, 2));
      const y = ymd(today).y;
      const first = [y, y + 1].map((yy) => dateOf(yy, month, day)).find((d) => d !== null && d >= today) ?? null;
      if (first === null) return false;
      date = first;
      repeat = "Yearly";
      return true;
    });
    if (repeat === "None") take(MONTHLY_LUNAR, (m) => {
      const first = nextLunar(today, null, number(g(m, 1).replace(/^初/, "")));
      if (first === null) return false;
      date = first;
      repeat = "LunarMonthly";
      return true;
    });
    if (repeat === "None") take(MONTHLY, (m) => {
      const first = onOrAfterInMonth(today, number(g(m, 1)));
      if (first === null) return false;
      date = first;
      repeat = "Monthly";
      return true;
    });
    if (repeat === "None") take(MONTHLY_BARE, () => { date = today; repeat = "Monthly"; return true; });
    if (repeat === "None") take(WEEKLY, (m) => {
      date = today + ((WEEKDAYS[g(m, 1)] - wd + 7) % 7);
      repeat = "Weekly";
      return true;
    });
    if (repeat === "None") take(WEEKLY_BARE, () => { date = today; repeat = "Weekly"; return true; });
    if (repeat === "None") take(DAILY, (m) => {
      date = today;
      repeat = "Daily";
      if (m[1] === "早" || m[1] === "晨") period = "早上";
      else if (m[1] === "晚") period = "晚上";
      return true;
    });
  }

  let endDate: Day | null = null;
  if (!everyWords) take(DAY_RANGE, (m) => {
    const first = parse(g(m, 1), today).date;
    if (first === null) return false;
    const right = g(m, 2);
    let last: Day | null;
    if (COUNTS_FROM_TODAY.test(right)) last = parse(right, today).date;
    else {
      const bare = right.match(BARE_DAY);
      last = bare ? sameMonthOrNext(first, number(bare[1])) : parse(right, first).date;
    }
    if (last === null || last <= first) return false;
    date = first;
    endDate = last;
    return true;
  });

  if (repeat === "None") take(/(今|明)(早|晚)/, (m) => {
    date = today + (m[1] === "明" ? 1 : 0);
    period = m[2] === "早" ? "早上" : "晚上";
    return true;
  });
  if (date === null && !everyWords) take(/大[後后]天/, () => { date = today + 3; return true; });
  if (date === null && !everyWords) take(/[後后]天/, () => { date = today + 2; return true; });
  if (date === null && !everyWords) take(/明[天日兒儿]/, () => { date = today + 1; return true; });
  if (date === null && !everyWords) take(/今[天日]/, () => { date = today; return true; });
  if (date === null && !everyWords) take(new RegExp(`(${NUM})\\s*天[後后]`), (m) => { date = today + number(m[1]); return true; });
  if (date === null && !everyWords) take(/(下)?(?:這|这)?(?:個|个)?(?:週末|周末)/, (m) => {
    const saturday = today + ((6 - wd + 7) % 7);
    // On a Sunday, 週末 is today; 下週末 is the one after.
    const coming = wd === 7 ? today : saturday;
    date = m[1] ? saturday + (wd === 7 ? 0 : 7) : coming;
    return true;
  });
  // Lunar days, before the common calendar's 月 and 號 can take them.
  if (date === null && !everyWords) take(new RegExp(`(?:農曆|农历)?\\s*(閏|闰)?(${LUNAR_MONTH})月\\s*(${LUNAR_DAY})`), (m) => {
    const lunarWords = m[0].startsWith("農") || m[0].startsWith("农") || "初廿".includes(g(m, 3)[0]) || ["正", "冬", "臘", "腊"].includes(g(m, 2));
    if (!lunarWords) return false;
    const d = nextLunar(today, lunarMonthOf(g(m, 2)), number(g(m, 3).replace(/^初/, "")));
    if (d === null) return false;
    date = d;
    return true;
  });
  if (date === null && !everyWords) take(/(?<![點点時时:：\d一二三四五六七八九十])(?:農曆|农历)?\s*(初[一二三四五六七八九十]|十五|廿[一二三四五六七八九]?|三十)(?![月點点時时號号日分秒個个歲岁人年本頁页元塊块次遍])/, (m) => {
    const d = nextLunar(today, null, number(m[1].replace(/^初/, "")));
    if (d === null) return false;
    date = d;
    return true;
  });
  if (date === null && !everyWords) take(new RegExp(`下(?:個|个)?月\\s*(${NUM})\\s*[號号日]`), (m) => {
    const next = plusMonths(today, 1);
    const d = dateOf(next.y, next.m, number(m[1]));
    if (d === null) return false;
    date = d;
    return true;
  });
  if (date === null && !everyWords) take(/(下)?(?:週|周|星期|禮拜|礼拜)([一二三四五六日天])/, (m) => {
    const day = WEEKDAYS[m[2]];
    if (m[1]) {
      // 下週五: the Friday of next week, counted from Monday.
      date = today - (wd - 1) + 7 + (day - 1);
    } else {
      date = today + ((day - wd + 7) % 7);
    }
    return true;
  });
  const year = ymd(today).y;
  if (date === null && !everyWords) take(new RegExp(`(${NUM})\\s*月\\s*(${NUM})\\s*[日號号]?`), (m) => {
    const d = dateOf(year, number(m[1]), number(m[2]));
    if (d === null) return false;
    date = d;
    return true;
  });
  if (date === null && !everyWords) take(/(?<![\d:：])(\d{1,2})\/(\d{1,2})(?![\d/])/, (m) => {
    const d = dateOf(year, number(m[1]), number(m[2]));
    if (d === null) return false;
    date = d;
    return true;
  });
  if (date === null && !everyWords) take(new RegExp(`(${NUM})\\s*[號号]`), (m) => {
    const d = dateOf(year, ymd(today).m, number(m[1]));
    if (d === null) return false;
    date = d;
    return true;
  });

  let time: number | null = null;
  let endTime: number | null = null;
  take(HOUR_RANGE, (m) => {
    const saidFirst = g(m, 1) || period;
    const first = spokenClock(saidFirst, g(m, 2));
    if (first === null) return false;
    let last = spokenClock(g(m, 3) || saidFirst, g(m, 4));
    if (last === null) return false;
    // "上午十一點到一點" runs on past noon.
    if (last <= first) last += 12 * 60;
    if (last <= first || last >= 24 * 60) return false;
    time = first;
    endTime = last;
    return true;
  });
  if (time === null) take(new RegExp(`(${PERIOD})?\\s*(\\d{1,2})[:：](\\d{2})`), (m) => {
    const h = Number(m[2]);
    const min = Number(m[3]);
    if (h > 23 || min > 59) return false;
    time = clockOf(g(m, 1) || period, h, min);
    return true;
  });
  if (time === null) take(new RegExp(`(${PERIOD})?\\s*(${NUM})\\s*[點点時时](?:\\s*(半|一刻|三刻|(${NUM})\\s*分?))?`), (m) => {
    const h = number(m[2]);
    const min = minutesOf(g(m, 3), g(m, 4));
    if (h < 0 || h > 24 || min < 0 || min > 59) return false;
    time = clockOf(g(m, 1) || period, h % 24, min);
    return true;
  });

  let title = trimEdges(trimEdges(rest).replace(/^(記得|记得|提醒我|別忘了|别忘了)/, "").replace(/[，,、\s]*提醒我$/, "")).replace(/\s{2,}/g, " ");
  if (title.trim() === "") title = text.trim();
  let noDay = false;
  if (date === null && time === null && !everyWords) {
    const bare = trimEdges(title.replace(NO_DAY_START, "").replace(NO_DAY_END, ""));
    if (bare !== title && bare.trim() !== "") {
      noDay = true;
      title = bare;
    }
  }

  const whole = text.trim();
  const kind: Kind = whole.length >= PASSAGE_LENGTH ? "diary"
    : time !== null || endDate !== null ? "event"
      : whole.includes("\n") || whole.length >= DIARY_LENGTH ? "diary"
        : DIARY_WORDS.test(whole) ? "diary"
          : EVENT_WORDS.test(title) ? "event"
            : "todo";
  const unsure = (everyWords && repeat === "None") || LEFT_OVER.test(title);
  // A repeat heard in a line that says more than the page took is not trusted either: the words stay whole.
  if (repeat !== "None" && unsure) return parseLine(text, today, false);
  const none = { remind: null, endTime: null, endDate: null, undated: false, unsure: false, repeat: "None" as Repeat };
  if (kind === "diary") return { ...none, kind, date, time, title: whole };
  if (endDate !== null) return { ...none, kind, date, time: null, title, endDate, unsure };
  if (noDay && kind === "todo") return { ...none, kind, date: null, time: null, title, undated: true, unsure };
  return { kind, date, time, title, remind, endTime, endDate: null, undated: false, unsure, repeat };
}
