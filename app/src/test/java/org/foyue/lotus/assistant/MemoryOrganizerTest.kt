package org.foyue.lotus.assistant

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.AboutMe
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.data.Memory
import org.foyue.lotus.data.MemoryChange
import org.foyue.lotus.data.MemoryDao
import org.foyue.lotus.data.MemoryRank
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** Keeping 關於我 in the background: when it looks, what it reads, what it may change. */
class MemoryOrganizerTest {
    private val chats = FakeChatDao()
    private val memories = FakeMemoryDao()
    /** Minutes the clock has been moved on, so two memories kept in one test are not of one instant. */
    private var minutes = 0L
    private val time = TimeSource { ZonedDateTime.of(2026, 10, 30, 9, 0, 0, 0, ZoneId.of("Asia/Shanghai")).plusMinutes(minutes) }
    private val aboutMe = AboutMe(memories, time)
    private var at = 1L

    /** The 設定 switch, which a test may turn while the organizer runs. */
    private var on = true

    private fun TestScope.organizer(vararg replies: String, on: Boolean = true, fail: Boolean = false): Pair<MemoryOrganizer, Asked> {
        this@MemoryOrganizerTest.on = on
        val asked = Asked(replies.toList(), fail)
        return MemoryOrganizer(chats, aboutMe, asked, { this@MemoryOrganizerTest.on }, backgroundScope) to asked
    }

    private suspend fun say(text: String, answer: String = "好的") {
        chats.save(ChatMessage("u$at", "t", true, text, createdAt = at++))
        chats.save(ChatMessage("x$at", "t", false, """{"title":"日記：今天很難過"}""", createdAt = at++, toolCallId = "c$at"))
        chats.save(ChatMessage("a$at", "t", false, answer, createdAt = at++))
    }

    private suspend fun thread() = chats.insertThread(ChatThread("t", "baolian", "主對話", 0, 0))

    @Test
    fun itLooksEveryFewQuestionsAndKeepsWhatTheUserSaid() = runTest {
        thread()
        val (o, asked) = organizer("""好的：```json
{"add":[{"kind":"workflow","text":"每天早上六點做早課"},{"kind":"karma","text":"不該記"}],"update":[]}
```""")
        say("我每天早上六點做早課")
        o.organize("t")
        assertEquals(0, asked.prompts.size)
        say("明天三點看醫生")
        say("好的謝謝")
        o.organize("t")
        assertEquals(1, asked.prompts.size)
        val kept = memories.rows.single()
        assertEquals("每天早上六點做早課", kept.text)
        assertEquals(Memory.WORKFLOW, kept.kind)
        assertEquals(Memory.SOURCE_ASSISTANT, kept.source)
        assertEquals("t", kept.threadId)
        // Only the user's words and 蓮寶's short replies are read; a tool's result never is.
        assertFalse(asked.prompts.single().contains("今天很難過"))
        // Nothing new since: no second look.
        o.organize("t", force = true)
        assertEquals(1, asked.prompts.size)
    }

    @Test
    fun itRewritesOnlyWhatItKeptItselfAndSkipsWhatIsKept() = runTest {
        thread()
        val mine = aboutMe.add("早上六點做早課", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW)
        val theirs = aboutMe.add("我叫阿蓮")
        val (o, _) = organizer(
            """{"add":[{"kind":"workflow","text":"早上六點做早課"}],"update":[{"id":"${mine.id}","text":"早上五點半做早課"},{"id":"${theirs.id}","text":"名叫小蓮"}]}""",
        )
        say("早課改到五點半了")
        o.organize("t", force = true)
        assertEquals(listOf("早上五點半做早課", "我叫阿蓮"), memories.rows.map { it.text })
    }

    @Test
    fun turnedOffItReadsNothing() = runTest {
        thread()
        val (o, asked) = organizer("{}", on = false)
        repeat(5) { say("我住在台中") }
        o.organize("t", force = true)
        assertEquals(0, asked.prompts.size)
        assertEquals(0, memories.rows.size)
    }

