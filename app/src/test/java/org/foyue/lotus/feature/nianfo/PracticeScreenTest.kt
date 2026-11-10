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
}
