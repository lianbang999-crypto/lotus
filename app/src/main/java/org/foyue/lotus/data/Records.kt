package org.foyue.lotus.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

/**
 * The built-in kinds of record. The column holds the [id] string, so kinds the
 * user defines later can live in the same table.
 */
enum class RecordType(val id: String) {
    Todo("todo"),
    Event("event"),
    Diary("diary"),
    Note("note"),

    /** One per day: the ten-deed marks (in `data`) and the day's reflection (in `body`). */
    Reflection("reflection"),
    Merit("merit"),
    Fault("fault");

    /** To-dos and events sit on the calendar by time and may repeat. */
    val scheduled: Boolean get() = this == Todo || this == Event

    companion object {
        fun of(id: String): RecordType? = entries.firstOrNull { it.id == id }
    }
}

/**
 * How an item repeats. The lunar ones keep its day of the lunar month (初一、十五) or of the
 * lunar year (九月十九); [LunarTwiceMonthly] is 初一十五 itself, the two days of every lunar
 * month that a practitioner keeps together, which would otherwise take two records. Stored by
 * name, so adding one changes no table.
 */
enum class Repeat { None, Daily, Weekly, Monthly, Yearly, LunarMonthly, LunarTwiceMonthly, LunarYearly }

/**
 * Everything the user writes down: to-dos, events, diary entries, reading notes,
 * reflections. One shape, so one calendar, one search and one set of assistant
 * tools cover them all:
 *
 *     record = type + date/time + content + tags + links
 *
 * Recitation counts are not records; they stay in [RecitationSession], written
 * only by the counter.
 */
@Entity(
    tableName = "record",
    indices = [Index("date"), Index("type", "date"), Index("refArticle"), Index("category")],
)
data class Record(
    @PrimaryKey val id: String,
    /** A [RecordType.id], or a user-defined type's id. */
    val type: String,
    val title: String = "",
    val body: String = "",
    /** Local date (ISO-8601); for a repeating record, its first occurrence. */
    val date: String,
    /** Minutes after local midnight; null when it has no fixed time. */
    val time: Int? = null,
    val repeat: Repeat = Repeat.None,
    /** Last date (inclusive) a repeating record occurs on; null when it repeats without end. */
    val repeatUntil: String? = null,
    /** Minutes before the occurrence to remind; null for no reminder. Needs [time]. */
    val remindBefore: Int? = null,
    /** Type-specific fields as JSON, e.g. a reflection's marks ([ReflectionData]). */
    val data: String? = null,
    /** The passage this record is about (reading notes). */
    val refArticle: String? = null,
    val refParagraph: Int? = null,
    /** The passage and its article title as they read when the record was made, in their source script. */
    val refQuote: String? = null,
    val refTitle: String? = null,
    /** The article's content hash then; differs from the corpus if the text was revised since. */
    val refHash: String? = null,
    /** Whether the assistant may read this record. */
    val aiReadable: Boolean = true,
    /** A [Category.id]; null for 未分類. */
    val category: String? = null,
    val createdAt: Long,
    val updatedAt: Long,
    /** When an event at [time] ends, in minutes after local midnight, on the same day; null when only its start was said. */
    val endTime: Int? = null,
    /** The last day (inclusive) of an event of several whole days: such an event has no [time] and no [repeat]. */
    val endDate: String? = null,
    /**
     * A to-do with no day of its own ("哪天要買香"): it is on no day of the calendar, only in the list of
     * what is not done, and has no time, repeat or reminder. [date] then holds the day it was written.
     */
    @ColumnInfo(defaultValue = "0") val undated: Boolean = false,
) {
    val kind: RecordType? get() = RecordType.of(type)
}

@Entity(
    tableName = "record_tag",
    primaryKeys = ["recordId", "tag"],
    indices = [Index("tag")],
    foreignKeys = [ForeignKey(Record::class, ["id"], ["recordId"], onDelete = ForeignKey.CASCADE)],
)
data class RecordTag(val recordId: String, val tag: String)

