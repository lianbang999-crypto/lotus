package org.foyue.lotus.feature.journal

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.flowOf
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.CounterSettings
import androidx.compose.runtime.Immutable
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.core.schedule
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordDone
import org.foyue.lotus.data.RecordSkip
import org.foyue.lotus.core.lastDay
import org.foyue.lotus.data.RecordTag
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.RecitationSession
import org.foyue.lotus.data.ReflectionData
import org.foyue.lotus.data.Sticker
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.data.Virtue
import org.foyue.lotus.data.VirtueState
import org.foyue.lotus.reminder.Reminders
import java.time.LocalDate
import java.util.UUID

/** One day on which a to-do or event falls. */
data class Occurrence(val item: Record, val day: LocalDate, val done: Boolean)

/**
 * What a calendar cell shows for one day. Made again whole after every write, so it is compared by what it holds
 * ([Immutable]): a cell whose day did not change is left as it was rather than drawn again with the rest of the month.
 */
@Immutable
data class DaySummary(
    val occurrences: List<Occurrence> = emptyList(),
    val stickers: List<Sticker> = emptyList(),
    val recited: Int = 0,
    val read: Int = 0,
    val notes: Int = 0,
    val diaries: Int = 0,
    val reflected: Boolean = false,
)

data class ReadEntry(val articleId: String, val title: String, val bookTitle: String)

/** Everything recorded on one day, for the day page. */
data class DayDetail(
    val occurrences: List<Occurrence>,
    val sessions: List<RecitationSession>,
    val reflection: Record?,
    val deeds: List<Record>,
    val diaries: List<Record>,
    val notes: List<Record>,
    val read: List<ReadEntry>,
    val chats: List<ChatThread>,
    val stickers: List<Sticker> = emptyList(),
) {
    val reflected: Boolean get() = reflection != null || deeds.isNotEmpty()
}

enum class DeleteScope {
    /** Every occurrence, and the to-do's completion history with it. */
    All,

    /** This occurrence and those after it; earlier ones (and what was done) stay. */
    FromDay,

    /** This occurrence alone; the rule goes on. */
    Only,
}

/**
 * The journal's view over the user's records, by date, and the only place that
 * writes them. Screens and the assistant's tools both go through here, so tags,
 * reminders and the one-reflection-per-day rule are kept the same way for both.
 */
