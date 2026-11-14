package org.foyue.lotus.feature.listen

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenNetworkTest {
    @Test
    fun onlyTheNetworkGoneIsWaitedOut() {
        assertTrue(waitsForNetwork(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertTrue(waitsForNetwork(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
        assertTrue(waitsForNetwork(PlaybackException.ERROR_CODE_IO_UNSPECIFIED))
        // A recording the server does not have, or cannot be read, would only fail again.
        assertFalse(waitsForNetwork(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertFalse(waitsForNetwork(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertFalse(waitsForNetwork(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
        assertFalse(waitsForNetwork(PlaybackException.ERROR_CODE_DECODING_FAILED))
    }

    @Test
    fun itGoesOnOnlyIfTheNetworkCameBackSoon() {
        assertTrue(resumesAfter(0))
        assertTrue(resumesAfter(90_000))
        assertTrue(resumesAfter(RESUME_WITHIN_MS))
        assertFalse(resumesAfter(RESUME_WITHIN_MS + 1))
        assertFalse(resumesAfter(-1))
    }

    @Test
    fun itTakesUpAFewSecondsBeforeWhereItStopped() {
        assertEquals(17_000L, resumeFrom(20_000))
        assertEquals(0L, resumeFrom(1_000))
    }
}
