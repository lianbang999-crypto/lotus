package org.foyue.lotus.feature.nianfo

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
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
import org.foyue.lotus.data.PracticeId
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
    // The name is what the screen shows; the counts hang on the 功課's own id.
    private val firstId = PracticeId.of(first)
    private val secondId = PracticeId.of(second)
    private var chosen = ""
    private var step = 1
    private var byWord = false

    @Before
    fun setUp(): Unit = runBlocking {
        val before = c.settings.counter.first()
        chosen = before.practice
        step = before.step
        byWord = before.byWord
        c.settings.addPractice(first, PracticeUnit.Sheng)
        c.settings.addPractice(second, PracticeUnit.Sheng)
        c.settings.setPractice(firstId)
        c.settings.setGoal(firstId, 1)
        // One 聲 a tap, whatever the phone was left on: with 一字一下 a tap is one word of the name and
        // counts nothing until the last, and a step of ten counts ten. Either is right on the page, and
        // would leave every count below waiting for a number the page rightly never writes.
        c.settings.setStep(1)
        Unit
    }

    @After
    fun tearDown(): Unit = runBlocking {
        val today = c.time.today()
        c.counter.correct(firstId, today, 0)
        c.counter.correct(secondId, today, 0)
        c.settings.setPractice(chosen)
        c.settings.removePractice(firstId)
        c.settings.removePractice(secondId)
        // The phone's own way of counting, given back as it was.
        c.settings.setStep(step)
        if (byWord) c.settings.setByWord()
        Unit
    }

    /** What the tests count on: one tap, one 聲. */
    @Test
    fun aTapIsOneShengWhileTheTestsRun() {
        val s = runBlocking { c.settings.counter.first() }
        assertEquals(1, s.tapCounts)
        assertEquals(1, s.tapsPerCount)
    }

    private fun show() = rule.setContent {
        LotusTheme(dark = false) {
            CompositionLocalProvider(LocalAppContainer provides c) { NianfoScreen(onBack = {}, onOpenArticle = {}) }
        }
    }

    private fun shows(text: String) = rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun tap() = rule.onNode(hasContentDescription("輕點計數", substring = true)).performClick()

    private fun hasUndoButton() = rule.onAllNodes(hasContentDescription("撤銷上一次")).fetchSemanticsNodes().isNotEmpty()

    private fun todayCount(practice: String) = runBlocking { c.counter.todayByPractice.first()[practice] ?: 0 }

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
        assertEquals(2, todayCount(firstId))
    }

    @Test
    fun undoTakesBackTheChosenPhrasesCountNotTheLastOneMade() {
        show()
        rule.waitUntil(10_000) { shows(first) }
        tap()
        rule.waitUntil(10_000) { todayCount(firstId) == 1 }
        runBlocking { c.settings.setPractice(secondId) }
        rule.waitUntil(10_000) { shows(second) }
        tap()
        rule.waitUntil(10_000) { todayCount(secondId) == 1 }
        runBlocking { c.settings.setPractice(firstId) }
        rule.waitUntil(10_000) { shows(first) }

        // 撤銷 is on the sheet the 功課's name opens; the bar's own fades a little after a count.
        openSheet(first)
        rule.onNodeWithText("撤銷上一次").performClick()
        rule.waitUntil(10_000) { todayCount(firstId) == 0 }
        assertEquals(1, todayCount(secondId))
    }

    @Test
    fun takingBackShowsAfterATapAndThenGoes() {
        show()
        rule.waitUntil(10_000) { shows(first) }
        assertTrue(!hasUndoButton())
        tap()
        rule.waitUntil(10_000) { todayCount(firstId) == 1 && hasUndoButton() }
        rule.onNodeWithContentDescription("撤銷上一次").performClick()
        rule.waitUntil(10_000) { todayCount(firstId) == 0 }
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
        assertEquals(0, todayCount(firstId))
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
        rule.waitUntil(10_000) { todayCount(firstId) == 3 }
    }

    /** Opens the paper sheet the 功課's name carries: the ways of counting, 改數目 and 撤銷. */
    private fun openSheet(name: String) = rule.onNode(hasText(name) and hasClickAction()).performClick()

    /**
     * A thumb drawn sideways turns nothing: the ways of counting are chosen on the sheet the
     * name opens. It is taken as a tap, so no count is lost to a thumb that wanders.
     */
    @Test
    fun aThumbDrawnSidewaysTurnsNothingAndStillCounts() {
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
        rule.waitUntil(10_000) { todayCount(firstId) == 1 }
        assertEquals(org.foyue.lotus.data.CounterMode.Mala, runBlocking { c.settings.counter.first().mode })
        runBlocking { c.settings.setCounterMode(before.mode) }
    }

    /**
     * A 功課 keeps the unit it was counted in. A name written again comes to the id it had before, so
     * it finds its old number: were the unit written over, 16 聲 counted before would be read as 16 遍 after.
     */
    @Test
    fun aNameWrittenAgainKeepsTheUnitItsCountsWereMadeIn() {
        runBlocking {
            c.counter.recite(firstId, 16)
            rule.waitUntil(10_000) { todayCount(firstId) == 16 }
            c.settings.removePractice(firstId)
            c.settings.addPractice(first, PracticeUnit.Bian)
            val s = c.settings.counter.first()
            assertEquals(firstId, s.practice)
            assertEquals(PracticeUnit.Sheng, s.unitOf(firstId))
            assertEquals(16, todayCount(firstId))
            // A 功課 never counted takes the unit it is given.
            val fresh = "測試丙" + UUID.randomUUID().toString().take(6)
            c.settings.addPractice(fresh, PracticeUnit.Bian)
            assertEquals(PracticeUnit.Bian, c.settings.counter.first().unitOf(PracticeId.of(fresh)))
            c.settings.removePractice(PracticeId.of(fresh))
            c.settings.setPractice(firstId)
        }
    }

    /** A 功課 written otherwise is the same 功課: its name changes on the screen, its number does not. */
    @Test
    fun aNameWrittenOtherwiseKeepsItsNumber() {
        runBlocking {
            c.counter.recite(firstId, 9)
            rule.waitUntil(10_000) { todayCount(firstId) == 9 }
            val other = "測試丁" + UUID.randomUUID().toString().take(6)
            c.settings.renamePractice(firstId, other)
            val s = c.settings.counter.first()
            assertEquals(other, s.nameOf(firstId))
            assertEquals(firstId, s.practice)
            assertEquals(9, todayCount(firstId))
            c.settings.renamePractice(firstId, first)
        }
    }

    /**
     * 一字一下: a tap to each word of the name, one 聲 at its last word. The name here is nine words
     * (測試甲 and six letters or digits), so eight taps write nothing and the ninth writes one; no tap is lost.
     */
    @Test
    fun oneWordToATapCountsAtTheNamesLastWord() {
        runBlocking { c.settings.setByWord() }
        show()
        rule.waitUntil(10_000) { shows(first) }
        assertEquals(9, runBlocking { c.settings.counter.first().tapsPerCount })
        val page = rule.onNode(hasContentDescription("輕點計數", substring = true))
        page.performTouchInput { repeat(8) { down(center); advanceEventTime(30); up(); advanceEventTime(30) } }
        rule.waitForIdle()
        Thread.sleep(500)
        assertEquals(0, todayCount(firstId))
        page.performTouchInput { down(center); advanceEventTime(30); up() }
        rule.waitUntil(10_000) { todayCount(firstId) == 1 }
        page.performTouchInput { repeat(9) { down(center); advanceEventTime(30); up(); advanceEventTime(30) } }
        rule.waitUntil(10_000) { todayCount(firstId) == 2 }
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
        rule.waitUntil(10_000) { todayCount(firstId) == 1 }
    }
}
