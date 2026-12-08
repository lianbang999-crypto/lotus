package org.foyue.lotus.feature.nianfo

import android.util.Log
import kotlinx.coroutines.CompletableDeferred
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
 * A day's count can be set right for [EDIT_DAYS] days ([correct]): beads counted
 * elsewhere are put in, a number tapped wrong is taken down, and the record is the
 * user's word for that day. Undo takes back the given 功課's last entry whole: one tap,
 * a whole correction; another 功課's counts are never touched by it. The entries live
 * only while the app runs; after a restart undo falls back to one tap off that 功課's
 * latest sitting today, as much as a tap counts now, and [correct] is the way to fix more.
 */
/** One sitting as it ended: its 功課, what it counted, and from its first count to its last. */
data class Sitting(val practice: String, val count: Int, val startedAt: Long, val lastAt: Long) {
    /** Whole minutes from the first count to the last. */
    val minutes: Int get() = ((lastAt - startedAt) / 60_000L).toInt()
}

class RecitationCounter(
    private val dao: RecitationDao,
    scope: CoroutineScope,
    private val time: TimeSource,
) {
    private sealed interface Op {
        val at: Long

        /** [day] is set for a 補記 put on an earlier day; null counts on the day it is made. */
        data class Add(
            val practice: String,
            val amount: Int,
            override val at: Long,
            val day: LocalDate? = null,
            /** Completed with true once written, false if the write failed, for a caller that waits. */
            val written: CompletableDeferred<Boolean>? = null,
        ) : Op
        /** Sets [practice]'s count on [day] to [total]. */
        data class Set(val practice: String, val day: LocalDate, val total: Int, override val at: Long) : Op
        data class Undo(val practice: String, val fallback: Int, override val at: Long) : Op
        data class Close(override val at: Long, val ended: CompletableDeferred<Sitting?>? = null) : Op
    }

    private val ops = Channel<Op>(Channel.UNLIMITED)

    /** The open session. Touched only by the worker coroutine. */
    private var open: RecitationSession? = null

    /** What was changed, newest last, as (sitting, amount), in which 功課, and the day it was made on. Touched only by the worker coroutine. */
    private class Entry(val practice: String, val changes: List<Pair<String, Int>>, val madeOn: String) {
        constructor(practice: String, session: String, amount: Int, madeOn: String) : this(practice, listOf(session to amount), madeOn)
    }
    private val entries = ArrayDeque<Entry>()
    private val _undoable = MutableStateFlow<Set<String>>(emptySet())

    /** The 功課 that have an entry made today to take back, even one put on an earlier day. */
    val undoable: StateFlow<Set<String>> = _undoable.asStateFlow()

    private val _failed = MutableStateFlow(false)

    /**
     * True after a write failed, until [failureSeen]. A later write that succeeds does not clear
     * it: the count is still short by what failed, and in a run of taps the notice would be gone
     * before anyone could read it.
     */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    /** The user has read the notice, or has set the number right. */
    fun failureSeen() {
        _failed.value = false
    }

    init {
        scope.launch {
            for (op in ops) {
                try {
                    apply(op)
                } catch (e: Exception) {
                    Log.e(TAG, "Recitation write failed", e)
                    (op as? Op.Close)?.ended?.complete(null)
                    (op as? Op.Add)?.written?.complete(false)
                    open = null
                    _failed.value = true
                }
            }
        }
    }

    /** Counts [amount] of [practice]; [day], when given, puts them on that earlier day (a 補記). */
    fun recite(practice: String, amount: Int = 1, day: LocalDate? = null) {
        require(amount > 0)
        require(day == null || !day.isAfter(time.now().toLocalDate())) { "A count cannot be put on a day still to come" }
        ops.trySend(Op.Add(practice, amount, millis(), day))
    }

    /**
     * Counts as [recite] does and waits for the write, answering whether it was kept. For the places
     * that say a thing is done the moment it is asked for (讀誦's 記一遍, and 蓮寶's count card): neither
     * may say so before the number is there, and both must let the user ask again if it is not.
     */
    suspend fun reciteAndWait(practice: String, amount: Int = 1, day: LocalDate? = null): Boolean {
        require(amount > 0)
        require(day == null || !day.isAfter(time.now().toLocalDate())) { "A count cannot be put on a day still to come" }
        val written = CompletableDeferred<Boolean>()
        // Nothing may wait for ever: a queue that would not take the op has not written it either.
        if (ops.trySend(Op.Add(practice, amount, millis(), day, written)).isFailure) return false
        return written.await()
    }

    /**
     * Sets the count of [practice] on [day], today or one of the [EDIT_DAYS] - 1 days before it, to
     * [total]: more than recorded becomes a sitting of its own; fewer comes off the latest sittings.
     */
    fun correct(practice: String, day: LocalDate, total: Int) {
        require(total >= 0)
        require(day in editableDays()) { "Only the last $EDIT_DAYS days can be set right" }
        ops.trySend(Op.Set(practice, day, total, millis()))
    }

    /** The days whose counts may still be set right, today first. */
    fun editableDays(): List<LocalDate> = time.now().toLocalDate().let { today -> (0 until EDIT_DAYS).map { today.minusDays(it.toLong()) } }

    /** Takes back the last thing done to [practice]; other 功課 stay as they are. With nothing remembered, [fallback] comes off. */
    fun undo(practice: String, fallback: Int = 1) {
        require(fallback > 0)
        ops.trySend(Op.Undo(practice, fallback, millis()))
    }

    /** Ends the current sitting; the next tap starts a new session. */
    fun close() {
        ops.trySend(Op.Close(millis()))
    }

    /** Ends the current sitting, as [close] does, and says what it held once every tap before it is written. */
    suspend fun end(): Sitting? {
        val ended = CompletableDeferred<Sitting?>()
        ops.trySend(Op.Close(millis(), ended))
        return ended.await()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val today: Flow<Int> = time.dates().flatMapLatest { dao.dayTotal(it.toString()) }

    val lifetime: Flow<Long> = dao.lifetimeTotal()

    /** Today's count of each 功課, following the date across midnight. Counts of different units are never summed. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val todayByPractice: Flow<Map<String, Int>> =
        time.dates().flatMapLatest { dao.dayByPractice(it.toString()) }.map { l -> l.associate { it.practice to it.total.toInt() } }

    /** Every 功課's count over all time. */
    val lifetimeByPractice: Flow<Map<String, Long>> = dao.lifetimeByPractice().map { l -> l.associate { it.practice to it.total } }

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
                        practice = op.practice,
                        count = op.amount,
                        startedAt = op.at,
                        updatedAt = op.at,
                    )
                    dao.insert(session)
                    remember(Entry(op.practice, session.id, op.amount, day))
                } else if (current != null && current.day == day && current.practice == op.practice &&
                    op.at - current.updatedAt < IDLE_MS
                ) {
                    check(dao.add(current.id, op.amount, op.at) == 1) { "Session ${current.id} vanished" }
                    open = current.copy(count = current.count + op.amount, updatedAt = op.at)
                    remember(Entry(op.practice, current.id, op.amount, day))
                } else {
                    val session = RecitationSession(
                        id = UUID.randomUUID().toString(),
                        day = day,
                        practice = op.practice,
                        count = op.amount,
                        startedAt = op.at,
                        updatedAt = op.at,
                    )
                    dao.insert(session)
                    open = session
                    remember(Entry(op.practice, session.id, op.amount, day))
                }
                op.written?.complete(true)
            }

            is Op.Set -> {
                val changes = dao.setDayTotal(op.day.toString(), op.practice, op.total, op.at, UUID.randomUUID().toString())
                // The open sitting may have been taken down; the next tap starts afresh.
                if (changes.any { it.first == open?.id }) open = null
                if (changes.isNotEmpty()) remember(Entry(op.practice, changes, day))
            }

            is Op.Undo -> {
                // Only what was done today is taken back whole; yesterday's taps stay where they are.
                entries.removeAll { it.madeOn != day }
                publishUndoable()
                val current = open
                val at = entries.indexOfLast { it.practice == op.practice }
                if (at >= 0) {
                    val last = entries[at]
                    if (last.changes.size == 1) {
                        val (session, amount) = last.changes.single()
                        if (dao.add(session, -amount, op.at) == 1 && current?.id == session) {
                            open = current.copy(count = current.count - amount, updatedAt = op.at)
                        }
                    } else {
                        dao.shift(last.changes.map { (id, amount) -> id to -amount }, op.at)
                        if (last.changes.any { it.first == current?.id }) open = null
                    }
                    // Off the list only once written: a write that failed can be tried again.
                    entries.removeAt(at)
                    publishUndoable()
                    return
                }
                val target = if (current != null && current.day == day && current.practice == op.practice && current.count > 0) current
                else dao.latestNonEmpty(day, op.practice)
                val off = minOf(op.fallback, target?.count ?: 0)
                if (target != null && dao.add(target.id, -off, op.at) == 1 && current?.id == target.id) {
                    open = current.copy(count = current.count - off, updatedAt = op.at)
                }
            }

            is Op.Close -> {
                op.ended?.complete(open?.takeIf { it.count > 0 }?.let { Sitting(it.practice, it.count, it.startedAt, it.updatedAt) })
                open = null
            }
        }
    }

    private fun remember(entry: Entry) {
        entries.addLast(entry)
        if (entries.size > MAX_ENTRIES) entries.removeFirst()
        publishUndoable()
    }

    private fun publishUndoable() {
        _undoable.value = entries.mapTo(HashSet()) { it.practice }
    }

    companion object {
        private const val TAG = "RecitationCounter"

        /** A pause longer than this starts a new sitting. */
        private const val IDLE_MS = 10 * 60 * 1000L

        /** Enough to undo a long run of taps one by one; older entries fall back to one count at a time. */
        private const val MAX_ENTRIES = 2_000

        /** How many days, today among them, a count can still be set right. */
        const val EDIT_DAYS = 7
    }
}
