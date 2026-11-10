package org.foyue.lotus.feature.chat

import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChoiceCardTest {
    @get:Rule
    val rule = createComposeRule()

    private val call = CallUi(
        id = "c1",
        name = RecordTools.CHOICES,
        arguments = """{"question":"幾點提醒你？","options":["早上七點","不用提醒"]}""",
        preview = null,
        state = CallState.Done,
        reason = null,
    )

    @Test
    fun aTapAnswersWithThatOption() {
        var sent: String? = null
        rule.setContent { LotusTheme(dark = false) { ChoiceCard(call, showQuestion = true, answered = null, onChoose = { sent = it }) } }
        rule.onNodeWithText("幾點提醒你？").assertIsDisplayed()
        rule.onNodeWithText("早上七點").performClick()
        assertEquals("早上七點", sent)
    }

    @Test
    fun onceAnsweredTheChoiceIsMarkedAndNothingTakesTaps() {
        rule.setContent { LotusTheme(dark = false) { ChoiceCard(call, showQuestion = false, answered = "早上七點", onChoose = null) } }
        rule.onNodeWithText("早上七點", useUnmergedTree = true).assertIsDisplayed()
        rule.onNode(androidx.compose.ui.test.hasText("早上七點").and(androidx.compose.ui.test.isSelected())).assertIsSelected().assertHasNoClickAction()
        rule.onNode(androidx.compose.ui.test.hasText("不用提醒")).assertHasNoClickAction()
    }
}
