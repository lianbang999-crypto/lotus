package org.foyue.lotus.feature.chat

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.foyue.lotus.assistant.Outcome
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.assistant.StoredCall
import org.foyue.lotus.assistant.ToolCall
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.Memory
import org.foyue.lotus.data.MemoryChange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LotusDoneTest {
    private fun answer(id: String, thread: String, vararg calls: Pair<String, Preview?>, name: String = RecordTools.CREATE) = ChatMessage(
        id, thread, false, "", createdAt = 0,
        toolCalls = Json.encodeToString(
            ListSerializer(StoredCall.serializer()),
            calls.map { (callId, p) -> StoredCall(ToolCall(callId, name, "{}"), p) },
        ),
    )

    private fun outcome(callId: String, text: String, at: Long) =
        ChatMessage("o-$callId", "t", false, text, createdAt = at, toolCallId = callId)

    private val create = Preview(Preview.Action.Create, title = "早課", date = "2026-11-21")

    @Test
    fun confirmedWritesFromEveryConversationNewestFirst() {
        val rows = confirmedWrites(
            listOf(
                answer("a", "main", "c1" to create),
                answer("b", "side", "c2" to create.copy(action = Preview.Action.Update, title = "放生")),
                outcome("c1", Outcome.done("id" to "r1", "date" to "2026-11-21"), at = 100),
                outcome("c2", Outcome.done("id" to "r2"), at = 200),
            ),
            since = 0,
        )
        assertEquals(listOf("放生", "早課"), rows.map { it.preview?.title })
        // Only what a card made can be traced to its record; a change has no record of its own to take back.
        assertEquals(listOf(null, "r1"), rows.map { it.made })
    }

    @Test
    fun notWhatWaitsWasDeclinedFailedOrIsOld() {
        val rows = confirmedWrites(
            listOf(
                answer("a", "t", "waits" to create, "no" to create, "bad" to create, "old" to create),
                outcome("no", Outcome.declined("不用"), at = 100),
                outcome("bad", Outcome.error("寫不進去"), at = 100),
                outcome("old", Outcome.done("id" to "r"), at = 10),
            ),
            since = 50,
        )
        assertTrue(rows.isEmpty())
    }

    @Test
    fun rememberForgetAndWordsSentOutAreNotRecords() {
        val rows = confirmedWrites(
            listOf(
                answer("a", "t", "m" to Preview(Preview.Action.Create, title = "早課在六點"), name = RecordTools.REMEMBER),
                answer("b", "t", "w" to Preview(Preview.Action.Send, title = "搜尋")),
                answer("c", "t", "q" to null),
                outcome("m", Outcome.done("id" to "m1"), at = 100),
                outcome("w", Outcome.done(), at = 100),
                outcome("q", Outcome.done(), at = 100),
            ),
            since = 0,
        )
        assertTrue(rows.isEmpty())
    }

    @Test
    fun aMemoryChangeIsOfferedBackOnlyWhileItStands() {
        val change = MemoryChange(1, "m", before = null, after = "早課在六點", kind = null, source = Memory.SOURCE_ASSISTANT, threadId = null, createdAt = 0, by = Memory.SOURCE_ASSISTANT, at = 5)
        val asWritten = Memory("m", "早課在六點", Memory.SOURCE_ASSISTANT, 0, 5)
        assertTrue(memoryRows(listOf(change), listOf(asWritten)).single().canUndo)
        // The user put it right since: taking 蓮寶's change back would undo their words.
        assertFalse(memoryRows(listOf(change), listOf(asWritten.copy(text = "早課在五點半"))).single().canUndo)
        assertNull(memoryRows(listOf(change), emptyList()).single().preview)
    }
}
