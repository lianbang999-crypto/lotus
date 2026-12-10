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

    /**
     * What is being read, all of it, and how many of its parts the engine has been given. A whole
     * article is hundreds of sentences, each a call across to the engine's process; handing them all
     * over at once held the main thread, and again at every 繼續 or change of pace. So the engine is
     * given [AHEAD] parts beyond the one it is saying, and the next as each begins ([topUp]).
     */
    private val queue = SpeakQueue(AHEAD)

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
     * What kind of sound this voice is to the phone, which decides what it does to other sound and
     * what other sound does to it.
     *
     * [Reading] a book aloud is what the user sat down to listen to, so it is media, as a recording
     * of the 佛號 is: music from elsewhere gives way to it. [Talking] is 蓮寶 answering in the voice
     * conversation, which is an assistant's voice: music is ducked rather than stopped, and the
     * phone's echo canceller knows to take it back out of the microphone, which is what lets the
     * user cut in by speaking ([Recorder.untilSpoken]).
     */
    enum class Voice(internal val usage: Int) {
        Reading(AudioAttributes.USAGE_MEDIA),
        Talking(AudioAttributes.USAGE_ASSISTANT),
    }

    @Volatile private var voice = Voice.Reading

    /** Which kind of sound what is read next is. Holds until it is set again. */
    fun speakAs(v: Voice) {
        if (v == voice) return
        voice = v
        engine?.let(::attributes)
    }

    private fun attributes(tts: TextToSpeech) {
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(voice.usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
    }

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
        lastPart = queue.add(id, parts) ?: return
        topUp(tts, id, _part.value)
    }

    fun stop() {
        pending = null
        queue.clear()
        _speaking.value = null
        engine?.stop()
    }

    /** Gives the engine the parts of [id] up to [AHEAD] beyond [at], the one it is saying, that it does not have yet. */
    private fun topUp(tts: TextToSpeech, id: String, at: Int) {
        while (true) {
            val (i, words) = queue.next(id, at) ?: return
            tts.speak(words, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "$id#$i")
        }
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
        attributes(tts)
        tts.setSpeechRate(rate * DEFAULT_RATE)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {
                val (id, i) = split(utteranceId) ?: return
                if (_speaking.value == id) _part.value = i
                topUp(tts, id, i)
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
        queue.start(id, parts)
        lastPart = parts.lastIndex
        topUp(tts, id, 0)
    }

    companion object {
        private const val TAG = "Speaker"

        /** A little under the engine's own pace: read scripture is followed, not hurried. */
        private const val DEFAULT_RATE = 0.95f

        /** How many parts the engine holds beyond the one it is saying: enough that no gap is heard between them. */
        private const val AHEAD = 4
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

/**
 * What is being read and how much of it the engine has been given: the parts of one reading, handed over [ahead] beyond
 * the one being said and no further. Called from the main thread and the engine's own, so every step holds the lock.
 */
internal class SpeakQueue(private val ahead: Int) {
    private var id: String? = null
    private val parts = ArrayList<String>()
    private var handed = 0

    @Synchronized fun start(id: String, parts: List<String>) {
        this.id = id
        this.parts.clear()
        this.parts.addAll(parts)
        handed = 0
    }

    /** Adds [more] to the reading [id]; the index of its last part now, or null when [id] is not what is read. */
    @Synchronized fun add(id: String, more: List<String>): Int? {
        if (this.id != id) return null
        parts.addAll(more)
        return parts.lastIndex
    }

    /** The next part to give the engine while it says part [at] of [id], with its index; null when it has enough. */
    @Synchronized fun next(id: String, at: Int): Pair<Int, String>? {
        if (this.id != id || handed >= parts.size || handed > at + ahead) return null
        val i = handed++
        return i to parts[i]
    }

    @Synchronized fun clear() {
        id = null
        parts.clear()
        handed = 0
    }
}
