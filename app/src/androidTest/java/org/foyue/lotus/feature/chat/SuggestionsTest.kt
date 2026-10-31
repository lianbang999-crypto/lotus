package org.foyue.lotus.feature.chat

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The empty main conversation introduces nothing: it offers a few things to say. */
@RunWith(AndroidJUnit4::class)
class SuggestionsTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun aSentenceToTryGoesIntoTheInput() {
        var put: String? = null
        rule.setContent { LotusTheme(dark = false) { Suggestions(Agent.Lotus, onSuggest = { put = it }, hour = 14) } }
        rule.onNodeWithText("這週我念了多少佛號？").performClick()
        assertEquals("這週我念了多少佛號？", put)
    }
}
