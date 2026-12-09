package org.foyue.lotus.assistant

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.ask.LenientJson
import org.foyue.lotus.data.AboutMe
import org.foyue.lotus.data.ChatDao
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.Memory
import org.foyue.lotus.data.MemoryRank

/**
 * Keeps 關於我 up to date in the background, as Kelivo does: every few questions
 * in a conversation it asks the model, once, whether the user said anything worth
 * keeping, takes it only from the user's own words, and merges it with what is
 * already kept. Nothing is asked of the user; everything kept shows in 關於我,
 * marked as 蓮寶's, where the user can change or remove it, or turn this off.
 *
 * It reads only what the user typed in chat: never tool results (records,
 * diaries), never 蓮寶's own words as facts, never passages quoted from a book.
 * That stands although 蓮寶 now reads the journal whole (the user, 12-09): what the journal holds,
 * 蓮寶 is sent as 實況 or looks up with a tool, so copying it here would only be clutter. The weekly
 * tidy is given 實況 for that one purpose — a memory that says no more than the phone already shows
 * is dropped.
 */
class MemoryOrganizer(
    private val chats: ChatDao,
    private val aboutMe: AboutMe,
    private val model: ChatModel,
    private val enabled: suspend () -> Boolean,
    private val scope: CoroutineScope,
    /**
     * 實況, for the weekly tidy only ([Living]): what the phone itself knows of the user and 蓮寶 is
     * sent with every question anyway, so a memory that only repeats it is one line too many. It is
     * context for dropping, never something to write down — the words say so.
     */
    private val living: suspend () -> List<String> = { emptyList() },
    /** When the last tidy-up ran, and to say one ran; kept in settings. */
    private val lastTidy: suspend () -> Long = { 0L },
    private val markTidy: suspend (Long) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val one = Mutex()
    private val failures = HashMap<String, Int>()

    /** Called when an answer in [threadId] is finished; looks through it when enough has been said. */
    fun afterAnswer(threadId: String) {
        scope.launch {
            try {
                organize(threadId)
                if (now() - lastTidy() >= TIDY_EVERY_MS) tidy()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Memory organizing failed", e)
            }
        }
    }

    /** Looks through [threadId] if enough is new since last time; [force] for any new word at all. */
    suspend fun organize(threadId: String, force: Boolean = false) = one.withLock {
        val all = chats.messagesNow(threadId)
        if (!enabled()) {
            // Turned off, the words said meanwhile are passed over rather than left waiting: a
            // switch that is off must mean they are not read, not that they are read later.
            all.lastOrNull()?.let { chats.setMemoryUntil(threadId, it.createdAt) }
            return@withLock
        }
        val until = chats.threadNow(threadId)?.memoryUntil ?: return@withLock
        val fresh = all.filter { it.fromUser && it.createdAt > until }
        if (fresh.isEmpty() || (!force && fresh.size < EVERY_QUESTIONS)) return@withLock
        val end = all.last().createdAt

        val kept = aboutMe.allNow()
        val reply = try {
            ask(conversation(all.filter { it.createdAt > until }), kept)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Not looked at: try again with the next answer, but give up on a window that keeps failing.
            val n = (failures[threadId] ?: 0) + 1
            failures[threadId] = n
            if (n >= MAX_FAILURES) {
                failures.remove(threadId)
                chats.setMemoryUntil(threadId, end)
            }
            throw e
        }
        failures.remove(threadId)
        apply(parse(reply), kept, threadId)
        chats.setMemoryUntil(threadId, end)
    }

    /**
     * Tidies what 蓮寶 kept, as nanoMuse does: lines that say the same thing become one (the
     * newer fact wins), lines that were never lasting facts go. Only 蓮寶's own lines, never the
     * user's; at most a fifth of them in one pass; every change logged, so each can be undone.
     */
    suspend fun tidy() = one.withLock {
        if (!enabled()) return@withLock
        val mine = aboutMe.allNow().filter { it.source == Memory.SOURCE_ASSISTANT }
        if (mine.size < TIDY_MIN) {
            markTidy(now())
            return@withLock
        }
        val listed = mine.sortedByDescending { it.updatedAt }.take(TIDY_MAX_LINES)
        val out = StringBuilder()
        model.chat(
            listOf(
                LlmMessage.Brief(PromptBrief(task = PromptBrief.Task.MemoryTidy, living = living())),
                LlmMessage.User(listed.joinToString("\n") { "[${it.id}] (${it.kind ?: "-"}) ${it.text}" }),
            ),
            emptyList(),
            null,
        ).collect { e -> if (e is LlmEvent.Text) out.append(e.delta) }
        applyTidy(parseTidy(out.toString()), listed)
        markTidy(now())
    }

    private suspend fun applyTidy(plan: Tidy, listed: List<Memory>) {
        val byId = listed.associateBy { it.id }
        var budget = maxOf(TIDY_MIN_REMOVED, listed.size / 5)
        val touched = HashSet<String>()
        plan.merges.forEach { (ids, text) ->
            val lines = ids.distinct().mapNotNull(byId::get).filter { it.id !in touched }
            if (lines.size < 2 || lines.size - 1 > budget || text.length < 2) return@forEach
            // The newest line carries the merged words; the others go.
            val keep = lines.maxBy { it.updatedAt }
            aboutMe.update(keep, text, by = Memory.SOURCE_ASSISTANT)
            lines.filter { it != keep }.forEach { aboutMe.delete(it.id, by = Memory.SOURCE_ASSISTANT) }
            touched += lines.map { it.id }
            budget -= lines.size - 1
        }
        plan.drops.forEach { id ->
            if (budget <= 0 || id in touched || id !in byId) return@forEach
            aboutMe.delete(id, by = Memory.SOURCE_ASSISTANT)
            touched += id
            budget--
        }
    }

    data class Tidy(val merges: List<Pair<List<String>, String>>, val drops: List<String>)

    private suspend fun ask(text: String, kept: List<Memory>): String {
        val known = kept.joinToString("\n") { "[${it.id}] (${it.kind ?: "-"}) ${it.text}" }.ifEmpty { "（還沒有）" }
        val out = StringBuilder()
        model.chat(
            listOf(LlmMessage.Brief(PromptBrief(task = PromptBrief.Task.MemoryKeep)), LlmMessage.User("已記住的：\n$known\n\n對話：\n$text")),
            emptyList(),
            null,
        ).collect { e -> if (e is LlmEvent.Text) out.append(e.delta) }
        return out.toString()
    }

    private suspend fun apply(found: Found, kept: List<Memory>, threadId: String) {
        val byId = kept.associateBy { it.id }
        found.updates.forEach { (id, text) ->
            // Only what 蓮寶 kept itself is rewritten; the user's own words stay as they wrote them.
            val m = byId[id]?.takeIf { it.source == Memory.SOURCE_ASSISTANT } ?: return@forEach
            if (text != m.text) aboutMe.update(m, text, by = Memory.SOURCE_ASSISTANT)
        }
        var count = kept.size
        found.adds.forEach { (kind, text) ->
            if (count >= MAX_KEPT) return
            if (kept.any { same(it.text, text) }) return@forEach
            aboutMe.add(text, Memory.SOURCE_ASSISTANT, kind, threadId)
            count++
        }
    }

    data class Found(val adds: List<Pair<String, String>>, val updates: List<Pair<String, String>>)

    companion object {
        private const val TAG = "MemoryOrganizer"

        /** Questions in a conversation between two looks, as Kelivo's "every N turns". */
        const val EVERY_QUESTIONS = 3

        /** At most this many recent messages, each and all cut, are looked at. */
        private const val WINDOW = 20
        private const val MESSAGE_CHARS = 600
        private const val WINDOW_CHARS = 8_000
        private const val MAX_FAILURES = 3

        /** A tidy-up at most this often, once 蓮寶 has kept at least [TIDY_MIN] lines. */
        const val TIDY_EVERY_MS = 7L * 86_400_000
        const val TIDY_MIN = 8
        private const val TIDY_MAX_LINES = 100
        private const val TIDY_MIN_REMOVED = 2

        /** The model's tidy-up plan read leniently; anything unusable changes nothing. */
        fun parseTidy(reply: String): Tidy {
            val json = reply.substringAfter('{', "").let { "{$it" }.substringBeforeLast('}', "").let { "$it}" }
            val o = runCatching { LenientJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return Tidy(emptyList(), emptyList())
            fun str(e: kotlinx.serialization.json.JsonElement?) = runCatching { e!!.jsonPrimitive.content.trim() }.getOrNull()
            val merges = (o["merge"] as? JsonArray).orEmpty().mapNotNull { e ->
                val x = e as? JsonObject ?: return@mapNotNull null
                val ids = (x["ids"] as? JsonArray).orEmpty().mapNotNull { str(it) }
                val text = str(x["text"])?.take(Memory.MAX_LENGTH) ?: return@mapNotNull null
                ids to text
            }
            val drops = (o["drop"] as? JsonArray).orEmpty().mapNotNull { e -> str((e as? JsonObject)?.get("id")) }
            return Tidy(merges, drops)
        }

        /** 關於我 keeps at most this many; past it 蓮寶 adds no more until the user clears some. */
        const val MAX_KEPT = 100

        private val QUOTED = Regex("""^關於《[^》]*》這一段：「[\s\S]*?」\s*""")

        /** The user's words, with 蓮寶's answers shortened for context; tool results are left out. */
        fun conversation(messages: List<ChatMessage>): String {
            val lines = messages.filter { it.toolCallId == null && it.text.isNotBlank() }.takeLast(WINDOW).map { m ->
                if (m.fromUser) "用戶：" + m.text.replace(QUOTED, "（問一段經文）").take(MESSAGE_CHARS)
                else "蓮寶：" + m.text.take(120)
            }
            return lines.joinToString("\n").takeLast(WINDOW_CHARS)
        }

        /** The model's answer read leniently; anything unusable is nothing to keep. */
        fun parse(reply: String): Found {
            val json = reply.substringAfter('{', "").let { "{$it" }.substringBeforeLast('}', "").let { "$it}" }
            val o = runCatching { LenientJson.parseToJsonElement(json) as? JsonObject }.getOrNull() ?: return Found(emptyList(), emptyList())
            fun JsonObject.str(k: String) = (this[k])?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }?.trim().orEmpty()
            val adds = (o["add"] as? JsonArray).orEmpty().mapNotNull { e ->
                val x = e as? JsonObject ?: return@mapNotNull null
                val text = x.str("text").take(Memory.MAX_LENGTH)
                val kind = x.str("kind").takeIf { it in Memory.KINDS } ?: return@mapNotNull null
                (kind to text).takeIf { text.length >= 2 }
            }
            val updates = (o["update"] as? JsonArray).orEmpty().mapNotNull { e ->
                val x = e as? JsonObject ?: return@mapNotNull null
                val id = x.str("id")
                val text = x.str("text").take(Memory.MAX_LENGTH)
                (id to text).takeIf { id.isNotEmpty() && text.length >= 2 }
            }
            return Found(adds, updates)
        }

        /**
         * Whether [b] says what [a] already says: the same line, one inside the other, or most of
         * the shorter one's words in the longer (「早上六點做早課」 against 「每天早上六點做早課，六點半念佛」).
         * Said another way it is not kept twice; said anew it goes through `update` instead.
         */
        private fun same(a: String, b: String): Boolean {
            val x = a.filterNot(Char::isWhitespace)
            val y = b.filterNot(Char::isWhitespace)
            if (x == y || (x.length >= 4 && y.length >= 4 && (x.contains(y) || y.contains(x)))) return true
            val p = MemoryRank.tokensOf(a)
            val q = MemoryRank.tokensOf(b)
            if (p.size < MIN_TOKENS || q.size < MIN_TOKENS) return false
            return p.count { it in q } * 10 >= minOf(p.size, q.size) * SAME_TENTHS
        }

        /** How much of the shorter line's words the longer must hold to count as the same fact. */
        private const val SAME_TENTHS = 7
        private const val MIN_TOKENS = 3

    }
}
