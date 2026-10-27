package org.foyue.lotus.feature.chat

import org.foyue.lotus.data.ChatThread
import org.junit.Assert.assertEquals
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
}

class ReplyQuoteTest {
    @Test
    fun aReplyQuotesTheOpeningWordsOnOneLine() {
        assertEquals("「念佛 要至誠」\n", replyQuote("念佛\n  要至誠"))
        assertEquals("「" + "佛".repeat(60) + "…」\n", replyQuote("佛".repeat(80)))
    }
}
