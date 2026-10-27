package org.foyue.lotus.feature.nianfo

import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.feature.journal.Occurrence
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class PracticeScreenTest {
    private val day = LocalDate.of(2026, 10, 27)

    private fun practice(title: String, time: Int?, done: Boolean) = Occurrence(
        Record(
            id = title, type = RecordType.Todo.id, title = title, date = "2026-10-01", time = time,
            repeat = Repeat.Daily, category = PRACTICE_CATEGORY, createdAt = 0, updatedAt = 0,
        ),
        day,
        done,
    )

    private fun reflection(body: String = "", data: String? = null) =
        Record(id = "r", type = RecordType.Reflection.id, date = day.toString(), body = body, data = data, createdAt = 0, updatedAt = 0)

    @Test
    fun whatIsStillToDoComesFirstThenByTimeWithUntimedLast() {
        val ordered = orderPractices(
            listOf(
                practice("拜佛", null, false),
                practice("早課", 6 * 60, true),
                practice("晚課", 21 * 60, false),
                practice("念佛", 7 * 60, false),
                practice("讀經", null, true),
            ),
        )
        assertEquals(listOf("念佛", "晚課", "拜佛", "早課", "讀經"), ordered.map { it.item.title })
    }

    @Test
    fun noReflectionYet() {
        assertEquals(ReflectionDay(), reflectionDay(null))
        // A reflection opened and left empty has not been written.
        assertEquals(ReflectionDay(), reflectionDay(reflection()))
    }

    @Test
    fun aReflectionTellsHowManyOfTheTenWereLookedAt() {
        val marks = """{"marks":{"NoKilling":"Kept","NoLying":"Slipped","NoAnger":"Kept"}}"""
        assertEquals(ReflectionDay(written = true, marked = 3), reflectionDay(reflection(data = marks)))
        // Only the note, no marks: written all the same.
        assertEquals(ReflectionDay(written = true, marked = 0), reflectionDay(reflection(body = "今天說話急了，明天慢一點。")))
    }
}
