package org.foyue.lotus.core

import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * What a line typed into the journal most likely is, worked out on the phone as it is typed:
 * no model, no network, nothing sent anywhere. The guess is shown under the line and the user
 * corrects it with a tap, so it only has to be right in the plain cases.
 *
 * - A time ("8點", "下午三點半", "19:30") makes it an event at that time; a day word ("明天",
 *   "三天後", "週末", "下週五", "下個月5號", "11月3日", "15號") gives its date, as do lunar days
 *   ("初一", "十五", "廿三", "農曆九月十九", "臘月初八"), taken as the next such day from today.
 *   Both are taken out of the title.
 * - Several lines, a long passage with no time, a very long one whatever it mentions, or a short
 *   line saying how the day felt ("今天很開心") is a diary entry, kept word for word.
 * - A stretch of hours ("下午兩點到四點", "14:00-16:00") gives the event its end too; a stretch of days
 *   ("11月10日到16日", "下週一到週五") makes it an event of those whole days, with no hour.
 * - What repeats in one plain way is heard too: "每天", "每晚", "每週三", "每月15號", "每月初一", "每逢十五",
 *   "初一十五", "每年三月八日", "每年農曆九月十九" give [Guess.repeat] and its first day from today. Anything
 *   more ("每週一三五", "隔週", "每月底") is not: its words stay as written, unsure, for the editor or 蓮寶.
 * - A short line naming a gathering (會議, 共修, 法會…) is an all-day event; anything else a to-do.
 * - "提醒我" asks for a reminder at the time, "提前一小時提醒我" for one that long before.
 * - A to-do said to have no day ("哪天要買香", "有空打給媽媽") is on none: [Guess.undated].
 * - What it cannot place (a repeat it does not know, two days, "隔週", "月底") it leaves in the words and says so ([Guess.unsure]),
 *   so that the sheet can offer to hand the line to 蓮寶.
 */
object QuickParse {
    /** [remind] is how many minutes before the time a reminder was asked for (0: at the time); null when none was. */
    data class Guess(
        val kind: RecordType,
        val date: LocalDate?,
        val time: Int?,
        val title: String,
        val remind: Int? = null,
        /** When it ends that day, if a stretch of hours was said. */
        val endTime: Int? = null,
        /** Its last day, if a stretch of days was said. */
        val endDate: LocalDate? = null,
        /** A to-do said to be for no day in particular. */
        val undated: Boolean = false,
        /** The words say when in a way the phone did not take (a repeat, a second day, 隔週, 月底…). */
        val unsure: Boolean = false,
        /** How it repeats, when said plainly; [date] is then its first day. */
        val repeat: Repeat = Repeat.None,
    )

    /** Above this many characters, a line with no time reads as a diary entry. */
    const val DIARY_LENGTH = 40

    /** Above this many characters it is a diary entry even if it mentions an hour: a passage is not one event's title. */
    const val PASSAGE_LENGTH = 100

    fun parse(text: String, today: LocalDate): Guess = parse(text, today, hearRepeat = true)

