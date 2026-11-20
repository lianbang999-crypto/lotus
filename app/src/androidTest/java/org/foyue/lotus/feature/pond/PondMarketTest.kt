package org.foyue.lotus.feature.pond

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PondMarketTest {
    @get:Rule val rule = createComposeRule()

    private fun removeTheLastHandful(width: Int) {
        val picks = mutableStateOf(List(40) { Pick("food-$it", FOOD_ITEM) })
        val removed = mutableListOf<String>()
        rule.setContent {
            LotusTheme(dark = false) {
                Box(Modifier.width(width.dp).testTag("stall")) {
                    Stall(
                        tones = Tones(false), foodPrice = 1, waiting = emptyList(), day = PondDay(),
                        buying = Buying.Idle, cart = picks.value, picks = 0 to "", still = true,
                        onPick = {}, onPail = {},
                        onUnpick = { id -> removed += id; picks.value = picks.value.filterNot { it.id == id } },
                    )
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = context.getString(org.foyue.lotus.R.string.pond_unpick,
            context.getString(org.foyue.lotus.R.string.pond_cart_food))
        val last = rule.onAllNodesWithContentDescription(out)[39]
        last.performScrollTo().assertIsDisplayed()
        val bounds = last.fetchSemanticsNode().boundsInRoot
        val stall = rule.onNodeWithTag("stall").fetchSemanticsNode().boundsInRoot
        assertTrue("The whole handful must stay inside the stall",
            bounds.left >= stall.left && bounds.right <= stall.right && bounds.top >= stall.top && bounds.bottom <= stall.bottom)
        java.io.File(context.cacheDir, "pond-market-$width.png").outputStream().use {
            rule.onNodeWithTag("stall").captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        last.performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(listOf("food-39"), removed)
            assertEquals(39, picks.value.size)
        }
    }

    @Test fun manyHandfulsStayReachableOnANarrowPhone() = removeTheLastHandful(320)
    @Test fun manyHandfulsStayReachableOnARegularPhone() = removeTheLastHandful(360)
}
