package org.foyue.lotus.feature.chat

import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/** After 重試, only the newest try at a question is shown; failures it replaced stay in the thread, unseen. */
class SupersededTest {
    private var at = 0L
    private fun user(id: String) = ChatMessage(id, "t", fromUser = true, text = "明天三点看医生", createdAt = at++)
    private fun failed(id: String) = ChatMessage(id, "t", fromUser = false, text = "", status = MessageStatus.Failed, createdAt = at++)
    private fun answer(id: String, text: String = "好") = ChatMessage(id, "t", fromUser = false, text = text, createdAt = at++)

    @Test
    fun aFailureFollowedByAnotherTryIsHidden() {
        assertEquals(setOf("f1", "f2"), superseded(listOf(user("u"), failed("f1"), failed("f2"), answer("a"))))
        assertEquals(setOf("f1"), superseded(listOf(user("u"), failed("f1"), failed("f2"))))
    }

    @Test
    fun theLastFailureAndAnythingWithWordsStay() {
        assertEquals(emptySet<String>(), superseded(listOf(user("u"), failed("f"))))
        // A failure the next question follows is that question's past, not replaced by a retry.
        assertEquals(emptySet<String>(), superseded(listOf(user("u1"), failed("f"), user("u2"), answer("a"))))
        // Words that arrived before it failed are kept in sight.
        val partial = failed("p").copy(text = "依文钞")
        assertEquals(emptySet<String>(), superseded(listOf(user("u"), partial, answer("a"))))
    }
}
