package org.foyue.lotus.qa

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Full app navigation, not a mock Navigator. Sends no messages and creates no records. */
@RunWith(AndroidJUnit4::class)
class CodexNavigationLogic20261117Test {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val c get() = (ApplicationProvider.getApplicationContext<LotusApp>()).container

    @After fun clean() {
        // The main composer's unsent QA words are only UI state; explicitly clear them if present.
        runCatching {
            rule.onNodeWithContentDescription("蓮寶").performClick()
            rule.onNode(hasSetTextAction()).performTextClearance()
        }
        runBlocking { c.settings.setJournalView("month") }
    }

    @Test fun chatDraftStaysWithTheMainTabWhileOtherTabsAreVisited() {
        val draft = "QA_NAVIGATION_UNSENT"
        rule.onNodeWithContentDescription("蓮寶").performClick()
        rule.onNode(hasSetTextAction()).performTextReplacement(draft)
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("功課").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("功課").performClick()
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("閱讀").performClick()
        rule.onNodeWithContentDescription("聽").performClick()
        rule.onNodeWithContentDescription("蓮寶").performClick()
        assertEquals(draft, rule.onNode(hasSetTextAction()).fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
        rule.onNode(hasSetTextAction()).performTextClearance()
    }

    @Test fun leavingAnArticleThenReselectingReadReturnsToShelf() {
        rule.onNodeWithContentDescription("閱讀").performClick()
        rule.onNodeWithContentDescription("閱讀").performClick()
        rule.onNodeWithContentDescription("嘉言錄").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("印光法師語").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("印光法師語").performClick()
        rule.onNodeWithContentDescription("加書籤").assertExists()
        rule.onNodeWithContentDescription("返回").performClick()
        rule.onNodeWithContentDescription("閱讀").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("搜尋篇名或原文").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(rule.onAllNodesWithContentDescription("加書籤").fetchSemanticsNodes().isEmpty())
    }

    @Test fun dismissingCalendarViewMenuDoesNotChangeTheSelectedView() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNode(hasContentDescription("顯示方式", substring = true)).performClick()
        rule.onNodeWithText("週").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithText("全天").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("選月份").fetchSemanticsNodes().isEmpty() }
        rule.onNode(hasContentDescription("顯示方式", substring = true)).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("選月份").fetchSemanticsNodes().isNotEmpty() }
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("顯示方式，週").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("顯示方式，週").assertExists()
        rule.onNodeWithContentDescription("閱讀").performClick()
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("顯示方式，週").assertExists()
    }
}
