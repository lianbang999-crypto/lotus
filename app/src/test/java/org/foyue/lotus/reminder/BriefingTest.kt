package org.foyue.lotus.reminder

import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.data.FAST_EVE_DEFAULT
import org.foyue.lotus.data.FAST_EVE_OFF
import org.foyue.lotus.data.fastEveOf
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.feature.journal.Occurrence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class BriefingTest {
    private val day = LocalDate.of(2026, 10, 27)

    private fun item(title: String, type: RecordType, time: Int? = null, practice: Boolean = false, done: Boolean = false) = Occurrence(
        Record(
            id = title, type = type.id, title = title, date = day.toString(), time = time,
            repeat = if (practice) Repeat.Daily else Repeat.None, category = if (practice) PRACTICE_CATEGORY else null,
            createdAt = 0, updatedAt = 0,
        ),
        day,
        done,
    )

    @Test
    fun theNoteListsTimedEventsInOrderThenToDosThenPractice() {
        val note = dayNote(
            listOf(
                item("法會", RecordType.Event, time = 15 * 60),
                item("陪媽媽看醫生", RecordType.Event, time = 9 * 60),
                item("買菜", RecordType.Todo),
                item("繳電費", RecordType.Todo, done = true),
                item("早課", RecordType.Todo, practice = true),
                item("晚課", RecordType.Todo, practice = true, done = true),
            ),
        )
        assertEquals(DayNote(listOf(540 to "陪媽媽看醫生", 900 to "法會"), todos = 1, practices = listOf("早課")), note)
    }

    @Test
    fun aDayWithNothingLeftGetsNoNote() {
        assertNull(dayNote(emptyList()))
        assertNull(dayNote(listOf(item("繳電費", RecordType.Todo, done = true), item("晚課", RecordType.Todo, practice = true, done = true))))
    }

    @Test
    fun theNextNoteIsTodayIfStillAheadElseTomorrow() {
        val zone = ZoneId.of("Asia/Taipei")
        val early = ZonedDateTime.of(2026, 10, 27, 6, 30, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 10, 27, 7, 0, 0, 0, zone), nextBriefing(early, 7 * 60))
        val late = ZonedDateTime.of(2026, 10, 27, 7, 0, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 10, 28, 7, 0, 0, 0, zone), nextBriefing(late, 7 * 60))
    }

    @Test
    fun onADayTheClocksChangeTheNoteKeepsTheTimeOnTheClock() {
        val zone = ZoneId.of("America/New_York")
        val seven = 7 * 60
        // Spring forward at 02:00, autumn back at 02:00: 07:00 stays 07:00, not 08:00 or 06:00.
        assertEquals(ZonedDateTime.of(2026, 3, 8, 7, 0, 0, 0, zone), nextBriefing(ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, zone), seven))
        assertEquals(ZonedDateTime.of(2026, 11, 1, 7, 0, 0, 0, zone), nextBriefing(ZonedDateTime.of(2026, 11, 1, 0, 30, 0, 0, zone), seven))
        // From the evening before, the next day's note is on its clock time too.
        assertEquals(ZonedDateTime.of(2026, 3, 8, 7, 0, 0, 0, zone), nextBriefing(ZonedDateTime.of(2026, 3, 7, 20, 0, 0, 0, zone), seven))
        assertEquals(ZonedDateTime.of(2026, 11, 1, 20, 0, 0, 0, zone), nextBriefing(ZonedDateTime.of(2026, 10, 31, 21, 0, 0, 0, zone), 20 * 60))
    }

    @Test
    fun aClockTimeTheChangeSkipsComesThatMuchLaterAndOneThatComesTwiceOnce() {
        val zone = ZoneId.of("America/New_York")
        val skipped = 2 * 60 + 30
        val spring = nextBriefing(ZonedDateTime.of(2026, 3, 8, 1, 0, 0, 0, zone), skipped)
        assertEquals(ZonedDateTime.of(2026, 3, 8, 3, 30, 0, 0, zone), spring)
        // It has fired: the next is tomorrow's, not again today.
        assertEquals(ZonedDateTime.of(2026, 3, 9, 2, 30, 0, 0, zone), nextBriefing(spring, skipped))

        val twice = 90
        val first = nextBriefing(ZonedDateTime.of(2026, 11, 1, 0, 30, 0, 0, zone), twice)
        assertEquals(-4 * 3600, first.offset.totalSeconds)
        assertEquals(1, first.hour)
        // After the first 01:30, also during the hour's second time round, the next is tomorrow's.
        assertEquals(2, nextBriefing(first, twice).dayOfMonth)
        assertEquals(2, nextBriefing(first.withLaterOffsetAtOverlap().minusMinutes(10), twice).dayOfMonth)
    }

    @Test
    fun aHolyDayIsWorthANoteEvenWithNothingElse() {
        assertEquals(DayNote(emptyList(), 0, emptyList(), holyDay = "觀世音菩薩出家日"), dayNote(emptyList(), "觀世音菩薩出家日"))
    }

    private val words = { holy: String?, fast: FastDays?, lunarDay: String ->
        listOfNotNull(holy, fast?.let { "$it $lunarDay" }).joinToString(" + ")
    }

    @Test
    fun aDayIsMarkedByItsHolyDayAndItsFastDay() {
        // 2026-10-17 is 九月初八; 2026-10-25 九月十六; 2026-10-27 九月十八; 2026-10-28 九月十九 (觀世音菩薩出家日).
        assertNull(dayMark(LocalDate.of(2026, 10, 25), FastDays.Ten, words))
        // Within the ten, 初八 is still said to be one of the six; 十八 is one the ten add.
        assertEquals("Six 初八", dayMark(LocalDate.of(2026, 10, 17), FastDays.Ten, words))
        assertEquals("Ten 十八", dayMark(LocalDate.of(2026, 10, 27), FastDays.Ten, words))
        assertEquals("Six 初八", dayMark(LocalDate.of(2026, 10, 17), FastDays.Six, words))
        assertNull(dayMark(LocalDate.of(2026, 10, 17), FastDays.None, words))
        // 十八 is one of the ten but not of the six.
        assertNull(dayMark(LocalDate.of(2026, 10, 27), FastDays.Six, words))
        assertEquals("觀世音菩薩出家日", dayMark(LocalDate.of(2026, 10, 28), FastDays.Ten, words))
    }

    @Test
    fun theEveNoteIsOnUntilTurnedOffAndKeepsAChosenTime() {
        assertEquals(FAST_EVE_DEFAULT, fastEveOf(null))
        assertNull(fastEveOf(FAST_EVE_OFF))
        assertEquals(21 * 60 + 30, fastEveOf(21 * 60 + 30))
    }

    @Test
    fun eachMarkedDayOffersTheTalkThatSpeaksToIt() {
        val from = LocalDate.of(2026, 1, 1)
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { it.year < 2028 }.toList()
        days.forEach { d ->
            val holy = HolyDays.on(d)?.name.orEmpty()
            val ten = eveTalk(d, FastDays.Ten)
            when {
                holy.startsWith("阿彌陀佛") -> assertEquals("$d", "da-qa-179", ten)
                holy.startsWith("地藏") -> assertEquals("$d", "da-qa-220", ten)
                HolyDays.isFastDay(d, FastDays.Ten) -> assertEquals("$d", "da-qa-552", ten)
                else -> assertNull("$d", ten)
            }
            if (holy.isEmpty() && HolyDays.isFastDay(d, FastDays.Six)) assertEquals("$d", "da-qa-466", eveTalk(d, FastDays.Six))
            if (holy.isEmpty()) assertNull("$d", eveTalk(d, FastDays.None))
        }
        // 2026 and 2027 hold three 十一月十七 (2025's falls on 2026-01-05) and two 地藏菩薩聖誕.
        assertEquals(3, days.count { eveTalk(it, FastDays.None) == "da-qa-179" })
        assertEquals(2, days.count { eveTalk(it, FastDays.None) == "da-qa-220" })
    }
}
