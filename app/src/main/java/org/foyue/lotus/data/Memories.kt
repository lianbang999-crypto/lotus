package org.foyue.lotus.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.foyue.lotus.core.TimeSource
import java.util.UUID

/**
 * One thing about the user that 寶蓮 keeps in mind (關於我): "早上六點做早課",
 * "媽媽住在台中". The user can read, change and delete every one; 寶蓮 can only
 * add one after the user confirms its card.
 */
@Entity(tableName = "memory")
data class Memory(
    @PrimaryKey val id: String,
    val text: String,
    /** [SOURCE_USER] when the user wrote it, [SOURCE_ASSISTANT] when they accepted 寶蓮's suggestion. */
    val source: String,
    val createdAt: Long,
    val updatedAt: Long,
) {
    companion object {
        const val SOURCE_USER = "user"
        const val SOURCE_ASSISTANT = "assistant"
        const val MAX_LENGTH = 200
    }
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory ORDER BY createdAt")
    fun all(): Flow<List<Memory>>

    @Query("SELECT * FROM memory ORDER BY createdAt")
    suspend fun allNow(): List<Memory>

    @Upsert
    suspend fun save(memory: Memory)

    @Query("DELETE FROM memory WHERE id = :id")
    suspend fun delete(id: String)
}

/** The 關於我 list: what the user lets 寶蓮 remember about them. */
class AboutMe(private val dao: MemoryDao, private val time: TimeSource) {
    fun all(): Flow<List<Memory>> = dao.all()

    suspend fun allNow(): List<Memory> = dao.allNow()

    suspend fun add(text: String, source: String = Memory.SOURCE_USER): Memory {
        val now = now()
        val m = Memory(UUID.randomUUID().toString(), clean(text), source, now, now)
        dao.save(m)
        return m
    }

    suspend fun update(memory: Memory, text: String) = dao.save(memory.copy(text = clean(text), updatedAt = now()))

    suspend fun delete(id: String) = dao.delete(id)

    private fun clean(text: String) = text.trim().replace(Regex("\\s+"), " ").take(Memory.MAX_LENGTH)

    private fun now() = time.now().toInstant().toEpochMilli()
}
