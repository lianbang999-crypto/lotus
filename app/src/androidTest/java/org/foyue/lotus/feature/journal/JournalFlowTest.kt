package org.foyue.lotus.feature.journal

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasAnyChild
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.core.today
import org.foyue.lotus.data.RecordType
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

/**
 * Drives the real app on a device: add a to-do with the journal's 「＋」, see today's
 * drawer open on it, tick it, and check the tick reached the database.
 */
@RunWith(AndroidJUnit4::class)
class JournalFlowTest {
    @get:Rule
    val rule = createAndroidComposeRule<MainActivity>()

    private val title = "測試待辦 " + UUID.randomUUID().toString().take(6)
    private val container get() = (rule.activity.application as LotusApp).container

    /** The view is kept between runs; these begin on the month. */
    @Before
    fun onTheMonth() {
        runBlocking { container.settings.setJournalView("month") }
    }

    @After
    fun cleanUp() = runBlocking {
        val today = container.time.today()
        container.agenda.occurrences(today, today).first()
            .filter { it.item.title == title }
            .forEach { container.agenda.delete(it.item) }
        // And one on no day.
        container.agenda.undoneTodos().first()
            .filter { it.item.title == title }
            .forEach { container.agenda.delete(it.item) }
    }

    @Test
    fun addATodoThenTickItOnItsDay() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("新增").performClick()

        rule.onNodeWithContentDescription("記下什麼…").performTextInput(title)
        rule.onNodeWithContentDescription("保存").performClick()

        // Once stored it lands on its day in the month, which shows it, and nothing opens by itself.
        rule.waitUntil(5_000) { rule.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        // A tap on the day opens its drawer, which lists the to-do.
        rule.onAllNodesWithText(title, useUnmergedTree = true)[0].performClick()

        // The tick circle in this to-do's own row; the day may hold other to-dos.
        val tick = isToggleable() and hasParent(hasText(title, substring = true))
        rule.waitUntil(5_000) { rule.onAllNodes(tick).fetchSemanticsNodes().isNotEmpty() }
        val box = rule.onNode(tick)
        box.assertIsOff()
        box.performClick()
        // The circle follows what is stored, so it fills once the write is kept.
        rule.waitUntil(5_000) { runCatching { box.assertIsOn() }.isSuccess }

        val today = container.time.today()
        rule.waitUntil(5_000) {
            runBlocking { container.agenda.occurrences(today, today).first().any { it.item.title == title && it.done } }
        }
        val saved = runBlocking { container.agenda.occurrences(today, today).first().single { it.item.title == title } }
        assertEquals(true, saved.done)
    }

    private fun addAndOpen() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("新增").performClick()
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(title)
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun stored(): Boolean = runBlocking {
        val today = container.time.today()
        container.agenda.occurrences(today, today).first().any { it.item.title == title }
    }

