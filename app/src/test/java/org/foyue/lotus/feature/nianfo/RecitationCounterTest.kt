package org.foyue.lotus.feature.nianfo

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.PracticeDayTotal
import org.foyue.lotus.data.PracticeTotal
import org.foyue.lotus.data.RecitationDao
import org.foyue.lotus.data.RecitationSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
    fun endingASittingSaysWhatItHeldAndTheNextTapStartsAnother() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        advanceMinutes(3)
        c.recite("南無阿彌陀佛", 10)
        val sitting = c.end()!!
        assertEquals("南無阿彌陀佛", sitting.practice)
        assertEquals(11, sitting.count)
        assertEquals(3, sitting.minutes)
        c.recite("南無阿彌陀佛")
        assertEquals(2, dao.rows.size)
    }

    @Test
    fun aSittingAllTakenBackOrNeverBegunSaysNothing() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        assertEquals(null, c.end())
        c.recite("南無阿彌陀佛")
        c.undo("南無阿彌陀佛")
        assertEquals(null, c.end())
    }

    @Test
    fun undoNeverGoesBelowZero() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        c.undo("南無阿彌陀佛")
        c.undo("南無阿彌陀佛")
        assertEquals(0, dao.rows.single().count)
    }

    @Test
    fun undoAfterRestartReachesTodaysLatestSession() = runTest(UnconfinedTestDispatcher()) {
        counter().recite("南無阿彌陀佛", 108)
        // A fresh counter, as after the app was killed: it has no open session in memory.
        counter().undo("南無阿彌陀佛")
        assertEquals(107, dao.rows.single().count)
    }

    @Test
    fun aTapWorthMoreIsTakenBackWhole() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛", 108)
        c.recite("南無阿彌陀佛", 108)
        c.undo("南無阿彌陀佛", 108)
        assertEquals(108, dao.rows.single().count)
    }

    @Test
    fun afterARestartUndoTakesOneTapAsNowSetNeverBelowZero() = runTest(UnconfinedTestDispatcher()) {
        counter().recite("南無阿彌陀佛", 15)
        counter().undo("南無阿彌陀佛", 10)
        assertEquals(5, dao.rows.single().count)
        counter().undo("南無阿彌陀佛", 10)
        assertEquals(0, dao.rows.single().count)
    }

    @Test
    fun undoDoesNotReachIntoYesterday() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        now = now.plusDays(1)
        c.undo("南無阿彌陀佛")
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
    fun undoTakesBackAWholeBatch() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛", 3000)
        c.undo("南無阿彌陀佛")
        assertEquals(0, dao.rows.sumOf { it.count })
        assertTrue(c.undoable.value.isEmpty())
    }

    @Test
    fun undoWalksBackTapsAndBatchesInOrder() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛", 1000)
        repeat(2) { c.recite("南無阿彌陀佛") }
        c.undo("南無阿彌陀佛")
        assertEquals(1001, dao.rows.sumOf { it.count })
        c.undo("南無阿彌陀佛")
        assertEquals(1000, dao.rows.sumOf { it.count })
        c.undo("南無阿彌陀佛")
        assertEquals(0, dao.rows.sumOf { it.count })
    }

    @Test
    fun aCountPutOnAnEarlierDayStaysThere() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        c.recite("南無阿彌陀佛", 108, now.toLocalDate().minusDays(1))
        c.recite("南無阿彌陀佛")
        val byDay = dao.rows.groupBy { it.day }.mapValues { (_, l) -> l.sumOf { it.count } }
        assertEquals(mapOf("2026-10-14" to 108, "2026-10-15" to 2), byDay)
        // Today's sitting carried on across the 補記.
        assertEquals(1, dao.rows.count { it.day == "2026-10-15" })
    }

    @Test
    fun aCountPutOnAnEarlierDayCanBeTakenBack() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛", 108, now.toLocalDate().minusDays(2))
        assertTrue("南無阿彌陀佛" in c.undoable.value)
        c.undo("南無阿彌陀佛")
        assertEquals(0, dao.rows.sumOf { it.count })
        assertTrue(c.undoable.value.isEmpty())
    }

    @Test
    fun waitingForAnEarlierDaysCountAnswersOnceItIsWritten() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        // 蓮寶's card waits for the write before it says a 補記 was kept.
        assertTrue(c.reciteAndWait("南無阿彌陀佛", 1000, now.toLocalDate().minusDays(1)))
        assertEquals(mapOf("2026-10-14" to 1000), dao.rows.groupBy { it.day }.mapValues { (_, l) -> l.sumOf { it.count } })
    }

    @Test
    fun aDayStillToComeIsRefusedWaitingToo() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        var refused = false
        try {
            c.reciteAndWait("南無阿彌陀佛", 1, now.toLocalDate().plusDays(1))
        } catch (e: IllegalArgumentException) {
            refused = true
        }
        assertTrue(refused)
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun aDayStillToComeIsRefused() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        assertThrows(IllegalArgumentException::class.java) { c.recite("南無阿彌陀佛", 1, now.toLocalDate().plusDays(1)) }
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun undoAfterMidnightLeavesYesterdaysBatch() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛", 500)
        now = now.plusDays(1)
        c.undo("南無阿彌陀佛")
        assertEquals(500, dao.rows.single().count)
    }

    @Test
    fun aFailedWriteStaysReportedUntilSeenAndCountingGoesOn() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        dao.failNext = true
        c.recite("南無阿彌陀佛")
        assertTrue(c.failed.value)
        // The next tap is kept, but the count is still one short: the notice is not swept away.
        c.recite("南無阿彌陀佛")
        assertTrue(c.failed.value)
        assertEquals(1, dao.rows.sumOf { it.count })
        c.failureSeen()
        assertFalse(c.failed.value)
    }

    /**
     * 讀誦's 記一遍 says a 遍 is counted only once it is written, so a failed write leaves the
     * word to tap again; a second tap then adds one 遍, never two.
     */
    @Test
    fun countingAndWaitingSaysWhetherItWasWritten() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        assertTrue(c.reciteAndWait("佛說阿彌陀經"))
        assertEquals(1, dao.rows.sumOf { it.count })
        dao.failNext = true
        assertFalse(c.reciteAndWait("佛說阿彌陀經"))
        assertEquals(1, dao.rows.sumOf { it.count })
        assertTrue(c.failed.value)
        // Tried again, it is kept, and one 遍 is all that is added.
        assertTrue(c.reciteAndWait("佛說阿彌陀經"))
        assertEquals(2, dao.rows.sumOf { it.count })
    }

    @Test
    fun undoOnlyTouchesTheGivenPhrase() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛")
        c.recite("阿彌陀佛")
        // Back on the first, though the second was counted last.
        c.undo("南無阿彌陀佛")
        assertEquals(0, dao.rows.first { it.practice == "南無阿彌陀佛" }.count)
        assertEquals(1, dao.rows.first { it.practice == "阿彌陀佛" }.count)
        assertEquals(setOf("阿彌陀佛"), c.undoable.value)
        c.undo("阿彌陀佛")
        assertEquals(0, dao.rows.sumOf { it.count })
        assertTrue(c.undoable.value.isEmpty())
    }

    @Test
    fun undoAfterRestartStaysWithinThePhrase() = runTest(UnconfinedTestDispatcher()) {
        val before = counter()
        before.recite("南無阿彌陀佛", 5)
        before.recite("阿彌陀佛", 7)
        val fresh = counter()
        fresh.undo("南無阿彌陀佛")
        assertEquals(4, dao.rows.first { it.practice == "南無阿彌陀佛" }.count)
        assertEquals(7, dao.rows.first { it.practice == "阿彌陀佛" }.count)
        // A 功課 with nothing today has nothing to take back, whatever else was counted.
        fresh.undo("大悲咒")
        assertEquals(11, dao.rows.sumOf { it.count })
    }

    @Test
    fun anUndoThatFailedCanBeTriedAgain() = runTest(UnconfinedTestDispatcher()) {
        val c = counter()
        c.recite("南無阿彌陀佛", 108)
        dao.failNext = true
        c.undo("南無阿彌陀佛")
        assertTrue(c.failed.value)
        assertEquals(108, dao.rows.single().count)
        // The batch is still there to take back whole, not one count at a time.
        assertEquals(setOf("南無阿彌陀佛"), c.undoable.value)
        c.undo("南無阿彌陀佛")
        assertEquals(0, dao.rows.single().count)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RecitationCorrectionTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private val now = ZonedDateTime.of(2026, 10, 15, 6, 0, 0, 0, zone)
    private val time = TimeSource { now }
    private val dao = FakeRecitationDao()
    private val amitabha = "南無阿彌陀佛"
    private fun day(daysAgo: Long) = now.toLocalDate().minusDays(daysAgo)
    private fun total(daysAgo: Long, practice: String = amitabha) =
        dao.rows.filter { it.day == day(daysAgo).toString() && it.practice == practice }.sumOf { it.count }

    @Test
    fun aDayWithinTheWeekCanBeSetHigherAsASittingOfItsOwn() = runTest(UnconfinedTestDispatcher()) {
        val c = RecitationCounter(dao, backgroundScope, time)
        c.recite(amitabha, 300, day(6))
        c.correct(amitabha, day(6), 1_080)
        assertEquals(1_080, total(6))
        assertEquals(listOf(300, 780), dao.rows.map { it.count })
    }

    @Test
    fun aCountTooHighComesOffTheLatestSittingsFirstAndNeverBelowZero() = runTest(UnconfinedTestDispatcher()) {
        val c = RecitationCounter(dao, backgroundScope, time)
        c.recite(amitabha, 500, day(2))
        c.recite(amitabha, 200, day(2))
        c.recite("南無觀世音菩薩", 50, day(2))
        c.correct(amitabha, day(2), 400)
        assertEquals(400, total(2))
        assertEquals(listOf(400, 0, 50), dao.rows.map { it.count })
        c.correct(amitabha, day(2), 0)
        assertEquals(0, total(2))
        assertEquals(50, total(2, "南無觀世音菩薩"))
    }

    @Test
    fun undoTakesACorrectionBackWhole() = runTest(UnconfinedTestDispatcher()) {
        val c = RecitationCounter(dao, backgroundScope, time)
        c.recite(amitabha, 500, day(1))
        c.recite(amitabha, 200, day(1))
        c.correct(amitabha, day(1), 100)
        assertEquals(100, total(1))
        c.undo("南無阿彌陀佛")
        assertEquals(700, total(1))
        c.undo("南無阿彌陀佛")
        assertEquals(500, total(1))
    }

    @Test
    fun correctingTodayTakesDownTheOpenSittingAndTheNextTapStartsAfresh() = runTest(UnconfinedTestDispatcher()) {
        val c = RecitationCounter(dao, backgroundScope, time)
        repeat(10) { c.recite(amitabha) }
        c.correct(amitabha, day(0), 4)
        c.recite(amitabha)
        assertEquals(5, total(0))
        assertEquals(listOf(4, 1), dao.rows.map { it.count })
    }

    @Test
    fun theSameNumberChangesNothing() = runTest(UnconfinedTestDispatcher()) {
        val c = RecitationCounter(dao, backgroundScope, time)
        c.recite(amitabha, 108, day(3))
        c.correct(amitabha, day(3), 108)
        assertEquals(1, dao.rows.size)
        assertFalse(c.undoable.value.isNotEmpty() && dao.rows.single().count != 108)
    }

    @Test
    fun onlyTheLastSevenDaysCanBeSetRight() = runTest(UnconfinedTestDispatcher()) {
        val c = RecitationCounter(dao, backgroundScope, time)
        assertEquals(RecitationCounter.EDIT_DAYS, c.editableDays().size)
        assertEquals(day(0), c.editableDays().first())
        assertThrows(IllegalArgumentException::class.java) { c.correct(amitabha, day(7), 10) }
        assertThrows(IllegalArgumentException::class.java) { c.correct(amitabha, day(-1), 10) }
        assertThrows(IllegalArgumentException::class.java) { c.correct(amitabha, day(0), -1) }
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
        if (failNext) {
            failNext = false
            error("disk full")
        }
        val row = state.value.find { it.id == id } ?: return 0
        if (row.count + delta < 0) return 0
        state.value = state.value.map { if (it.id == id) it.copy(count = it.count + delta, updatedAt = now) else it }
        return 1
    }

    override suspend fun latestNonEmpty(day: String, practice: String) =
        state.value.filter { it.day == day && it.practice == practice && it.count > 0 }.maxByOrNull { it.updatedAt }

    override fun dayTotal(day: String): Flow<Int> = state.map { l -> l.filter { it.day == day }.sumOf { it.count } }
    override fun lifetimeTotal(): Flow<Long> = state.map { l -> l.sumOf { it.count.toLong() } }
    override suspend fun practiceTotals(from: String, to: String): List<PracticeDayTotal> = emptyList()
    override fun dayByPractice(day: String): Flow<List<PracticeTotal>> =
        state.map { l -> l.filter { it.day == day }.groupBy { it.practice }.map { (p, s) -> PracticeTotal(p, s.sumOf { it.count.toLong() }) }.filter { it.total > 0 } }
    override fun lifetimeByPractice(): Flow<List<PracticeTotal>> =
        state.map { l -> l.groupBy { it.practice }.map { (p, s) -> PracticeTotal(p, s.sumOf { it.count.toLong() }) }.filter { it.total > 0 } }
    override fun practiceTotalsBetween(from: String, to: String): Flow<List<PracticeDayTotal>> = state.map { emptyList() }
    override fun sessionsOn(day: String): Flow<List<RecitationSession>> = state.map { l -> l.filter { it.day == day } }
    override suspend fun sittings(day: String, practice: String) =
        state.value.withIndex().filter { it.value.day == day && it.value.practice == practice && it.value.count > 0 }
            .sortedWith(compareByDescending<IndexedValue<RecitationSession>> { it.value.updatedAt }.thenByDescending { it.index })
            .map { it.value }
}
