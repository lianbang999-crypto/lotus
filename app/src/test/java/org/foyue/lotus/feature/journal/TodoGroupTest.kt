package org.foyue.lotus.feature.journal

import org.foyue.lotus.data.Record
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TodoGroupTest {
    private val today = LocalDate.of(2026, 11, 27)

    private fun todo(day: LocalDate, undated: Boolean = false) = Occurrence(
        Record(id = day.toString() + undated, type = "todo", date = day.toString(), aiReadable = true, createdAt = 0, updatedAt = 0, undated = undated),
        day,
        false,
    )

    @Test
    fun theListIsWhatIsComingWhatIsForNoDayAndWhatIsEarlier() {
        assertEquals(TodoGroup.Coming, todoGroup(todo(today), today))
        assertEquals(TodoGroup.Coming, todoGroup(todo(today.plusDays(3)), today))
        // A to-do for no day keeps the day it was written on, which says nothing of where it stands.
        assertEquals(TodoGroup.NoDay, todoGroup(todo(today.minusDays(9), undated = true), today))
        assertEquals(TodoGroup.Earlier, todoGroup(todo(today.minusDays(1)), today))
    }
}
