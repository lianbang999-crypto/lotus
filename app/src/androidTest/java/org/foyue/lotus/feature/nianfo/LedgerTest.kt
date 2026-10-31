package org.foyue.lotus.feature.nianfo

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The 功過格 row on the 功課 page and the dialog that puts a bean down. */
@RunWith(AndroidJUnit4::class)
class LedgerTest {
    @get:Rule
    val rule = createComposeRule()

    private fun bean(type: RecordType, at: Long) =
        Record(id = "b$at", type = type.id, date = "2026-10-31", aiReadable = false, createdAt = at, updatedAt = at)

    @Test
    fun aBeanIsPutDownFromItsButton() {
        var asked: Boolean? = null
        rule.setContent { LotusTheme(dark = false) { LedgerRow(emptyList(), onBean = { asked = it }, onOpen = {}, onHide = {}) } }
        rule.onNodeWithText("白豆記善，黑豆記過").assertIsDisplayed()
        rule.onNodeWithContentDescription("放一顆黑豆").performClick()
        assertEquals(false, asked)
        rule.onNodeWithContentDescription("放一顆白豆").performClick()
        assertEquals(true, asked)
    }

    @Test
    fun todaysBeansAreShownNotScored() {
        val beans = listOf(bean(RecordType.Merit, 1), bean(RecordType.Fault, 2), bean(RecordType.Merit, 3))
        rule.setContent { LotusTheme(dark = false) { LedgerRow(beans, onBean = {}, onOpen = {}, onHide = {}) } }
        // Drawn as beans; only TalkBack hears how many of each.
        rule.onNodeWithContentDescription("今天放了白豆 2 顆、黑豆 1 顆").assertIsDisplayed()
        rule.onNodeWithText("白豆記善，黑豆記過").assertDoesNotExist()
    }

    @Test
    fun aLineMayGoWithTheBean() {
        var put: String? = null
        rule.setContent { LotusTheme(dark = false) { BeanDialog(white = true, onPut = { put = it }, onDismiss = {}) } }
        rule.onNodeWithText("一句話，可不寫").performTextInput("  讓座給老人家 ")
        rule.onNodeWithText("放下").performClick()
        assertEquals("讓座給老人家", put)
    }

    @Test
    fun cancellingPutsNothingDown() {
        var put: String? = null
        var gone = false
        rule.setContent { LotusTheme(dark = false) { BeanDialog(white = false, onPut = { put = it }, onDismiss = { gone = true }) } }
        rule.onNodeWithText("取消").performClick()
        assertNull(put)
        assertEquals(true, gone)
    }
}
