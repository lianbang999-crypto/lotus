package org.foyue.lotus.feature.chat

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LotusApp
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
        // 蓮寶's sentences follow the day, which it reads from the app's own store.
        val container = (ApplicationProvider.getApplicationContext<Context>() as LotusApp).container
        rule.setContent {
            CompositionLocalProvider(LocalAppContainer provides container) {
                LotusTheme(dark = false) { Suggestions(Agent.Lotus, onSuggest = { put = it }, hour = 14) }
            }
        }
        // A different three each day: the first of the day's turn is always among them, after any line about today.
        val day = container.time.now().toLocalDate().toEpochDay()
        val sentence = ApplicationProvider.getApplicationContext<Context>().getString(lotusSuggestions(14, day).first())
        rule.onNodeWithText(sentence).performClick()
        assertEquals(sentence, put)
    }
}
