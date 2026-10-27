package org.foyue.lotus.core

import java.time.LocalDate

/** A day the Buddhist calendar keeps: its full name, and a short one for a calendar cell. */
data class HolyDay(val name: String, val short: String)

/** Which fast days (齋日) the calendar marks, if any. */
enum class FastDays { None, Six, Ten }

/**
 * The buddhas' and bodhisattvas' days and the fast days, by the lunar calendar.
 *
 * The days are those of the 佛菩薩聖誕表 commonly printed in Chinese Buddhist calendars and
 * daily-recitation books, kept to the ones most observed; temples in some places keep a few on
 * other days. 印光大師's birth (十二月十二) and passing (十一月初四, 1940) are added for this app's
 * readers of the 文鈔. A day kept on the 30th is kept on the 29th in a month of 29 days.
 * Holy days fall in the regular month, not a leap month; fast days are kept every month.
 */
object HolyDays {
    private val DAYS: Map<Pair<Int, Int>, HolyDay> = mapOf(
        (1 to 1) to HolyDay("彌勒菩薩聖誕", "彌勒聖誕"),
        (2 to 8) to HolyDay("釋迦牟尼佛出家日", "釋迦出家"),
        (2 to 15) to HolyDay("釋迦牟尼佛涅槃日", "釋迦涅槃"),
        (2 to 19) to HolyDay("觀世音菩薩聖誕", "觀音聖誕"),
        (2 to 21) to HolyDay("普賢菩薩聖誕", "普賢聖誕"),
        (3 to 16) to HolyDay("準提菩薩聖誕", "準提聖誕"),
        (4 to 4) to HolyDay("文殊菩薩聖誕", "文殊聖誕"),
        (4 to 8) to HolyDay("釋迦牟尼佛聖誕（浴佛節）", "浴佛節"),
        (6 to 19) to HolyDay("觀世音菩薩成道日", "觀音成道"),
        (7 to 13) to HolyDay("大勢至菩薩聖誕", "勢至聖誕"),
        (7 to 15) to HolyDay("盂蘭盆節（佛歡喜日）", "盂蘭盆"),
        (7 to 30) to HolyDay("地藏菩薩聖誕", "地藏聖誕"),
        (8 to 22) to HolyDay("燃燈佛聖誕", "燃燈佛誕"),
        (9 to 19) to HolyDay("觀世音菩薩出家日", "觀音出家"),
        (9 to 30) to HolyDay("藥師佛聖誕", "藥師佛誕"),
        (10 to 5) to HolyDay("達摩祖師聖誕", "達摩祖誕"),
        (11 to 4) to HolyDay("印光大師往生紀念日", "印祖往生"),
        (11 to 17) to HolyDay("阿彌陀佛聖誕", "彌陀聖誕"),
        (12 to 8) to HolyDay("釋迦牟尼佛成道日（臘八）", "釋迦成道"),
        (12 to 12) to HolyDay("印光大師誕辰", "印祖誕辰"),
    )

    /** The holy day kept on [d] (in a month of [length] days), if any. */
    fun on(d: LunarDate, length: Int): HolyDay? {
        if (d.leap) return null
        DAYS[d.month to d.day]?.let { return it }
        // A day kept on the 30th falls on the 29th when the month has no 30th.
        return if (length == 29 && d.day == 29) DAYS[d.month to 30] else null
    }

    /** The holy day on [day], if any. */
    fun on(day: LocalDate): HolyDay? = Lunar.of(day)?.let { d -> on(d, Lunar.monthLength(day) ?: 30) }

    /**
     * Whether [d] (in a month of [length] days) is a fast day: the six (初八、十四、十五、廿三
     * and the last two days) or the ten (初一、初八、十四、十五、十八、廿三、廿四 and the last three).
     */
    fun isFastDay(d: LunarDate, length: Int, kind: FastDays): Boolean {
        val fromEnd = length - d.day
        return when (kind) {
            FastDays.None -> false
            FastDays.Six -> d.day in setOf(8, 14, 15, 23) || fromEnd <= 1
            FastDays.Ten -> d.day in setOf(1, 8, 14, 15, 18, 23, 24) || fromEnd <= 2
        }
    }

    /** Every holy day from [from] to [to], inclusive, in order. */
    fun between(from: LocalDate, to: LocalDate): List<Pair<LocalDate, HolyDay>> =
        generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.mapNotNull { d -> on(d)?.let { d to it } }.toList()
}
