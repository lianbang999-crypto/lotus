package org.foyue.lotus.core

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Whether a recording may leave the phone. The first time the phone cannot listen itself, the
 * screen shows who would receive it and the microphone waits on the answer. A yes is kept (設定
 * can take it back); a no is not, and simply ends that take: the box is still there to type in.
 */
class RecordingConsent(
    private val agreed: Flow<Boolean>,
    private val keep: suspend () -> Unit,
) {
    private val waiting = MutableStateFlow<CompletableDeferred<Boolean>?>(null)

    /** Whether the question is on the screen. */
    val asking: StateFlow<CompletableDeferred<Boolean>?> = waiting

    suspend fun allowed(): Boolean {
        if (agreed.first()) return true
        val answer = CompletableDeferred<Boolean>()
        waiting.value = answer
        try {
            val yes = answer.await()
            if (yes) keep()
            return yes
        } finally {
            // Also when the take was given up while asking: the question goes with it.
            waiting.compareAndSet(answer, null)
        }
    }

    fun answer(yes: Boolean) {
        waiting.value?.complete(yes)
    }
}