    /** A finger across a row turns the day and deletes nothing; back again the row is there. */
    @Test
    fun aFingerAcrossTheDrawerTurnsTheDay() {
        addAndOpen()
        rule.onAllNodesWithText(title, useUnmergedTree = true)[0].performClick()
        val row = hasAnyChild(isToggleable()) and hasText(title, substring = true)
        rule.waitUntil(5_000) { rule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNode(row).performTouchInput { swipeLeft() }
        rule.waitUntil(5_000) { rule.onAllNodes(row).fetchSemanticsNodes().isEmpty() }
        assertEquals(true, stored())
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipe(Offset(100f, bottom - 400f), Offset(right - 100f, bottom - 400f), 200) }
        rule.waitUntil(5_000) { rule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(true, stored())
    }

    /** The day view is one column, and a finger across it goes to the next day and back. */
    @Test
    fun theDayViewTurnsDayByDay() {
        addAndOpen()
        rule.onNodeWithContentDescription("顯示方式", substring = true).performClick()
        rule.onNode(hasText("日") and hasClickAction()).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("全天").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodesWithText(title, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        // The pages either side stay composed, so it is what is on the screen that says.
        fun shown() = runCatching { rule.onNodeWithText(title, useUnmergedTree = true).assertIsDisplayed() }.isSuccess
        assertEquals(true, shown())
        rule.onRoot().performTouchInput { swipeLeft() }
        rule.waitUntil(5_000) { !shown() }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { swipeRight() }
        rule.waitUntil(5_000) { shown() }
    }

    /** Deleted from its editor a one-off goes at once, and the ↶ brings it back. */
    @Test
    fun aDeleteInTheEditorCanBeTakenBack() {
        addAndOpen()
        rule.onAllNodesWithText(title, useUnmergedTree = true)[0].performClick()
        val row = hasAnyChild(isToggleable()) and hasText(title, substring = true)
        rule.waitUntil(5_000) { rule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNode(row).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("刪除").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("刪除").performScrollTo().performClick()
        rule.waitUntil(5_000) { !stored() }
        rule.onNodeWithContentDescription("撤銷", substring = true).performClick()
        rule.waitUntil(5_000) { stored() }
    }

    /** A tap on an empty hour opens the sheet at that hour. */
    @Test
    fun anEmptyHourAddsThere() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("顯示方式", substring = true).performClick()
        rule.onNode(hasText("日") and hasClickAction()).performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("全天").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onRoot().performTouchInput { click(Offset(right / 2f, bottom - 500f)) }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("記下什麼…").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(title)
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(5_000) { stored() }
        val saved = runBlocking { container.agenda.occurrences(container.time.today(), container.time.today()).first().single { it.item.title == title } }
        assertEquals(RecordType.Event, saved.item.kind)
        assertEquals(true, saved.item.time != null)
    }

    /** The menu holds the list of what is not done. */
    @Test
    fun theMenuOpensTheListOfWhatIsNotDone() {
        addAndOpen()
        rule.onNodeWithContentDescription("顯示方式", substring = true).performClick()
        rule.onNodeWithText("待辦").performClick()
        val row = hasAnyChild(isToggleable()) and hasText(title, substring = true)
        rule.waitUntil(5_000) { rule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
    }

    /** The list of what is not done adds a to-do for no day, which shows there and on no day. */
    @Test
    fun theListAddsAToDoForNoDay() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("顯示方式", substring = true).performClick()
        rule.onNodeWithText("待辦").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("待辦").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithContentDescription("新增").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("記下什麼…").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(title)
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(5_000) { runBlocking { container.agenda.undoneTodos().first().any { it.item.title == title && it.item.undated } } }
        val row = hasAnyChild(isToggleable()) and hasText(title, substring = true)
        rule.waitUntil(5_000) { rule.onAllNodes(row).fetchSemanticsNodes().isNotEmpty() }
        val today = container.time.today()
        assertEquals(false, runBlocking { container.agenda.occurrences(today, today).first().any { it.item.title == title } })
    }

    /** Words the phone cannot place bring 蓮寶 to the sheet's grey line; nothing is sent unless it is tapped. */
    @Test
    fun wordsThePhoneCannotPlaceOffer蓮寶() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("新增").performClick()
        rule.onNodeWithContentDescription("記下什麼…").performTextInput("每週三共修")
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("交給蓮寶").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("記下什麼…").performTextClearance()
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(title)
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("交給蓮寶").fetchSemanticsNodes().isEmpty() }
    }

    /** The keyboard's return saves the line and leaves the sheet up for the next; one line says what was kept. */
    @Test
    fun returnKeepsTheSheetForTheNextLine() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("新增").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("記下什麼…").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(title)
        rule.onNodeWithContentDescription("記下什麼…").performImeAction()
        rule.waitUntil(5_000) { stored() }
        rule.waitUntil(5_000) { rule.onAllNodesWithText("記下了「$title」", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("記下什麼…").assertExists()
    }

    /** A day held down in the month opens the sheet on that day. */
    @Test
    fun holdingADayAddsOnIt() {
        rule.onNodeWithContentDescription("手帳").performClick()
        val day = container.time.today()
        val cell = hasContentDescription("${day.monthValue}月${day.dayOfMonth}日", substring = true) and hasClickAction()
        rule.waitUntil(5_000) { rule.onAllNodes(cell).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(cell)[0].performTouchInput { longClick() }
        rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("記下什麼…").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("記下什麼…").performTextInput(title)
        rule.onNodeWithContentDescription("保存").performClick()
        rule.waitUntil(5_000) { stored() }
    }

    /** The menu at the top right goes to the week and back to the month. */
    @Test
    fun theMenuGoesToTheWeekAndBack() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("顯示方式", substring = true).performClick()
        rule.onNodeWithText("週").performClick()
        // The week has its band of what has no hour.
        rule.waitUntil(5_000) { rule.onAllNodesWithText("全天").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("顯示方式", substring = true).performClick()
        rule.onNodeWithText("月").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("全天").fetchSemanticsNodes().isEmpty() }
    }
}
