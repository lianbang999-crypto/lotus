package org.foyue.lotus.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RenameColumn
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/**
 * Everything the user creates lives here. The scripture text does not; see CorpusStore.
 *
 * Schema changes must ship a migration (auto or manual) and a migration test.
 * Never enable destructive fallback: this is people's practice record.
 */
@Database(
    entities = [
        ReadingPosition::class, RecitationSession::class, ChatThread::class, ChatMessage::class,
        ReadingDay::class, Record::class, RecordTag::class, RecordDone::class, RecordSkip::class, Category::class, Memory::class, MemoryChange::class, Sticker::class,
        SyncOutbox::class, SyncRow::class, SyncState::class, RecitationPart::class,
    ],
    version = 13,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4),
        AutoMigration(from = 4, to = 5, spec = LotusDatabase.AddCategories::class),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7),
        AutoMigration(from = 7, to = 8),
        AutoMigration(from = 8, to = 9),
        AutoMigration(from = 9, to = 10),
        AutoMigration(from = 10, to = 11),
        AutoMigration(from = 11, to = 12, spec = LotusDatabase.AddSync::class),
        AutoMigration(from = 12, to = 13, spec = LotusDatabase.PracticeIds::class),
    ],
)
abstract class LotusDatabase : RoomDatabase() {
    abstract fun reading(): ReadingDao
    abstract fun recitation(): RecitationDao
    abstract fun chat(): ChatDao
    abstract fun records(): RecordDao
    abstract fun categories(): CategoryDao
    abstract fun memories(): MemoryDao
    abstract fun stickers(): StickerDao
    abstract fun sync(): SyncDao

    /** Version 5 adds categories; existing records start uncategorized and the defaults are filled in. */
    class AddCategories : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) = DefaultCategories.seed(db)
    }

    /** Version 12 adds sync (docs/SYNC.md): its tables, the triggers that note changes, and each sitting's parts. */
    class AddSync : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) = SyncSchema.migrate(db)
    }

    /**
     * Version 13 hangs the counts on a 功課's own id instead of the name it was written under, so a
     * name can be written otherwise without the number counted under it being lost or doubled. Every
     * name already counted keeps its number: its id is worked out from that very name ([PracticeId]).
     */
    @RenameColumn(tableName = "recitation_session", fromColumnName = "phrase", toColumnName = "practice")
    class PracticeIds : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) {
            val names = mutableListOf<String>()
            db.query("SELECT DISTINCT practice FROM recitation_session").use { c ->
                while (c.moveToNext()) names += c.getString(0)
            }
            for (name in names) {
                if (PracticeId.isId(name)) continue
                db.execSQL(
                    "UPDATE recitation_session SET practice = ? WHERE practice = ?",
                    arrayOf(PracticeId.of(name), name),
                )
            }
        }
    }

    companion object {
        fun open(context: Context, name: String = "lotus.db"): LotusDatabase =
            Room.databaseBuilder(context, LotusDatabase::class.java, name)
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) = DefaultCategories.seed(db)
                })
                .addCallback(SyncSchema.callback { SyncDevice.id(context) })
                .build()
    }
}

/**
 * Where the reader left an article. [contentHash] records which version of the text
 * the position refers to; if the corpus changes, the reader falls back to the
 * paragraph start rather than trusting a pixel offset.
 */
@Entity(tableName = "reading_position", indices = [Index("updatedAt")])
data class ReadingPosition(
    @PrimaryKey val articleId: String,
    val paragraph: Int,
    val offset: Int,
    val contentHash: String,
    val updatedAt: Long,
)

@Dao
interface ReadingDao {
    @Upsert
    suspend fun save(position: ReadingPosition)

    @Query("SELECT * FROM reading_position WHERE articleId = :articleId")
    suspend fun get(articleId: String): ReadingPosition?