    /** With [hearRepeat] off, a repeat is left in the words as before it was heard: for a line it was not sure of. */
    private fun parse(text: String, today: LocalDate, hearRepeat: Boolean): Guess {
        var rest = text.trim()
        var date: LocalDate? = null
        var period: String? = null
        var remind: Int? = null

        // First, or its 小時 would read as an hour of the day.
        val line = rest.trimEnd('。', '.', '！', '!')
        AHEAD.find(line)?.let { m ->
            remind = minutesAhead(m)
            rest = line.substring(0, m.range.first).trim()
        }
        if (remind == null && ASKS_REMINDER.containsMatchIn(rest) && !NO_REMINDER.containsMatchIn(rest)) remind = 0

        fun take(regex: Regex, use: (MatchResult) -> Boolean) {
            val m = regex.find(rest) ?: return
            if (use(m)) rest = (rest.substring(0, m.range.first) + " " + rest.substring(m.range.last + 1)).trim()
        }

        val everyWords = EVERY.containsMatchIn(rest)

        // A repeat said plainly: its first day from today. Taken before any day word, which it would otherwise lend one.
        var repeat = Repeat.None
        if (hearRepeat) {
            // 初一十五 before the rest, as it is the one repeat said as two days and names them itself.
            take(TWICE_LUNAR) {
                val first = listOfNotNull(nextLunar(today, null, 1), nextLunar(today, null, 15)).minOrNull() ?: return@take false
                date = first
                repeat = Repeat.LunarTwiceMonthly
                true
            }
            if (repeat == Repeat.None) take(YEARLY_LUNAR) { m ->
                val lunarWords = "農" in m.value || "农" in m.value || m.groupValues[2].first() in "初廿" ||
                    m.groupValues[1] in setOf("正", "冬", "臘", "腊")
                if (!lunarWords) return@take false
                val first = nextLunar(today, lunarMonth(m.groupValues[1]), number(m.groupValues[2].removePrefix("初"))) ?: return@take false
                date = first
                repeat = Repeat.LunarYearly
                true
            }
            if (repeat == Repeat.None) take(YEARLY) { m ->
                val month = number(m.groupValues[1])
                val day = number(m.groupValues[2])
                val first = listOf(today.year, today.year + 1).firstNotNullOfOrNull { y -> dateOf(y, month, day)?.takeIf { it >= today } }
                    ?: return@take false
                date = first
                repeat = Repeat.Yearly
                true
            }
            if (repeat == Repeat.None) take(MONTHLY_LUNAR) { m ->
                val first = nextLunar(today, null, number(m.groupValues[1].removePrefix("初"))) ?: return@take false
                date = first
                repeat = Repeat.LunarMonthly
                true
            }
            if (repeat == Repeat.None) take(MONTHLY) { m ->
                val first = onOrAfterInMonth(today, number(m.groupValues[1])) ?: return@take false
                date = first
                repeat = Repeat.Monthly
                true
            }
            if (repeat == Repeat.None) take(MONTHLY_BARE) { date = today; repeat = Repeat.Monthly; true }
            if (repeat == Repeat.None) take(WEEKLY) { m ->
                date = today.with(TemporalAdjusters.nextOrSame(WEEKDAYS.getValue(m.groupValues[1][0])))
                repeat = Repeat.Weekly
                true
            }
            if (repeat == Repeat.None) take(WEEKLY_BARE) { date = today; repeat = Repeat.Weekly; true }
            if (repeat == Repeat.None) take(DAILY) { m ->
                date = today
                repeat = Repeat.Daily
                when (m.groupValues[1]) {
                    "早", "晨" -> period = "早上"
                    "晚" -> period = "晚上"
                }
                true
            }
        }

        // A stretch of days, before any of its day words is taken alone.
        var endDate: LocalDate? = null
        if (!everyWords) take(DAY_RANGE) { m ->
            val first = parse(m.groupValues[1], today).date ?: return@take false
            val right = m.groupValues[2]
            val last = when {
                // Words that count from today do so here too; "週五" is the one after the first day, "16日" in its month.
                COUNTS_FROM_TODAY.containsMatchIn(right) -> parse(right, today).date
                else -> BARE_DAY.matchEntire(right)?.let { d -> sameMonthOrNext(first, number(d.groupValues[1])) } ?: parse(right, first).date
            } ?: return@take false
            if (last <= first) return@take false
            date = first
            endDate = last
            true
        }

        // Day words that also say when in the day.
        if (repeat == Repeat.None) take(Regex("(今|明)(早|晚)")) { m ->
            date = today.plusDays(if (m.groupValues[1] == "明") 1 else 0)
            period = if (m.groupValues[2] == "早") "早上" else "晚上"
            true
        }
        if (date == null && !everyWords) take(Regex("大[後后]天")) { date = today.plusDays(3); true }
        if (date == null && !everyWords) take(Regex("[後后]天")) { date = today.plusDays(2); true }
        if (date == null && !everyWords) take(Regex("明[天日兒儿]")) { date = today.plusDays(1); true }
        if (date == null && !everyWords) take(Regex("今[天日]")) { date = today; true }
        if (date == null && !everyWords) take(Regex("($NUM)\\s*天[後后]")) { m -> date = today.plusDays(number(m.groupValues[1]).toLong()); true }
        if (date == null && !everyWords) take(Regex("(下)?(?:這|这)?(?:個|个)?(?:週末|周末)")) { m ->
            val saturday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            // On a Sunday, 週末 is today; 下週末 is the one after.
            val coming = if (today.dayOfWeek == DayOfWeek.SUNDAY) today else saturday
            date = if (m.groupValues[1].isNotEmpty()) saturday.plusWeeks(if (today.dayOfWeek == DayOfWeek.SUNDAY) 0 else 1) else coming
            true
        }
        // Lunar days, before the common calendar's 月 and 號 can take them.
        if (date == null && !everyWords) take(Regex("(?:農曆|农历)?\\s*(閏|闰)?($LUNAR_MONTH)月\\s*($LUNAR_DAY)")) { m ->
            val lunarWords = m.value.startsWith("農") || m.value.startsWith("农") || m.groupValues[3].first() in "初廿" ||
                m.groupValues[2] in setOf("正", "冬", "臘", "腊")
            if (!lunarWords) return@take false
            nextLunar(today, lunarMonth(m.groupValues[2]), number(m.groupValues[3].removePrefix("初")))?.also { date = it } != null
        }
        if (date == null && !everyWords) take(Regex("(?<![點点時时:：\\d一二三四五六七八九十])(?:農曆|农历)?\\s*(初[一二三四五六七八九十]|十五|廿[一二三四五六七八九]?|三十)(?![月點点時时號号日分秒個个歲岁人年本頁页元塊块次遍])")) { m ->
            nextLunar(today, null, number(m.groupValues[1].removePrefix("初")))?.also { date = it } != null
        }
        if (date == null && !everyWords) take(Regex("下(?:個|个)?月\\s*($NUM)\\s*[號号日]")) { m ->
            val next = today.plusMonths(1)
            dateOf(next.year, next.monthValue, number(m.groupValues[1]))?.also { date = it } != null
        }
        if (date == null && !everyWords) take(Regex("(下)?(?:週|周|星期|禮拜|礼拜)([一二三四五六日天])")) { m ->
            val day = WEEKDAYS.getValue(m.groupValues[2][0])
            date = if (m.groupValues[1].isNotEmpty()) {
                // 下週五: the Friday of next week, counted from Monday.
                today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(1).with(TemporalAdjusters.nextOrSame(day))
            } else {
                today.with(TemporalAdjusters.nextOrSame(day))
            }
            true
        }
        if (date == null && !everyWords) take(Regex("($NUM)\\s*月\\s*($NUM)\\s*[日號号]?")) { m ->
            dateOf(today.year, number(m.groupValues[1]), number(m.groupValues[2]))?.also { date = it } != null
        }
        if (date == null && !everyWords) take(Regex("(?<![\\d:：])(\\d{1,2})/(\\d{1,2})(?![\\d/])")) { m ->
            dateOf(today.year, number(m.groupValues[1]), number(m.groupValues[2]))?.also { date = it } != null
        }
        if (date == null && !everyWords) take(Regex("($NUM)\\s*[號号]")) { m ->
            dateOf(today.year, today.monthValue, number(m.groupValues[1]))?.also { date = it } != null
        }

        var time: Int? = null
        var endTime: Int? = null
        // A stretch of hours first, or its start would be taken alone and its end left in the title.
        take(HOUR_RANGE) { m ->
            val saidFirst = m.groupValues[1].ifEmpty { period }
            val first = spokenClock(saidFirst, m.groupValues[2]) ?: return@take false
            var last = spokenClock(m.groupValues[3].ifEmpty { saidFirst }, m.groupValues[4]) ?: return@take false
            // "上午十一點到一點" runs on past noon.
            if (last <= first) last += 12 * 60
            if (last <= first || last >= 24 * 60) return@take false
            time = first
            endTime = last
            true
        }
        if (time == null) take(Regex("($PERIOD)?\\s*(\\d{1,2})[:：](\\d{2})")) { m ->
            val h = m.groupValues[2].toInt()
            val min = m.groupValues[3].toInt()
            if (h > 23 || min > 59) return@take false
            time = clock(m.groupValues[1].ifEmpty { period }, h, min)
            true
        }
        if (time == null) take(Regex("($PERIOD)?\\s*($NUM)\\s*[點点時时](?:\\s*(半|一刻|三刻|($NUM)\\s*分?))?")) { m ->
            val h = number(m.groupValues[2])
            val min = when (m.groupValues[3]) {
                "" -> 0
                "半" -> 30
                "一刻" -> 15
                "三刻" -> 45
                else -> number(m.groupValues[4])
            }
            if (h !in 0..24 || min !in 0..59) return@take false
            time = clock(m.groupValues[1].ifEmpty { period }, h % 24, min)
            true
        }
        // A part of the day alone ("明晚聚餐") sets the day but no time.

        var title = rest
            .trim(*TITLE_EDGES)
            .replace(Regex("^(請|请)?(幫我記下|帮我记下|幫我記一下|帮我记一下|幫我記|帮我记|記一下|记一下|記得|记得|提醒我|別忘了|别忘了)[：:，, ]?"), "")
            .replace(Regex("[，,、\\s]*提醒我$"), "")
            .trim(*TITLE_EDGES)
            .replace(Regex("\\s{2,}"), " ")
            .ifBlank { text.trim() }
        // No day in particular: said at the start or the end, and taken out of the title.
        var noDay = false
        if (date == null && time == null && !everyWords) {
            val bare = title.replace(NO_DAY_START, "").replace(NO_DAY_END, "").trim(*TITLE_EDGES)
            if (bare != title && bare.isNotBlank()) {
                noDay = true
                title = bare
            }
        }

        val whole = text.trim()
        val kind = when {
            whole.length >= PASSAGE_LENGTH -> RecordType.Diary
            time != null || endDate != null -> RecordType.Event
            '\n' in whole || whole.length >= DIARY_LENGTH -> RecordType.Diary
            DIARY_WORDS.containsMatchIn(whole) -> RecordType.Diary
            // "整理共修資料": something to do about a gathering, not the gathering.
            DOING.containsMatchIn(title) -> RecordType.Todo
            EVENT_WORDS.containsMatchIn(title) -> RecordType.Event
            else -> RecordType.Todo
        }
        // A diary entry keeps every word as written, and what it mentions asks nothing of the phone.
        val unsure = (everyWords && repeat == Repeat.None) || LEFT_OVER.containsMatchIn(title)
        // A repeat heard in a line that says more than the phone took is not trusted either: the words stay whole.
        if (repeat != Repeat.None && unsure) return parse(text, today, hearRepeat = false)
        return when {
            kind == RecordType.Diary -> Guess(kind, date, time, whole)
            // A stretch of days is whole days.
            endDate != null -> Guess(kind, date, null, title, null, endDate = endDate, unsure = unsure)
            // What has no day is a to-do, with nothing to be at or reminded of.
            noDay && kind == RecordType.Todo -> Guess(kind, null, null, title, undated = true, unsure = unsure)
            else -> Guess(kind, date, time, title, remind, endTime, unsure = unsure, repeat = repeat)
        }
    }

