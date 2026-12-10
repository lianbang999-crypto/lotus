package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EndpointTest {
    /** Feeds [ms] of sound at loudness [rms] in 40 ms frames; the time it took to end, or null. */
    private fun Endpoint.run(rms: Double, ms: Int): Int? {
        var t = 0
        while (t < ms) {
            t += 40
            if (feed(rms, 40)) return t
        }
        return null
    }

    @Test
    fun aPauseAfterSpeechEndsTheTake() {
        val e = Endpoint(pauseMs = 1_200)
        assertEquals(null, e.run(120.0, 400)) // the room
        assertEquals(null, e.run(2_500.0, 1_500)) // speaking
        assertTrue(e.heard)
        val ended = e.run(150.0, 3_000)
        assertEquals(1_200, ended)
    }

    @Test
    fun shortGapsBetweenWordsDoNotEndIt() {
        val e = Endpoint(pauseMs = 1_200)
        repeat(5) {
            assertEquals(null, e.run(2_000.0, 600))
            assertEquals(null, e.run(150.0, 400))
        }
        assertTrue(e.heard)
    }

    @Test
    fun nothingSaidEndsEmptyAfterTheWait() {
        val e = Endpoint(waitMs = 8_000)
        assertEquals(8_000, e.run(0.0, 20_000))
        assertFalse(e.heard)
    }

    @Test
    fun aClickIsNotSpeech() {
        val e = Endpoint(waitMs = 2_000)
        e.run(3_000.0, 80)
        assertEquals(1_920, e.run(100.0, 5_000))
        assertFalse(e.heard)
    }

    @Test
    fun aNoisyRoomIsNotSpeechButAVoiceOverItIs() {
        val e = Endpoint(pauseMs = 1_200, waitMs = 3_000)
        assertEquals(null, e.run(900.0, 2_000)) // a fan, louder than the fixed floor
        assertFalse(e.heard)
        assertEquals(null, e.run(4_000.0, 800))
        assertTrue(e.heard)
        assertEquals(1_200, e.run(900.0, 3_000))
    }

    @Test
    fun aTakeThatBeginsWithSpeechStillCountsIt() {
        val e = Endpoint()
        assertEquals(null, e.run(2_500.0, 600))
        assertTrue(e.heard)
    }

    @Test
    fun loudnessIsTheRootMeanSquareOfTheSamples() {
        val pcm = byteArrayOf(0xE8.toByte(), 0x03, 0x18, 0xFC.toByte()) // 1000, -1000
        assertEquals(1_000.0, Recorder.rms(pcm), 0.001)
        assertEquals(0.0, Recorder.rms(ByteArray(0)), 0.0)
    }

    /**
     * The bar 蓮寶's own voice has to clear to cut it off ([Recorder.untilSpoken]): what the echo
     * canceller leaves of our own speech must not reach it, and the user in the room must.
     */
    @Test
    fun cuttingInOverOurOwnVoiceTakesMoreThanTheEchoOfIt() {
        fun ear() = Endpoint(speakMs = Recorder.OVER_OUR_VOICE_MS, speech = Endpoint.SPEECH * Recorder.OVER_OUR_VOICE)
        // What is left of 蓮寶's own voice, held the whole time: never taken for the user.
        val echo = ear()
        echo.run(600.0, 4_000)
        assertFalse(echo.heard)
        // Somebody speaking into the phone, for longer than a cough: that is cutting in.
        val person = ear()
        person.run(2_500.0, Recorder.OVER_OUR_VOICE_MS + 120)
        assertTrue(person.heard)
        // A cup set down: loud, and over before it counts.
        val knock = ear()
        knock.run(3_000.0, 80)
        knock.run(100.0, 400)
        assertFalse(knock.heard)
    }
}
