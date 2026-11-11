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

    @Test
    fun anEndIsAfterItsStartTheSameDay() {
        val ends = endChoices(9 * 60, null)
        assertEquals(9 * 60 + 30, ends.first())
        assertEquals(23 * 60 + 30, ends.last())
        assertEquals(listOf(600, 615, 630), endChoices(9 * 60 + 30, 615).take(3))
        assertEquals(emptyList<Int>(), endChoices(23 * 60 + 30, null))
    }

    @Test
    fun aMovedStartKeepsItsLength() {
        assertEquals(11 * 60, keptEnd(9 * 60, 10 * 60, 10 * 60))
        assertNull(keptEnd(9 * 60, 10 * 60, 23 * 60 + 30))
        assertNull(keptEnd(9 * 60, null, 10 * 60))
        assertNull(keptEnd(9 * 60, 10 * 60, null))
        assertNull(keptEnd(null, 10 * 60, 8 * 60))
    }

    @Test
    fun aMovedStretchKeepsItsDays() {
        val first = LocalDate.of(2026, 11, 10)
        assertEquals(LocalDate.of(2026, 11, 22), keptLastDay(first, LocalDate.of(2026, 11, 12), LocalDate.of(2026, 11, 20)))
        assertNull(keptLastDay(first, null, LocalDate.of(2026, 11, 20)))
    }
}