    private const val RANGE_WORD = "(?:到|至|~|～|-|–|—)"
    private const val DAY_WORD = "(?:今[天日]|明[天日]|大?[後后]天|下?(?:週|周|星期|禮拜|礼拜)[一二三四五六日天]|(?:\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*月\\s*(?:\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*[日號号]?|(?:\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*[日號号])"
    private val DAY_RANGE = Regex("($DAY_WORD)\\s*$RANGE_WORD\\s*($DAY_WORD)")
    private val COUNTS_FROM_TODAY = Regex("^(?:今|明|大?[後后]天|下)")
    private val BARE_DAY = Regex("(\\d{1,2}|[一二三四五六七八九十]{1,3})\\s*[日號号]")
    private const val SPOKEN_CLOCK = "(?:\\d{1,2}[:：]\\d{2}|(?:\\d{1,2}|[零〇一二兩两三四五六七八九十]{1,3})\\s*[點点時时](?:\\s*(?:半|一刻|三刻|(?:\\d{1,2}|[零〇一二兩两三四五六七八九十]{1,3})\\s*分?))?)"
    private val HOUR_RANGE = Regex("($PERIOD)?\\s*($SPOKEN_CLOCK|\\d{1,2})\\s*$RANGE_WORD\\s*($PERIOD)?\\s*($SPOKEN_CLOCK)")

