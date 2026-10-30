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
 *   "下週五", "11月3日", "15號") gives its date. Both are taken out of the title.
 * - Several lines, or a long passage with no time, is a diary entry, kept word for word.
 * - A short line naming a gathering (會議, 共修, 法會…) is an all-day event; anything else a to-do.
 */
object QuickParse {
    data class Guess(val kind: RecordType, val date: LocalDate?, val time: Int?, val title: String)

    /** Above this many characters, a line with no time reads as a diary entry. */
    const val DIARY_LENGTH = 40

    fun parse(text: String, today: LocalDate): Guess {
        var rest = text.trim()
        var date: LocalDate? = null
        var period: String? = null

        fun take(regex: Regex, use: (MatchResult) -> Boolean) {
            val m = regex.find(rest) ?: return
            if (use(m)) rest = (rest.substring(0, m.range.first) + " " + rest.substring(m.range.last + 1)).trim()
        }

        // Day words that also say when in the day.
        take(Regex("(今|明)(早|晚)")) { m ->
            date = today.plusDays(if (m.groupValues[1] == "明") 1 else 0)
            period = if (m.groupValues[2] == "早") "早上" else "晚上"
            true
        }
        if (date == null) take(Regex("大[後后]天")) { date = today.plusDays(3); true }
        if (date == null) take(Regex("[後后]天")) { date = today.plusDays(2); true }
        if (date == null) take(Regex("明[天日兒儿]")) { date = today.plusDays(1); true }
        if (date == null) take(Regex("今[天日]")) { date = today; true }
        if (date == null) take(Regex("(下)?(?:週|周|星期|禮拜|礼拜)([一二三四五六日天])")) { m ->
            val day = WEEKDAYS.getValue(m.groupValues[2][0])
            date = if (m.groupValues[1].isNotEmpty()) {
                // 下週五: the Friday of next week, counted from Monday.
                today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(1).with(TemporalAdjusters.nextOrSame(day))
            } else {
                today.with(TemporalAdjusters.nextOrSame(day))
            }
            true
        }
        if (date == null) take(Regex("($NUM)\\s*月\\s*($NUM)\\s*[日號号]?")) { m ->
            dateOf(today.year, number(m.groupValues[1]), number(m.groupValues[2]))?.also { date = it } != null
        }
        if (date == null) take(Regex("(?<![\\d:：])(\\d{1,2})/(\\d{1,2})(?![\\d/])")) { m ->
            dateOf(today.year, number(m.groupValues[1]), number(m.groupValues[2]))?.also { date = it } != null
        }
        if (date == null) take(Regex("($NUM)\\s*[號号]")) { m ->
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
            .replace(Regex("^(記得|记得|提醒我|別忘了|别忘了)"), "")
            .trim(' ', '　', '，', ',', '。', '.', '、', ':', '：', '；', ';')
            .replace(Regex("\\s{2,}"), " ")
            .ifBlank { text.trim() }

        val whole = text.trim()
        val kind = when {
            time != null -> RecordType.Event
            '\n' in whole || whole.length >= DIARY_LENGTH -> RecordType.Diary
            EVENT_WORDS.containsMatchIn(title) -> RecordType.Event
            else -> RecordType.Todo
        }
        // A diary entry keeps every word as written.
        return Guess(kind, date, time, if (kind == RecordType.Diary) whole else title)
    }

    private const val NUM = "\\d{1,2}|[零〇一二兩两三四五六七八九十廿]{1,3}"
    private const val PERIOD = "凌晨|清晨|早上|早晨|上午|中午|下午|傍晚|晚上|夜裡|夜里"

    private val WEEKDAYS = mapOf(
        '一' to DayOfWeek.MONDAY, '二' to DayOfWeek.TUESDAY, '三' to DayOfWeek.WEDNESDAY, '四' to DayOfWeek.THURSDAY,
        '五' to DayOfWeek.FRIDAY, '六' to DayOfWeek.SATURDAY, '日' to DayOfWeek.SUNDAY, '天' to DayOfWeek.SUNDAY,
    )

    private val EVENT_WORDS = Regex("會議|会议|開會|开会|聚會|聚会|聚餐|共修|法會|法会|佛七|講座|讲座|生日|約了|约了|看醫生|看医生|門診|门诊|面試|面试|航班|婚禮|婚礼|活動|活动")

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
