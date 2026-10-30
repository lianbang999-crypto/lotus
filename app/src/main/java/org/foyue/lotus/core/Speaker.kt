package org.foyue.lotus.core

import android.content.Context
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Reads text aloud with the phone's own speech engine: nothing leaves the phone and
 * nothing is kept. One thing at a time; [speaking] is the id of what is being read,
 * or null. The engine starts on first use, preferring an offline Chinese voice.
 */
class Speaker(context: Context) {
    private val app = context.applicationContext
    private var engine: TextToSpeech? = null
    private var ready = false
    private var pending: Pair<String, String>? = null
    private val _speaking = MutableStateFlow<String?>(null)
    val speaking: StateFlow<String?> = _speaking.asStateFlow()

    /** Reads [text] as [id], or stops if [id] is already being read. False when the phone has no Chinese voice. */
    fun toggle(id: String, text: String): Boolean {
        if (_speaking.value == id) {
            stop()
            return true
        }
        _speaking.value = id
        val tts = engine
        if (tts == null) {
            pending = id to text
            engine = TextToSpeech(app) { status -> onReady(status) }
            return true
        }
        if (!ready) {
            pending = id to text
            return true
        }
        return say(tts, id, text)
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
            _speaking.value = null
            pending = null
            return
        }
        tts.voices?.firstOrNull { it.locale.language == "zh" && !it.isNetworkConnectionRequired }?.let { tts.voice = it }
        tts.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        tts.setSpeechRate(0.95f)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String) {}
            override fun onDone(utteranceId: String) = finished(utteranceId)
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String) = finished(utteranceId, last = true)
            override fun onError(utteranceId: String, errorCode: Int) = finished(utteranceId, last = true)
        })
        pending?.let { (id, text) -> pending = null; say(tts, id, text) }
    }

    /** The last piece of an id ends the reading; an error ends it at once. */
    private fun finished(utterance: String, last: Boolean = false) {
        val id = utterance.substringBeforeLast('#')
        if ((last || utterance.endsWith(LAST)) && _speaking.value == id) _speaking.value = null
    }

    private fun say(tts: TextToSpeech, id: String, text: String): Boolean {
        val parts = pieces(text)
        if (parts.isEmpty()) {
            _speaking.value = null
            return true
        }
        parts.forEachIndexed { i, part ->
            val mode = if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            tts.speak(part, mode, Bundle(), if (i == parts.lastIndex) "$id$LAST" else "$id#$i")
        }
        return true
    }

    companion object {
        private const val LAST = "#last"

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
