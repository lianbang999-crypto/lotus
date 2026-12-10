package org.foyue.lotus.core

import kotlinx.coroutines.flow.StateFlow

/**
 * A recording made into words on the phone itself, so that one can speak with no network at all.
 * It is a pack the user asks for in 設定 (離線聽寫): the words are made where the voice was, and
 * the recording never leaves the phone — which is why this step asks nothing of
 * [RecordingConsent], whose question is about a recording being *sent*.
 *
 * [Ear] tries it between the phone's own recognizer and the project's service: phone, then this,
 * then the service. Without the pack there is none of this and the voice path is what it was.
 * Only the APK given out on lotus.foyue.org has one (`app/src/site`, docs/VOICE-OFFLINE.md); in
 * Google Play's build this is null everywhere, as Play gives out every piece of an app itself.
 */
interface LocalVoice {
    /** How the pack stands on this phone. */
    val stand: StateFlow<Stand>

    /** Whether a take can be made into words here and now, without the network. */
    val here: Boolean

    /**
     * The words of a 16 kHz mono WAV, or null when there is no pack or it could not read it.
     * Takes a while (seconds on an older phone); never call it from the main thread.
     */
    suspend fun words(wav: ByteArray): String?

    /** Asks the project for what there is to download; kept for when there is no network. */
    suspend fun look()

    /** Downloads the pack, checks it and puts it in place. Throws when any step fails. */
    suspend fun fetch()

    /** Takes the pack off the phone. */
    suspend fun remove()

    /** Where the pack is in its life. */
    sealed interface Stand {
        /** The list has not been had yet. */
        data object Looking : Stand

        /** There is none to be had: no list (no network, never seen one), or none for this phone. */
        data object None : Stand

        /** Not on the phone; [bytes] is what the download would be. */
        data class Away(val bytes: Long) : Stand

        /** Coming down, [done] of it (0–1). */
        data class Coming(val done: Float) : Stand

        /** On the phone, taking up [bytes]. */
        data class Here(val bytes: Long) : Stand
    }
}