/** One occurrence of a to-do marked done. Deleting the record deletes its history. */
@Entity(
    tableName = "record_done",
    primaryKeys = ["recordId", "day"],
    indices = [Index("day")],
    foreignKeys = [ForeignKey(Record::class, ["id"], ["recordId"], onDelete = ForeignKey.CASCADE)],
)
data class RecordDone(val recordId: String, val day: String, val doneAt: Long)

/** One day a repeating item does not happen, though its rule says it does. Deleting the record deletes these. */
@Entity(
    tableName = "record_skip",
    primaryKeys = ["recordId", "day"],
    indices = [Index("day")],
    foreignKeys = [ForeignKey(Record::class, ["id"], ["recordId"], onDelete = ForeignKey.CASCADE)],
)
data class RecordSkip(val recordId: String, val day: String)

/** The ten wholesome deeds (十善業), in the canonical order: body three, speech four, mind three. */
enum class Virtue { NoKilling, NoStealing, NoSexualMisconduct, NoLying, NoDivisiveSpeech, NoHarshSpeech, NoIdleTalk, NoGreed, NoAnger, NoWrongView }

enum class VirtueState { Kept, Slipped }

/**
 * A reflection's structured part. Nothing is scored or totalled; the marks are
 * there for the practitioner to see and to resolve on.
 */
@Serializable
data class ReflectionData(val marks: Map<Virtue, VirtueState> = emptyMap())

data class DayCount(val day: String, val n: Int)

/** How many records hang on one category, for [RecordDao.categorySpread]; a null id is 未分類. */
data class CategoryCount(val id: String?, val n: Int)

/**
 * The kinds [RecordDao.readable] never returns, so they are never 蓮寶's to read: the 功過格's beans
 * are the user's own reckoning of themselves (AGENTS.md). The query names them in SQL, where Room
 * needs them written out; this is the same list for the tools and the tests to read.
 */
val BEANS: List<String> = listOf(RecordType.Merit.id, RecordType.Fault.id)

@Dao
interface RecordDao {
    @Upsert
    suspend fun save(record: Record)

    @Query("SELECT * FROM record WHERE id = :id")
    suspend fun get(id: String): Record?

    /** Every record's id: the pages whose photos stay on the phone ([DiaryPhotos.prune]). */
    @Query("SELECT id FROM record")
    suspend fun ids(): List<String>

    @Query("DELETE FROM record WHERE id = :id")
    suspend fun delete(id: String)

    /** To-dos and events that may occur between [from] and [to] (inclusive); repeating ones still need expanding. */
    @Query(
        "SELECT * FROM record WHERE type IN ('todo', 'event') AND undated = 0 AND date <= :to AND " +
            "(CASE WHEN endDate IS NOT NULL THEN endDate >= :from WHEN repeat = 'None' THEN date >= :from " +
            "ELSE (repeatUntil IS NULL OR repeatUntil >= :from) END) " +
            "ORDER BY time IS NOT NULL, time, createdAt",
    )
    fun scheduled(from: String, to: String): Flow<List<Record>>

    /** Records other than to-dos and events, dated between [from] and [to]. */
    @Query("SELECT * FROM record WHERE type NOT IN ('todo', 'event') AND date BETWEEN :from AND :to ORDER BY date, createdAt")
    fun dated(from: String, to: String): Flow<List<Record>>

    @Query("SELECT * FROM record WHERE type = :type AND date = :day ORDER BY createdAt")
    fun ofTypeOn(type: String, day: String): Flow<List<Record>>

    @Query("SELECT * FROM record WHERE type = :type AND date = :day ORDER BY createdAt")
    suspend fun ofTypeOnNow(type: String, day: String): List<Record>

    @Query("SELECT * FROM record WHERE type = :type ORDER BY date DESC, createdAt DESC")
    fun ofType(type: String): Flow<List<Record>>

    /** The 功過格's beans, white and black, and nothing else of the journal: the jars read every one. */
    @Query("SELECT * FROM record WHERE type IN ('merit', 'fault') ORDER BY date, createdAt")
    fun beans(): Flow<List<Record>>

