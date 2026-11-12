package org.foyue.lotus.feature.chat

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.ChatThread
import org.junit.AfterClass
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.time.ZoneId

/** The real app on a conversation of several days: each day a page, the days before folded above it. */
@RunWith(AndroidJUnit4::class)
class TalkPagesFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private fun shows(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun anEarlierDayFoldsToItsFirstWordsAndOpensWhereItLies() {
        val row = "day-" + LocalDateTime.now().minusDays(2).toLocalDate()
        rule.waitUntil(10_000) { rule.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(10_000) {
            runCatching { rule.onNode(hasScrollAction()).performScrollToKey(row) }.isSuccess
        }
        rule.waitUntil(5_000) { shows(EARLIER_QUESTION) }
        assertTrue("its answer stays folded", !shows(EARLIER_ANSWER))
        rule.onNodeWithText(EARLIER_QUESTION).performClick()
        rule.waitUntil(5_000) { shows(EARLIER_ANSWER) }
    }

    @Test
    fun theSidePanelListsTheBooksAndWordsFoundOpenInTheirDay() {
        rule.waitForIdle()
        rule.onNodeWithContentDescription("打開側欄").performClick()
        rule.waitUntil(5_000) { shows("印光法師文鈔") }
        rule.onNodeWithText("大安法師文庫").assertExists()
        // At rest the search is a pill that says what it is.
        rule.onNodeWithText("搜尋對話").performClick()
        // The composer of the page slid aside is a text box as well: this is the panel's own.
        val box = androidx.compose.ui.test.hasSetTextAction() and androidx.compose.ui.test.hasContentDescription("搜尋對話")
        rule.waitUntil(5_000) { rule.onAllNodes(box).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(box).performTextInput(EARLIER_WORD)
        val found = hasText("主對話 ·", substring = true)
        rule.waitUntil(5_000) { rule.onAllNodes(found).fetchSemanticsNodes().isNotEmpty() }
        // The words found open where they lie: their day unfolds in the main conversation.
        rule.onAllNodes(found)[0].performClick()
        rule.waitUntil(5_000) { shows(EARLIER_ANSWER) }
    }

    companion object {
        private const val EARLIER_WORD = "妄念"
        private const val EARLIER_QUESTION = "念佛時妄念多怎麼辦"
        private const val EARLIER_ANSWER = "依文鈔，妄念起時不必理它。"
        private const val THREAD = "talk-pages-test"
        private var mainBefore = ""

        private val c get() = (ApplicationProvider.getApplicationContext<LotusApp>()).container

        private fun at(daysAgo: Long, hour: Int) =
            LocalDateTime.now().minusDays(daysAgo).withHour(hour).withMinute(0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

        @BeforeClass
        @JvmStatic
        fun seed(): Unit = runBlocking {
            mainBefore = c.settings.mainThread.first()
            c.settings.markBorn()
            val dao = c.database.chat()
            dao.insertThread(ChatThread(THREAD, "baolian", "主對話", at(5, 9), at(2, 9)))
            dao.save(ChatMessage(id = "t-1", threadId = THREAD, fromUser = true, text = "今天天氣真好", createdAt = at(5, 9)))
            dao.save(ChatMessage(id = "t-2", threadId = THREAD, fromUser = false, text = "是的。", createdAt = at(5, 9) + 1))
            dao.save(ChatMessage(id = "t-3", threadId = THREAD, fromUser = true, text = EARLIER_QUESTION, createdAt = at(2, 9)))
            dao.save(ChatMessage(id = "t-4", threadId = THREAD, fromUser = false, text = EARLIER_ANSWER, createdAt = at(2, 9) + 1))
            c.settings.setMainThread(THREAD)
        }

        @AfterClass
        @JvmStatic
        fun clear(): Unit = runBlocking {
            c.settings.setMainThread(mainBefore)
            c.database.chat().deleteThread(THREAD)
        }
    }
}
