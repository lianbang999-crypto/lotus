package org.foyue.lotus.core

import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.getFeatureConfig
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * SenseVoice run on the phone by sherpa-onnx (k2-fsa, Apache-2.0), so that one can speak with no
 * network at all: the same model the project's service uses, only here the recording stays where
 * it was made (docs/VOICE-OFFLINE.md).
 *
 * The model is not in the APK — it is far larger than the app — so it is the pack 設定 offers,
 * free, as the reader offers a book. Without it this does nothing at all and [Ear] goes on as
 * before: the phone's own recognizer, then the service.
 *
 * The recognizer holds the whole model in memory while it lives, so it is made on the first take
 * and let go [IDLE_MS] after the last, which leaves a conversation's turns to it and gives the
 * memory back to the phone when the talking is over.
 */
class SherpaVoice(
    private val pack: VoicePack,
    private val scope: CoroutineScope,
) : LocalVoice {
    private val _stand = MutableStateFlow<LocalVoice.Stand>(LocalVoice.Stand.Looking)
    override val stand: StateFlow<LocalVoice.Stand> = _stand.asStateFlow()

    /** What the list said there was, once it has been asked; null until [look] has answered. */
    private var offered: VoiceModel? = null
    private var looked = false

    private val lock = Mutex()
    private var recognizer: OfflineRecognizer? = null
    private var letting: Job? = null

    @Volatile private var placed: File? = null

    override val here: Boolean get() = home() != null

    init {
        scope.launch {
            // What is on the phone is known without the network, and said before any list is asked for.
            tell()
            pack.progress.collect { done -> if (done != null) _stand.value = LocalVoice.Stand.Coming(done) else tell() }
        }
    }

    private fun home(): File? = placed ?: pack.placed()?.takeIf { dir ->
        File(dir, MODEL).exists() && File(dir, TOKENS).exists()
    }?.also { placed = it }

    private fun tell() {
        val home = home()
        val listed = offered
        _stand.value = when {
            home != null -> LocalVoice.Stand.Here(sizeOf(home))
            listed != null -> LocalVoice.Stand.Away(listed.bytes)
            looked -> LocalVoice.Stand.None
            else -> LocalVoice.Stand.Looking
        }
    }

    private fun sizeOf(dir: File): Long = dir.listFiles()?.sumOf { it.length() } ?: 0L

    override suspend fun look() {
        offered = pack.index()
        looked = true
        tell()
    }

    override suspend fun fetch() {
        val model = offered ?: pack.index()?.also { offered = it } ?: error("No voice model listed")
        pack.install(model)
        placed = null
        tell()
    }

    override suspend fun remove() {
        lock.withLock { letGo() }
        pack.remove()
        placed = null
        tell()
    }

    override suspend fun words(wav: ByteArray): String? {
        val samples = samplesOf(wav) ?: return null
        if (samples.isEmpty()) return ""
        return lock.withLock {
            letting?.cancel()
            letting = null
            val sherpa = made() ?: return@withLock null
            val text = withContext(Dispatchers.Default) {
                val stream = sherpa.createStream()
                try {
                    stream.acceptWaveform(samples, Recorder.RATE)
                    sherpa.decode(stream)
                    sherpa.getResult(stream).text
                } finally {
                    stream.release()
                }
            }
            letting = scope.launch {
                delay(IDLE_MS)
                lock.withLock { letGo() }
            }
            text.trim()
        }
    }

    /** The recognizer, made on the first take; null where there is no model or it could not be read. */
    private suspend fun made(): OfflineRecognizer? {
        recognizer?.let { return it }
        val home = home() ?: return null
        return withContext(Dispatchers.Default) {
            runCatching {
                OfflineRecognizer(
                    config = OfflineRecognizerConfig(
                        featConfig = getFeatureConfig(sampleRate = Recorder.RATE, featureDim = 80),
                        modelConfig = OfflineModelConfig(
                            senseVoice = OfflineSenseVoiceModelConfig(
                                model = File(home, MODEL).absolutePath,
                                // Dates, times and counts come out as figures, as the service's do.
                                useInverseTextNormalization = true,
                            ),
                            tokens = File(home, TOKENS).absolutePath,
                            numThreads = THREADS,
                        ),
                    ),
                )
            }.getOrNull()?.also { recognizer = it }
        }
    }

    private fun letGo() {
        recognizer?.release()
        recognizer = null
        letting = null
    }

    companion object {
        /** What the pack's files are called, whatever the model's own name for them was. */
        internal const val MODEL = "model.int8.onnx"
        internal const val TOKENS = "tokens.txt"

        /** How long the model stays in memory after a take, so that a conversation's turns keep it. */
        internal const val IDLE_MS = 60_000L

        /** Enough to be quick on a phone's big cores without taking the whole phone. */
        private const val THREADS = 2

        /**
         * The samples of a 16-bit mono WAV at [Recorder.RATE] ([Recorder.wav] makes them), as the
         * floats sherpa-onnx wants; null when it is not a WAV of that kind. The `data` chunk is
         * looked for rather than assumed, so a header with anything extra in it is still read.
         */
        internal fun samplesOf(wav: ByteArray): FloatArray? {
            if (wav.size < 44) return null
            val b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
            if (String(wav, 0, 4, Charsets.US_ASCII) != "RIFF" || String(wav, 8, 4, Charsets.US_ASCII) != "WAVE") return null
            var at = 12
            while (at + 8 <= wav.size) {
                val id = String(wav, at, 4, Charsets.US_ASCII)
                val length = b.getInt(at + 4)
                if (length < 0) return null
                val from = at + 8
                if (id == "data") {
                    val count = minOf(length, wav.size - from) / 2
                    val out = FloatArray(count)
                    for (i in 0 until count) out[i] = b.getShort(from + i * 2) / 32768f
                    return out
                }
                // Chunks are padded to an even length.
                at = from + length + (length and 1)
            }
            return null
        }
    }
}
