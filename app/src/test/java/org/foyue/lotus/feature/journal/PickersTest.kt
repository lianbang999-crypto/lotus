package org.foyue.lotus.feature.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

class PickersTest {
    @Test
    fun aMonthStartsUnderItsWeekday() {
        // 2026-11-01 is a Sunday.
        val fromSunday = monthCells(YearMonth.of(2026, 11), DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 11, 1), fromSunday.first())
        assertEquals(30, fromSunday.size)
        val fromMonday = monthCells(YearMonth.of(2026, 11), DayOfWeek.MONDAY)
        assertEquals(6, fromMonday.takeWhile { it == null }.size)
        assertEquals(LocalDate.of(2026, 11, 30), fromMonday.last())
        assertNull(fromMonday.first())
    }

    @Test
    fun theHalfHoursHoldAMinuteBetweenThem() {
        assertEquals(48, halfHours(9 * 60).size)
        val odd = halfHours(10 * 60 + 15)
        assertEquals(49, odd.size)
        assertEquals(listOf(600, 615, 630), odd.subList(odd.indexOf(600), odd.indexOf(600) + 3))
        assertEquals(48, halfHours(null).size)
    }
}
