package org.foyue.lotus.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Everything the user creates lives here. The scripture text does not; see CorpusStore.
 *
 * Schema changes must ship a migration (auto or manual) and a migration test.
 * Never enable destructive fallback: this is people's practice record.
 */
@Database(
    entities = [ReadingPosition::class, RecitationSession::class, ChatThread::class, ChatMessage::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class LotusDatabase : RoomDatabase() {
    abstract fun reading(): ReadingDao
    abstract fun recitation(): RecitationDao
    abstract fun chat(): ChatDao

    companion object {
        fun open(context: Context): LotusDatabase =
            Room.databaseBuilder(context, LotusDatabase::class.java, "lotus.db").build()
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
}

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
    val phrase: String,
    val count: Int,
    val startedAt: Long,
    val updatedAt: Long,
)

data class DayTotal(val day: String, val total: Int)

@Dao
interface RecitationDao {
    @Insert
    suspend fun insert(session: RecitationSession)

    /** Adds [delta] (may be negative) without letting the count drop below zero. Returns rows changed. */
    @Query("UPDATE recitation_session SET count = count + :delta, updatedAt = :now WHERE id = :id AND count + :delta >= 0")
    suspend fun add(id: String, delta: Int, now: Long): Int

    @Query("SELECT * FROM recitation_session WHERE day = :day AND count > 0 ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestNonEmpty(day: String): RecitationSession?

    @Query("SELECT COALESCE(SUM(count), 0) FROM recitation_session WHERE day = :day")
    fun dayTotal(day: String): Flow<Int>

    @Query("SELECT COALESCE(SUM(count), 0) FROM recitation_session")
    fun lifetimeTotal(): Flow<Long>

    @Query("SELECT day, SUM(count) AS total FROM recitation_session WHERE day BETWEEN :from AND :to GROUP BY day HAVING total > 0")
    fun dailyTotals(from: String, to: String): Flow<List<DayTotal>>

    @Query("SELECT * FROM recitation_session WHERE day = :day AND count > 0 ORDER BY startedAt")
    fun sessionsOn(day: String): Flow<List<RecitationSession>>
}
