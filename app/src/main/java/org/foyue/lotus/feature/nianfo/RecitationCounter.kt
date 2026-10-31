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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.RecitationDao
import org.foyue.lotus.data.RecitationSession
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * The single writer for recitation counts.
 *
 * Taps are queued and applied strictly in order by one worker, so a burst of fast
 * taps followed by an undo can never be reordered. Every tap is written before the
 * next is applied; nothing is held only in memory. Lives in the app scope so a
 * tap made just before leaving the screen is still saved.
 *
 * Undo takes back the last entry whole: one tap, or a whole 補記, so a batch typed
 * wrong is one press away from gone. The entries live only while the app runs;
 * after a restart undo falls back to one count off today's latest sitting.
 */
class RecitationCounter(
    private val dao: RecitationDao,
    scope: CoroutineScope,
    private val time: TimeSource,
) {
    private sealed interface Op {
        val at: Long

        /** [day] is set for a 補記 put on an earlier day; null counts on the day it is made. */
        data class Add(val phrase: String, val amount: Int, override val at: Long, val day: LocalDate? = null) : Op
        data class Undo(override val at: Long) : Op
        data class Close(override val at: Long) : Op
    }

    private val ops = Channel<Op>(Channel.UNLIMITED)

    /** The open session. Touched only by the worker coroutine. */
    private var open: RecitationSession? = null

    /** What was added, newest last, and the day each was made on. Touched only by the worker coroutine. */
    private class Entry(val session: String, val amount: Int, val madeOn: String)
    private val entries = ArrayDeque<Entry>()
    private val _undoable = MutableStateFlow(false)

    /** True while there is an entry made today to take back, even one put on an earlier day. */
    val undoable: StateFlow<Boolean> = _undoable.asStateFlow()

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

    /** Counts [amount] of [phrase]; [day], when given, puts them on that earlier day (a 補記). */
    fun recite(phrase: String, amount: Int = 1, day: LocalDate? = null) {
        require(amount > 0)
        require(day == null || !day.isAfter(time.now().toLocalDate())) { "A count cannot be put on a day still to come" }
        ops.trySend(Op.Add(phrase, amount, millis(), day))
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

    /** Today's count of each 功課, following the date across midnight. Counts of different units are never summed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val todayByPhrase: Flow<Map<String, Int>> =
        time.dates().flatMapLatest { dao.dayByPhrase(it.toString()) }.map { l -> l.associate { it.phrase to it.total.toInt() } }

    /** Every 功課's count over all time. */
    val lifetimeByPhrase: Flow<Map<String, Long>> = dao.lifetimeByPhrase().map { l -> l.associate { it.phrase to it.total } }

    private fun millis() = time.now().toInstant().toEpochMilli()

    private suspend fun apply(op: Op) {
        val day = Instant.ofEpochMilli(op.at).atZone(time.now().zone).toLocalDate().toString()
        when (op) {
            is Op.Add -> {
                val current = open
                val onDay = op.day?.toString()
                if (onDay != null && onDay != day) {
                    // A count put on an earlier day is its own sitting there; today's open one carries on.
                    val session = RecitationSession(
                        id = UUID.randomUUID().toString(),
                        day = onDay,
                        phrase = op.phrase,
                        count = op.amount,
                        startedAt = op.at,
                        updatedAt = op.at,
                    )
                    dao.insert(session)
                    remember(Entry(session.id, op.amount, day))
                } else if (current != null && current.day == day && current.phrase == op.phrase &&
                    op.at - current.updatedAt < IDLE_MS
                ) {
                    check(dao.add(current.id, op.amount, op.at) == 1) { "Session ${current.id} vanished" }
                    open = current.copy(count = current.count + op.amount, updatedAt = op.at)
                    remember(Entry(current.id, op.amount, day))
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
                    remember(Entry(session.id, op.amount, day))
                }
            }

            is Op.Undo -> {
                // Only what was done today is taken back whole; yesterday's taps stay where they are.
                if (entries.lastOrNull()?.madeOn != day) entries.clear()
                val last = entries.removeLastOrNull()
                _undoable.value = entries.isNotEmpty()
                val current = open
                if (last != null) {
                    if (dao.add(last.session, -last.amount, op.at) == 1 && current?.id == last.session) {
                        open = current.copy(count = current.count - last.amount, updatedAt = op.at)
                    }
                    return
                }
                val target = if (current != null && current.day == day && current.count > 0) current
                else dao.latestNonEmpty(day)
                if (target != null && dao.add(target.id, -1, op.at) == 1 && current?.id == target.id) {
                    open = current.copy(count = current.count - 1, updatedAt = op.at)
                }
            }

            is Op.Close -> open = null
        }
    }

    private fun remember(entry: Entry) {
        entries.addLast(entry)
        if (entries.size > MAX_ENTRIES) entries.removeFirst()
        _undoable.value = true
    }

    private companion object {
        const val TAG = "RecitationCounter"

        /** A pause longer than this starts a new sitting. */
        const val IDLE_MS = 10 * 60 * 1000L

        /** Enough to undo a long run of taps one by one; older entries fall back to one count at a time. */
        const val MAX_ENTRIES = 2_000
    }
}
