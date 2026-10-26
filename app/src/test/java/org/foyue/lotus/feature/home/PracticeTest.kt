package org.foyue.lotus.feature.home

import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeTest {
    private fun todo(repeat: Repeat = Repeat.Daily, category: String? = PRACTICE_CATEGORY, type: String = RecordType.Todo.id) =
        Record(id = "r", type = type, title = "早課", date = "2026-10-26", repeat = repeat, category = category, createdAt = 0, updatedAt = 0)

    @Test
    fun aDailyToDoUnder修行IsA定課() {
        assertTrue(isPractice(todo()))
    }

    @Test
    fun otherDailyOrPracticeItemsAreNot() {
        // Daily, but family: taking mother's medicine is not a 定課.
        assertFalse(isPractice(todo(category = "family")))
        // 修行, but once: going to the temple on Saturday.
        assertFalse(isPractice(todo(repeat = Repeat.None)))
        assertFalse(isPractice(todo(repeat = Repeat.Weekly)))
        // An event every day under 修行 is a schedule, not something to mark done.
        assertFalse(isPractice(todo(type = RecordType.Event.id)))
    }
}
