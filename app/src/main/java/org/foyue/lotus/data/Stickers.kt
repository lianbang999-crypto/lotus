package org.foyue.lotus.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * A sticker put on a day: a mark of how the day went (念佛圓滿, 放生, 雨…).
 * It counts nothing and creates nothing; it is only where the user put it.
 * [x] and [y] place it inside the day's cell as fractions (0–1), so it lands in
 * the same spot whatever the screen size or font scale.
 */
@Entity(tableName = "sticker", indices = [Index("date")])
data class Sticker(
    @PrimaryKey val id: String,
    /** Local date (ISO-8601). */
    val date: String,
    /** Which picture, a key of the built-in set. */
    val key: String,
    val x: Float,
    val y: Float,
    val createdAt: Long,
)

@Dao
interface StickerDao {
    @Query("SELECT * FROM sticker WHERE date BETWEEN :from AND :to ORDER BY createdAt")
    fun between(from: String, to: String): Flow<List<Sticker>>

    @Upsert
    suspend fun save(sticker: Sticker)

    @Query("DELETE FROM sticker WHERE id = :id")
    suspend fun delete(id: String)

    @Query("SELECT * FROM sticker WHERE id = :id")
    suspend fun get(id: String): Sticker?

    /** Pictures used lately, most recent first, for the tray's 最近 page. */
    @Query("SELECT `key` FROM sticker GROUP BY `key` ORDER BY MAX(createdAt) DESC LIMIT :limit")
    fun recentKeys(limit: Int): Flow<List<String>>
}
