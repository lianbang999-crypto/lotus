package org.foyue.lotus.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow
import org.foyue.lotus.core.TimeSource
import java.util.UUID

/**
 * One thing about the user that 蓮寶 keeps in mind (關於我): "早上六點做早課",
 * "媽媽住在台中". The user can read, change and delete every one. 蓮寶 adds them
 * from the user's own words: in the background ([MemoryOrganizer][org.foyue.lotus.assistant.MemoryOrganizer]),
 * unless the user turned that off, or by a confirmed card when the user says 記住.
 */
@Entity(tableName = "memory")
data class Memory(
    @PrimaryKey val id: String,
    val text: String,
    /** [SOURCE_USER] when the user wrote it, [SOURCE_ASSISTANT] when 蓮寶 kept it. */
    val source: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** One of [KINDS]; null for one written before kinds, or by the user without one. */
    val kind: String? = null,
    /** The conversation 蓮寶 heard it in, so the user can see where it came from. */
    val threadId: String? = null,
) {
    companion object {
        const val SOURCE_USER = "user"
        const val SOURCE_ASSISTANT = "assistant"
        const val MAX_LENGTH = 200

        /** Who the user is (name, family, health, background). */
        const val IDENTITY = "identity"

        /**
         * What the user is going through just now, with the day it turns on written out
         * (「2026-12-15 到 21 參加佛七」, 「母親 12-02 住院」): the one kind of memory that is
         * meant to pass. The weekly tidy-up drops it once it is over, and until then it is
         * read before most others ([MemoryRank]), as it bears on nearly every answer.
         */
        const val CONCERN = "concern"

        /** How they live and practise: their day, their 功課, how they like things arranged. */
        const val WORKFLOW = "workflow"

        /** How they speak: script, length, tone. */
        const val VOICE = "voice"

        /** What they asked 蓮寶 to do or not to do. */
        const val INSTRUCTION = "instruction"

        val KINDS = listOf(IDENTITY, CONCERN, WORKFLOW, VOICE, INSTRUCTION)
    }
}

/**
 * One change to 關於我, kept so it can be undone: what was there before and what is
 * there after (an add has no before, a removal no after), and who made it. 蓮寶 writes
 * in the background, so the user sees its recent changes and can take any of them back.
 */
@Entity(tableName = "memory_change", indices = [Index("at")])
data class MemoryChange(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memoryId: String,
    val before: String?,
    val after: String?,
    /** The memory's own fields, so a removal can be put back as it was. */
    val kind: String?,
    val source: String,
    val threadId: String?,
    val createdAt: Long,
    /** [Memory.SOURCE_USER] or [Memory.SOURCE_ASSISTANT]. */
    val by: String,
    val at: Long,
    @ColumnInfo(defaultValue = "0") val undone: Boolean = false,
) {
    val added: Boolean get() = before == null
    val removed: Boolean get() = after == null

    /**
     * Whether this change is still the last word on its memory. Once the user has put that
     * memory right themselves, taking an older change back would undo their own words, so it
     * is no longer offered.
     */
    fun stillStands(memories: List<Memory>): Boolean {
        val now = memories.firstOrNull { it.id == memoryId }
        return if (removed) now == null else now != null && now.text == after
    }
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memory ORDER BY createdAt")
    fun all(): Flow<List<Memory>>

    @Query("SELECT * FROM memory ORDER BY createdAt")
    suspend fun allNow(): List<Memory>

    @Query("SELECT * FROM memory WHERE id = :id")
    suspend fun get(id: String): Memory?

    @Upsert
    suspend fun save(memory: Memory)

    @Query("DELETE FROM memory WHERE id = :id")
    suspend fun delete(id: String)

    @Insert
    suspend fun log(change: MemoryChange)

    /** 蓮寶's changes since [since] not yet taken back, newest first. */
    @Query("SELECT * FROM memory_change WHERE `by` = 'assistant' AND at >= :since AND undone = 0 ORDER BY at DESC, id DESC LIMIT :limit")
    fun recentByAssistant(since: Long, limit: Int): Flow<List<MemoryChange>>

    @Query("UPDATE memory_change SET undone = 1 WHERE id = :id")
    suspend fun markUndone(id: Long)

    @Query("DELETE FROM memory_change WHERE at < :before")
    suspend fun prune(before: Long)
}

/** The 關於我 list: what the user lets 蓮寶 remember about them. Every change is logged and can be undone. */
class AboutMe(private val dao: MemoryDao, private val time: TimeSource) {
    fun all(): Flow<List<Memory>> = dao.all()

    suspend fun allNow(): List<Memory> = dao.allNow()

    suspend fun add(text: String, source: String = Memory.SOURCE_USER, kind: String? = null, threadId: String? = null): Memory {
        val now = now()
        val m = Memory(UUID.randomUUID().toString(), clean(text), source, now, now, kind?.takeIf { it in Memory.KINDS }, threadId)
        dao.save(m)
        log(m, before = null, after = m.text, by = source)
        return m
    }

    /**
     * What goes into 蓮寶's instructions for a message saying [context]: the user's
     * requests of 蓮寶 always, then those that share words with the message, then the
     * newest, within [MAX_IN_PROMPT] items and [MAX_PROMPT_CHARS] characters.
     * [normalize] puts both into one script, so 简体 words find 繁體 ones.
     */
    suspend fun forPrompt(context: String = "", normalize: suspend (String) -> String = { it }): List<String> {
        val all = dao.allNow()
        // Both sides go through one script and one spelling per group of words, so 母親 finds 媽媽
        // and 简体 finds 繁體 ([MemoryWords]). Only the copy the ranking counts words in is rewritten.
        val texts = all.associate { it.id to MemoryWords.canonical(normalize(it.text)) }
        val ranked = MemoryRank.order(all, texts, MemoryWords.canonical(normalize(context)))
        var used = 0
        return ranked.take(MAX_IN_PROMPT).takeWhile { used += it.text.length + 3; used <= MAX_PROMPT_CHARS }.map { it.text }
    }

