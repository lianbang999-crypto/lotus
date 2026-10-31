package org.foyue.lotus.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

class RecorderTest {
    @Test
    fun theRecordingIsAPlainSixteenKilohertzMonoWav() {
        val pcm = ByteArray(32_000) { (it % 7).toByte() }
        val wav = Recorder.wav(pcm)
        val h = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals("RIFF", String(wav, 0, 4))
        assertEquals(36 + pcm.size, h.getInt(4))
        assertEquals("WAVE", String(wav, 8, 4))
        assertEquals(1, h.getShort(22).toInt())
        assertEquals(16_000, h.getInt(24))
        assertEquals(16, h.getShort(34).toInt())
        assertEquals(pcm.size, h.getInt(40))
        assertEquals(44 + pcm.size, wav.size)
    }
}