    /** Off means those words are not read, not that they are read later. */
    @Test
    fun whatWasSaidWhileItWasOffIsPassedOver() = runTest {
        thread()
        val (o, asked) = organizer("{}", on = false)
        repeat(MemoryOrganizer.EVERY_QUESTIONS) { say("我住在台中") }
        o.organize("t")
        assertEquals(0, asked.prompts.size)
        on = true
        repeat(MemoryOrganizer.EVERY_QUESTIONS) { say("我每天誦地藏經") }
        o.organize("t")
        val prompt = asked.prompts.single()
        assertFalse(prompt.contains("台中"))
        assertTrue(prompt.contains("地藏經"))
    }

    @Test
    fun aFailedLookIsTriedAgainThenGivenUp() = runTest {
        thread()
        val (o, asked) = organizer(fail = true)
        say("我住在台中")
        repeat(MemoryOrganizer.EVERY_QUESTIONS) { i ->
            runCatching { o.organize("t", force = true) }
            if (i < 2) assertEquals(0L, chats.threadNow("t")!!.memoryUntil)
        }
        assertEquals(3, asked.prompts.size)
        assertTrue(chats.threadNow("t")!!.memoryUntil > 0)
    }

    @Test
    fun aPassageTheUserAskedAboutIsNotTheirOwnWords() {
        val m = ChatMessage("u", "t", true, "關於《文鈔》這一段：「念佛之人，當生信心」\n\n這是什麼意思？", createdAt = 1)
        val text = MemoryOrganizer.conversation(listOf(m))
        assertFalse(text.contains("念佛之人"))
        assertTrue(text.contains("這是什麼意思"))
    }

    @Test
    fun everyChangeCanBeTakenBack() = runTest {
        val kept = aboutMe.add("早上六點做早課", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW, "t")
        aboutMe.update(kept, "早上五點半做早課", by = Memory.SOURCE_ASSISTANT)
        val mother = aboutMe.add("母親有高血壓", Memory.SOURCE_ASSISTANT, Memory.IDENTITY)
        aboutMe.delete(mother.id, by = Memory.SOURCE_ASSISTANT)
        val recent = aboutMe.recentByAssistant(10).first()
        assertEquals(4, recent.size)
        // The removal put back as it was, kind and all.
        aboutMe.undo(recent.first { it.removed })
        assertEquals(Memory.IDENTITY, memories.rows.single { it.id == mother.id }.kind)
        // The rewrite restored.
        aboutMe.undo(recent.first { !it.added && !it.removed })
        assertEquals("早上六點做早課", memories.rows.single { it.id == kept.id }.text)
        // What is undone no longer shows.
        assertEquals(2, aboutMe.recentByAssistant(10).first().size)
    }

    @Test
    fun theUsersRequestsComeFirstThenWhatTheMessageIsAbout() = runTest {
        aboutMe.add("每天早上六點做早課", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW)
        aboutMe.add("母親有高血壓，住在台中", Memory.SOURCE_ASSISTANT, Memory.IDENTITY)
        aboutMe.add("回答簡短些", Memory.SOURCE_ASSISTANT, Memory.INSTRUCTION)
        aboutMe.add("喜歡聽大安法師的講記", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW)
        val picked = aboutMe.forPrompt("我媽的血壓又高了，怎麼辦")
        assertEquals("回答簡短些", picked[0])
        assertEquals("母親有高血壓，住在台中", picked[1])
        assertEquals(setOf("早課", "ab", "c1"), MemoryRank.tokensOf("早課 AB c1"))
    }

    @Test
    fun aTidyUpMergesAndDropsOnlyWhat蓮寶Kept() = runTest {
        thread()
        val mine = (1..10).map { aboutMe.add("第${it}件事", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW) }
        val theirs = aboutMe.add("第1件事")
        val (o, _) = organizer(
            """{"merge":[{"ids":["${mine[0].id}","${mine[1].id}"],"text":"第一和第二件事"}],"drop":[{"id":"${mine[2].id}"},{"id":"${theirs.id}"},{"id":"${mine[3].id}"}]}""",
        )
        o.tidy()
        val texts = memories.rows.map { it.text }
        assertTrue("第一和第二件事" in texts)
        // The user's own line stays; at most a fifth (here 2) of 蓮寶's go in one pass.
        assertTrue(memories.rows.any { it.id == theirs.id })
        assertEquals(11 - 2, memories.rows.size)
    }

