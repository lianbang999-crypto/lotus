package org.foyue.lotus.feature.nianfo

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SittingTimerTest {
    @Test
    fun theBellComesOnceWhenTheTimeIsUp() = runTest {
        var rang = 0
        val timer = SittingTimer(backgroundScope, ring = { rang++ }, now = { testScheduler.currentTime })
        timer.start(30)
        assertEquals(30 * 60_000L, timer.endsAt.value)
        advanceTimeBy(30 * 60_000L - 1_000L)
        assertEquals(0, rang)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(1, rang)
        assertEquals(1, timer.rung.value)
        assertNull(timer.endsAt.value)
    }

    @Test
    fun aCancelledSittingRingsNothing() = runTest {
        var rang = 0
        val timer = SittingTimer(backgroundScope, ring = { rang++ }, now = { testScheduler.currentTime })
        timer.start(10)
        advanceTimeBy(5 * 60_000L)
        timer.cancel()
        advanceTimeBy(10 * 60_000L)
        assertEquals(0, rang)
        assertNull(timer.endsAt.value)
    }

    @Test
    fun minutesLeftNeverSayNoneBeforeTheBell() {
        assertEquals(30, SittingTimer.minutesLeft(30 * 60_000L, 0L))
        assertEquals(30, SittingTimer.minutesLeft(30 * 60_000L, 1L))
        assertEquals(1, SittingTimer.minutesLeft(60_000L, 59_000L))
        assertEquals(1, SittingTimer.minutesLeft(60_000L, 60_000L))
    }
}