    // Repeats. A count after them ("每週兩次") or a second day ("每週一三五", "每逢初一十五" stays for the title) is not one plain repeat.
    private const val NOT_AFTER = "(?!\\s*(?:[\\d一二兩两三四五六七八九十幾几]+\\s*[次回趟遍]))"
    private const val WEEK_WORD = "(?:週|周|星期|禮拜|礼拜)"
    private val YEARLY_LUNAR = Regex("(?:(?:農曆|农历)\\s*)?每年\\s*(?:的)?\\s*(?:(?:農曆|农历)\\s*)?($LUNAR_MONTH)月\\s*($LUNAR_DAY)(?![號号日\\d一二三四五六七八九十])")
    private val YEARLY = Regex("每年\\s*(?:的)?\\s*($NUM)\\s*月\\s*($NUM)\\s*[日號号]?(?![\\d一二三四五六七八九十])")
    // 初一十五: the pair as it is said, with or without 每月 / 每逢 / 農曆 before it, and with or without a
    // comma between the two days. One repeat of its own, not the two records it used to take.
    private val TWICE_LUNAR = Regex(
        "(?:(?:農曆|农历)\\s*)?(?:每(?:個|个)?月|每逢|逢)?\\s*(?:的)?\\s*(?:(?:農曆|农历)\\s*)?" +
            "初一\\s*[、,，和及跟與与]?\\s*(?:(?:農曆|农历)\\s*)?十五(?![號号日\\d一二三四五六七八九十])",
    )
    private val MONTHLY_LUNAR = Regex("(?:(?:農曆|农历)\\s*)?(?:每(?:個|个)?月|每逢)\\s*(?:的)?\\s*(?:(?:農曆|农历)\\s*)?($LUNAR_DAY)(?![號号日\\d一二三四五六七八九十])")
    private val MONTHLY = Regex("每(?:個|个)?月\\s*(?:的)?\\s*($NUM)\\s*[號号日]")
    private val MONTHLY_BARE = Regex("每(?:個|个)?月(?![初底中末尾\\d一二三四五六七八九十廿農农的\\s])$NOT_AFTER")
    private val WEEKLY = Regex("每(?:個|个)?$WEEK_WORD\\s*([一二三四五六日天])(?![一二三四五六日天、和及跟與与,，到至~～\\-])")
    private val WEEKLY_BARE = Regex("每(?:個|个)?$WEEK_WORD(?![一二三四五六日天末\\s])$NOT_AFTER")
    private val DAILY = Regex("(?:每(?:天|日)|天天|每(早|晨|晚))$NOT_AFTER")

