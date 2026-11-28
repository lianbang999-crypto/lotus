package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LunarTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test
    fun knownDaysMatchThePublishedCalendar() {
        // 正月初一 (Lunar New Year), as the Hong Kong Observatory gives them.
        assertEquals(LunarDate(2024, 1, 1), Lunar.of(d(2024, 2, 10)))
        assertEquals(LunarDate(2025, 1, 1), Lunar.of(d(2025, 1, 29)))
        assertEquals(LunarDate(2026, 1, 1), Lunar.of(d(2026, 2, 17)))
        // Where Android's ICU says 7 February.
        assertEquals(LunarDate(2027, 1, 1), Lunar.of(d(2027, 2, 6)))
        assertEquals(LunarDate(2026, 12, 29), Lunar.of(d(2027, 2, 5)))
        // 端午 and 中秋 in 2026.
        assertEquals(LunarDate(2026, 5, 5), Lunar.of(d(2026, 6, 19)))
        assertEquals(LunarDate(2026, 8, 15), Lunar.of(d(2026, 9, 25)))
        // 觀世音菩薩出家日 this year falls on 28 October.
        assertEquals(LunarDate(2026, 9, 19), Lunar.of(d(2026, 10, 28)))
        assertEquals(d(2026, 10, 28), Lunar.toDate(2026, 9, 19))
    }

    @Test
    fun leapMonthsAreWhereTheyBelong() {
        assertEquals(8, Lunar.leapMonth(1900))
        assertEquals(6, Lunar.leapMonth(1987))
        assertEquals(2, Lunar.leapMonth(2023))
        assertEquals(6, Lunar.leapMonth(2025))
        assertEquals(0, Lunar.leapMonth(2026))
        assertEquals(11, Lunar.leapMonth(2033))
        // 閏六月初一 of 2025 follows the last day of the sixth month.
        val leapFirst = Lunar.toDate(2025, 6, 1, leap = true)!!
        assertEquals(LunarDate(2025, 6, 1, leap = true), Lunar.of(leapFirst))
        assertEquals(LunarDate(2025, 6, Lunar.monthLength(leapFirst.minusDays(1))!!), Lunar.of(leapFirst.minusDays(1)))
        assertEquals("閏六月", Lunar.of(leapFirst)!!.monthName)
        assertNull(Lunar.toDate(2026, 6, 1, leap = true))
    }

    @Test
    fun everyDayRoundTripsAndDaysFollowOneAnother() {
        var day = d(1900, 1, 31)
        var last = Lunar.of(day)!!
        assertEquals(LunarDate(1900, 1, 1), last)
        while (day < d(2101, 1, 1)) {
            day = day.plusDays(1)
            val l = Lunar.of(day) ?: break
            assertEquals(day, Lunar.toDate(l.year, l.month, l.day, l.leap))
            // Each day is the next day of the month, or the first of the next month.
            assertTrue(l.day == last.day + 1 || (l.day == 1 && last.day in 29..30))
            last = l
        }
        assertNull(Lunar.of(d(1899, 12, 31)))
    }

    @Test
    fun aThirtiethAskedOfAShortMonthIsItsLastDay() {
        // 2026's 十二月 has 29 days.
        assertEquals(d(2027, 2, 5), Lunar.toDate(2026, 12, 30))
    }

    @Test
    fun namesReadAsInACalendar() {
        assertEquals("九月十九", LunarDate(2026, 9, 19).name)
        assertEquals("正月初一", LunarDate(2026, 1, 1).name)
        assertEquals("十一月廿九", LunarDate(2026, 11, 29).name)
        assertEquals("閏六月三十", LunarDate(2025, 6, 30, leap = true).name)
    }

    @Test
    fun holyDaysFallOnTheirLunarDays() {
        assertEquals("觀世音菩薩出家日", HolyDays.on(d(2026, 10, 28))?.name)
        assertEquals("彌陀聖誕", HolyDays.on(Lunar.toDate(2026, 11, 17)!!)?.short)
        assertNull(HolyDays.on(d(2026, 10, 27)))
        // 地藏菩薩聖誕 is kept on 七月三十, or 廿九 when the month is short.
        val july = Lunar.months(2026).first { it.month == 7 && !it.leap }
        assertEquals("地藏菩薩聖誕", HolyDays.on(july.first.plusDays((july.length - 1).toLong()))?.name)
        // Not in a leap month.
        assertNull(HolyDays.on(LunarDate(2025, 6, 19, leap = true), 29))
        assertEquals("觀世音菩薩成道日", HolyDays.on(LunarDate(2025, 6, 19), 29)?.name)
    }

    @Test
    fun fastDaysFollowTheSixAndTheTen() {
        fun six(day: Int, len: Int = 30) = HolyDays.isFastDay(LunarDate(2026, 3, day), len, FastDays.Six)
        fun ten(day: Int, len: Int = 30) = HolyDays.isFastDay(LunarDate(2026, 3, day), len, FastDays.Ten)
        assertEquals(listOf(8, 14, 15, 23, 29, 30), (1..30).filter { six(it) })
        assertEquals(listOf(8, 14, 15, 23, 28, 29), (1..29).filter { six(it, 29) })
        assertEquals(listOf(1, 8, 14, 15, 18, 23, 24, 28, 29, 30), (1..30).filter { ten(it) })
        assertEquals(listOf(1, 8, 14, 15, 18, 23, 24, 27, 28, 29), (1..29).filter { ten(it, 29) })
        assertFalse(HolyDays.isFastDay(LunarDate(2026, 3, 15), 30, FastDays.None))
        // Which it is: the six stay the six within the ten, and the ten add 初一、十八、廿四 and the third from last.
        fun kind(day: Int, set: FastDays) = HolyDays.fastKind(LunarDate(2026, 3, day), 30, set)
        assertEquals(listOf(1, 18, 24, 28), (1..30).filter { kind(it, FastDays.Ten) == FastDays.Ten })
        assertEquals((1..30).filter { six(it) }, (1..30).filter { kind(it, FastDays.Ten) == FastDays.Six })
        assertEquals((1..30).filter { six(it) }, (1..30).filter { kind(it, FastDays.Six) == FastDays.Six })
        assertNull(kind(15, FastDays.None))
    }

    @Test
    fun theFullerTableAndTheBuddhistYear() {
        // The days added from the common table, and 佛曆 = the year + 544.
        assertEquals("龍樹聖誕", HolyDays.on(Lunar.toDate(2026, 7, 24)!!)?.short)
        assertEquals("韋馱菩薩聖誕", HolyDays.on(Lunar.toDate(2026, 6, 3)!!)?.name)
        assertEquals("華嚴菩薩聖誕", HolyDays.on(LunarDate(2026, 12, 29), 30)?.name)
        assertEquals(2570, HolyDays.buddhistYear(2026))
        assertEquals(FastDays.Ten, FastDays.Default)
    }
}
