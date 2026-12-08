package org.foyue.lotus.core

import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class RecurrenceTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test
    fun aOneOffItemOccursOnlyOnItsDay() {
        val s = Schedule(d("2026-10-25"), Repeat.None)
        assertEquals(listOf(d("2026-10-25")), s.occurrences(d("2026-10-01"), d("2026-10-31")))
        assertNull(s.nextOnOrAfter(d("2026-10-26")))
    }

    @Test
    fun dailyStartsOnItsFirstDayAndStopsAtUntil() {
        val s = Schedule(d("2026-10-20"), Repeat.Daily, until = d("2026-10-22"))
        assertEquals(
            listOf(d("2026-10-20"), d("2026-10-21"), d("2026-10-22")),
            s.occurrences(d("2026-10-01"), d("2026-10-31")),
        )
    }

    @Test
    fun aRepeatOverAStretchOfDaysHoldsOnlyThoseDays() {
        // 佛七: every day, for seven days and no more.
        val week = Schedule(d("2026-10-20"), Repeat.Daily, until = d("2026-10-26"))
        assertEquals(7, week.occurrences(d("2026-10-01"), d("2026-11-30")).size)
        assertTrue(week.occursOn(d("2026-10-26")))
        assertFalse(week.occursOn(d("2026-10-27")))
        assertNull(week.nextOnOrAfter(d("2026-10-27")))
        // 七七四十九天, counted from its first day.
        val fortyNine = Schedule(d("2026-10-20"), Repeat.Daily, until = d("2026-12-07"))
        assertEquals(49, fortyNine.occurrences(d("2026-10-01"), d("2027-01-31")).size)
    }

    @Test
    fun anEndOnTheFirstDayLeavesThatOneDay() {
        // The editor and the web both let the first day itself be the end: one occurrence, not none.
        val s = Schedule(d("2026-10-20"), Repeat.Daily, until = d("2026-10-20"))
        assertEquals(listOf(d("2026-10-20")), s.occurrences(d("2026-10-01"), d("2026-10-31")))
        assertNull(s.nextOnOrAfter(d("2026-10-21")))
    }

    @Test
    fun anEndBetweenTwoOccurrencesLeavesTheFirst() {
        // 每週三 from the 21st, ending on the 24th: the 28th is past its end.
        val s = Schedule(d("2026-10-21"), Repeat.Weekly, until = d("2026-10-24"))
        assertEquals(listOf(d("2026-10-21")), s.occurrences(d("2026-10-01"), d("2026-11-30")))
    }

    @Test
    fun aRepeatIsNotRemindedPastItsEnd() {
        val daily = item(date = "2026-10-25", repeat = Repeat.Daily, repeatUntil = "2026-10-26")
        val before = ZonedDateTime.of(2026, 10, 25, 6, 0, 0, 0, shanghai)
        assertEquals(d("2026-10-25"), nextReminder(daily, before)!!.day)
        val after = ZonedDateTime.of(2026, 10, 25, 8, 0, 0, 0, shanghai)
        assertEquals(d("2026-10-26"), nextReminder(daily, after)!!.day)
        val past = ZonedDateTime.of(2026, 10, 26, 8, 0, 0, 0, shanghai)
        assertNull(nextReminder(daily, past))
    }

    @Test
    fun weeklyKeepsTheWeekday() {
        val s = Schedule(d("2026-10-21"), Repeat.Weekly) // a Wednesday
        assertEquals(
            listOf(d("2026-10-21"), d("2026-10-28"), d("2026-11-04")),
            s.occurrences(d("2026-10-19"), d("2026-11-08")),
        )
        assertTrue(s.occursOn(d("2026-12-30")))
        assertFalse(s.occursOn(d("2026-12-31")))
    }

    @Test
    fun monthlyOnThe31stSkipsShortMonths() {
        val s = Schedule(d("2026-01-31"), Repeat.Monthly)
        assertEquals(
            listOf(d("2026-01-31"), d("2026-03-31"), d("2026-05-31"), d("2026-07-31"), d("2026-08-31")),
            s.occurrences(d("2026-01-01"), d("2026-09-15")),
        )
    }

    @Test
    fun yearlyOnLeapDayOccursOnlyInLeapYears() {
        val s = Schedule(d("2024-02-29"), Repeat.Yearly)
        assertEquals(d("2028-02-29"), s.nextOnOrAfter(d("2024-03-01")))
        assertEquals(listOf(d("2024-02-29"), d("2028-02-29")), s.occurrences(d("2024-01-01"), d("2031-12-31")))
    }

    @Test
    fun nothingOccursBeforeTheStart() {
        val s = Schedule(d("2026-10-25"), Repeat.Daily)
        assertEquals(d("2026-10-25"), s.nextOnOrAfter(d("2026-01-01")))
    }

    private val shanghai = ZoneId.of("Asia/Shanghai")

    private fun item(
        date: String = "2026-10-25",
        time: Int? = 7 * 60 + 30,
        repeat: Repeat = Repeat.None,
        remindBefore: Int? = 0,
        type: RecordType = RecordType.Todo,
        repeatUntil: String? = null,
    ) = Record(
        id = "i", type = type.id, title = "早課", date = date, time = time, repeat = repeat,
        repeatUntil = repeatUntil, remindBefore = remindBefore, createdAt = 0, updatedAt = 0,
    )

    @Test
    fun remindsAtTheTimeMinusTheLeadTime() {
        val now = ZonedDateTime.of(2026, 10, 25, 6, 0, 0, 0, shanghai)
        val r = nextReminder(item(remindBefore = 15), now)!!
        assertEquals(d("2026-10-25"), r.day)
        assertEquals(ZonedDateTime.of(2026, 10, 25, 7, 15, 0, 0, shanghai), r.at)
    }

    @Test
    fun aPassedReminderMovesToTheNextOccurrence() {
        val now = ZonedDateTime.of(2026, 10, 25, 7, 30, 0, 0, shanghai)
        val r = nextReminder(item(repeat = Repeat.Daily), now)!!
        assertEquals(d("2026-10-26"), r.day)
    }

    @Test
    fun aDayAheadReminderCanFallTheDayBefore() {
        val now = ZonedDateTime.of(2026, 10, 25, 21, 0, 0, 0, shanghai)
        // Occurs on the 27th at 07:30; reminded on the 26th at 07:30.
        val r = nextReminder(item(date = "2026-10-27", remindBefore = 1440), now)!!
        assertEquals(ZonedDateTime.of(2026, 10, 26, 7, 30, 0, 0, shanghai), r.at)
    }

    @Test
    fun aLeadTimeAlreadyPastRemindsOnTime() {
        // Written down at 22:39 for 22:43, reminded half an hour ahead: that moment has gone by.
        val at = ZonedDateTime.of(2026, 10, 25, 22, 43, 0, 0, shanghai)
        val now = ZonedDateTime.of(2026, 10, 25, 22, 39, 0, 0, shanghai)
        val r = nextReminder(item(time = 22 * 60 + 43, remindBefore = 30), now)!!
        assertEquals(d("2026-10-25"), r.day)
        assertEquals(at, r.at)
        assertTrue(leadHasPassed(at, 30, now))
    }

    @Test
    fun anOccurrenceWhollyPastIsNotRemindedAtAll() {
        val at = ZonedDateTime.of(2026, 10, 25, 22, 43, 0, 0, shanghai)
        val now = ZonedDateTime.of(2026, 10, 25, 23, 0, 0, 0, shanghai)
        assertNull(nextReminder(item(time = 22 * 60 + 43, remindBefore = 30), now))
        assertFalse(leadHasPassed(at, 30, now))
    }

    @Test
    fun aRepeatingItemKeepsItsLeadTimeFromTheNextDayOn() {
        val daily = item(time = 22 * 60 + 43, remindBefore = 30, repeat = Repeat.Daily)
        val now = ZonedDateTime.of(2026, 10, 25, 22, 39, 0, 0, shanghai)
        assertEquals(ZonedDateTime.of(2026, 10, 25, 22, 43, 0, 0, shanghai), nextReminder(daily, now)!!.at)
        val rung = ZonedDateTime.of(2026, 10, 25, 22, 43, 0, 0, shanghai)
        assertEquals(ZonedDateTime.of(2026, 10, 26, 22, 13, 0, 0, shanghai), nextReminder(daily, rung)!!.at)
    }

    @Test
    fun aReminderOnTimeOrStillAheadSaysNothing() {
        val now = ZonedDateTime.of(2026, 10, 25, 7, 0, 0, 0, shanghai)
        val at = ZonedDateTime.of(2026, 10, 25, 7, 30, 0, 0, shanghai)
        assertFalse(leadHasPassed(at, 0, now))
        assertFalse(leadHasPassed(at, 15, now))
    }

    @Test
    fun doneOccurrencesAreNotReminded() {
        val now = ZonedDateTime.of(2026, 10, 25, 6, 0, 0, 0, shanghai)
        val r = nextReminder(item(repeat = Repeat.Daily), now) { it == d("2026-10-25") }!!
        assertEquals(d("2026-10-26"), r.day)
    }

    @Test
    fun noTimeOrNoReminderMeansNoAlarm() {
        val now = ZonedDateTime.of(2026, 10, 25, 6, 0, 0, 0, shanghai)
        assertNull(nextReminder(item(time = null), now))
        assertNull(nextReminder(item(remindBefore = null), now))
        assertNull(nextReminder(item(date = "2026-10-24"), now))
    }

    @Test
    fun aReminderInASpringForwardGapStillFires() {
        val berlin = ZoneId.of("Europe/Berlin")
        // 2026-03-29 02:30 does not exist in Berlin; it resolves to 03:30 local time.
        val now = ZonedDateTime.of(2026, 3, 29, 0, 0, 0, 0, berlin)
        val r = nextReminder(item(date = "2026-03-29", time = 2 * 60 + 30), now)!!
        assertEquals(d("2026-03-29"), r.day)
        assertTrue(r.at.isAfter(now))
    }

    @Test
    fun lunarMonthlyKeepsTheLunarDayEveryMonthLeapMonthsToo() {
        // 九月十五 of 2026, then every 十五 after it.
        val start = Lunar.toDate(2026, 9, 15)!!
        val s = Schedule(start, Repeat.LunarMonthly)
        val shown = s.occurrences(start, start.plusDays(100))
        assertEquals(listOf(start, Lunar.toDate(2026, 10, 15), Lunar.toDate(2026, 11, 15), Lunar.toDate(2026, 12, 15)), shown)
        assertTrue(shown.all { Lunar.of(it)!!.day == 15 })
        // 2025 has a 閏六月: its 十五 counts as well.
        val y2025 = Schedule(Lunar.toDate(2025, 6, 15)!!, Repeat.LunarMonthly)
        assertEquals(Lunar.toDate(2025, 6, 15, leap = true), y2025.nextOnOrAfter(Lunar.toDate(2025, 6, 16)!!))
    }

    @Test
    fun aLunarThirtiethIsKeptOnTheLastDayOfAShortMonth() {
        val s = Schedule(Lunar.toDate(2026, 11, 30)!!, Repeat.LunarMonthly)
        // 2026's 十二月 has 29 days: its occurrence is the 廿九, the day before 正月初一.
        assertEquals(LocalDate.of(2027, 2, 5), s.nextOnOrAfter(Lunar.toDate(2026, 12, 1)!!))
        assertEquals(LocalDate.of(2027, 2, 6), Lunar.toDate(2027, 1, 1))
    }

    @Test
    fun theFirstAndFifteenthComeTwiceEveryLunarMonth() {
        // 初一十五 keeps its own two days, not the day it was written on: written on 九月廿一, it
        // falls on the next 初一 and every 初一 and 十五 after that.
        val start = Lunar.toDate(2026, 9, 21)!!
        val s = Schedule(start, Repeat.LunarTwiceMonthly)
        val shown = s.occurrences(start, start.plusDays(70))
        assertTrue(shown.all { Lunar.of(it)!!.day == 1 || Lunar.of(it)!!.day == 15 })
        assertEquals(listOf(Lunar.toDate(2026, 10, 1), Lunar.toDate(2026, 10, 15), Lunar.toDate(2026, 11, 1), Lunar.toDate(2026, 11, 15)), shown.take(4))
        // Two a month, no more and no fewer.
        assertEquals(2, s.occurrences(Lunar.toDate(2026, 11, 1)!!, Lunar.toDate(2026, 11, 30)!!).size)
        // Written on a 初一, that day is the first of them.
        assertEquals(Lunar.toDate(2026, 10, 1), Schedule(Lunar.toDate(2026, 10, 1)!!, Repeat.LunarTwiceMonthly).nextOnOrAfter(Lunar.toDate(2026, 10, 1)!!))
        // A leap month keeps them too, as 初一十五 are kept every month.
        assertEquals(Lunar.toDate(2025, 6, 1, leap = true), Schedule(Lunar.toDate(2025, 1, 1)!!, Repeat.LunarTwiceMonthly).nextOnOrAfter(Lunar.toDate(2025, 6, 16)!!))
        // An end still stops it.
        val until = Schedule(start, Repeat.LunarTwiceMonthly, until = Lunar.toDate(2026, 10, 14))
        assertEquals(listOf(Lunar.toDate(2026, 10, 1)), until.occurrences(start, start.plusDays(70)))
    }

    @Test
    fun lunarYearlyComesBackOnTheSameLunarDay() {
        // 觀世音菩薩出家日, 九月十九: 28 October this year.
        val s = Schedule(d("2026-10-28"), Repeat.LunarYearly)
        val next = s.nextOnOrAfter(d("2026-10-29"))!!
        assertEquals(LunarDate(2027, 9, 19), Lunar.of(next))
        assertTrue(s.occursOn(d("2026-10-28")))
        assertFalse(s.occursOn(d("2026-11-28")))
        // Not in a leap month: 2025's 六月十九 comes once, in the regular sixth month.
        val june = Schedule(Lunar.toDate(2024, 6, 19)!!, Repeat.LunarYearly)
        assertEquals(listOf(Lunar.toDate(2025, 6, 19)), june.occurrences(Lunar.toDate(2025, 1, 1)!!, Lunar.toDate(2025, 12, 1)!!))
    }

    @Test
    fun aLunarReminderComesOnTheLunarDay() {
        val first = Lunar.toDate(2026, 10, 1)!!
        val item = Record(
            id = "veg", type = RecordType.Todo.id, title = "吃素", date = first.toString(), time = 6 * 60,
            repeat = Repeat.LunarMonthly, remindBefore = 0, createdAt = 0, updatedAt = 0,
        )
        val zone = ZoneId.of("Asia/Taipei")
        val r = nextReminder(item, ZonedDateTime.of(first, java.time.LocalTime.of(7, 0), zone))!!
        assertEquals(Lunar.toDate(2026, 11, 1), r.day)
        assertEquals(6, r.at.hour)
    }
}