    /** Day [day] of this month if it is not past, else of the first month after that has it. */
    private fun onOrAfterInMonth(today: LocalDate, day: Int): LocalDate? {
        if (day !in 1..31) return null
        var month = java.time.YearMonth.from(today)
        repeat(3) {
            if (day <= month.lengthOfMonth() && month.atDay(day) >= today) return month.atDay(day)
            month = month.plusMonths(1)
        }
        return null
    }

    /** "16日" after [first]: in its month, or the next if that day has passed or is not in it. */
    private fun sameMonthOrNext(first: LocalDate, day: Int): LocalDate? {
        if (day !in 1..31) return null
        var month = java.time.YearMonth.from(first)
        repeat(3) {
            if (day <= month.lengthOfMonth() && month.atDay(day) > first) return month.atDay(day)
            month = month.plusMonths(1)
        }
        return null
    }

    /** "下午兩點半", "14:30" or a bare "2": minutes after midnight, or null if no such time. */
    private fun spokenClock(period: String?, said: String): Int? {
        Regex("(\\d{1,2})[:：](\\d{2})").matchEntire(said)?.let { m ->
            val h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toInt()
            return if (h > 24 || min > 59) null else clock(period, h % 24, min)
        }
        val m = Regex("($NUM)(?:\\s*[點点時时](?:\\s*(半|一刻|三刻|($NUM)\\s*分?))?)?").matchEntire(said) ?: return null
        val h = number(m.groupValues[1])
        val min = when (m.groupValues[2]) {
            "" -> 0
            "半" -> 30
            "一刻" -> 15
            "三刻" -> 45
            else -> number(m.groupValues[3])
        }
        return if (h !in 0..24 || min !in 0..59) null else clock(period, h % 24, min)
    }