    suspend fun update(memory: Memory, text: String, by: String = Memory.SOURCE_USER) {
        val after = clean(text)
        if (after == memory.text) return
        dao.save(memory.copy(text = after, updatedAt = now()))
        log(memory, before = memory.text, after = after, by = by)
    }

    suspend fun delete(id: String, by: String = Memory.SOURCE_USER) {
        val m = dao.get(id) ?: return
        dao.delete(id)
        log(m, before = m.text, after = null, by = by)
    }

    /**
     * Takes [change] back: an add is removed, a rewrite restored, a removal put back as it was.
     * Nothing happens where the memory has moved on since ([MemoryChange.stillStands]): what the
     * user has written there is theirs.
     */
    suspend fun undo(change: MemoryChange) {
        val current = dao.get(change.memoryId)
        if (!change.stillStands(listOfNotNull(current))) return
        when {
            change.added -> if (current != null) dao.delete(change.memoryId)
            change.removed -> if (current == null) dao.save(
                Memory(change.memoryId, change.before!!, change.source, change.createdAt, now(), change.kind, change.threadId),
            )
            current != null -> dao.save(current.copy(text = change.before!!, updatedAt = now()))
        }
        dao.markUndone(change.id)
    }

    fun recentByAssistant(limit: Int = 5): Flow<List<MemoryChange>> = dao.recentByAssistant(now() - RECENT_MS, limit)

    private suspend fun log(m: Memory, before: String?, after: String?, by: String) {
        val now = now()
        dao.log(MemoryChange(memoryId = m.id, before = before, after = after, kind = m.kind, source = m.source, threadId = m.threadId, createdAt = m.createdAt, by = by, at = now))
        dao.prune(now - KEEP_LOG_MS)
    }

    private fun clean(text: String) = text.trim().replace(Regex("\\s+"), " ").take(Memory.MAX_LENGTH)

    private fun now() = time.now().toInstant().toEpochMilli()

    companion object {
        /**
         * How much of 關於我 goes into one request. It was 20 items and 2,000 characters while the
         * whole of the instructions was 7,400 and the tools 7,500: too thrifty a share for the one
         * thing that makes an answer the user's own, and a list of up to [MemoryOrganizer.MAX_KEPT]
         * meant the rest was never seen at all. At 40 and 4,000 nearly every list goes whole, and
         * ranking decides only for the few who keep more than that.
         */
        const val MAX_IN_PROMPT = 40
        const val MAX_PROMPT_CHARS = 4_000

        /** How far back 關於我 shows 蓮寶's changes to take back. */
        const val RECENT_MS = 7L * 86_400_000

        /** How long a change can still be undone; older entries of the log are dropped. */
        const val KEEP_LOG_MS = 30L * 86_400_000
    }
}

/**
 * Which memories matter for a message, on the phone, without a model: words shared
 * with the message, each weighted by how rare it is among the memories (a name or
 * 高血壓 counts more than 每天). Chinese is compared two characters at a time, other
 * scripts word by word. The user's requests of 蓮寶 come first whatever the message,
 * then the few newest 近況 ([CONCERNS_FIRST]), which bear on an answer whether or not
 * they share a word with the question.
 */
object MemoryRank {
    /**
     * How many 近況 come first whatever was asked. What the user is going through now bears on
     * nearly every answer, so it is read as the user's requests of 蓮寶 are; a few at most, or a
     * busy month would crowd out everything the question is actually about.
     */
    const val CONCERNS_FIRST = 4

    fun order(memories: List<Memory>, texts: Map<String, String>, context: String): List<Memory> {
        val tokens = memories.associate { it.id to tokensOf(texts[it.id] ?: it.text) }
        val df = HashMap<String, Int>()
        tokens.values.forEach { t -> t.forEach { df[it] = (df[it] ?: 0) + 1 } }
        val n = memories.size.toDouble()
        val asked = tokensOf(context)
        fun score(m: Memory) = tokens.getValue(m.id).filter { it in asked }.sumOf { kotlin.math.ln(1 + n / df.getValue(it)) }
        val current = memories.filter { it.kind == Memory.CONCERN }
            .sortedByDescending { it.updatedAt }.take(CONCERNS_FIRST).map { it.id }.toSet()
        return memories.sortedWith(
            compareByDescending<Memory> { it.kind == Memory.INSTRUCTION }
                .thenByDescending { it.id in current }
                .thenByDescending { score(it) }
                .thenByDescending { it.updatedAt },
        )
    }

    // By hand, not by regex: Android's ICU and the JVM read Han script classes differently.
    fun tokensOf(text: String): Set<String> {
        val out = HashSet<String>()
        val word = StringBuilder()
        val han = StringBuilder()
        fun endWord() {
            if (word.isNotEmpty()) out += word.toString().lowercase()
            word.clear()
        }
        fun endHan() {
            if (han.length == 1) out += han.toString()
            for (i in 0 until han.length - 1) out += han.substring(i, i + 2)
            han.clear()
        }
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when {
                Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN -> { endWord(); han.appendCodePoint(cp) }
                Character.isLetterOrDigit(cp) -> { endHan(); word.appendCodePoint(cp) }
                else -> { endWord(); endHan() }
            }
            i += Character.charCount(cp)
        }
        endWord()
        endHan()
        return out
    }
}
