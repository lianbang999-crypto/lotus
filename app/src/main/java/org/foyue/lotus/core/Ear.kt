package org.foyue.lotus.core

import android.content.Context
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.foyue.lotus.ask.AskFailure

/**
 * Hears what the user says, on any phone. The phone's own recognizer is tried first: the words
 * come in as they are heard and nothing passes through the project (whether that recognizer uses
 * the network is the phone's affair, not ours to promise). Where there is none, or it fails as it
 * starts or never answers (most phones sold in China; a phone or emulator offline for Google's),
 * the take is recorded here instead, once [allowed] says the user agreed to that recording being
 * sent: in memory only, ended when the speaker pauses, and made into words by [transcribe] (the
 * service's SenseVoice); a take with no speech in it is never sent. Words the recognizer already
 * gave are kept as the take rather than recorded over; with none, a switch asks the user to say it
 * again, since what they said before it was not recorded. Once the phone's recognizer has failed,
 * later takes go straight to the recording. There is one voice path in the app, and this is it.
 * Use from the main thread.
 */
class Ear internal constructor(
    private val phone: PhoneEar,
    private val recording: Recording,
    private val scope: CoroutineScope,
    private val transcribe: suspend (ByteArray) -> String,
    private val allowed: suspend () -> Boolean,
    private val opening: () -> Unit = {},
) {
    constructor(
        context: Context,
        scope: CoroutineScope,
        transcribe: suspend (ByteArray) -> String,
        allowed: suspend () -> Boolean,
        /** Told as the microphone opens, so what the phone itself is playing does not go in with the words. */
        opening: () -> Unit,
    ) : this(Listener(context), Recorder()::record, scope, transcribe, allowed, opening)

    /** What was heard, or why nothing was. */
    sealed interface Heard {
        /** Words so far; they may still change. */
        data class Partial(val text: String) : Heard
        /** The recognizer could not go on and the recording begins: say it again, from the start. */
        data object Again : Heard
        /** The recorded take is over and its words are being made out. */
        data object Working : Heard
        /** The take's words; empty when nothing was said. */
        data class Final(val text: String) : Heard
        /** The user would rather not send a recording; nothing was recorded. */
        data object Declined : Heard
        /** Nothing could be heard: no microphone, no network, or the service said no. */
        data class Failed(val offline: Boolean) : Heard
    }

    private var take: Job? = null
    private var stopRecording: AtomicBoolean? = null
    private var deliver: ((Heard) -> Unit)? = null
    private val loudness = MutableStateFlow(0f)

    /** How loud the voice is while listening, from 0 to 1. */
    val level: StateFlow<Float> = loudness

    /** Starts a take; [onHeard] gets partial words, perhaps [Heard.Again] and [Heard.Working], then one end. */
    fun listen(onHeard: (Heard) -> Unit) {
        opening()
        cancel()
        deliver = onHeard
        if (phoneHears == false || !phone.available) {
            record(switched = false)
            return
        }
        phone.listen({ loudness.value = it }) { h ->
            when (h) {
                is Listener.Heard.Partial -> deliver?.invoke(Heard.Partial(h.text))
                is Listener.Heard.Final -> {
                    phoneHears = true
                    finish(Heard.Final(h.text))
                }
                // It cannot listen for us: record the take instead, from where the speaker is.
                Listener.Heard.Failed -> {
                    if (phoneHears == null) phoneHears = false
                    record(switched = true)
                }
            }
        }
    }

    /** Ends the take now, keeping what was said; with nothing said it ends empty. */
    fun stop() {
        stopRecording?.set(true) ?: phone.stop()
    }

    /** Ends the take and keeps nothing: the microphone goes, and a recording on its way is called back. */
    fun cancel() {
        deliver = null
        phone.cancel()
        take?.cancel()
        take = null
        stopRecording = null
        loudness.value = 0f
    }

    private fun record(switched: Boolean) {
        // Its own flag per take, set before any of it runs, so a stop can never be missed or reach another take.
        val stop = AtomicBoolean(false)
        stopRecording = stop
        take = scope.launch {
            if (!agreed()) {
                finish(Heard.Declined)
                return@launch
            }
            if (switched) deliver?.invoke(Heard.Again)
            when (val t = recording(Endpoint(), stop::get) { loudness.value = it }) {
                Recorder.Take.NoMicrophone -> finish(Heard.Failed(offline = false))
                Recorder.Take.Silent -> finish(Heard.Final(""))
                is Recorder.Take.Wav -> {
                    deliver?.invoke(Heard.Working)
                    val heard = try {
                        withTimeoutOrNull(WORDS_MS) { transcribe(t.bytes) }?.let { Heard.Final(it) }
                            ?: Heard.Failed(offline = false)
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

    private suspend fun agreed(): Boolean = try {
        allowed()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    private fun finish(heard: Heard) {
        val d = deliver
        deliver = null
        take = null
        stopRecording = null
        loudness.value = 0f
        d?.invoke(heard)
    }

    internal companion object {
        /** How long the words of a recording may take before the take counts as failed. */
        const val WORDS_MS = 45_000L

        /** Whether the phone's own recognizer works for this app; unknown until it has been tried. */
        @Volatile var phoneHears: Boolean? = null
    }
}

/** Records one take; see [Recorder.record]. */
internal typealias Recording = suspend (endpoint: Endpoint?, stopped: () -> Boolean, onLevel: (Float) -> Unit) -> Recorder.Take
