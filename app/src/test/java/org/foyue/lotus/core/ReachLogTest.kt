package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class ReachLogTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun countsAreKeptByDayAndNetworkAndSurviveARestart() {
        var day = "2026-11-19"
        val file = folder.root.resolve("reach.txt")
        val log = ReachLog(file) { day }
        log.missed("wifi"); log.missed("wifi"); log.missed("mobile")
        day = "2026-11-20"
        log.missed("mobile")
        val again = ReachLog(file) { day }
        assertTrue(again.waiting())
        assertEquals(mapOf("2026-11-19" to mapOf("wifi" to 2, "mobile" to 1), "2026-11-20" to mapOf("mobile" to 1)), again.take())
        assertFalse(again.waiting())
        assertFalse(file.exists())
    }

    @Test
    fun whatCouldNotBeSentIsPutBackWithWhatCameMeanwhile() {
        val log = ReachLog(folder.root.resolve("reach.txt")) { "2026-11-20" }
        log.missed("wifi")
        val taken = log.take()
        log.missed("wifi")
        log.putBack(taken)
        assertEquals(mapOf("2026-11-20" to mapOf("wifi" to 2)), log.take())
    }

    @Test
    fun onlyTheLastFortnightIsKept() {
        var n = 0
        val log = ReachLog(folder.root.resolve("reach.txt")) { "2026-11-%02d".format(++n) }
        repeat(20) { log.missed("other") }
        val days = log.take().keys
        assertEquals(ReachLog.DAYS, days.size)
        assertEquals("2026-11-07", days.first())
    }

    @Test
    fun onlyAServiceThatNeverAnsweredCounts() {
        assertTrue(ReachLog.unreached(UnknownHostException("lotus-api.foyue.org")))
        assertTrue(ReachLog.unreached(ConnectException("refused")))
        assertTrue(ReachLog.unreached(SSLHandshakeException("reset")))
        assertTrue(ReachLog.unreached(SocketTimeoutException("connect timed out")))
        // A long answer read too slowly reached the service; a request given up on is the app's own.
        assertFalse(ReachLog.unreached(SocketTimeoutException("timeout")))
        assertFalse(ReachLog.unreached(IOException("Canceled")))
    }
}
