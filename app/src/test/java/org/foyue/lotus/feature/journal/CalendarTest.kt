package org.foyue.lotus.feature.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class CalendarTest {
    @Test
    fun monthStartsOnTheChosenWeekday() {
        val sunday = monthWeeks(YearMonth.of(2026, 10), DayOfWeek.SUNDAY)
        // 1 October 2026 is a Thursday.
        assertEquals(LocalDate.of(2026, 9, 27), sunday.first().first())
        assertEquals(5, sunday.size)
        val monday = monthWeeks(YearMonth.of(2026, 10), DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 9, 28), monday.first().first())
        assertEquals(LocalDate.of(2026, 11, 1), monday.last().last())
    }

    @Test
    fun everyDayOfTheMonthIsShownOnce() {
        for (m in 1..12) {
            val month = YearMonth.of(2026, m)
            val weeks = monthWeeks(month, DayOfWeek.SUNDAY)
            assertTrue(weeks.all { it.size == 7 && it.first().dayOfWeek == DayOfWeek.SUNDAY })
            val days = weeks.flatten()
            assertEquals(month.lengthOfMonth(), days.count { YearMonth.from(it) == month })
            assertEquals(days.size, days.toSet().size)
        }
    }

    @Test
    fun aFebruaryCanFitInFourWeeks() {
        // February 2026 starts on a Sunday and has 28 days.
        assertEquals(4, monthWeeks(YearMonth.of(2026, 2), DayOfWeek.SUNDAY).size)
    }

    @Test
    fun weekOfContainsTheDay() {
        val week = weekOf(LocalDate.of(2026, 10, 25), DayOfWeek.MONDAY)
        assertEquals(LocalDate.of(2026, 10, 19), week.first())
        assertEquals(LocalDate.of(2026, 10, 25), week.last())
    }

    @Test
    fun countsStayShort() {
        assertEquals("1080", compactCount(1080, "萬"))
        assertEquals("1萬", compactCount(10_000, "萬"))
        assertEquals("1.2萬", compactCount(12_345, "萬"))
    }

    @Test
    fun clockIsZeroPadded() {
        assertEquals("07:05", clock(7 * 60 + 5))
    }
}
