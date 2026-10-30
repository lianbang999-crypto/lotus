package org.foyue.lotus.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * App 鎖. When the user has turned it on, 蓮寶 opens locked, and locks again once it has been
 * away from the screen for [RELOCK_AFTER_MS]; the phone's own fingerprint, face or screen lock
 * opens it. The journal is the user's private business; nothing here sees or stores a credential.
 */
class AppLock(
    private val enabledFlow: Flow<Boolean>,
    private val setEnabled: suspend (Boolean) -> Unit,
    private val scope: CoroutineScope,
    private val clock: () -> Long,
) {
    enum class State { Unknown, Locked, Open }

    private val _state = MutableStateFlow(State.Unknown)
    val state: StateFlow<State> = _state.asStateFlow()

    @Volatile private var enabled = false
    private var hiddenAt: Long? = null

    init {
        scope.launch {
            enabled = enabledFlow.first()
            _state.compareAndSet(State.Unknown, if (enabled) State.Locked else State.Open)
            enabledFlow.collect { enabled = it }
        }
    }

    /** Turning it on does not lock what is open now; turning it off opens it. */
    fun set(on: Boolean) {
        enabled = on
        if (!on) _state.value = State.Open
        scope.launch { setEnabled(on) }
    }

    /** Every activity of the app went off screen. */
    fun onHidden() {
        hiddenAt = clock()
    }

    /** The app came back on screen. */
    fun onShown() {
        if (relocks(enabled, hiddenAt, clock())) _state.value = State.Locked
        hiddenAt = null
    }

    /** The phone said it is the owner. */
    fun unlock() {
        _state.value = State.Open
    }

    companion object {
        /** A glance at another app does not lock it; a minute away does. */
        const val RELOCK_AFTER_MS = 60_000L

        fun relocks(enabled: Boolean, hiddenAt: Long?, now: Long): Boolean =
            enabled && hiddenAt != null && now - hiddenAt >= RELOCK_AFTER_MS
    }
}