    @Query("SELECT * FROM reading_position ORDER BY updatedAt DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<ReadingPosition>>

    @Query("SELECT articleId FROM reading_position")
    fun readArticleIds(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDay(entry: ReadingDay): Long

    @Query("UPDATE reading_day SET lastAt = :at WHERE day = :day AND articleId = :articleId")
    suspend fun touchDay(day: String, articleId: String, at: Long)

    /** Records that [articleId] was read on [day], keeping when it was first opened that day. */
    suspend fun logRead(day: String, articleId: String, at: Long) {
        if (insertDay(ReadingDay(day, articleId, at, at)) == -1L) touchDay(day, articleId, at)
    }

    @Query("SELECT * FROM reading_day WHERE day = :day ORDER BY firstAt")
    fun readOn(day: String): Flow<List<ReadingDay>>

    @Query("SELECT day, COUNT(*) AS n FROM reading_day WHERE day BETWEEN :from AND :to GROUP BY day")
    fun readCounts(from: String, to: String): Flow<List<DayCount>>

    /** Every day an article was read on, for 打卡. */
    @Query("SELECT DISTINCT day FROM reading_day")
    fun readDays(): Flow<List<String>>
}

/** Which articles were opened on which day, so the journal can show a day's reading. */
@Entity(tableName = "reading_day", primaryKeys = ["day", "articleId"], indices = [Index("articleId")])
data class ReadingDay(val day: String, val articleId: String, val firstAt: Long, val lastAt: Long)

/**
 * One sitting of recitation. Each tap increments the open session in place, so a
 * day of a hundred thousand recitations is a handful of rows, not a hundred thousand.
 * Sessions are never merged across devices; totals are sums over sessions.
 */
@Entity(tableName = "recitation_session", indices = [Index("day")])
data class RecitationSession(
    @PrimaryKey val id: String,
    /** Local calendar date (ISO-8601) the session counts toward. */
    val day: String,
    /** The 功課 counted, by its [PracticeId]: never the name, which the user may write otherwise. */
    val practice: String,
    val count: Int,
    val startedAt: Long,
    val updatedAt: Long,
)

data class PracticeDayTotal(val day: String, val practice: String, val total: Int)

data class PracticeTotal(val practice: String, val total: Long)

@Dao
interface RecitationDao {
    @Insert
    suspend fun insert(session: RecitationSession)

    /** Adds [delta] (may be negative) without letting the count drop below zero. Returns rows changed. */
    @Query("UPDATE recitation_session SET count = count + :delta, updatedAt = :now WHERE id = :id AND count + :delta >= 0")
    suspend fun add(id: String, delta: Int, now: Long): Int

    @Query("SELECT * FROM recitation_session WHERE day = :day AND practice = :practice AND count > 0 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestNonEmpty(day: String, practice: String): RecitationSession?

    @Query("SELECT COALESCE(SUM(count), 0) FROM recitation_session WHERE day = :day")
    fun dayTotal(day: String): Flow<Int>

    @Query("SELECT COALESCE(SUM(count), 0) FROM recitation_session")
    fun lifetimeTotal(): Flow<Long>

    /** Every day anything was counted on, of any 功課, for 打卡. */
    @Query("SELECT day FROM recitation_session GROUP BY day HAVING SUM(count) > 0")
    fun countedDays(): Flow<List<String>>


    /** One day's count of each 功課. */
    @Query("SELECT practice, SUM(count) AS total FROM recitation_session WHERE day = :day GROUP BY practice HAVING total > 0")
    fun dayByPractice(day: String): Flow<List<PracticeTotal>>

    /** Every 功課's count over all time. */
    @Query("SELECT practice, SUM(count) AS total FROM recitation_session GROUP BY practice HAVING total > 0")
    fun lifetimeByPractice(): Flow<List<PracticeTotal>>

    /** Each day's count of each 功課 between two days, for the 功課 record. */
    @Query("SELECT day, practice, SUM(count) AS total FROM recitation_session WHERE day BETWEEN :from AND :to GROUP BY day, practice HAVING total > 0 ORDER BY day DESC")
    fun practiceTotalsBetween(from: String, to: String): Flow<List<PracticeDayTotal>>

    /** Each day's count per 功課, for 蓮寶's look at the record; read only. */
    @Query("SELECT day, practice, SUM(count) AS total FROM recitation_session WHERE day BETWEEN :from AND :to GROUP BY day, practice HAVING total > 0 ORDER BY day")
    suspend fun practiceTotals(from: String, to: String): List<PracticeDayTotal>

    @Query("SELECT * FROM recitation_session WHERE day = :day AND count > 0 ORDER BY startedAt")
    fun sessionsOn(day: String): Flow<List<RecitationSession>>

    /** One 功課's sittings on a day that still hold a count, the latest first. */
    @Query("SELECT * FROM recitation_session WHERE day = :day AND practice = :practice AND count > 0 ORDER BY updatedAt DESC, rowid DESC")
    suspend fun sittings(day: String, practice: String): List<RecitationSession>

    /**
     * Sets [practice]'s count on [day] to [total], all or nothing: what is missing becomes a sitting of
     * its own (id [newId]), what is too much comes off the latest sittings first, none below zero.
     * Returns each change as (sitting, amount), so it can be taken back whole.
     */
    @Transaction
    suspend fun setDayTotal(day: String, practice: String, total: Int, now: Long, newId: String): List<Pair<String, Int>> {
        val sittings = sittings(day, practice)
        val delta = total - sittings.sumOf { it.count }
        if (delta > 0) {
            insert(RecitationSession(newId, day, practice, delta, startedAt = now, updatedAt = now))
            return listOf(newId to delta)
        }
        var left = -delta
        val changes = mutableListOf<Pair<String, Int>>()
        for (s in sittings) {
            if (left == 0) break
            val take = minOf(s.count, left)
            check(add(s.id, -take, now) == 1) { "Sitting ${s.id} vanished" }
            changes += s.id to -take
            left -= take
        }
        return changes
    }

    /** Applies (sitting, amount) changes together: an undo of [setDayTotal]. */
    @Transaction
    suspend fun shift(changes: List<Pair<String, Int>>, now: Long) {
        changes.forEach { (id, amount) -> add(id, amount, now) }
    }
}