    /** At the end: "，提前一小時提醒我", "提前半小时", "提前 30 分鐘提醒", "提前兩天". */
    internal val AHEAD = Regex(
        "[，,]?\\s*提前\\s*(\\d{1,3}|[一二兩两三四五六七八九十]{1,3}|半)\\s*(?:個|个)?\\s*(分鐘|分钟|分|小時|小时|鐘頭|钟头|天)\\s*(?:提醒(?:我)?)?$",
    )

    /** The minutes an [AHEAD] match asks for; null when they make no sense. */
    internal fun minutesAhead(m: MatchResult): Int? {
        val count = m.groupValues[1]
        val unit = m.groupValues[2]
        val n = when (count) {
            "半" -> return when (unit) { "小時", "小时", "鐘頭", "钟头" -> 30; "天" -> 720; else -> null }
            else -> number(count)
        }
        val minutes = when (unit) {
            "天" -> n * 1440
            "小時", "小时", "鐘頭", "钟头" -> n * 60
            else -> n
        }
        return minutes.takeIf { it in 1..10_080 }
    }

    private val ASKS_REMINDER = Regex("提醒我|提醒一下")
    private const val NO_DAY = "改天|哪天|某天|日[後后]|有空(?:的[時时]候|[時时])?|有[時时][間间](?:的[時时]候)?|找(?:個|个)?[時时][間间]|不急"
    private val NO_DAY_START = Regex("^(?:$NO_DAY)\\s*[，,、]?\\s*(?:要|再|就|去)?")
    private val NO_DAY_END = Regex("[，,、\\s]*(?:$NO_DAY)(?:再|就)?(?:做|弄|處理|处理|去)?$")

    /** When-words still in the title once the phone took what it could: it did not understand all of it. */
    private val LEFT_OVER = Regex(
        "每|隔(?![壁離离開开])|月底|月初|年底|下下|第[一二三四五\\d](?:個|个)?(?:週|周|星期|禮拜|礼拜)|" +
            "(?:週|周|星期|禮拜|礼拜)[一二三四五六日天]|\\d{1,2}\\s*[號号點点]|[一二三四五六七八九十]{1,3}\\s*[點点號号]|" +
            "初[一二三四五六七八九十]|十五|農曆|农历|直到|為止|为止|連續|连续",
    )
    private val NO_REMINDER = Regex("(不用|不要|不必|無須|无须|別|别|勿)\\s*提醒")
    private val TITLE_EDGES = charArrayOf(' ', '　', '，', ',', '。', '.', '、', ':', '：', '；', ';')

    private const val NUM = "\\d{1,2}|[零〇一二兩两三四五六七八九十廿]{1,3}"
    private const val LUNAR_MONTH = "正|一|二|三|四|五|六|七|八|九|十|十一|十二|冬|臘|腊"
    private const val LUNAR_DAY = "初[一二三四五六七八九十]|十[一二三四五六七八九]?|二十|廿[一二三四五六七八九]?|三十"
    private const val PERIOD = "凌晨|清晨|早上|早晨|上午|中午|下午|傍晚|晚上|夜裡|夜里"

