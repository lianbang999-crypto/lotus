package org.foyue.lotus.feature.nianfo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.core.today
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/** The counter on screen over the real database, with 功課 of its own that it takes away again. */
@RunWith(AndroidJUnit4::class)
class CounterFlowTest {
    @get:Rule
    val rule = createComposeRule()

    private val c = ApplicationProvider.getApplicationContext<LotusApp>().container
    private val first = "測試甲" + UUID.randomUUID().toString().take(6)
    private val second = "測試乙" + UUID.randomUUID().toString().take(6)
    private var chosen = ""

    @Before
    fun setUp(): Unit = runBlocking {
        chosen = c.settings.counter.first().phrase
        c.settings.addPhrase(first, PracticeUnit.Sheng)
        c.settings.addPhrase(second, PracticeUnit.Sheng)
        c.settings.setPhrase(first)
        c.settings.setGoal(first, 1)
        Unit
    }

    @After
    fun tearDown(): Unit = runBlocking {
        val today = c.time.today()
        c.counter.correct(first, today, 0)
        c.counter.correct(second, today, 0)
        c.settings.setPhrase(chosen)
        c.settings.removePhrase(first)
        c.settings.removePhrase(second)
        Unit
    }

    private fun show() = rule.setContent {
        LotusTheme(dark = false) {
            CompositionLocalProvider(LocalAppContainer provides c) { NianfoScreen(onBack = {}, onOpenArticle = {}) }
        }
    }

    private fun shows(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun tap() = rule.onNode(hasContentDescription("輕點計數", substring = true)).performClick()

    private fun todayCount(phrase: String) = runBlocking { c.counter.todayByPhrase.first()[phrase] ?: 0 }

    /** With the clock in hand: real writes come in while the screen's time moves only as this says. */
    private fun tick(until: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!until()) {
            assertTrue("timed out", System.currentTimeMillis() < end)
            rule.mainClock.advanceTimeByFrame()
            Thread.sleep(16)
        }
    }

    @Test
    fun theGoalMomentEndsThoughCountingGoesOn() {
        show()
        rule.mainClock.autoAdvance = false
        tick { shows(first) }
        tap()
        tick { shows("今日目標圓滿 · 隨喜") }
        // Within the moment, as the report found it stuck.
        tap()
        tick { shows("2") }
        rule.mainClock.advanceTimeBy(3_000)
        assertTrue(!shows("今日目標圓滿 · 隨喜"))
        assertTrue(shows("今日"))
        assertEquals(2, todayCount(first))
    }

    @Test
    fun undoTakesBackTheChosenPhrasesCountNotTheLastOneMade() {
        show()
        rule.waitUntil(10_000) { shows(first) }
        tap()
        rule.waitUntil(10_000) { todayCount(first) == 1 }
        runBlocking { c.settings.setPhrase(second) }
        rule.waitUntil(10_000) { shows(second) }
        tap()
        rule.waitUntil(10_000) { todayCount(second) == 1 }
        runBlocking { c.settings.setPhrase(first) }
        rule.waitUntil(10_000) { shows(first) }

        rule.onNodeWithContentDescription("撤銷上一次").performClick()
        rule.waitUntil(10_000) { todayCount(first) == 0 }
        assertEquals(1, todayCount(second))
    }
}
