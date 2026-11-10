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

/**
 * Keeps 關於我 up to date in the background, as Kelivo does: every few questions
 * in a conversation it asks the model, once, whether the user said anything worth
 * keeping, takes it only from the user's own words, and merges it with what is
 * already kept. Nothing is asked of the user; everything kept shows in 關於我,
 * marked as 蓮寶's, where the user can change or remove it, or turn this off.
 *
 * It reads only what the user typed in chat: never tool results (records,
 * diaries), never 蓮寶's own words as facts, never passages quoted from a book.
 */
class MemoryOrganizer(
    private val chats: ChatDao,
    private val aboutMe: AboutMe,
    private val model: ChatModel,
    private val enabled: suspend () -> Boolean,
    private val scope: CoroutineScope,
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
        if (!enabled()) return@withLock
        val until = chats.threadNow(threadId)?.memoryUntil ?: return@withLock
        val all = chats.messagesNow(threadId)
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
            listOf(LlmMessage.System(TIDY_PROMPT), LlmMessage.User(listed.joinToString("\n") { "[${it.id}] (${it.kind ?: "-"}) ${it.text}" })),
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
            listOf(LlmMessage.System(PROMPT), LlmMessage.User("已記住的：\n$known\n\n對話：\n$text")),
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

        internal val TIDY_PROMPT = """
你替「蓮寶」整理「關於我」裡蓮寶自己記下的事。下面每行是一條：[id] (類別) 內容。提出讓它更少、更準的改動，但不能丟掉用戶想留的。只輸出一個 JSON 物件，不要其他文字：
{"merge":[{"ids":["…","…"],"text":"…"}],"drop":[{"id":"…"}]}
- merge：兩條以上說的是同一件事，或一條是另一條更詳細的說法，合成一條，保留所有細節（名字、數字、日子）。事情變了的（早課時間改了、搬家了），保留新的。
- drop：不是關於用戶的長期事實的：一次性的事、已經辦完的事、重複的。
- 不要編造、不要誇大、不要把不同的人或事合在一起；沒問題的不要動。沒有要改的就輸出 {"merge":[],"drop":[]}。
- 保留用戶原來的說法和用字。
""".trim()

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

        private fun same(a: String, b: String): Boolean {
            val x = a.filterNot(Char::isWhitespace)
            val y = b.filterNot(Char::isWhitespace)
            return x == y || (x.length >= 4 && y.length >= 4 && (x.contains(y) || y.contains(x)))
        }

        internal val PROMPT = """
你替「蓮寶」整理「關於我」：用戶允許蓮寶長期記住的、關於用戶本人的事。讀下面的對話，只從「用戶：」說的話裡找，和「已記住的」比對，然後只輸出一個 JSON 物件，不要其他文字：
{"add":[{"kind":"identity|workflow|voice|instruction","text":"…"}],"update":[{"id":"…","text":"…"}]}
沒有值得記的就輸出 {"add":[],"update":[]}。多數對話都沒有。

四類：
- identity 身份：稱呼、家人與同修（只記關係與用戶說的安排所需的事）、住在哪、身體狀況、背景。
- workflow 做事方式：作息、每天的功課與量、習慣怎麼安排事情、常去的道場。
- voice 表達風格：用繁體還是簡體、喜歡回答長或短、說話的語氣。
- instruction 用戶指令：用戶明確要蓮寶做或不要做的事（例如「回答簡短些」「別提醒我週末的事」），以及用戶自己說的飲食標準（例如「吃蛋奶素，不吃五辛」）。

要記：長期有用、用戶自己明白說出的事。每條一句話，用用戶自己所用的字（繁體或簡體），用第三人稱寫用戶，例如「早上六點做早課」「母親有高血壓」，不要寫「這個」「剛才」。
不要記：蓮寶說的話；一時的心情；一次性的事（明天的約會已經在手帳裡）；問經的問題本身；用戶念誦或引用的經文；日記與反省的內容；過錯、罪業、吉凶的說法；他人的隱私細節；密碼、帳號、證件等。
已記住的事就不要再加。新說的和已記住的衝突時（例如早課時間改了），用 update 改那一條的 id，不要另加一條。
""".trim()
    }
}