    private val WEEKDAYS = mapOf(
        '一' to DayOfWeek.MONDAY, '二' to DayOfWeek.TUESDAY, '三' to DayOfWeek.WEDNESDAY, '四' to DayOfWeek.THURSDAY,
        '五' to DayOfWeek.FRIDAY, '六' to DayOfWeek.SATURDAY, '日' to DayOfWeek.SUNDAY, '天' to DayOfWeek.SUNDAY,
    )

    private val EVERY = Regex("每(?:天|日|週|周|星期|禮拜|礼拜|個月|个月|月|年)")

    /** How a day felt: what is written down for its own sake, not to be done. */
    /** A thing to be done, said first: a to-do even when what it is about is a gathering. */
    private val DOING = Regex("^(整理|準備|准备|寫|写|買|买|交|帶|带|拿|收|寄|印|列印|打印|預訂|预订|訂|订|報名|报名|繳|缴|打電話|打电话|回覆|回复|聯絡|联络|聯繫|联系|通知)")
    private val DIARY_WORDS = Regex("心情|覺得|觉得|感到|開心(?!果)|开心(?!果)|難過|难过|夢見|梦见|夢到|梦到|感恩(?![節节])|慚愧|惭愧|懺悔|忏悔")

    private val EVENT_WORDS = Regex("會議|会议|開會|开会|聚會|聚会|聚餐|共修|法會|法会|佛七|講座|讲座|生日|約了|约了|看醫生|看医生|門診|门诊|面試|面试|航班|婚禮|婚礼|活動|活动")

    private fun lunarMonth(name: String): Int = when (name) {
        "正" -> 1
        "冬" -> 11
        "臘", "腊" -> 12
        else -> number(name)
    }

    /**
     * The next day on or after [today] that is lunar [day] of [month] (any month when null), in a
     * regular month. A 30th in a month of 29 days is its last day, as [Lunar.toDate] gives it.
     */
    private fun nextLunar(today: LocalDate, month: Int?, day: Int): LocalDate? {
        if (day !in 1..30 || (month != null && month !in 1..12)) return null
        val now = Lunar.of(today) ?: return null
        if (month != null) {
            return listOf(now.year, now.year + 1).firstNotNullOfOrNull { y -> Lunar.toDate(y, month, day)?.takeIf { it >= today } }
        }
        // This lunar month, else the next one(s) in turn.
        var y = now.year
        var m = now.month
        repeat(3) {
            Lunar.toDate(y, m, day)?.takeIf { it >= today }?.let { return it }
            if (m == 12) { y++; m = 1 } else m++
        }
        return null
    }

    private fun dateOf(year: Int, month: Int, day: Int): LocalDate? =
        runCatching { LocalDate.of(year, month, day) }.getOrNull()

    /** Minutes after midnight, with 下午 and 晚上 moving an hour before 12 into the afternoon. */
    private fun clock(period: String?, h: Int, min: Int): Int {
        val hour = when (period) {
            "下午", "傍晚", "晚上", "夜裡", "夜里" -> if (h in 1..11) h + 12 else h
            "中午" -> if (h in 1..2) h + 12 else h
            else -> h
        }
        return hour * 60 + min
    }

    /** 8, 十二, 二十五, 廿三, 兩 and the like, up to 99. */
    private fun number(s: String): Int {
        s.toIntOrNull()?.let { return it }
        val d = mapOf('零' to 0, '〇' to 0, '一' to 1, '二' to 2, '兩' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
        if (s.startsWith('廿')) return 20 + (s.drop(1).firstOrNull()?.let { d[it] } ?: 0)
        val ten = s.indexOf('十')
        if (ten < 0) return s.fold(0) { acc, c -> acc * 10 + (d[c] ?: 0) }
        val tens = if (ten == 0) 1 else d[s[ten - 1]] ?: 1
        val ones = s.getOrNull(ten + 1)?.let { d[it] } ?: 0
        return tens * 10 + ones
    }
}
