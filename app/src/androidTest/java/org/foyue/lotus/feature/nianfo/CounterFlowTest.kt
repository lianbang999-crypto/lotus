package org.foyue.lotus.feature.nianfo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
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

    private fun hasUndoButton() = rule.onAllNodes(hasContentDescription("撤銷上一次")).fetchSemanticsNodes().isNotEmpty()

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

        rule.onNodeWithContentDescription("更多").performClick()
        rule.onNodeWithText("撤銷上一次").performClick()
        rule.waitUntil(10_000) { todayCount(first) == 0 }
        assertEquals(1, todayCount(second))
    }

    @Test
    fun takingBackShowsAfterATapAndThenGoes() {
        show()
        rule.waitUntil(10_000) { shows(first) }
        assertTrue(!hasUndoButton())
        tap()
        rule.waitUntil(10_000) { todayCount(first) == 1 && hasUndoButton() }
        rule.onNodeWithContentDescription("撤銷上一次").performClick()
        rule.waitUntil(10_000) { todayCount(first) == 0 }
        rule.waitUntil(10_000) { !hasUndoButton() }
    }

    @Test
    fun aFingerDrawnUpEndsTheSittingAndCountsNothing() {
        show()
        rule.waitUntil(10_000) { shows(first) }
        rule.onNode(hasContentDescription("輕點計數", substring = true)).performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(0f, -30f))
            moveBy(androidx.compose.ui.geometry.Offset(0f, -viewConfiguration.touchSlop * 40))
            up()
        }
        // The sheet is up; its words come from the books, which a test may find still opening.
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.isDialog()).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(0, todayCount(first))
    }

    @Test
    fun twoThumbsInTurnCountEveryTap() {
        show()
        rule.waitUntil(10_000) { shows(first) }
        rule.onNode(hasContentDescription("輕點計數", substring = true)).performTouchInput {
            down(0, center)
            down(1, center + androidx.compose.ui.geometry.Offset(100f, 0f))
            up(0)
            down(0, center)
            up(1)
            up(0)
        }
        rule.waitUntil(10_000) { todayCount(first) == 3 }
    }

    @Test
    fun aFingerAcrossThePageTurnsThePictureAndCountsNothing() {
        val before = runBlocking { c.settings.counter.first() }
        runBlocking { c.settings.setCounterMode(org.foyue.lotus.data.CounterMode.Mala) }
        show()
        rule.waitUntil(10_000) { shows(first) }
        rule.onNode(hasContentDescription("輕點計數", substring = true)).performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(-20f, 0f))
            moveBy(androidx.compose.ui.geometry.Offset(-120f * density, 0f))
            up()
        }
        rule.waitUntil(10_000) { runBlocking { c.settings.counter.first().mode } != org.foyue.lotus.data.CounterMode.Mala }
        assertEquals(0, todayCount(first))
        runBlocking { c.settings.setCounterMode(before.mode) }
    }

    @Test
    fun aThumbThatWandersALittleStillCounts() {
        show()
        rule.waitUntil(10_000) { shows(first) }
        rule.onNode(hasContentDescription("輕點計數", substring = true)).performTouchInput {
            down(center)
            moveBy(androidx.compose.ui.geometry.Offset(6f, -40f))
            up()
        }
        rule.waitUntil(10_000) { todayCount(first) == 1 }
    }
}
