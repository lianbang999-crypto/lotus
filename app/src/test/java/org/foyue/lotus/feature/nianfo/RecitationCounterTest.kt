package org.foyue.lotus.feature.nianfo

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.DayTotal
import org.foyue.lotus.data.RecitationDao
import org.foyue.lotus.data.RecitationSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class RecitationCounterTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private var now = ZonedDateTime.of(2026, 10, 15, 6, 0, 0, 0, zone)
    private val time = TimeSource { now }
    private val dao = FakeRecitationDao()

    private fun TestScope.counter() = RecitationCounter(dao, backgroundScope, time)

    private fun advanceMinutes(m: Long) {
        now = now.plusMinutes(m)
    }

    @Test
    fun consecutiveTapsShareOneSession() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        repeat(5) { c.recite("南無阿彌陀佛") }
        assertEquals(1, dao.rows.size)
        assertEquals(5, dao.rows.single().count)
        assertEquals("2026-10-15", dao.rows.single().day)
    }

    @Test
    fun aLongPauseStartsANewSitting() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        advanceMinutes(11)
        c.recite("南無阿彌陀佛")
        assertEquals(listOf(1, 1), dao.rows.map { it.count })
    }

    @Test
    fun midnightSplitsTheDay() = runTest(UnconfinedTestDispatcher()) {
        now = ZonedDateTime.of(2026, 10, 15, 23, 59, 30, 0, zone)
        val c = counter()
        c.recite("南無阿彌陀佛")
        now = now.plusSeconds(40)
        c.recite("南無阿彌陀佛")
        assertEquals(listOf("2026-10-15", "2026-10-16"), dao.rows.map { it.day })
    }

    @Test
    fun changingPhraseStartsANewSession() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        c.recite("南無觀世音菩薩")
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun undoNeverGoesBelowZero() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        c.undo()
        c.undo()
        assertEquals(0, dao.rows.single().count)
    }

    @Test
    fun undoAfterRestartReachesTodaysLatestSession() = runTest(UnconfinedTestDispatcher()) {
        counter().recite("南無阿彌陀佛", 108)
        // A fresh counter, as after the app was killed: it has no open session in memory.
        counter().undo()
        assertEquals(107, dao.rows.single().count)
    }

    @Test
    fun undoDoesNotReachIntoYesterday() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        now = now.plusDays(1)
        c.undo()
        assertEquals(1, dao.rows.single().count)
    }

    @Test
    fun aBatchIsRecordedWhole() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛", 1000)
        c.recite("南無阿彌陀佛")
        assertEquals(1001, dao.rows.single().count)
    }

    @Test
    fun aFailedWriteIsReportedAndCountingRecovers() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        dao.failNext = true
        c.recite("南無阿彌陀佛")
        assertTrue(c.failed.value)
        c.recite("南無阿彌陀佛")
        assertFalse(c.failed.value)
        assertEquals(1, dao.rows.sumOf { it.count })
    }
}

private class FakeRecitationDao : RecitationDao {
    private val state = MutableStateFlow<List<RecitationSession>>(emptyList())
    val rows: List<RecitationSession> get() = state.value
    var failNext = false

    override suspend fun insert(session: RecitationSession) {
        if (failNext) {
            failNext = false
            error("disk full")
        }
        state.value = state.value + session
    }

    override suspend fun add(id: String, delta: Int, now: Long): Int {
        val row = state.value.find { it.id == id } ?: return 0
        if (row.count + delta < 0) return 0
        state.value = state.value.map { if (it.id == id) it.copy(count = it.count + delta, updatedAt = now) else it }
        return 1
    }

    override suspend fun latestNonEmpty(day: String) =
        state.value.filter { it.day == day && it.count > 0 }.maxByOrNull { it.updatedAt }

    override fun dayTotal(day: String): Flow<Int> = state.map { l -> l.filter { it.day == day }.sumOf { it.count } }
    override fun lifetimeTotal(): Flow<Long> = state.map { l -> l.sumOf { it.count.toLong() } }
    override fun dailyTotals(from: String, to: String): Flow<List<DayTotal>> = state.map { emptyList() }
    override fun sessionsOn(day: String): Flow<List<RecitationSession>> = state.map { l -> l.filter { it.day == day } }
}
