package org.foyue.lotus.feature.journal

import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.core.today
import org.junit.After
import org.junit.Assert.assertEquals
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

    @After
    fun cleanUp() = runBlocking {
        val today = container.time.today()
        container.agenda.occurrences(today, today).first()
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
        box.assertIsOn()

        val today = container.time.today()
        rule.waitUntil(5_000) {
            runBlocking { container.agenda.occurrences(today, today).first().any { it.item.title == title && it.done } }
        }
        val saved = runBlocking { container.agenda.occurrences(today, today).first().single { it.item.title == title } }
        assertEquals(true, saved.done)
    }
}
