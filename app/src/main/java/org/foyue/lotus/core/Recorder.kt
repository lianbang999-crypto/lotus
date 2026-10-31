package org.foyue.lotus.core

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/**
 * Records what the user says, for a phone with no speech recognizer of its own: 16 kHz mono,
 * held in memory only, handed over as WAV when [stop] is called (or after [MAX_SECONDS]) and
 * never written anywhere. The microphone is held only while [record] runs.
 */
class Recorder {
    @Volatile private var going = false

    /** Records until [stop] or [MAX_SECONDS]; the WAV, or null when the microphone could not be had. */
    @SuppressLint("MissingPermission") // asked for by the screen before this runs
    suspend fun record(): ByteArray? = withContext(Dispatchers.IO) {
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return@withContext null
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED } ?: return@withContext null
        val pcm = ByteArrayOutputStream()
        val buffer = ByteArray(min)
        going = true
        try {
            rec.startRecording()
            while (going && coroutineContext.isActive && pcm.size() < RATE * 2 * MAX_SECONDS) {
                val n = rec.read(buffer, 0, buffer.size)
                if (n > 0) pcm.write(buffer, 0, n) else if (n < 0) break
            }
        } finally {
            going = false
            runCatching { rec.stop() }
            rec.release()
        }
        if (pcm.size() < RATE / 5) null else wav(pcm.toByteArray())
    }

    fun stop() {
        going = false
    }

    companion object {
        const val RATE = 16_000
        const val MAX_SECONDS = 60

        /** 16-bit mono PCM at [RATE] with its 44-byte RIFF header. */
        fun wav(pcm: ByteArray): ByteArray {
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            h.put("data".toByteArray()).putInt(pcm.size)
            return h.array() + pcm
        }
    }
}