class Agenda(
    private val db: LotusDatabase,
    private val corpus: CorpusStore,
    private val reminders: Reminders,
    private val time: TimeSource,
    private val appScope: CoroutineScope,
    /** For each 功課's unit: the month shows a count of 聲 only, since 遍 and 拜 do not add to it. */
    private val counter: Flow<CounterSettings> = flowOf(CounterSettings()),
) {
    private val dao = db.records()

    /** Serialises read-modify-write updates (a reflection's marks) so quick taps cannot undo each other. */
    private val writes = Mutex()

    fun occurrences(from: LocalDate, to: LocalDate): Flow<List<Occurrence>> {
        val f = from.toString()
        val t = to.toString()
        return combine(dao.scheduled(f, t), dao.doneInRange(f, t), dao.skipsInRange(f, t)) { items, done, skips ->
            val doneKeys = done.mapTo(HashSet()) { it.recordId to it.day }
            val skipped = skips.mapTo(HashSet()) { it.recordId to it.day }
            items.flatMap { item ->
                daysOf(item, from, to).filter { (item.id to it.toString()) !in skipped }
                    .map { d -> Occurrence(item, d, (item.id to d.toString()) in doneKeys) }
            }.sortedWith(compareBy<Occurrence>({ it.day }, { it.item.time ?: -1 }, { it.item.createdAt }))
        }
    }

    /** Every day [item] is on between [from] and [to]: each day of its stretch, or as its rule says. */
    private fun daysOf(item: Record, from: LocalDate, to: LocalDate): List<LocalDate> {
        val last = item.lastDay ?: return item.schedule.occurrences(from, to)
        val first = maxOf(from, LocalDate.parse(item.date))
        val end = minOf(to, last)
        // Not LocalDate.datesUntil: Android only has it from API 34, and this runs on API 26 up.
        return if (first > end) emptyList() else generateSequence(first) { it.plusDays(1) }.takeWhile { it <= end }.toList()
    }

    /**
     * To-dos not yet done: what is still to come, soonest first, then those with no day, the latest written
     * first, then what has passed, latest first.
     *
     * A repeating one is here as its next day still to do, from today on, and only that one: it has no single
     * day to be left undone, and every day it ever missed would fill the page with the same line. Once that
     * day is ticked (or skipped) the one after it stands here, and when the repeat has run out it is gone.
     */
    fun undoneTodos(): Flow<List<Occurrence>> {
        val from = time.now().toLocalDate()
        val to = from.plusDays(NEXT_WITHIN_DAYS)
        return combine(
            dao.undoneTodos(),
            dao.repeatingTodos(),
            dao.doneInRange(from.toString(), to.toString()),
            dao.skipsInRange(from.toString(), to.toString()),
        ) { once, repeating, done, skips ->
            val today = time.now().toLocalDate()
            val doneKeys = done.mapTo(HashSet()) { it.recordId to it.day }
            val skipped = skips.mapTo(HashSet()) { it.recordId to it.day }
            val next = repeating.mapNotNull { item ->
                daysOf(item, maxOf(today, from), to).firstOrNull { d ->
                    (item.id to d.toString()) !in doneKeys && (item.id to d.toString()) !in skipped
                }?.let { Occurrence(item, it, false) }
            }
            val (undated, dated) = once.map { Occurrence(it, LocalDate.parse(it.date), false) }.partition { it.item.undated }
            val (coming, past) = dated.partition { it.day >= today }
            (coming + next).sortedWith(compareBy({ it.day }, { it.item.time ?: -1 }, { it.item.createdAt })) +
                undated.sortedByDescending { it.item.createdAt } +
                past.sortedByDescending { it.day }
        }
    }

    /** To-dos done, the latest first, each on its own day (or written day, for one on no day). */
    fun doneTodos(): Flow<List<Occurrence>> = dao.doneTodos().map { list ->
        list.distinctBy { it.id }.map { Occurrence(it, LocalDate.parse(it.date), true) }
    }

    fun summaries(from: LocalDate, to: LocalDate): Flow<Map<LocalDate, DaySummary>> {
        val f = from.toString()
        val t = to.toString()
        val activity = combine(db.recitation().practiceTotalsBetween(f, t), counter, db.reading().readCounts(f, t), dao.dated(f, t)) { counts, units, read, dated ->
            Activity(
                counts.filter { units.unitOf(it.practice) == PracticeUnit.Sheng }.groupBy { LocalDate.parse(it.day) }.mapValues { (_, l) -> l.sumOf { it.total } },
                read.associate { LocalDate.parse(it.day) to it.n },
                dated.groupBy { LocalDate.parse(it.date) },
            )
        }
        return combine(occurrences(from, to), activity, db.stickers().between(f, t)) { occ, a, stickers ->
            val byDay = occ.groupBy { it.day }
            val stuck = stickers.groupBy { LocalDate.parse(it.date) }
            val days = byDay.keys + a.recited.keys + a.read.keys + a.dated.keys + stuck.keys
            days.associateWith { d ->
                val records = a.dated[d].orEmpty()
                DaySummary(
                    occurrences = byDay[d].orEmpty(),
                    stickers = stuck[d].orEmpty(),
                    recited = a.recited[d] ?: 0,
                    read = a.read[d] ?: 0,
                    notes = records.count { it.kind == RecordType.Note },
                    diaries = records.count { it.kind == RecordType.Diary },
                    reflected = records.any { it.kind == RecordType.Reflection || it.kind == RecordType.Merit || it.kind == RecordType.Fault },
                )
            }
        }
    }

    fun day(day: LocalDate): Flow<DayDetail> {
        val d = day.toString()
        val zone = time.now().zone
        val start = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
        val read = db.reading().readOn(d).map { entries ->
            val titles = corpus.titles(entries.map { it.articleId })
            entries.mapNotNull { e -> titles[e.articleId]?.let { ReadEntry(e.articleId, it.first, it.second) } }
        }
        val parts = combine(occurrences(day, day), db.recitation().sessionsOn(d), dao.dated(d, d), read, db.chat().startedBetween(start, end)) {
                occ, sessions, records, r, chats ->
            DayDetail(
                occurrences = occ,
                sessions = sessions,
                reflection = records.firstOrNull { it.kind == RecordType.Reflection },
                deeds = records.filter { it.kind == RecordType.Merit || it.kind == RecordType.Fault },
                diaries = records.filter { it.kind == RecordType.Diary },
                notes = records.filter { it.kind == RecordType.Note },
                read = r,
                chats = chats,
            )
        }
        return combine(parts, db.stickers().between(d, d)) { detail, stickers -> detail.copy(stickers = stickers) }
    }

    /** A fresh record of [type] on [day], private if the type starts private. */
    fun create(type: RecordType, day: LocalDate): Record {
        val now = now()
        return Record(
            id = UUID.randomUUID().toString(),
            type = type.id,
            date = day.toString(),
            aiReadable = !type.privateByDefault,
            createdAt = now,
            updatedAt = now,
        )
    }

    suspend fun get(id: String): Record? = dao.get(id)

    suspend fun tags(id: String): List<String> = dao.tagsOf(id)

    suspend fun tagsFor(ids: List<String>): Map<String, List<String>> =
        if (ids.isEmpty()) emptyMap() else dao.tagsFor(ids).groupBy({ it.recordId }, { it.tag })

    suspend fun popularTags(limit: Int = 12): List<String> = dao.popularTags(limit)

    /**
     * Writes [record] and, when given, replaces its tags, all or nothing: if this throws, nothing
     * was stored and saving again is safe. Then updates its reminder. False means the record is
     * stored but its alarm could not be set; the alarms are all set again at the next boot or
     * app update, and saving the item again tries at once.
     */
    suspend fun save(record: Record, tags: List<String>? = null): Boolean {
        val stamped = record.copy(updatedAt = now())
        db.withTransaction {
            val before = dao.get(stamped.id)
            dao.save(stamped)
            if (before != null && before.repeat == Repeat.None && stamped.repeat == Repeat.None) keepDone(stamped)
            if (tags != null) {
                dao.clearTags(stamped.id)
                dao.addTags(normalizeTags(tags).map { RecordTag(stamped.id, it) })
            }
        }
        return stamped.kind?.scheduled != true || remind(stamped)
    }

    /**
     * A one-off to-do is done or it is not, whatever day it is moved to: its mark goes with it to
     * its day, so that it is not there again, unticked, on the new one.
     */
    private suspend fun keepDone(item: Record) {
        val done = dao.doneOf(item.id)
        if (done.isEmpty() || done.all { it.day == item.date }) return
        dao.clearDone(item.id)
        dao.markDone(RecordDone(item.id, item.date, done.minOf { it.doneAt }))
    }

    private suspend fun remind(item: Record): Boolean = try {
        reminders.update(item)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "Could not set a reminder", e)
        false
    }

    /**
     * A change to a repeating item from [from] on, the day it was changed from: [old] ends the day
     * before [from], and [fresh] carries the change. [fresh] may start later than [from] — the day
     * was moved on — and then the days between hold nothing, as the item was moved off them; were
     * [old] cut at [fresh]'s own day instead, it would still stand on the days it was moved from.
     * Both are written together, and what was marked done from that day on goes with [fresh].
     * Returns the way back, which puts [old] back as it was, with what was done or skipped from
     * that day on, and whether the reminders could be set.
     */
    suspend fun split(old: Record, fresh: Record, tags: List<String>, from: LocalDate): Pair<Boolean, suspend () -> Unit> {
        val cut = old.copy(repeatUntil = from.minusDays(1).toString(), updatedAt = now())
        val started = fresh.copy(updatedAt = now())
        db.withTransaction {
            dao.save(cut)
            dao.save(started)
            dao.clearTags(started.id)
            dao.addTags(normalizeTags(tags).map { RecordTag(started.id, it) })
            // From the day it was changed: a done mark on a day the item has been moved off
            // belongs with the change, not with the part that ends before it.
            dao.moveDone(cut.id, started.id, from.toString())
            dao.moveSkips(cut.id, started.id, from.toString())
        }
        val ended = remind(cut)
        val back: suspend () -> Unit = {
            db.withTransaction {
                // Before the new record goes, or its marks would go with it.
                dao.moveDone(started.id, old.id, from.toString())
                dao.moveSkips(started.id, old.id, from.toString())
                dao.delete(started.id)
                dao.save(old)
            }
            reminders.cancel(started.id)
            remind(old)
        }
        return (remind(started) && ended) to back
    }

    /**
     * Deletes as far as [scope] says, all or nothing, and returns the way back: it puts all of that
     * back, tags, done marks and reminder too. If this throws, nothing changed.
     */
    suspend fun delete(record: Record, scope: DeleteScope = DeleteScope.All, day: LocalDate = LocalDate.parse(record.date)): suspend () -> Unit {
        val start = LocalDate.parse(record.date)
        if (scope == DeleteScope.Only && record.repeat != Repeat.None) {
            dao.skip(RecordSkip(record.id, day.toString()))
            remind(record)
            return {
                dao.unskip(record.id, day.toString())
                remind(record)
            }
        }
        if (scope != DeleteScope.FromDay || record.repeat == Repeat.None || day <= start) {
            val tags = dao.tagsOf(record.id)
            val done = dao.doneOf(record.id)
            val skips = dao.skipDays(record.id)
            dao.delete(record.id)
            reminders.cancel(record.id)
            return {
                db.withTransaction {
                    dao.save(record)
                    dao.addTags(tags.map { RecordTag(record.id, it) })
                    done.forEach { dao.markDone(it) }
                    skips.forEach { dao.skip(RecordSkip(record.id, it)) }
                }
                remind(record)
            }
        }
        val cut = record.copy(repeatUntil = day.minusDays(1).toString(), updatedAt = now())
        dao.save(cut)
        remind(cut)
        return {
            dao.save(record)
            remind(record)
        }
    }

    /** Whether a to-do was ever ticked, on any day: what stopping a 定課 may keep. */
    suspend fun everDone(id: String): Boolean = dao.doneOf(id).isNotEmpty()

    /** Marks one occurrence of a to-do done or not done. Runs to completion even if the screen goes away. */
    fun setDone(occurrence: Occurrence, done: Boolean) {
        appScope.launch { setDoneNow(occurrence.item, occurrence.day, done) }
    }

    suspend fun setDoneNow(item: Record, day: LocalDate, done: Boolean) {
        if (done) dao.markDone(RecordDone(item.id, day.toString(), now()))
        else if (item.repeat == Repeat.None) dao.clearDone(item.id) // also a mark left on a day it was moved from
        else dao.unmarkDone(item.id, day.toString())
        // A done to-do needs no reminder.
        reminders.update(item)
    }

    // Reflection (功過格): at most one record per day, holding the marks and the day's words.

    fun reflection(day: LocalDate): Flow<Record?> = dao.ofTypeOn(RecordType.Reflection.id, day.toString()).map { it.firstOrNull() }

    suspend fun reflectionNow(day: LocalDate): Record? = dao.ofTypeOnNow(RecordType.Reflection.id, day.toString()).firstOrNull()

    /** Sets or (with null) clears one deed's mark for [day]. */
    suspend fun setMark(day: LocalDate, virtue: Virtue, state: VirtueState?) = writes.withLock {
        val existing = reflectionNow(day)
        val marks = marksOf(existing)
        writeReflection(day, existing, if (state == null) marks - virtue else marks + (virtue to state), existing?.body.orEmpty())
    }

    suspend fun setReflectionText(day: LocalDate, text: String) = writes.withLock {
        val existing = reflectionNow(day)
        writeReflection(day, existing, marksOf(existing), text)
    }

    suspend fun setAiReadable(record: Record, readable: Boolean) = writes.withLock {
        dao.get(record.id)?.let { dao.save(it.copy(aiReadable = readable, updatedAt = now())) }
    }

    private suspend fun writeReflection(day: LocalDate, existing: Record?, marks: Map<Virtue, VirtueState>, text: String) {
        if (marks.isEmpty() && text.isBlank()) {
            // Nothing left to keep: an empty reflection is no record at all.
            existing?.let { dao.delete(it.id) }
            return
        }
        val data = json.encodeToString(ReflectionData.serializer(), ReflectionData(marks))
        val base = existing ?: create(RecordType.Reflection, day)
        dao.save(base.copy(data = data, body = text, updatedAt = now()))
    }

    /** Every bean there is, oldest first, for the 功過格's jars. */
    fun allDeeds(): Flow<List<Record>> = dao.beans()

    fun deeds(day: LocalDate): Flow<List<Record>> = dao.beansOn(day.toString())

    /** Whether there is anything of the 功過格 to delete. */
    fun anyLedger(): Flow<Boolean> = dao.anyLedger().distinctUntilChanged()

    /** Every bean and every old reflection, gone for good; the vow, a setting, is the user's to clear. */
    suspend fun deleteLedger() = dao.deleteLedger()

    /**
     * A bean's changes one at a time, each read from what the one before it wrote, so that a line written and a
     * colour or a day changed at once never write over each other.
     */
    private val beanEdits = Mutex()

    /** A bean turned over to the other colour, mistaken or thought better of; its line and its hour stay. */
    suspend fun turnBean(id: String) = beanEdits.withLock {
        val bean = dao.get(id) ?: return@withLock
        val other = when (bean.kind) {
            RecordType.Merit -> RecordType.Fault
            RecordType.Fault -> RecordType.Merit
            else -> return@withLock
        }
        save(bean.copy(type = other.id))
    }

    /** A bean's one line, at most 200 characters; an empty one takes the line away. */
    suspend fun setBeanWords(id: String, words: String) = beanEdits.withLock {
        val bean = dao.get(id) ?: return@withLock
        val line = words.trim().take(200)
        if (bean.title != line) save(bean.copy(title = line))
    }

    /**
     * A bean put down on the wrong day goes to [to], with the line being written, if any, in the same write. Its
     * colour and hour stay, unless it is brought to [today]: it is then put down [now], so that it lies in today's
     * bowl. Returns the way back, or null if it was already there or is gone.
     */
    suspend fun moveBean(id: String, to: LocalDate, words: String?, today: LocalDate, now: Long): (suspend () -> Unit)? = beanEdits.withLock {
        val was = dao.get(id) ?: return@withLock null
        val line = words?.trim()?.take(200) ?: was.title
        if (was.date == to.toString()) {
            if (line != was.title) save(was.copy(title = line))
            return@withLock null
        }
        save(was.copy(date = to.toString(), title = line, createdAt = if (to == today) now else was.createdAt))
        val back: suspend () -> Unit = { beanEdits.withLock { save(was.copy(title = line)) } }
        back
    }

    /** A day's beans together, all or nothing, and the way back. */
    suspend fun deleteBeans(beans: List<Record>): suspend () -> Unit {
        db.withTransaction { beans.forEach { dao.delete(it.id) } }
        return { db.withTransaction { beans.forEach { dao.save(it) } } }
    }

    suspend fun addDeed(day: LocalDate, type: RecordType, text: String) {
        require(type == RecordType.Merit || type == RecordType.Fault)
        save(create(type, day).copy(title = text.trim()))
    }

    /** Records whose title, body or tags contain any of [terms] (the query in each script), newest first. */
    suspend fun search(terms: List<String>, limit: Int = 100, type: RecordType? = null, category: String? = null): List<Record> {
        val patterns = terms.filter { it.isNotBlank() }.distinct().take(3).map { t ->
            "%" + t.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"
        }
        if (patterns.isEmpty()) return emptyList()
        val (a, b, c) = (patterns + patterns.last() + patterns.last()).take(3)
        return dao.search(a, b, c, limit, type?.id, category)
    }

    // Stickers: marks on a day, kept where the user put them.

    fun recentStickers(limit: Int = 10): Flow<List<String>> = db.stickers().recentKeys(limit)

    suspend fun addSticker(day: LocalDate, key: String, x: Float, y: Float): Sticker {
        val s = Sticker(UUID.randomUUID().toString(), day.toString(), key, x.coerceIn(0f, 1f), y.coerceIn(0f, 1f), now())
        db.stickers().save(s)
        return s
    }

    /** Moves a sticker to another day or spot; it keeps its picture and when it was first put down. */
    suspend fun moveSticker(id: String, day: LocalDate, x: Float, y: Float) {
        db.stickers().get(id)?.let { db.stickers().save(it.copy(date = day.toString(), x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f))) }
    }

    suspend fun removeSticker(id: String) = db.stickers().delete(id)

    /** Puts back a sticker that was just removed (撤銷). */
    suspend fun restoreSticker(sticker: Sticker) = db.stickers().save(sticker)

    // Categories: what a record is filed under, shown by its colour.

    fun categories(): Flow<List<Category>> = db.categories().all()

    suspend fun categoriesNow(): List<Category> = db.categories().allNow()

    /** A new category placed after the existing ones. */
    suspend fun addCategory(name: String, color: String): Category {
        val order = (categoriesNow().maxOfOrNull { it.sortOrder } ?: -1) + 1
        val c = Category(UUID.randomUUID().toString(), name.trim().take(12), color, order, now())
        db.categories().save(c)
        return c
    }

    suspend fun saveCategory(category: Category) = db.categories().save(category.copy(name = category.name.trim().take(12)))

    /** Removes the category; its records stay, uncategorized. */
    suspend fun deleteCategory(id: String) = db.categories().delete(id)

    // Reading notes.

    fun notesFor(articleId: String): Flow<List<Record>> = dao.notesFor(articleId)

    fun allNotes(): Flow<List<Record>> = dao.ofType(RecordType.Note.id)

    fun diaries(day: LocalDate): Flow<List<Record>> = dao.ofTypeOn(RecordType.Diary.id, day.toString())

    private fun now() = time.now().toInstant().toEpochMilli()

    private class Activity(
        val recited: Map<LocalDate, Int>,
        val read: Map<LocalDate, Int>,
        val dated: Map<LocalDate, List<Record>>,
    )

    companion object {
        private const val TAG = "Agenda"

        /** How far ahead 待辦 looks for a repeating to-do's next day: far enough for a yearly one. */
        private const val NEXT_WITHIN_DAYS = 400L
        private val json = Json { ignoreUnknownKeys = true }

        fun marksOf(reflection: Record?): Map<Virtue, VirtueState> =
            reflection?.data?.let { runCatching { json.decodeFromString(ReflectionData.serializer(), it).marks }.getOrNull() }
                .orEmpty()

        /** Trimmed, without a leading #, no blanks or duplicates, at most 24 characters each. */
        fun normalizeTags(tags: List<String>): List<String> =
            tags.map { it.trim().removePrefix("#").removePrefix("＃").trim().take(24) }.filter { it.isNotEmpty() }.distinct()
    }
}
