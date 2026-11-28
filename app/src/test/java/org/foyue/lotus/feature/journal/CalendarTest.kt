package org.foyue.lotus.feature.journal

import org.foyue.lotus.core.FastDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
        assertEquals("12.3k", compactCount(12_345, "k", 1_000))
    }

    @Test
    fun clockIsZeroPadded() {
        assertEquals("07:05", clock(7 * 60 + 5))
    }

    @Test
    fun everyWeekHasOneRowAndBack() {
        val rows = WeekRows(DayOfWeek.SUNDAY)
        val day = LocalDate.of(2026, 10, 27)
        val row = rows.indexOf(day)
        assertEquals(weekOf(day, DayOfWeek.SUNDAY), rows.week(row))
        assertEquals(row + 1, rows.indexOf(LocalDate.of(2026, 11, 1)))
        // Far ends still have rows.
        assertEquals(0, rows.indexOf(LocalDate.of(1900, 1, 1)))
        assertTrue(rows.indexOf(LocalDate.of(2199, 12, 31)) == rows.count - 1)
        // Monday weeks number the same days differently but just as completely.
        val monday = WeekRows(DayOfWeek.MONDAY)
        assertEquals(weekOf(day, DayOfWeek.MONDAY), monday.week(monday.indexOf(day)))
    }

    @Test
    fun theMonthInViewIsTheOneWithMostDaysShowing() {
        val rows = WeekRows(DayOfWeek.SUNDAY)
        // Lifebear's own example: from the week of Oct 25 down, the screen reads 11月.
        val start = rows.indexOf(LocalDate.of(2026, 10, 25))
        assertEquals(YearMonth.of(2026, 11), monthInView((start until start + 6).map(rows::week)))
        // From Dec 6 down six rows: still December.
        val dec = rows.indexOf(LocalDate.of(2026, 12, 6))
        assertEquals(YearMonth.of(2026, 12), monthInView((dec until dec + 6).map(rows::week)))
        assertEquals(null, monthInView(emptyList()))
    }

    @Test
    fun monthsAlternateShading() {
        assertTrue(!shadedMonth(LocalDate.of(2026, 10, 1)))
        assertTrue(shadedMonth(LocalDate.of(2026, 11, 30)))
        assertTrue(!shadedMonth(LocalDate.of(2026, 12, 1)))
        assertTrue(shadedMonth(LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun aQuietMonthMarksOnlyWhatIsLookedFor() {
        fun quiet(d: Int, fast: FastDays = FastDays.None) = lunarLabel(LocalDate.of(2026, 10, d), fast, everyDay = false)?.text
        // 1 Oct 2026 is 八月廿一: an ordinary day is left bare, unless every day is asked for.
        assertNull(quiet(1))
        assertEquals("廿一", lunarLabel(LocalDate.of(2026, 10, 1), FastDays.None)?.text)
        assertEquals("燃燈佛誕", quiet(2))
        assertEquals("九月", quiet(10))
        assertEquals("十五", quiet(24))
        // 九月初八 is one of the six fast days, marked only when they are chosen, and by its mark alone.
        assertNull(lunarLabel(LocalDate.of(2026, 10, 17), FastDays.None, everyDay = false))
        assertEquals(LunarLabel(null, holy = false, fast = FastDays.Six, plain = true), lunarLabel(LocalDate.of(2026, 10, 17), FastDays.Six, everyDay = false))
        assertEquals(LunarLabel("初八", holy = false, fast = FastDays.Six, plain = true), lunarLabel(LocalDate.of(2026, 10, 17), FastDays.Six))
        // Within the ten it is still one of the six, and says so; 九月十八 is one the ten add.
        assertEquals(FastDays.Six, lunarLabel(LocalDate.of(2026, 10, 17), FastDays.Ten)?.fast)
        assertEquals(FastDays.Ten, lunarLabel(LocalDate.of(2026, 10, 27), FastDays.Ten)?.fast)
        assertNull(lunarLabel(LocalDate.of(2026, 10, 27), FastDays.Six)?.fast)
    }

    @Test
    fun aWeekHeadLeavesTheHolyDayToTheBand() {
        // 2 Oct 2026 is 燃燈佛誕 on 八月廿二: the band names it, so the head says only the lunar day, if every day is asked for.
        assertEquals(LunarLabel(null, holy = false, plain = true), headLunar(LocalDate.of(2026, 10, 2), FastDays.None, everyDay = false))
        assertEquals("廿二", headLunar(LocalDate.of(2026, 10, 2), FastDays.None, everyDay = true)?.text)
        // Any other day is as its month cell says it.
        assertEquals(lunarLabel(LocalDate.of(2026, 10, 23), FastDays.Ten, false), headLunar(LocalDate.of(2026, 10, 23), FastDays.Ten, false))
    }

    @Test
    fun theSolarTermsTakeTheLunarDaysPlaceButNotAHolyDays() {
        // 霜降 falls on 23 Oct 2026, 九月十四, one of the six fast days: the term shows, not as the plain lunar day, so
        // the cell moves it under the date and the fast mark stands beside it.
        assertEquals(LunarLabel("霜降", holy = false, fast = FastDays.Six), lunarLabel(LocalDate.of(2026, 10, 23), FastDays.Ten, everyDay = false))
        assertEquals("寒露", lunarLabel(LocalDate.of(2026, 10, 8), FastDays.None, everyDay = false)?.text)
    }

    @Test
    fun turningTheWeekKeepsTheWeekday() {
        val rows = WeekRows(DayOfWeek.SUNDAY)
        val wed = LocalDate.of(2026, 11, 11)
        val row = rows.indexOf(wed)
        assertEquals(LocalDate.of(2026, 11, 18), rows.sameWeekday(wed, row + 1))
        assertEquals(LocalDate.of(2026, 11, 4), rows.sameWeekday(wed, row - 1))
        assertEquals(wed, rows.sameWeekday(wed, row))
    }

    @Test
    fun theMonthRestsWhereItWasIfTheWeekIsInIt() {
        val rows = WeekRows(DayOfWeek.SUNDAY)
        val day = LocalDate.of(2026, 11, 18)
        val row = rows.indexOf(day)
        // In sight: the month stays where the user left it, top or foot.
        assertEquals(row, rows.restingRow(day, row))
        assertEquals(row - 5, rows.restingRow(day, row - 5))
        // Out of sight, above or below: the day's own month from its first week.
        val firstWeek = rows.indexOf(LocalDate.of(2026, 11, 1))
        assertEquals(firstWeek, rows.restingRow(day, row - 6))
        assertEquals(firstWeek, rows.restingRow(day, row + 1))
    }

    @Test
    fun aDayAndItsPlaceAreTheSame() {
        val rows = WeekRows(DayOfWeek.SUNDAY)
        val day = LocalDate.of(2026, 11, 7)
        assertEquals(day, rows.dayAt(rows.dayIndex(day)))
        assertEquals(day.plusDays(1), rows.dayAt(rows.dayIndex(day) + 1))
        assertEquals(LocalDate.of(2199, 12, 31), rows.dayAt(rows.dayIndex(LocalDate.of(2199, 12, 31))))
        assertEquals(true, rows.dayIndex(LocalDate.of(2199, 12, 31)) < rows.days)
    }

    @Test
    fun aViewIsKeptByItsKey() {
        JournalView.entries.forEach { assertEquals(it, JournalView.of(it.key)) }
        assertEquals(JournalView.Month, JournalView.of("something older"))
    }

    private fun stretch(id: String, from: String, to: String, created: Long = 0) =
        org.foyue.lotus.data.Record(id = id, type = "event", date = from, endDate = to, aiReadable = true, createdAt = created, updatedAt = created)

    @Test
    fun stretchesKeepTheirLineAcrossTheDays() {
        val lanes = spanLanes(
            listOf(
                stretch("a", "2026-11-10", "2026-11-16"),
                stretch("b", "2026-11-12", "2026-11-13"),
                // b is over by then: its line is free.
                stretch("c", "2026-11-14", "2026-11-15"),
                // a and c hold the two lines on the 15th.
                stretch("d", "2026-11-15", "2026-11-17"),
            ),
        )
        assertEquals(mapOf("a" to 0, "b" to 1, "c" to 1, "d" to 2), lanes)
    }

    @Test
    fun aDayLeavesTheLineOfAStretchThatIsNotOnIt() {
        val first = stretch("a", "2026-11-10", "2026-11-12")
        val second = stretch("b", "2026-11-11", "2026-11-14")
        val lanes = spanLanes(listOf(first, second))
        val day = LocalDate.of(2026, 11, 13)
        val plain = org.foyue.lotus.data.Record(id = "p", type = "todo", date = day.toString(), aiReadable = true, createdAt = 0, updatedAt = 0)
        val lines = cellLines(listOf(Occurrence(plain, day, false), Occurrence(second, day, false)), lanes)
        assertEquals(listOf(null, "b", "p"), lines.map { it?.item?.id })
    }

    @Test
    fun theWayBackToTodayShowsOnlyAwayFromIt() {
        val today = LocalDate.of(2026, 11, 11)
        val mon = java.time.DayOfWeek.MONDAY
        assertEquals(false, awayFromToday(JournalView.Month, LocalDate.of(2026, 11, 1), today, null, today, mon))
        assertEquals(true, awayFromToday(JournalView.Month, LocalDate.of(2026, 12, 1), today, null, today, mon))
        assertEquals(true, awayFromToday(JournalView.Month, LocalDate.of(2026, 11, 1), today, LocalDate.of(2026, 11, 20), today, mon))
        assertEquals(false, awayFromToday(JournalView.Week, today, LocalDate.of(2026, 11, 15), null, today, mon))
        assertEquals(true, awayFromToday(JournalView.Week, today, LocalDate.of(2026, 11, 16), null, today, mon))
        assertEquals(true, awayFromToday(JournalView.Day, today, LocalDate.of(2026, 11, 12), null, today, mon))
        assertEquals(false, awayFromToday(JournalView.Day, today, today, today, today, mon))
    }
}
