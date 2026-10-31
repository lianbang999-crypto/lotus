package org.foyue.lotus.core

import java.time.LocalDate

/**
 * A day of the Chinese lunisolar calendar (農曆): [month] 1–12, [leap] for the intercalary
 * month (閏月) that follows the month of the same number.
 */
data class LunarDate(val year: Int, val month: Int, val day: Int, val leap: Boolean = false) {
    /** 九月、閏六月 */
    val monthName: String get() = (if (leap) "閏" else "") + MONTHS[month - 1] + "月"

    /** 初一、十五、廿九、三十 */
    val dayName: String get() = DAYS[day - 1]

    /** 九月十九 */
    val name: String get() = monthName + dayName

    /** 丙午年: the year's 干支, counted from 甲子 (1984, as from 4 CE). */
    val yearName: String get() = Math.floorMod(year - 4, 60).let { "${STEMS[it % 10]}${BRANCHES[it % 12]}年" }

    companion object {
        private const val STEMS = "甲乙丙丁戊己庚辛壬癸"
        private const val BRANCHES = "子丑寅卯辰巳午未申酉戌亥"
        private val MONTHS = listOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")
        private val DAYS = listOf(
            "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
            "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
            "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十",
        )
    }
}

/** One month of a lunar year: its number, whether it is the leap month, and its first day. */
data class LunarMonth(val month: Int, val leap: Boolean, val first: LocalDate, val length: Int)

/**
 * The lunar calendar from 1900 to 2100, worked out on the phone from a table: for each year,
 * which months have 30 days rather than 29, and which month (if any) has a leap month after it.
 *
 * The month lengths and leap months are those published by the Hong Kong Observatory (taken
 * from the lunarInfo table of jjonline/calendar.js and re-encoded). Android's own ICU Chinese
 * calendar agrees on every day except in 13 lunar years, where a new moon falls close to
 * midnight in Beijing or the leap month is placed after another month; there the Observatory
 * is followed. For example, 2027's 正月初一 is 6 February, not ICU's 7 February, and 1987's
 * leap month is 閏六月, not 閏七月. `LunarTableTest` checks this on a device.
 */
object Lunar {
    const val FIRST_YEAR = 1900
    const val LAST_YEAR = 2100

    /** 正月初一 of 1900. */
    private val START: LocalDate = LocalDate.of(1900, 1, 31)

    /**
     * Per lunar year from 1900: bit i set when the i-th month in order has 30 days; bits 13–16
     * the number of the month the leap month follows (0 for none), which is also the leap
     * month's place in that order.
     */
    private val YEARS = intArrayOf(
        0x116d2, 0x00752, 0x00ea5, 0x0b64a, 0x0064b, 0x00a9b, 0x09556, 0x0056a, 0x00b59, 0x05752, // 1900–1909
        0x00752, 0x0db25, 0x00b25, 0x00a4b, 0x0b4ab, 0x002ad, 0x0056b, 0x04b69, 0x00da9, 0x0fd92, // 1910–1919
        0x00e92, 0x00d25, 0x0ba4d, 0x00a56, 0x002b6, 0x095b5, 0x006d4, 0x00ea9, 0x05e92, 0x00e92, // 1920–1929
        0x0cd26, 0x0052b, 0x00a57, 0x0b2b6, 0x00b5a, 0x006d4, 0x06ec9, 0x00749, 0x0f693, 0x00a93, // 1930–1939
        0x0052b, 0x0ca5b, 0x00aad, 0x0056a, 0x09b55, 0x00ba4, 0x00b49, 0x05a93, 0x00a95, 0x0f52d, // 1940–1949
        0x00536, 0x00aad, 0x0b5aa, 0x005b2, 0x00da5, 0x07d4a, 0x00d4a, 0x10a95, 0x00a97, 0x00556, // 1950–1959
        0x0cab5, 0x00ad5, 0x006d2, 0x08ea5, 0x00ea5, 0x0064a, 0x06c97, 0x00a9b, 0x0f55a, 0x0056a, // 1960–1969
        0x00b69, 0x0b752, 0x00b52, 0x00b25, 0x0964b, 0x00a4b, 0x114ab, 0x002ad, 0x0056d, 0x0cb69, // 1970–1979
        0x00da9, 0x00d92, 0x09d25, 0x00d25, 0x15a4d, 0x00a56, 0x002b6, 0x0c5b5, 0x006d5, 0x00ea9, // 1980–1989
        0x0be92, 0x00e92, 0x00d26, 0x06a56, 0x00a57, 0x114d6, 0x0035a, 0x006d5, 0x0b6c9, 0x00749, // 1990–1999
        0x00693, 0x0952b, 0x0052b, 0x00a5b, 0x0555a, 0x0056a, 0x0fb55, 0x00ba4, 0x00b49, 0x0ba93, // 2000–2009
        0x00a95, 0x0052d, 0x08aad, 0x00ab5, 0x135aa, 0x005d2, 0x00da5, 0x0dd4a, 0x00d4a, 0x00c95, // 2010–2019
        0x0952e, 0x00556, 0x00ab5, 0x055b2, 0x006d2, 0x0cea5, 0x00725, 0x0064b, 0x0ac97, 0x00cab, // 2020–2029
        0x0055a, 0x06ad6, 0x00b69, 0x17752, 0x00b52, 0x00b25, 0x0da4b, 0x00a4b, 0x004ab, 0x0a55b, // 2030–2039
        0x005ad, 0x00b6a, 0x05b52, 0x00d92, 0x0fd25, 0x00d25, 0x00a55, 0x0b4ad, 0x004b6, 0x005b5, // 2040–2049
        0x06daa, 0x00ec9, 0x11e92, 0x00e92, 0x00d26, 0x0ca56, 0x00a57, 0x00556, 0x086d5, 0x00755, // 2050–2059
        0x00749, 0x06e93, 0x00693, 0x0f52b, 0x0052b, 0x00a5b, 0x0b55a, 0x0056a, 0x00b65, 0x0974a, // 2060–2069
        0x00b4a, 0x11a95, 0x00a95, 0x0052d, 0x0caad, 0x00ab5, 0x005aa, 0x08ba5, 0x00da5, 0x00d4a, // 2070–2079
        0x07c95, 0x00c96, 0x0f94e, 0x00556, 0x00ab5, 0x0b5b2, 0x006d2, 0x00ea5, 0x08e4a, 0x0068b, // 2080–2089
        0x10c97, 0x004ab, 0x0055b, 0x0cad6, 0x00b6a, 0x00752, 0x09725, 0x00b45, 0x00a8b, 0x0549b, // 2090–2099
        0x004ab, // 2100–2100
    )

