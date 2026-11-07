package org.foyue.lotus.core

import org.foyue.lotus.data.RecordType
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
 * - What repeats ("每週三共修") names no one day: its words stay as written, and its repeat is set in the editor.
 * - A short line naming a gathering (會議, 共修, 法會…) is an all-day event; anything else a to-do.
 * - "提醒我" asks for a reminder at the time, "提前一小時提醒我" for one that long before.
 */
object QuickParse {
    /** [remind] is how many minutes before the time a reminder was asked for (0: at the time); null when none was. */
    data class Guess(val kind: RecordType, val date: LocalDate?, val time: Int?, val title: String, val remind: Int? = null)

    /** Above this many characters, a line with no time reads as a diary entry. */
    const val DIARY_LENGTH = 40

    /** Above this many characters it is a diary entry even if it mentions an hour: a passage is not one event's title. */
    const val PASSAGE_LENGTH = 100

    fun parse(text: String, today: LocalDate): Guess {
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

        // Day words that also say when in the day.
        take(Regex("(今|明)(早|晚)")) { m ->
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
        take(Regex("($PERIOD)?\\s*(\\d{1,2})[:：](\\d{2})")) { m ->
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

        val title = rest
            .trim(*TITLE_EDGES)
            .replace(Regex("^(記得|记得|提醒我|別忘了|别忘了)"), "")
            .replace(Regex("[，,、\\s]*提醒我$"), "")
            .trim(*TITLE_EDGES)
            .replace(Regex("\\s{2,}"), " ")
            .ifBlank { text.trim() }

        val whole = text.trim()
        val kind = when {
            whole.length >= PASSAGE_LENGTH -> RecordType.Diary
            time != null -> RecordType.Event
            '\n' in whole || whole.length >= DIARY_LENGTH -> RecordType.Diary
            DIARY_WORDS.containsMatchIn(whole) -> RecordType.Diary
            EVENT_WORDS.containsMatchIn(title) -> RecordType.Event
            else -> RecordType.Todo
        }
        // A diary entry keeps every word as written, and what it mentions asks nothing of the phone.
        return if (kind == RecordType.Diary) Guess(kind, date, time, whole) else Guess(kind, date, time, title, remind)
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
