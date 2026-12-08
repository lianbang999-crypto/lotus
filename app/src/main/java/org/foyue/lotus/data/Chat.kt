package org.foyue.lotus.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** One conversation with one agent. */
@Entity(tableName = "chat_thread", indices = [Index("updatedAt")])
data class ChatThread(
    @PrimaryKey val id: String,
    val agent: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** 蓮寶 has looked through this thread for things to remember up to this message time. */
    @ColumnInfo(defaultValue = "0") val memoryUntil: Long = 0,
)

enum class MessageStatus { Streaming, Done, Stopped, Failed }

/**
 * What [ChatMessage.error] holds on an answer that came whole but was cut short: the model wrote to
 * the length ceiling and stopped mid-sentence. The answer is still [MessageStatus.Done] — nothing
 * more comes by itself — so the chat says it is unfinished and offers to write on. Kept in `error`
 * rather than a column of its own, so no device's schema changes and an older app simply ignores it.
 */
const val MESSAGE_CUT = "Cut"

/**
 * A message. Assistant answers keep the service's citations (JSON list of
 * `ask.Citation`) so a past answer can still be checked against the text later.
 *
 * In conversations with 蓮寶, an answer may also ask for tools ([toolCalls]); each
 * call's outcome is then a message of its own carrying [toolCallId]. A call that
 * changes the user's records has no outcome until the user confirms or declines it.
 */
@Entity(
    tableName = "chat_message",
    indices = [Index("threadId", "createdAt")],
    foreignKeys = [ForeignKey(ChatThread::class, ["id"], ["threadId"], onDelete = ForeignKey.CASCADE)],
)
data class ChatMessage(
    @PrimaryKey val id: String,
    val threadId: String,
    val fromUser: Boolean,
    val text: String,
    /** JSON `ask.Quote` the user asked about, if any. */
    val quote: String? = null,
    /** JSON list of `ask.Citation`. */
    val citations: String? = null,
    val status: MessageStatus = MessageStatus.Done,
    /** Why it is not a whole answer: the `AskFailure.Kind` name plus the service's own words when it failed, or [MESSAGE_CUT]. */
    val error: String? = null,
    /** The service's citation self-check; null when it gave none. */
    val faithful: Boolean? = null,
    val createdAt: Long,
    /** JSON list of `assistant.StoredCall`: the tools this answer asked for. */
    val toolCalls: String? = null,
    /** Set on a tool's outcome: which call it answers. [text] holds the outcome as JSON. */
    val toolCallId: String? = null,
) {
    /** Whole as far as it goes, but stopped at the model's length ceiling: there is more to write. */
    val cut: Boolean get() = status == MessageStatus.Done && error == MESSAGE_CUT
}

/** A conversation's last words. */
data class ThreadLine(val threadId: String, val text: String, val at: Long)

@Dao
interface ChatDao {
    @Insert
    suspend fun insertThread(thread: ChatThread)

    @Query("UPDATE chat_thread SET updatedAt = :at WHERE id = :id")
    suspend fun touch(id: String, at: Long)

    @Query("SELECT * FROM chat_thread WHERE id = :id")
    fun thread(id: String): Flow<ChatThread?>

    @Query("SELECT * FROM chat_thread WHERE id = :id")
    suspend fun threadNow(id: String): ChatThread?

    @Query("UPDATE chat_thread SET memoryUntil = :at WHERE id = :id")
    suspend fun setMemoryUntil(id: String, at: Long)

    @Query("SELECT * FROM chat_thread ORDER BY updatedAt DESC")
    fun threads(): Flow<List<ChatThread>>

    /** Threads started between two instants (epoch millis, inclusive), e.g. on one day. */
    @Query("SELECT * FROM chat_thread WHERE createdAt BETWEEN :from AND :to ORDER BY createdAt")
    fun startedBetween(from: Long, to: Long): Flow<List<ChatThread>>

    /** The conversation last touched with this agent, if any. */
    @Query("SELECT * FROM chat_thread WHERE agent = :agent ORDER BY updatedAt DESC LIMIT 1")
    suspend fun latestOf(agent: String): ChatThread?

    @Query("DELETE FROM chat_thread WHERE id = :id")
    suspend fun deleteThread(id: String)

    /** A side chat's name, as the user puts it. */
    @Query("UPDATE chat_thread SET title = :title WHERE id = :id")
    suspend fun rename(id: String, title: String)

    /** Messages the user took back, with what their cards came to. */
    @Query("DELETE FROM chat_message WHERE id IN (:ids) OR toolCallId IN (:calls)")
    suspend fun deleteMessages(ids: List<String>, calls: List<String>)

    /** A conversation from one of its messages on, that one included: the user's line put right and asked again. */
    @Query("DELETE FROM chat_message WHERE threadId = :threadId AND createdAt >= :from")
    suspend fun deleteFrom(threadId: String, from: Long)

    /**
     * Every message that asked for a tool, and the answers to them since [since]: what 蓮寶's page needs to say what
     * it did this week. An answer older than that is not read, as most are scripture or pages read for a question,
     * long, and growing with every month of use.
     */
    @Query("SELECT * FROM chat_message WHERE toolCalls IS NOT NULL OR (toolCallId IS NOT NULL AND createdAt >= :since)")
    fun cardMessagesSince(since: Long): Flow<List<ChatMessage>>

    /** Every message that asked for a tool: with [answeredCalls], which cards still wait for a yes. */
    @Query("SELECT * FROM chat_message WHERE toolCalls IS NOT NULL")
    fun callMessages(): Flow<List<ChatMessage>>

    /** The calls that have an answer, by id alone, so no answer's words are read to tell it. */
    @Query("SELECT toolCallId FROM chat_message WHERE toolCallId IS NOT NULL")
    fun answeredCalls(): Flow<List<String>>

    @Upsert
    suspend fun save(message: ChatMessage)

    @Query("SELECT * FROM chat_message WHERE threadId = :threadId ORDER BY createdAt")
    fun messages(threadId: String): Flow<List<ChatMessage>>

    @Query("SELECT * FROM chat_message WHERE threadId = :threadId ORDER BY createdAt")
    suspend fun messagesNow(threadId: String): List<ChatMessage>

    /** The last words of each conversation, for the side panel. SQLite takes the other columns from the newest row. */
    @Query("SELECT threadId, text, MAX(createdAt) AS at FROM chat_message WHERE toolCallId IS NULL AND text != '' GROUP BY threadId")
    fun lastWords(): Flow<List<ThreadLine>>

    /** The words of every conversation that hold any of these LIKE patterns, newest first; the user's own search, on their phone. */
    @Query(
        "SELECT * FROM chat_message WHERE toolCallId IS NULL AND (text LIKE :a ESCAPE '\\' OR text LIKE :b ESCAPE '\\' OR text LIKE :c ESCAPE '\\') " +
            "ORDER BY createdAt DESC LIMIT :limit",
    )
    suspend fun searchWords(a: String, b: String, c: String, limit: Int): List<ChatMessage>

    /** The user's own messages, by id: what attached files still belong to. */
    @Query("SELECT id FROM chat_message WHERE fromUser = 1")
    suspend fun userMessageIds(): List<String>

    /** Answers left mid-stream when the process died are shown as stopped, not as still loading. */
    @Query("UPDATE chat_message SET status = 'Stopped' WHERE status = 'Streaming'")
    suspend fun settleInterrupted()
}
