package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ListenClockTest {
    @Test
    fun aRecognizerThatNeverSaysItIsReadyHasItsFewSeconds() {
        val c = ListenClock(1_000)
        assertEquals(1_000 + ListenClock.ANSWER_MS, c.deadline())
        // How loud is no answer until it has said it is ready.
        c.alive(2_000)
        assertEquals(1_000 + ListenClock.ANSWER_MS, c.deadline())
    }

    @Test
    fun readyAndThenSilentIsNotListeningForever() {
        val c = ListenClock(0)
        c.ready(1_000)
        assertEquals(1_000 + ListenClock.QUIET_MS, c.deadline())
        c.alive(5_000)
        assertEquals(5_000 + ListenClock.QUIET_MS, c.deadline())
    }

    @Test
    fun evenOneThatKeepsGivingSignsIsLetGoInTheEnd() {
        val c = ListenClock(0)
        c.ready(0)
        c.alive(ListenClock.LONGEST_MS - 1)
        assertEquals(ListenClock.LONGEST_MS, c.deadline())
    }

    @Test
    fun onceEndedOnlyTheWaitForTheWordsCounts() {
        val c = ListenClock(0)
        c.ready(0)
        c.ending(3_000)
        assertEquals(3_000 + ListenClock.ENDING_MS, c.deadline())
        // Neither more signs nor a second stop put it off.
        c.alive(9_000)
        c.ending(9_000)
        assertEquals(3_000 + ListenClock.ENDING_MS, c.deadline())
    }

    @Test
    fun aBrokenOffTakeKeepsTheWordsAndNoRecordingFollowsAStop() {
        assertEquals(Listener.Heard.Final("念佛"), Listener.ended("念佛", stopped = false))
        assertEquals(Listener.Heard.Final("念佛"), Listener.ended("念佛", stopped = true))
        assertEquals(Listener.Heard.Final(""), Listener.ended(null, stopped = true))
        assertEquals(Listener.Heard.Failed, Listener.ended(null, stopped = false))
    }
}
