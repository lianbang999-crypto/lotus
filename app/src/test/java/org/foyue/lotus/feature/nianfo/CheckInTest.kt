package org.foyue.lotus.feature.nianfo

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckInTest {
    private val today = LocalDate.parse("2026-11-27")

    @Test
    fun anyOneKindOfPracticeMarksTheDay() {
        val days = checkInDays(
            counted = listOf("2026-11-20"),
            routines = listOf("2026-11-21"),
            read = listOf("2026-11-22"),
            today = today,
        )
        assertEquals(setOf("2026-11-20", "2026-11-21", "2026-11-22").map(LocalDate::parse).toSet(), days)
    }

    @Test
    fun aDayIsOneDayHoweverMuchWasDoneOnIt() {
        val days = checkInDays(listOf("2026-11-27"), listOf("2026-11-27"), listOf("2026-11-27", "2026-11-27"), today)
        val c = CheckIns(today, days)
        assertEquals(1, c.all)
        assertTrue(c.todayDone)
    }

    @Test
    fun aDayAheadOrUnreadableIsNotCounted() {
        // A to-do ticked for a day still to come, or a row that is not a date, marks nothing.
        val days = checkInDays(listOf("2026-11-28", "not a day"), emptyList(), emptyList(), today)
        assertEquals(emptySet<LocalDate>(), days)
    }

    @Test
    fun theWeekIsTheLastSevenDaysWithTodayLast() {
        val c = CheckIns(today, setOf(LocalDate.parse("2026-11-21"), today))
        val week = lastWeek(c)
        assertEquals(7, week.size)
        assertEquals(LocalDate.parse("2026-11-21") to true, week.first())
        assertEquals(today to true, week.last())
        assertEquals(2, week.count { it.second })
    }

    @Test
    fun theWholeCountOnlyGrowsAndNeverStartsAgainAfterAGap() {
        // Practised, then a week away, then again: every day practised still counts, as nothing here is a run of days.
        val before = CheckIns(today, setOf("2026-11-01", "2026-11-02", "2026-11-03").map(LocalDate::parse).toSet())
        val after = CheckIns(today, before.days + today)
        assertEquals(3, before.all)
        assertEquals(4, after.all)
        assertFalse(before.todayDone)
    }

    @Test
    fun aMonthCountsOnlyItsOwnDays() {
        val c = CheckIns(today, setOf("2026-10-31", "2026-11-01", "2026-11-27").map(LocalDate::parse).toSet())
        assertEquals(2, daysIn(c, YearMonth.of(2026, 11)))
        assertEquals(1, daysIn(c, YearMonth.of(2026, 10)))
    }
}
