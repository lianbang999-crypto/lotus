package org.foyue.lotus.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SnapshotKeepTest {
    private val day = 24 * 60 * 60 * 1000L
    private val now = 100 * day

    @Test
    fun keepsThreeNewestAndOneAWeekAndAMonthBack() {
        val times = (0..60).map { now - it * day }
        val kept = Backups.keepSnapshots(times, now)
        assertEquals(setOf(now, now - day, now - 2 * day, now - 7 * day, now - 30 * day), kept)
    }

    @Test
    fun fewSnapshotsAreAllKept() {
        assertEquals(setOf(now, now - day), Backups.keepSnapshots(listOf(now - day, now), now))
        assertEquals(emptySet<Long>(), Backups.keepSnapshots(emptyList(), now))
    }

    @Test
    fun aGapStillKeepsTheNearestOlderOne() {
        // Away for a while: nothing between two days and forty days ago.
        val times = listOf(now, now - day, now - 2 * day, now - 40 * day, now - 50 * day)
        assertEquals(setOf(now, now - day, now - 2 * day, now - 40 * day), Backups.keepSnapshots(times, now))
    }
}