    @Query("SELECT * FROM record WHERE type IN ('merit', 'fault') AND date = :day ORDER BY createdAt")
    fun beansOn(day: String): Flow<List<Record>>

    /** Whether anything of the 功過格 is kept: a bean, or a day's reflection from before the beans. */
    @Query("SELECT EXISTS(SELECT 1 FROM record WHERE type IN ('merit', 'fault', 'reflection'))")
    fun anyLedger(): Flow<Boolean>

    /** All of the 功過格 at once; tags and marks go with each record. */
    @Query("DELETE FROM record WHERE type IN ('merit', 'fault', 'reflection')")
    suspend fun deleteLedger()

    @Query("SELECT * FROM record WHERE type = 'note' AND refArticle = :articleId ORDER BY refParagraph, createdAt")
    fun notesFor(articleId: String): Flow<List<Record>>

    /**
     * The records 蓮寶 reads, filtered by optional type, date range and text (a LIKE pattern over
     * title and body), newest first: every kind the user writes for themselves, the diary and 反省
     * included, since what it knows of the user is one switch now (`Settings.knowsMe`, the user,
     * 2026-12-09) and off it reads none of this at all. The `aiReadable` column stays — older rows
     * and every device's sync schema hold it — but nothing is decided by it any more.
     *
     * The 功過格's beans ([BEANS]) are the one thing left out, and by type, not by a flag on the row:
     * they are the user's own reckoning of themselves, 蓮寶 never reads them and never brings them up
     * (AGENTS.md). They used to fall out of here only because they were written with `aiReadable` 0,
     * so taking that flag out opened them for a day — [RecordToolsTest] now watches for it.
     */
    @Query(
        "SELECT * FROM record WHERE type NOT IN ('merit', 'fault') AND " +
            "(:type IS NULL OR type = :type) " +
            "AND (:from IS NULL OR date >= :from) AND (:to IS NULL OR date <= :to) " +
            "AND (:pattern IS NULL OR title LIKE :pattern ESCAPE '\\' OR body LIKE :pattern ESCAPE '\\' " +
            "OR id IN (SELECT recordId FROM record_tag WHERE tag LIKE :pattern ESCAPE '\\')) " +
            "ORDER BY date DESC, time, createdAt DESC LIMIT :limit",
    )
    suspend fun readable(type: String?, from: String?, to: String?, pattern: String?, limit: Int): List<Record>

    /**
     * The user's own search over every record they wrote (private ones too: it is
     * their phone), by title, body or tag. [a], [b] and [c] are LIKE patterns for
     * the query in each script; repeat one when there are fewer spellings. [type] and [category], when
     * given, keep only records of that kind or in that category.
     */
    @Query(
        "SELECT * FROM record WHERE (title LIKE :a ESCAPE '\\' OR body LIKE :a ESCAPE '\\' OR title LIKE :b ESCAPE '\\' OR body LIKE :b ESCAPE '\\' OR title LIKE :c ESCAPE '\\' OR body LIKE :c ESCAPE '\\' " +
            "OR id IN (SELECT recordId FROM record_tag WHERE tag LIKE :a ESCAPE '\\' OR tag LIKE :b ESCAPE '\\' OR tag LIKE :c ESCAPE '\\')) " +
            "AND (:type IS NULL OR type = :type) AND (:category IS NULL OR category = :category) " +
            "ORDER BY date DESC, createdAt DESC LIMIT :limit",
    )
    suspend fun search(a: String, b: String, c: String, limit: Int, type: String? = null, category: String? = null): List<Record>

    /**
     * How many records of each category since [from], the fullest first: which parts of the user's
     * life their journal is mostly about ([org.foyue.lotus.assistant.Living]). Counts only; nothing
     * of what is written.
     */
    @Query("SELECT category AS id, COUNT(*) AS n FROM record WHERE date >= :from AND category IS NOT NULL GROUP BY category ORDER BY n DESC LIMIT :limit")
    suspend fun categorySpread(from: String, limit: Int): List<CategoryCount>

