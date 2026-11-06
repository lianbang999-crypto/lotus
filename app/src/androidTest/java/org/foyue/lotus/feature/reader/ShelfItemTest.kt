package org.foyue.lotus.feature.reader

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.corpus.BookInfo
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A book on the shelf: TalkBack hears its whole name, a tap opens it, and only a downloaded one can be taken off. */
@RunWith(AndroidJUnit4::class)
class ShelfItemTest {
    @get:Rule
    val rule = createComposeRule()

    private val title = "佛說阿彌陀經（新加坡）"
    private var opened = 0
    private val removed = mutableStateOf(0)

    private fun show(state: BookState) {
        rule.setContent {
            LotusTheme {
                ShelfItem(
                    ShelfBook(BookInfo("b", "daan", title, "", 10, 0), state),
                    Modifier.width(96.dp),
                    onOpen = { opened++ },
                    onRemove = { removed.value++ },
                )
            }
        }
    }

    @Test
    fun aTapOpensTheBookAndItIsNamedInFull() {
        show(BookState.Here(downloaded = false))
        val book = rule.onNodeWithContentDescription(title)
        book.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        book.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun aDownloadedBookOffersToBeTakenOff() {
        show(BookState.Here(downloaded = true))
        rule.onNodeWithContentDescription(title).performTouchInput { longClick() }
        rule.onNodeWithText("移除", substring = true).performClick()
        rule.runOnIdle { assertEquals(1, removed.value) }
    }
}
