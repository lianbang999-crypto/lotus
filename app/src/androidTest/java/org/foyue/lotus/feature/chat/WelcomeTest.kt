package org.foyue.lotus.feature.chat

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WelcomeTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun namesTheFourPagesAndATapOpensOne() {
        var opened: Tab? = null
        rule.setContent { LotusTheme(dark = false) { Welcome(onTab = { opened = it }, onSuggest = {}) } }
        listOf("蓮寶", "功課", "手帳").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("念佛計數與每天的定課").performClick()
        assertEquals(Tab.Nianfo, opened)
    }

    @Test
    fun aSentenceToTryGoesIntoTheInput() {
        var put: String? = null
        rule.setContent { LotusTheme(dark = false) { Welcome(onTab = {}, onSuggest = { put = it }) } }
        rule.onNodeWithText("這週我念了多少佛號？").performClick()
        assertEquals("這週我念了多少佛號？", put)
    }
}