    /** One-off to-dos not yet done, whatever their day or none. A repeating one has no one day to be left undone. */
    @Query(
        "SELECT * FROM record WHERE type = 'todo' AND repeat = 'None' " +
            "AND id NOT IN (SELECT recordId FROM record_done) ORDER BY date, time IS NOT NULL, time, createdAt",
    )
    fun undoneTodos(): Flow<List<Record>>

    /** Repeating to-dos: no one day of one is left undone, so 待辦 works out the next day still to do. */
    @Query("SELECT * FROM record WHERE type = 'todo' AND repeat <> 'None'")
    fun repeatingTodos(): Flow<List<Record>>

    /** One-off to-dos done, the latest ticked first, as Lifebear's 完了タスク: where a tick can be taken back later. */
    @Query(
        "SELECT record.* FROM record JOIN record_done ON record_done.recordId = record.id " +
            "WHERE record.type = 'todo' AND record.repeat = 'None' ORDER BY record_done.doneAt DESC LIMIT 300",
    )
    fun doneTodos(): Flow<List<Record>>

    @Query("SELECT * FROM record_skip WHERE day BETWEEN :from AND :to")
    fun skipsInRange(from: String, to: String): Flow<List<RecordSkip>>

    @Query("SELECT day FROM record_skip WHERE recordId = :recordId")
    suspend fun skipDays(recordId: String): List<String>

    @Upsert
    suspend fun skip(skip: RecordSkip)

    @Query("DELETE FROM record_skip WHERE recordId = :recordId AND day = :day")
    suspend fun unskip(recordId: String, day: String)

    /** Days skipped from [day] on go with the record that carries a change on from that day. */
    @Query("UPDATE record_skip SET recordId = :to WHERE recordId = :from AND day >= :day")
    suspend fun moveSkips(from: String, to: String, day: String)

    @Query("SELECT * FROM record_done WHERE recordId = :recordId")
    suspend fun doneOf(recordId: String): List<RecordDone>

    @Query("SELECT * FROM record_done WHERE day BETWEEN :from AND :to")
    fun doneInRange(from: String, to: String): Flow<List<RecordDone>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun markDone(done: RecordDone)

    @Query("DELETE FROM record_done WHERE recordId = :recordId AND day = :day")
    suspend fun unmarkDone(recordId: String, day: String)

    @Query("DELETE FROM record_done WHERE recordId = :recordId")
    suspend fun clearDone(recordId: String)

    /** Hands the completions from [day] on to the record that carries a repeating item on from there. */
    @Query("UPDATE record_done SET recordId = :to WHERE recordId = :from AND day >= :day")
    suspend fun moveDone(from: String, to: String, day: String)

    @Query("SELECT day FROM record_done WHERE recordId = :recordId")
    suspend fun doneDays(recordId: String): List<String>


    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTags(tags: List<RecordTag>)

    @Query("DELETE FROM record_tag WHERE recordId = :recordId")
    suspend fun clearTags(recordId: String)

    @Query("SELECT tag FROM record_tag WHERE recordId = :recordId ORDER BY tag")
    suspend fun tagsOf(recordId: String): List<String>

    @Query("SELECT * FROM record_tag WHERE recordId IN (:ids)")
    suspend fun tagsFor(ids: List<String>): List<RecordTag>

    /** Tags in use, most used first, for suggestions. */
    @Query("SELECT tag FROM record_tag GROUP BY tag ORDER BY COUNT(*) DESC, tag LIMIT :limit")
    suspend fun popularTags(limit: Int): List<String>

    /** Scheduled records whose reminders may still fire on or after [today]. */
    @Query(
        "SELECT * FROM record WHERE type IN ('todo', 'event') AND undated = 0 AND remindBefore IS NOT NULL AND time IS NOT NULL AND " +
            "(CASE WHEN repeat = 'None' THEN date >= :today ELSE (repeatUntil IS NULL OR repeatUntil >= :today) END)",
    )
    suspend fun withReminders(today: String): List<Record>
}
