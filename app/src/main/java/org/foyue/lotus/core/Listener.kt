package org.foyue.lotus.core

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/** The phone's own recognizer, as [Ear] uses it. */
internal interface PhoneEar {
    val available: Boolean
    fun listen(onLevel: (Float) -> Unit, onHeard: (Listener.Heard) -> Unit)
    fun stop()
    fun cancel()
}

/**
 * Listens through the phone's own speech recognizer, inside the app (no system dialog), with
 * the words coming in as they are heard. The recognizer on the phone itself is preferred; if it
 * cannot take Chinese it falls back once to the phone's default service, as nanoMuse does.
 * Nothing is recorded or kept by the app; the recognizer holds the microphone only while
 * listening. A recognizer that never answers (a stub some phones carry), or goes quiet at any
 * point after ([ListenClock]), is let go, so the microphone is never held on its account and a
 * take always ends; the words it already gave are the take. Use from the main thread.
 */
class Listener(context: Context) : PhoneEar {
    private val app = context.applicationContext
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = false
    private var fellBack = false
    private var deliver: ((Heard) -> Unit)? = null
    private var level: (Float) -> Unit = {}
    private val handler = Handler(Looper.getMainLooper())
    private var clock = ListenClock(0)
    private var partial: String? = null
    private var stopped = false
    private val watch = object : Runnable {
        override fun run() {
            val left = clock.deadline() - SystemClock.elapsedRealtime()
            if (left > 0) {
                handler.postDelayed(this, left)
                return
            }
            end(ended(partial, stopped))
        }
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
    override val available: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(app) || onDeviceAvailable()

    private fun onDeviceAvailable() = Build.VERSION.SDK_INT >= 33 && SpeechRecognizer.isOnDeviceRecognitionAvailable(app)

    /** Starts listening; [onHeard] gets the partial words, then one final take or a failure; [onLevel] how loud, 0 to 1. */
    override fun listen(onLevel: (Float) -> Unit, onHeard: (Heard) -> Unit) {
        cancel()
        deliver = onHeard
        level = onLevel
        fellBack = false
        partial = null
        stopped = false
        start(onDeviceAvailable())
    }

    /** Stops listening and hands over what was heard so far as the final take. */
    override fun stop() {
        val r = recognizer ?: return
        stopped = true
        clock.ending(SystemClock.elapsedRealtime())
        arm()
        r.stopListening()
    }

    /** Stops without a final take. */
    override fun cancel() {
        deliver = null
        handler.removeCallbacks(watch)
        level(0f)
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
    }

    private fun start(local: Boolean) {
        onDevice = local
        val r = if (local && Build.VERSION.SDK_INT >= 33) SpeechRecognizer.createOnDeviceSpeechRecognizer(app)
        else SpeechRecognizer.createSpeechRecognizer(app)
        recognizer = r
        val now = { SystemClock.elapsedRealtime() }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onPartialResults(results: Bundle) {
                clock.ready(now())
                first(results)?.let {
                    partial = it
                    deliver?.invoke(Heard.Partial(it))
                }
            }
            override fun onResults(results: Bundle) {
                end(Heard.Final(first(results) ?: partial.orEmpty()))
            }
            override fun onError(error: Int) {
                // The phone's own recognizer without Chinese: once, the default service instead.
                if (onDevice && !fellBack && error in LANGUAGE_ERRORS && SpeechRecognizer.isRecognitionAvailable(app)) {
                    fellBack = true
                    r.destroy()
                    start(local = false)
                    return
                }
                // Silence or words it could not make out end the take with what was heard; so does
                // anything else once there are words or the user has said they are done.
                end(if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) Heard.Final(partial.orEmpty()) else ended(partial, stopped))
            }
            override fun onReadyForSpeech(params: Bundle?) = clock.ready(now())
            override fun onBeginningOfSpeech() = clock.ready(now())
            override fun onRmsChanged(rmsdB: Float) {
                clock.alive(now())
                level(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                clock.ending(now())
                arm()
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        r.startListening(intent())
        clock = ListenClock(now())
        arm()
    }

    private fun arm() {
        handler.removeCallbacks(watch)
        handler.postDelayed(watch, (clock.deadline() - SystemClock.elapsedRealtime()).coerceAtLeast(0))
    }

    private fun end(heard: Heard) {
        val d = deliver
        deliver = null
        handler.removeCallbacks(watch)
        level(0f)
        recognizer?.destroy()
        recognizer = null
        d?.invoke(heard)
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

        /** The phone's own Chinese if it is set to Chinese, else Mandarin as spoken on the mainland. */
        fun language(locale: Locale = Locale.getDefault()): String =
            if (locale.language == "zh") locale.toLanguageTag() else "zh-CN"

        /**
         * How a take ends when the recognizer breaks off: with the words it gave; with nothing if
         * the user had already ended it, so no recording starts after they are done; else failed.
         */
        internal fun ended(partial: String?, stopped: Boolean): Heard = when {
            !partial.isNullOrBlank() -> Heard.Final(partial)
            stopped -> Heard.Final("")
            else -> Heard.Failed
        }
    }
}

/**
 * How long a recognizer may go without a sign of life before it is let go. Until it says it is
 * ready, [ANSWER_MS]; while it listens, [QUIET_MS] since it last gave any sign, and [LONGEST_MS]
 * all told; once the speech is over or the user has ended it, [ENDING_MS] for the words to arrive.
 */
internal class ListenClock(private val started: Long) {
    private var isReady = false
    private var last = started
    private var endingAt: Long? = null

    fun ready(now: Long) {
        isReady = true
        last = now
    }

    /** A sign of life that does not yet say it is ready (how loud, before it has begun). */
    fun alive(now: Long) {
        if (isReady) last = now
    }

    /** Only the first end counts: words that do not come cannot put it off. */
    fun ending(now: Long) {
        if (endingAt == null) endingAt = now
    }

    fun deadline(): Long = endingAt?.plus(ENDING_MS)
        ?: if (isReady) minOf(last + QUIET_MS, started + LONGEST_MS) else started + ANSWER_MS

    companion object {
        const val ANSWER_MS = 4_000L
        const val QUIET_MS = 15_000L
        const val LONGEST_MS = 90_000L
        const val ENDING_MS = 8_000L
    }
}
