package org.foyue.lotus.feature.nianfo

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.RecitationDao
import org.foyue.lotus.data.RecitationSession
import java.time.Instant
import java.util.UUID

/**
 * The single writer for recitation counts.
 *
 * Taps are queued and applied strictly in order by one worker, so a burst of fast
 * taps followed by an undo can never be reordered. Every tap is written before the
 * next is applied; nothing is held only in memory. Lives in the app scope so a
 * tap made just before leaving the screen is still saved.
 */
class RecitationCounter(
    private val dao: RecitationDao,
    scope: CoroutineScope,
    private val time: TimeSource,
) {
    private sealed interface Op {
        val at: Long

        data class Add(val phrase: String, val amount: Int, override val at: Long) : Op
        data class Undo(override val at: Long) : Op
        data class Close(override val at: Long) : Op
    }

    private val ops = Channel<Op>(Channel.UNLIMITED)

    /** The open session. Touched only by the worker coroutine. */
    private var open: RecitationSession? = null

    private val _failed = MutableStateFlow(false)

    /** True after a write failed, until the next write succeeds. */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    init {
        scope.launch {
            for (op in ops) {
                try {
                    apply(op)
                    _failed.value = false
                } catch (e: Exception) {
                    Log.e(TAG, "Recitation write failed", e)
                    open = null
                    _failed.value = true
                }
            }
        }
    }

    fun recite(phrase: String, amount: Int = 1) {
        require(amount > 0)
        ops.trySend(Op.Add(phrase, amount, millis()))
    }

    fun undo() {
        ops.trySend(Op.Undo(millis()))
    }

    /** Ends the current sitting; the next tap starts a new session. */
    fun close() {
        ops.trySend(Op.Close(millis()))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val today: Flow<Int> = time.dates().flatMapLatest { dao.dayTotal(it.toString()) }

    val lifetime: Flow<Long> = dao.lifetimeTotal()

    private fun millis() = time.now().toInstant().toEpochMilli()

    private suspend fun apply(op: Op) {
        val day = Instant.ofEpochMilli(op.at).atZone(time.now().zone).toLocalDate().toString()
        when (op) {
            is Op.Add -> {
                val current = open
                if (current != null && current.day == day && current.phrase == op.phrase &&
                    op.at - current.updatedAt < IDLE_MS
                ) {
                    check(dao.add(current.id, op.amount, op.at) == 1) { "Session ${current.id} vanished" }
                    open = current.copy(count = current.count + op.amount, updatedAt = op.at)
                } else {
                    val session = RecitationSession(
                        id = UUID.randomUUID().toString(),
                        day = day,
                        phrase = op.phrase,
                        count = op.amount,
                        startedAt = op.at,
                        updatedAt = op.at,
                    )
                    dao.insert(session)
                    open = session
                }
            }

            is Op.Undo -> {
                val current = open
                val target = if (current != null && current.day == day && current.count > 0) current
                else dao.latestNonEmpty(day)
                if (target != null && dao.add(target.id, -1, op.at) == 1 && current?.id == target.id) {
                    open = current.copy(count = current.count - 1, updatedAt = op.at)
                }
            }

            is Op.Close -> open = null
        }
    }

    private companion object {
        const val TAG = "RecitationCounter"

        /** A pause longer than this starts a new sitting. */
        const val IDLE_MS = 10 * 60 * 1000L
    }
}