    /** 正月初一 of each year, as an epoch day. */
    private val starts: LongArray = LongArray(YEARS.size + 1).also { s ->
        s[0] = START.toEpochDay()
        for (i in YEARS.indices) s[i + 1] = s[i] + (0 until monthCount(i)).sumOf { if (YEARS[i] shr it and 1 == 1) 30L else 29L }
    }

    private fun monthCount(i: Int) = if (YEARS[i] shr 13 != 0) 13 else 12

    /** The leap month of [year], or 0 when it has none. */
    fun leapMonth(year: Int): Int = YEARS.getOrNull(year - FIRST_YEAR)?.let { it shr 13 } ?: 0

    /** Months already worked out, per year: the calendar asks for the same few years again and again. */
    private val made = arrayOfNulls<List<LunarMonth>>(YEARS.size)

    /** The months of [year] in order, or empty outside the table. */
    fun months(year: Int): List<LunarMonth> {
        val i = year - FIRST_YEAR
        if (i !in YEARS.indices) return emptyList()
        return made[i] ?: monthsOf(i).also { made[i] = it }
    }

    private fun monthsOf(i: Int): List<LunarMonth> {
        val leap = YEARS[i] shr 13
        var first = LocalDate.ofEpochDay(starts[i])
        return (0 until monthCount(i)).map { k ->
            val isLeap = leap != 0 && k == leap
            val number = if (leap != 0 && k >= leap) k else k + 1
            val length = if (YEARS[i] shr k and 1 == 1) 30 else 29
            LunarMonth(number, isLeap, first, length).also { first = first.plusDays(length.toLong()) }
        }
    }

    /** The lunar date of [day], or null outside 1900–2100. */
    fun of(day: LocalDate): LunarDate? {
        val e = day.toEpochDay()
        if (e < starts.first() || e >= starts.last()) return null
        val i = starts.binarySearch(e).let { if (it >= 0) it else -it - 2 }
        val m = months(FIRST_YEAR + i).last { !it.first.isAfter(day) }
        return LunarDate(FIRST_YEAR + i, m.month, (e - m.first.toEpochDay()).toInt() + 1, m.leap)
    }

    /** How many days the month [day] falls in has: 29 or 30. */
    fun monthLength(day: LocalDate): Int? = of(day)?.let { d -> months(d.year).first { it.month == d.month && it.leap == d.leap }.length }

    /**
     * The day [day] of lunar [month] (the leap one when [leap]) in [year]; a 30th asked of a
     * 29-day month gives its last day. Null when that month does not exist.
     */
    fun toDate(year: Int, month: Int, day: Int, leap: Boolean = false): LocalDate? {
        val m = months(year).firstOrNull { it.month == month && it.leap == leap } ?: return null
        return m.first.plusDays((minOf(day, m.length) - 1).toLong())
    }
}
