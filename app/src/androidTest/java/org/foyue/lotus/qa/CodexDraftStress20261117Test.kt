package org.foyue.lotus.qa

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A configuration recreation must keep the words currently being edited, not just a closed draft. */
@RunWith(AndroidJUnit4::class)
class CodexDraftStress20261117Test {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @Test fun recreationKeepsTheLatestQuickAddWords() {
        rule.onNodeWithContentDescription("手帳").performClick()
        rule.onNodeWithContentDescription("新增").performClick()
        val words = "QA_RECREATE_LATEST_WORDS"
        rule.onNodeWithContentDescription("記下什麼…").performTextReplacement(words)
        rule.activityRule.scenario.recreate()
        rule.waitForIdle()
        if (rule.onAllNodesWithContentDescription("記下什麼…").fetchSemanticsNodes().isEmpty()) {
            rule.onNodeWithContentDescription("新增").performClick()
        }
        val kept = rule.onNodeWithContentDescription("記下什麼…").fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        println("STRESS recreation expected=$words actual=$kept")
        assertEquals("The current unsaved words must survive activity recreation", words, kept)
    }
}
