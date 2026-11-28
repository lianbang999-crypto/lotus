package org.foyue.lotus.feature.nianfo

import java.time.LocalDate
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.DayCount
import org.foyue.lotus.data.PracticeDayTotal
import org.foyue.lotus.data.PracticeId
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.feature.journal.Occurrence
import org.junit.Assert.assertEquals
import org.junit.Test

class PracticeRecordsTest {
    private val dabeizhou = PracticeId.of("大悲咒")
    private val amituofo = PracticeId.of("南無阿彌陀佛")
    private val settings = CounterSettings(
        own = listOf(dabeizhou),
        names = mapOf(dabeizhou to "大悲咒"),
        units = mapOf(dabeizhou to PracticeUnit.Bian),
    )

    private fun routine(title: String, category: String? = PRACTICE_CATEGORY) =
        Record(id = title, type = RecordType.Todo.id, title = title, date = "2026-10-01", repeat = Repeat.Daily, category = category, createdAt = 0, updatedAt = 0)

    @Test
    fun eachPracticeKeepsItsOwnUnitAndTotal() {
        val rows = listOf(
            PracticeDayTotal("2026-10-29", amituofo, 1080),
            PracticeDayTotal("2026-10-29", dabeizhou, 7),
            PracticeDayTotal("2026-10-30", amituofo, 540),
        )
        val m = recordMonth(rows, emptyList(), settings)
        assertEquals(
            listOf(PracticeCount("南無阿彌陀佛", 1620, PracticeUnit.Sheng), PracticeCount("大悲咒", 7, PracticeUnit.Bian)),
            m.totals,
        )
        // Newest day first, and 遍 is never added to 聲.
        assertEquals(listOf(LocalDate.parse("2026-10-30"), LocalDate.parse("2026-10-29")), m.days.map { it.day })
        assertEquals(PracticeUnit.Bian, m.days.last().counts.single { it.name == "大悲咒" }.unit)
    }

    @Test
    fun aDayWithOnlyItsRoutinesDoneIsListed() {
        val day = LocalDate.parse("2026-10-28")
        val done = listOf(
            Occurrence(routine("早課"), day, done = true),
            Occurrence(routine("晚課"), day, done = false),
            Occurrence(routine("買菜", category = null), day, done = true),
        )
        val m = recordMonth(emptyList(), done, settings)
        assertEquals(listOf(RecordDay(day, emptyList(), listOf("早課"))), m.days)
    }

    @Test
    fun aDayWithOnlyReadingIsListedWithHowManyArticles() {
        val m = recordMonth(emptyList(), emptyList(), settings, listOf(DayCount("2026-10-27", 2)))
        assertEquals(listOf(RecordDay(LocalDate.parse("2026-10-27"), emptyList(), emptyList(), read = 2)), m.days)
        // Reading is never a 功課's total.
        assertEquals(emptyList<PracticeCount>(), m.totals)
    }
}
