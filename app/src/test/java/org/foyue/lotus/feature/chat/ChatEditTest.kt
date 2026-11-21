package org.foyue.lotus.feature.chat

import java.nio.file.Files
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.data.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which of the user's lines can be put right and asked again, the box's words kept on the phone, and links in answers. */
class ChatEditTest {
    private fun said(id: String, fromUser: Boolean, text: String = "x", status: MessageStatus = MessageStatus.Done, calls: List<CallUi> = emptyList()) =
        MessageUi(id, fromUser, text, null, emptyList(), status, null, null, null, calls)

    private fun card(state: CallState) = CallUi("c", "create_record", "{}", Preview(Preview.Action.Create), state, null)
    private fun lookup(state: CallState) = CallUi("l", "search_corpus", "{}", null, state, null)

    @Test
    fun onlyTheNewestLineOnceAnswered() {
        val list = listOf(said("u1", true), said("a1", false), said("u2", true), said("a2", false))
        assertEquals("u2", editableLine(list))
        assertNull(editableLine(list.dropLast(1) + said("a2", false, status = MessageStatus.Streaming)))
        assertNull(editableLine(list.dropLast(1) + said("a2", false, calls = listOf(lookup(CallState.Running)))))
        // A line not yet answered can be put right too: its answer failed, or it waits.
        assertEquals("u2", editableLine(list.dropLast(1)))
        assertNull(editableLine(emptyList()))
        // Only attachments, no words: nothing to put right in the box.
        assertNull(editableLine(listOf(said("u1", true, text = ""))))
    }

    @Test
    fun notOnceSomethingItLedToWasWritten() {
        val base = listOf(said("u1", true))
        assertNull(editableLine(base + said("a1", false, calls = listOf(card(CallState.Done)))))
        // A card let go, or still waiting, wrote nothing.
        assertEquals("u1", editableLine(base + said("a1", false, calls = listOf(card(CallState.Declined)))))
        assertEquals("u1", editableLine(base + said("a1", false, calls = listOf(card(CallState.Pending)))))
        assertEquals("u1", editableLine(base + said("a1", false, calls = listOf(lookup(CallState.Done)))))
    }

    @Test
    fun theBoxKeepsOneLineToAConversation() {
        val dir = Files.createTempDirectory("drafts").toFile()
        val drafts = ChatDrafts(java.io.File(dir, "chat-drafts.json"))
        assertNull(drafts.read("main"))
        drafts.write("main", "明天")
        drafts.write("thread:a", "問一下")
        assertEquals("明天", drafts.read("main"))
        assertEquals("問一下", drafts.read("thread:a"))
        drafts.write("main", "")
        assertNull(drafts.read("main"))
        assertEquals("問一下", drafts.read("thread:a"))
        repeat(ChatDrafts.MOST + 3) { drafts.write("thread:$it", "w$it") }
        // The oldest are let go past the most kept.
        assertNull(drafts.read("thread:a"))
        assertEquals("w${ChatDrafts.MOST + 2}", drafts.read("thread:${ChatDrafts.MOST + 2}"))
        repeat(ChatDrafts.MOST + 3) { drafts.write("thread:$it", "") }
        assertEquals(false, java.io.File(dir, "chat-drafts.json").exists())
    }

    @Test
    fun keysFollowTheConversation() {
        assertEquals("main", ChatDrafts.keyOf(main = true, threadId = "t", agentId = "baolian", lotus = true))
        assertEquals("thread:t", ChatDrafts.keyOf(main = false, threadId = "t", agentId = "wenchao", lotus = false))
        assertEquals("book:wenchao", ChatDrafts.keyOf(main = false, threadId = null, agentId = "wenchao", lotus = false))
        assertEquals("new", ChatDrafts.keyOf(main = false, threadId = null, agentId = "baolian", lotus = true))
    }

    @Test
    fun aWebAddressEndsWhereTheSentenceGoesOn() {
        fun found(s: String) = WEB_ADDRESS.find(s)?.value
        assertEquals("https://foyue.org/a?b=1", found("報名在 https://foyue.org/a?b=1，請早點去"))
        assertEquals("http://x.cn/p", found("見http://x.cn/p。"))
        assertEquals("https://x.cn/p", found("（https://x.cn/p）"))
        assertNull(found("沒有網址"))
    }
}
