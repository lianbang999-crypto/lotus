package org.foyue.lotus.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.foyue.lotus.assistant.FakeMemoryDao
import org.foyue.lotus.core.TimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * 關於我's 復原 takes back what 蓮寶 did. Once the user has put a memory right themselves, the
 * change is no longer the last word there, so taking it back would quietly undo their own words.
 */
class MemoryUndoTest {
    private val dao = FakeMemoryDao()
    private val time = TimeSource { ZonedDateTime.of(2026, 11, 19, 9, 0, 0, 0, ZoneId.of("Asia/Shanghai")) }
    private val aboutMe = AboutMe(dao, time)

    private suspend fun lastChange() = dao.changes.first().last()

    @Test
    fun anAddIsTakenBackWhileItStands() = runTest {
        val m = aboutMe.add("我吃全素", Memory.SOURCE_ASSISTANT, Memory.IDENTITY)
        val change = lastChange()
        assertTrue(change.stillStands(dao.rows))
        aboutMe.undo(change)
        assertEquals(emptyList<Memory>(), dao.rows)
        assertEquals(m.id, change.memoryId)
    }

    @Test
    fun theUsersOwnCorrectionIsNotUndoneByAnOlderChange() = runTest {
        aboutMe.add("我吃全素", Memory.SOURCE_ASSISTANT, Memory.IDENTITY)
        val added = lastChange()
        // The user puts it right themselves.
        aboutMe.update(dao.rows.single(), "我吃蛋奶素")
        assertFalse(added.stillStands(dao.rows))
        aboutMe.undo(added)
        assertEquals(listOf("我吃蛋奶素"), dao.rows.map { it.text })
    }

    @Test
    fun aRewriteGoesBackOnlyWhileItIsTheLastWord() = runTest {
        val m = aboutMe.add("早上六點做早課", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW)
        aboutMe.update(m, "早上五點半做早課", by = Memory.SOURCE_ASSISTANT)
        val rewrite = lastChange()
        aboutMe.update(dao.rows.single(), "早上五點做早課")
        assertFalse(rewrite.stillStands(dao.rows))
        aboutMe.undo(rewrite)
        assertEquals(listOf("早上五點做早課"), dao.rows.map { it.text })
    }

    @Test
    fun aRemovalComesBackWhileNothingHasTakenItsPlace() = runTest {
        val m = aboutMe.add("我住在台中", Memory.SOURCE_ASSISTANT)
        aboutMe.delete(m.id, by = Memory.SOURCE_ASSISTANT)
        val removed = lastChange()
        assertTrue(removed.stillStands(dao.rows))
        aboutMe.undo(removed)
        assertEquals(listOf("我住在台中"), dao.rows.map { it.text })
    }
}
