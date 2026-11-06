package org.foyue.lotus.core

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * Records what the user says, for a phone whose own recognizer cannot listen: 16 kHz mono, held
 * in memory only, handed over as WAV when told to stop, when the [Endpoint] hears the speaker
 * pause, or after [MAX_SECONDS]; never written anywhere. The microphone is held only while
 * [record] runs.
 */
class Recorder {
    /** How a take ended. */
    sealed interface Take {
        class Wav(val bytes: ByteArray) : Take
        /** Nothing was said (or almost nothing was recorded): there is nothing to send. */
        data object Silent : Take
        /** The microphone could not be had. */
        data object NoMicrophone : Take
    }

    /**
     * Records until [stopped], [endpoint] or [MAX_SECONDS]; [onLevel] hears how loud each moment is,
     * from 0 to 1. With an [endpoint], a take in which no speech was heard is [Take.Silent]. A take
     * already told to stop does not open the microphone at all.
     */
    @SuppressLint("MissingPermission") // asked for by the screen before this runs
    suspend fun record(endpoint: Endpoint? = null, stopped: () -> Boolean = { false }, onLevel: (Float) -> Unit = {}): Take = withContext(Dispatchers.IO) {
        if (stopped()) return@withContext Take.Silent
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return@withContext Take.NoMicrophone
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, min * 2)
        }.getOrNull()?.takeIf { it.state == AudioRecord.STATE_INITIALIZED } ?: return@withContext Take.NoMicrophone
        val pcm = ByteArrayOutputStream()
        val buffer = ByteArray(min)
        try {
            rec.startRecording()
            if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) return@withContext Take.NoMicrophone
            while (!stopped() && coroutineContext.isActive && pcm.size() < RATE * 2 * MAX_SECONDS) {
                val n = rec.read(buffer, 0, buffer.size)
                if (n < 0) break
                if (n == 0) continue
                pcm.write(buffer, 0, n)
                val loud = rms(buffer, n)
                onLevel((loud / FULL).coerceIn(0.0, 1.0).toFloat())
                if (endpoint?.feed(loud, n * 1000 / (RATE * 2)) == true) break
            }
        } finally {
            onLevel(0f)
            runCatching { rec.stop() }
            rec.release()
        }
        when {
            pcm.size() < RATE / 5 -> Take.Silent
            endpoint != null && !endpoint.heard -> Take.Silent
            else -> Take.Wav(wav(pcm.toByteArray()))
        }
    }

    companion object {
        const val RATE = 16_000
        const val MAX_SECONDS = 60
        /** A loud voice close to the phone; the level shown is measured against it. */
        private const val FULL = 3_000.0

        /** 16-bit mono PCM at [RATE] with its 44-byte RIFF header. */
        fun wav(pcm: ByteArray): ByteArray {
            val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(RATE).putInt(RATE * 2).putShort(2).putShort(16)
            h.put("data".toByteArray()).putInt(pcm.size)
            return h.array() + pcm
        }

        /** The root mean square of the first [n] bytes of 16-bit little-endian PCM. */
        fun rms(pcm: ByteArray, n: Int = pcm.size): Double {
            var sum = 0.0
            var count = 0
            var i = 0
            while (i + 1 < n) {
                val s = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toDouble()
                sum += s * s
                count++
                i += 2
            }
            return if (count == 0) 0.0 else sqrt(sum / count)
        }
    }
}

/**
 * When a recorded take is over, from how loud each stretch of it is: once the speaker has spoken
 * for [speakMs], a pause of [pauseMs] ends it; with nothing said for [waitMs] it ends empty. What
 * counts as speech rises with the room's own noise, so a fan or a street does not hold it open.
 */
class Endpoint(
    private val pauseMs: Int = 1_300,
    private val waitMs: Int = 8_000,
    private val speakMs: Int = 200,
) {
    private var floor = Double.NaN
    private var spoken = 0
    private var quiet = 0
    private var elapsed = 0

    /** Whether any speech was heard. */
    val heard: Boolean get() = spoken >= speakMs

    /** Takes the loudness ([Recorder.rms]) of the next [ms] of sound; true once the take should end. */
    fun feed(rms: Double, ms: Int): Boolean {
        elapsed += ms
        // The room's noise: follows quiet moments quickly and loud ones only slowly.
        floor = when {
            // A take that begins with speech must not take the speech for the room.
            floor.isNaN() -> minOf(rms, SPEECH)
            rms < floor -> floor * 0.7 + rms * 0.3
            else -> floor * 0.995 + rms * 0.005
        }
        if (rms > maxOf(SPEECH, floor * 2.5)) {
            spoken += ms
            quiet = 0
        } else {
            quiet += ms
        }
        return if (heard) quiet >= pauseMs else elapsed >= waitMs
    }

    private companion object {
        /** Quieter than this is never speech, however still the room. */
        const val SPEECH = 400.0
    }
}