    @Test
    fun whatTheUserIsGoingThroughIsReadBeforeTheRestAndOnlyAFewOfItAre() = runTest {
        aboutMe.add("每天早上六點做早課", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW)
        aboutMe.add("住在台中", Memory.SOURCE_ASSISTANT, Memory.IDENTITY)
        // Six 近況, of which only the newest four come first; the two oldest fall back to scoring.
        val concerns = (1..6).map { aboutMe.add("近況第${it}件", Memory.SOURCE_ASSISTANT, Memory.CONCERN).also { minutes += 1 } }
        aboutMe.add("回答簡短些", Memory.SOURCE_ASSISTANT, Memory.INSTRUCTION)
        // A question that shares no word with any 近況.
        val picked = aboutMe.forPrompt("早課的時間可以改嗎")
        assertEquals("回答簡短些", picked[0])
        assertEquals(concerns.takeLast(MemoryRank.CONCERNS_FIRST).map { it.text }.reversed(), picked.subList(1, 5))
        // Then what the question is actually about.
        assertEquals("每天早上六點做早課", picked[5])
    }

    @Test
    fun aFactSaidAnotherWayIsNotKeptTwice() = runTest {
        thread()
        aboutMe.add("每天早上六點做早課，六點半念佛", Memory.SOURCE_ASSISTANT, Memory.WORKFLOW)
        val (o, _) = organizer("""{"add":[{"kind":"workflow","text":"早上六點做早課"},{"kind":"concern","text":"2026-12-15 到 21 參加佛七"}],"update":[]}""")
        say("我早上六點做早課")
        say("下旬要去佛七")
        say("好")
        o.organize("t")
        // The 早課 line was already there in other words; the 近況 is new.
        assertEquals(listOf("每天早上六點做早課，六點半念佛", "2026-12-15 到 21 參加佛七"), memories.rows.map { it.text })
        assertEquals(Memory.CONCERN, memories.rows.last().kind)
    }

    @Test
    fun anUnreadableReplyKeepsNothing() {
        assertEquals(MemoryOrganizer.Found(emptyList(), emptyList()), MemoryOrganizer.parse("沒有值得記的"))
    }
}

/** Answers each look with the next reply, or fails; records what it was shown. */
private class Asked(private val replies: List<String>, private val fail: Boolean) : ChatModel {
    val prompts = mutableListOf<String>()

    override fun chat(messages: List<LlmMessage>, tools: List<ToolSpec>, turn: String?): Flow<LlmEvent> = flow {
        prompts += messages.filterIsInstance<LlmMessage.User>().joinToString("\n") { it.text }
        if (fail) throw AskFailure(AskFailure.Kind.Network)
        val reply = replies[prompts.size - 1]
        emit(LlmEvent.Text(reply))
        emit(LlmEvent.Done(LlmMessage.Assistant(reply)))
    }
}

internal class FakeMemoryDao : MemoryDao {
    private val state = MutableStateFlow<List<Memory>>(emptyList())
    val rows: List<Memory> get() = state.value
    val changes = MutableStateFlow<List<MemoryChange>>(emptyList())

    override fun all(): Flow<List<Memory>> = state
    override suspend fun allNow(): List<Memory> = state.value
    override suspend fun get(id: String): Memory? = state.value.firstOrNull { it.id == id }
    override suspend fun log(change: MemoryChange) {
        changes.value = changes.value + change.copy(id = changes.value.size + 1L)
    }
    override fun recentByAssistant(since: Long, limit: Int): Flow<List<MemoryChange>> =
        changes.map { l -> l.filter { it.by == Memory.SOURCE_ASSISTANT && it.at >= since && !it.undone }.reversed().take(limit) }
    override suspend fun markUndone(id: Long) {
        changes.value = changes.value.map { if (it.id == id) it.copy(undone = true) else it }
    }
    override suspend fun prune(before: Long) {
        changes.value = changes.value.filter { it.at >= before }
    }
    override suspend fun save(memory: Memory) {
        val i = state.value.indexOfFirst { it.id == memory.id }
        state.value = if (i < 0) state.value + memory else state.value.toMutableList().also { it[i] = memory }
    }
    override suspend fun delete(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }
}
