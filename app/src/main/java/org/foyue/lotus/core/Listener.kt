package org.foyue.lotus.core

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Listens through the phone's own speech recognizer, inside the app (no system dialog), with
 * the words coming in as they are heard. The recognizer on the phone itself is preferred; if it
 * cannot take Chinese it falls back once to the phone's default service, as nanoMuse does.
 * Nothing is recorded or kept by the app; the recognizer holds the microphone only while
 * listening. A recognizer that never answers (a stub some phones carry) counts as one that failed.
 * Use from the main thread.
 */
class Listener(context: Context) {
    private val app = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = false
    private var fellBack = false
    private var deliver: ((Heard) -> Unit)? = null
    private var level: (Float) -> Unit = {}
    private val handler = Handler(Looper.getMainLooper())
    private val silent = Runnable {
        val d = deliver
        release()
        d?.invoke(Heard.Failed)
    }

    /** What the recognizer heard, or why it stopped. */
    sealed interface Heard {
        /** Words so far; they may still change. */
        data class Partial(val text: String) : Heard
        /** The words of the take, once the speaker paused; empty when nothing was understood. */
        data class Final(val text: String) : Heard
        /** It could not listen: no permission, no network for a network recognizer, busy. */
        data object Failed : Heard
    }

    /** Whether the phone can listen in the app at all. */
    val available: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(app) || onDeviceAvailable()

    private fun onDeviceAvailable() = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)

    /** Starts listening; [onHeard] gets the partial words, then one final take or a failure; [onLevel] how loud, 0 to 1. */
    fun listen(onLevel: (Float) -> Unit = {}, onHeard: (Heard) -> Unit) {
        cancel()
        deliver = onHeard
        level = onLevel
        fellBack = false
        start(onDeviceAvailable())
    }

    /** Stops listening and hands over what was heard so far as the final take. */
    fun stop() {
        recognizer?.stopListening()
    }

    /** Stops without a final take. */
    fun cancel() {
        deliver = null
        handler.removeCallbacks(silent)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private fun start(local: Boolean) {
        onDevice = local
        val r = if (local && Build.VERSION.SDK_INT >= 33) SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
        else SpeechRecognizer.createSpeechRecognizer(app)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(partial: Bundle) {
                first(partial)?.let { deliver?.invoke(Heard.Partial(it)) }
            }
            override fun onResults(results: Bundle) {
                val d = deliver
                release()
                d?.invoke(Heard.Final(first(results).orEmpty()))
            }
            override fun onError(error: Int) {
                handler.removeCallbacks(silent)
                // The phone's own recognizer without Chinese: once, the default service instead.
                if (onDevice && !fellBack && error in LANGUAGE_ERRORS && SpeechRecognizer.isRecognitionAvailable(app)) {
                    fellBack = true
                    r.destroy()
                    start(local = false)
                    return
                }
                val d = deliver
                release()
                // Silence or words it could not make out end the take empty; anything else is a failure.
                d?.invoke(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) Heard.Final("") else Heard.Failed)
            }
            override fun onReadyForSpeech(params: Bundle?) = handler.removeCallbacks(silent)
            override fun onBeginningOfSpeech() = handler.removeCallbacks(silent)
            override fun onRmsChanged(rmsdB: Float) = level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(intent())
        handler.removeCallbacks(silent)
        handler.postDelayed(silent, ANSWER_MS)
    }

    private fun release() {
        deliver = null
        handler.removeCallbacks(silent)
        level(0f)
        recognizer?.destroy()
        recognizer = null
    }

    private fun first(b: Bundle): String? =
        b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language())
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)

    companion object {
        private val LANGUAGE_ERRORS = setOf(12, 13) // ERROR_LANGUAGE_NOT_SUPPORTED, ERROR_LANGUAGE_UNAVAILABLE
        /** How long a recognizer may take to say it is ready before it counts as failed. */
        private const val ANSWER_MS = 4_000L

        /** The phone's own Chinese if it is set to Chinese, else Mandarin as spoken on the mainland. */
        fun language(locale: Locale = Locale.getDefault()): String =
            if (locale.language == "zh") locale.toLanguageTag() else "zh-CN"
    }
}
