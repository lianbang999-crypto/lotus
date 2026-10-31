package org.foyue.lotus.core

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.foyue.lotus.ask.AskFailure

/**
 * Hears what the user says, on any phone. The phone's own recognizer is tried first: the words
 * come in as they are heard and nothing passes through the project. Where there is none, or it
 * fails as it starts or never answers (most phones sold in China; a phone or emulator offline
 * for Google's), the take is recorded here instead, in memory only, ended when the speaker
 * pauses, and made into words by [transcribe] (the service's SenseVoice); a take with no speech
 * in it is never sent. Once the phone's recognizer has failed, later takes go straight to the
 * recording. There is one voice path in the app, and this is it. Use from the main thread.
 */
class Ear(
    context: Context,
    private val scope: CoroutineScope,
    private val transcribe: suspend (ByteArray) -> String,
) {
    /** What was heard, or why nothing was. */
    sealed interface Heard {
        /** Words so far; they may still change. */
        data class Partial(val text: String) : Heard
        /** The recorded take is over and its words are being made out. */
        data object Working : Heard
        /** The take's words; empty when nothing was said. */
        data class Final(val text: String) : Heard
        /** Nothing could be heard: no microphone, no network, or the service said no. */
        data class Failed(val offline: Boolean) : Heard
    }

    private val listener = Listener(context)
    private val recorder = Recorder()
    private var take: Job? = null
    private var deliver: ((Heard) -> Unit)? = null
    private val loudness = MutableStateFlow(0f)

    /** How loud the voice is while listening, from 0 to 1. */
    val level: StateFlow<Float> = loudness

    /** Starts a take; [onHeard] gets partial words, perhaps [Heard.Working], then one end. */
    fun listen(onHeard: (Heard) -> Unit) {
        cancel()
        deliver = onHeard
        if (phoneHears == false || !listener.available) {
            record()
            return
        }
        listener.listen(onLevel = { loudness.value = it }) { h ->
            when (h) {
                is Listener.Heard.Partial -> deliver?.invoke(Heard.Partial(h.text))
                is Listener.Heard.Final -> {
                    phoneHears = true
                    finish(Heard.Final(h.text))
                }
                // It cannot listen for us: record the take instead, from where the speaker is.
                Listener.Heard.Failed -> {
                    if (phoneHears == null) phoneHears = false
                    deliver?.invoke(Heard.Partial(""))
                    record()
                }
            }
        }
    }

    /** Ends the take now, keeping what was said; with nothing said it ends empty. */
    fun stop() {
        if (take != null) recorder.stop() else listener.stop()
    }

    /** Ends the take and keeps nothing. */
    fun cancel() {
        deliver = null
        listener.cancel()
        take?.cancel()
        take = null
        recorder.stop()
        loudness.value = 0f
    }

    private fun record() {
        take = scope.launch {
            when (val t = recorder.record(Endpoint()) { loudness.value = it }) {
                Recorder.Take.NoMicrophone -> finish(Heard.Failed(offline = false))
                Recorder.Take.Silent -> finish(Heard.Final(""))
                is Recorder.Take.Wav -> {
                    deliver?.invoke(Heard.Working)
                    val heard = try {
                        Heard.Final(transcribe(t.bytes))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AskFailure) {
                        Heard.Failed(offline = e.kind == AskFailure.Kind.Network)
                    } catch (e: Exception) {
                        Heard.Failed(offline = false)
                    }
                    finish(heard)
                }
            }
        }
    }

    private fun finish(heard: Heard) {
        val d = deliver
        deliver = null
        take = null
        loudness.value = 0f
        d?.invoke(heard)
    }

    private companion object {
        /** Whether the phone's own recognizer works for this app; unknown until it has been tried. */
        @Volatile var phoneHears: Boolean? = null
    }
}
