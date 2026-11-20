package org.foyue.lotus.core

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Reads text aloud with the phone's own speech engine: nothing leaves the phone and
 * nothing is kept. One thing at a time; [speaking] is the id of what is being read,
 * or null. The engine starts on first use, preferring an offline Chinese voice.
 */
class Speaker(context: Context, private val onSpeaking: () -> Unit = {}) {
    private val app = context.applicationContext
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: Pair<String, List<String>>? = null
    private val _speaking = MutableStateFlow<String?>(null)
    val speaking: StateFlow<String?> = _speaking.asStateFlow()

    /** Which of the parts given to [read] is being spoken now. */
    private val _part = MutableStateFlow(0)
    val part: StateFlow<Int> = _part.asStateFlow()
    @Volatile private var lastPart = 0

    /** The id of a reading that ran to its end (not stopped, not failed). */
    private val _completed = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val completed: SharedFlow<String> = _completed.asSharedFlow()

    /** Why nothing was heard, said once for each try. */
    enum class Trouble {
        /** No speech engine started, or it has no Chinese voice at all. */
        NoVoice,

        /** A voice there is, but it could not say the words: most often one that needs a network. */
        Silent,
    }

    private val _trouble = MutableSharedFlow<Trouble>(extraBufferCapacity = 2)

    /** Told when a reading could not be heard, so that whoever asked for it can say why. */
    val trouble: SharedFlow<Trouble> = _trouble.asSharedFlow()

    /**
     * How fast the voice reads, as a share of its own pace. The reader sets it; it holds for whatever
     * is read next, and what is being read now is left alone (the caller reads it again from where it is).
     */
    @Volatile private var rate = DEFAULT_RATE

    fun setRate(speed: Float) {
        rate = speed.coerceIn(0.5f, 2f)
        engine?.setSpeechRate(rate * DEFAULT_RATE)
    }

    /** Reads [text] as [id], or stops if [id] is already being read. */
    fun toggle(id: String, text: String) {
        if (_speaking.value == id) stop() else read(id, pieces(text))
    }

    /** Reads [parts] one after another as [id]; [part] follows them. */
    fun read(id: String, parts: List<String>) {
        onSpeaking()
        _speaking.value = id
        _part.value = 0
        val tts = engine
        when {
            tts == null -> {
                pending = id to parts
                // With no engine to bind to, it refuses from inside its own constructor, before it can be kept.
                var refused: Int? = null
                var kept = false
                val made = TextToSpeech(app) { status -> if (kept) onReady(status) else refused = status }
                engine = made
                kept = true
                refused?.let(::onReady)
            }
            !ready -> pending = id to parts
            else -> say(tts, id, parts)
        }
    }

    /**
     * Adds [parts] to what is being read as [id], or starts reading them if it is not: an
     * answer read sentence by sentence as it streams in, in the voice conversation.
     */
    fun append(id: String, parts: List<String>) {
        if (parts.isEmpty()) return
        if (_speaking.value != id) {
            read(id, parts)
            return
        }
        val tts = engine
        if (tts == null || !ready) {
            pending = pending?.takeIf { it.first == id }?.let { id to it.second + parts } ?: (id to parts)
            return
        }
        parts.forEach { part ->
            val i = lastPart + 1
            lastPart = i
            tts.speak(part, TextToSpeech.QUEUE_ADD, Bundle(), "$id#$i")
        }
    }

    fun stop() {
        pending = null
        _speaking.value = null
        engine?.stop()
    }

    private fun onReady(status: Int) {
        val tts = engine ?: return
        ready = status == TextToSpeech.SUCCESS &&
            listOf(Locale.TRADITIONAL_CHINESE, Locale.SIMPLIFIED_CHINESE).any { tts.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }
        if (!ready) {
            // Let this engine go: the next reading starts another, so a voice installed meanwhile is found.
            Log.w(TAG, "No speech engine with a Chinese voice: status $status")
            engine = null
            tts.shutdown()
            _speaking.value = null
            pending = null
            _trouble.tryEmit(Trouble.NoVoice)
            return
        }
        tts.voices?.firstOrNull { it.locale.language == "zh" && !it.isNetworkConnectionRequired }?.let { tts.voice = it }
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        tts.setSpeechRate(rate * DEFAULT_RATE)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {
                val (id, i) = split(utteranceId) ?: return
                if (_speaking.value == id) _part.value = i
            }
            override fun onDone(utteranceId: String) = finished(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = finished(utteranceId, failed = true)
            override fun onError(utteranceId: String, errorCode: Int) = finished(utteranceId, failed = true)
        })
        pending?.let { (id, parts) -> pending = null; say(tts, id, parts) }
    }

    /** The last part of an id ends the reading; an error ends it at once. */
    private fun finished(utterance: String, failed: Boolean = false) {
        val (id, i) = split(utterance) ?: return
        if (_speaking.value != id) return
        if (failed || i >= lastPart) {
            _speaking.value = null
            // A voice that cannot say the words leaves the page silent with nothing said: a Chinese
            // voice that needs a network is the usual reason, and the phone is often offline.
            if (failed) {
                Log.w(TAG, "The voice could not say part $i")
                _trouble.tryEmit(Trouble.Silent)
            } else {
                _completed.tryEmit(id)
            }
        }
    }

    private fun split(utterance: String): Pair<String, Int>? {
        val i = utterance.substringAfterLast('#').toIntOrNull() ?: return null
        return utterance.substringBeforeLast('#') to i
    }

    private fun say(tts: TextToSpeech, id: String, parts: List<String>) {
        if (parts.isEmpty()) {
            _speaking.value = null
            return
        }
        lastPart = parts.lastIndex
        parts.forEachIndexed { i, part ->
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts.speak(part, mode, Bundle(), "$id#$i")
        }
    }

    companion object {
        private const val TAG = "Speaker"

        /** A little under the engine's own pace: read scripture is followed, not hurried. */
        private const val DEFAULT_RATE = 0.95f
        private val SENTENCE_END = charArrayOf('。', '！', '？', '；', '!', '?', '\n')

        /**
         * The whole sentences of [text] after [from], and where the next one begins: what can be
         * read while an answer still streams. With [done], the rest is read too.
         */
        fun sentences(text: String, from: Int, done: Boolean): Pair<List<String>, Int> {
            if (from >= text.length) return emptyList<String>() to from
            val end = if (done) text.length else text.lastIndexOfAny(SENTENCE_END).let { if (it < from) return emptyList<String>() to from else it + 1 }
            val parts = mutableListOf<String>()
            var start = from
            for (i in from until end) {
                if (text[i] in SENTENCE_END || i == end - 1) {
                    text.substring(start, i + 1).trim().takeIf { it.any(Char::isLetterOrDigit) }?.let { parts += it }
                    start = i + 1
                }
            }
            return parts to end
        }

        /** Text in pieces the engine accepts, broken at the end of a sentence where it can be. */
        fun pieces(text: String, max: Int = 1000): List<String> {
            val out = mutableListOf<String>()
            var rest = text.trim()
            while (rest.length > max) {
                val cut = rest.substring(0, max).lastIndexOfAny(charArrayOf('。', '！', '？', '\n', '；')).takeIf { it > max / 2 } ?: (max - 1)
                out += rest.substring(0, cut + 1).trim()
                rest = rest.substring(cut + 1).trim()
            }
            if (rest.isNotEmpty()) out += rest
            return out.filter { it.isNotBlank() }
        }
    }
}
