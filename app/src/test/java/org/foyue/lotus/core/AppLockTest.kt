package org.foyue.lotus.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppLockTest {
    private var now = 0L

    @Test
    fun itLocksOnlyAfterAMinuteAwayAndOnlyWhenOn() {
        assertFalse(AppLock.relocks(enabled = true, hiddenAt = null, now = 10_000))
        assertFalse(AppLock.relocks(enabled = true, hiddenAt = 0, now = AppLock.RELOCK_AFTER_MS - 1))
        assertTrue(AppLock.relocks(enabled = true, hiddenAt = 0, now = AppLock.RELOCK_AFTER_MS))
        assertFalse(AppLock.relocks(enabled = false, hiddenAt = 0, now = 10 * AppLock.RELOCK_AFTER_MS))
    }

    @Test
    fun turnedOnItOpensLockedAndLocksAgainAfterBeingAway() = runTest(UnconfinedTestDispatcher()) {
        val stored = MutableStateFlow(true)
        val lock = AppLock(stored, { stored.value = it }, backgroundScope) { now }
        assertEquals(AppLock.State.Locked, lock.state.value)

        lock.unlock()
        lock.onHidden()
        now += 5_000
        lock.onShown()
        assertEquals(AppLock.State.Open, lock.state.value)

        lock.onHidden()
        now += AppLock.RELOCK_AFTER_MS
        lock.onShown()
        assertEquals(AppLock.State.Locked, lock.state.value)
    }

    @Test
    fun turnedOffItOpensAndStaysOpen() = runTest(UnconfinedTestDispatcher()) {
        val stored = MutableStateFlow(false)
        val lock = AppLock(stored, { stored.value = it }, backgroundScope) { now }
        assertEquals(AppLock.State.Open, lock.state.value)

        // Turning it on leaves what is open as it is.
        lock.set(true)
        assertEquals(AppLock.State.Open, lock.state.value)
        assertTrue(stored.value)

        lock.onHidden()
        now += AppLock.RELOCK_AFTER_MS
        lock.onShown()
        assertEquals(AppLock.State.Locked, lock.state.value)
        lock.set(false)
        assertEquals(AppLock.State.Open, lock.state.value)
    }
}
