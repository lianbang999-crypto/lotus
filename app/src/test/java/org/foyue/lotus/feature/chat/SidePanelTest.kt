package org.foyue.lotus.feature.chat

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.assistant.StoredCall
import org.foyue.lotus.assistant.ToolCall
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.ui.nav.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SidePanelTest {
    private fun t(id: String, title: String) = ChatThread(id, "baolian", title, 0, 0)
    private val all = listOf(t("main", "主對話"), t("a", "念佛時妄念多"), t("b", "Reading plan"), t("c", "家人生病怎麼辦"))

    @Test
    fun theMainChatIsNeverASideChat() {
        assertEquals(listOf("a", "b", "c"), sideChats(all, "main", "").map { it.id })
    }

    @Test
    fun searchNarrowsByTitleIgnoringCaseAndSpaces() {
        assertEquals(listOf("a"), sideChats(all, "main", " 妄念 ").map { it.id })
        assertEquals(listOf("b"), sideChats(all, "main", "reading").map { it.id })
        assertEquals(emptyList<String>(), sideChats(all, "main", "主對話").map { it.id })
    }

    @Test
    fun aLastLineHasNoSourceMarks() {
        assertEquals("依《文鈔》：妄念起時不必怕，只要攝耳諦聽。", panelLine("**依《文鈔》**：妄念起時不必怕[1]，只要攝耳諦聽 [2, 3]。"))
        assertEquals(null, panelLine("  "))
    }

    @Test
    fun theRowOfWhatIsOpenIsTheOneMarked() {
        val books = setOf(Agent.Wenchao)
        assertEquals(Open.Lotus, openOf(Route.Home, books))
        // In a book's conversation no row is marked: neither 蓮寶 nor a side chat, as the books are not listed.
        assertEquals(Open.Book(Agent.Wenchao, "wc"), openOf(Route.Chat("wc", Agent.Wenchao), books))
        assertEquals(Open.Side("a"), openOf(Route.Chat("a", Agent.Lotus), books))
        assertEquals(Open.Elsewhere, openOf(Route.Journal, books))
    }

    @Test
    fun theWordsSoughtStandOutWhereverTheyAre() {
        val m = marked("Lotus 與 lotus", listOf("lotus"), SpanStyle(fontWeight = FontWeight.Bold))
        assertEquals(listOf(0 to 5, 8 to 13), m.spanStyles.map { it.start to it.end })
    }

    private fun answer(id: String, thread: String, vararg calls: Pair<String, Boolean>) = ChatMessage(
        id, thread, false, "", createdAt = 0,
        toolCalls = Json.encodeToString(
            ListSerializer(StoredCall.serializer()),
            calls.map { (call, card) -> StoredCall(ToolCall(call, "create_record", "{}"), if (card) Preview(Preview.Action.Create, title = "做早課") else null) },
        ),
    )

    @Test
    fun onlyCardsNothingHasAnsweredWait() {
        val list = listOf(
            answer("m1", "main", "c1" to true, "c2" to true, "look" to false),
            ChatMessage("o1", "main", false, "{}", createdAt = 1, toolCallId = "c1"),
            answer("m2", "side", "c3" to true),
        )
        assertEquals(mapOf("main" to 1, "side" to 1), waitingCards(list))
        assertEquals(emptyMap<String, Int>(), waitingCards(list + ChatMessage("o2", "main", false, "{}", createdAt = 2, toolCallId = "c2") + ChatMessage("o3", "side", false, "{}", createdAt = 2, toolCallId = "c3")))
    }
}

class ReplyQuoteTest {
    @Test
    fun aReplyQuotesTheOpeningWordsOnOneLine() {
        assertEquals("「念佛 要至誠」\n", replyQuote("念佛\n  要至誠"))
        assertEquals("「" + "佛".repeat(60) + "…」\n", replyQuote("佛".repeat(80)))
    }

    @Test
    fun aFewBooksAllShowAndManyFoldKeepingTheOneOpen() {
        val books = (1..7).map { BookRow(Agent("b$it"), "set$it", null) }
        assertEquals(books.take(3), shownBooks(books.take(3), unfolded = false, open = null))
        assertEquals(books.take(BOOKS_SHOWN), shownBooks(books, unfolded = false, open = null))
        assertEquals(books, shownBooks(books, unfolded = true, open = null))
        // The book being asked is on the list even when it is one of those folded away.
        assertEquals(books.take(BOOKS_SHOWN - 1) + books[6], shownBooks(books, unfolded = false, open = Agent("b7")))
        assertEquals(books.take(BOOKS_SHOWN), shownBooks(books, unfolded = false, open = Agent("b2")))
    }
}
