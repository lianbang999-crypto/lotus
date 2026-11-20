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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.R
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

    /**
     * However many handfuls are picked, they stand in one place under the jar, inside the stall and a finger wide, and
     * a tap there takes the last one back out; the stall keeps its height.
     */
    private fun takeOneBack(width: Int, picked: Int) {
        val picks = mutableStateOf(List(picked) { Pick("food-$it", FOOD_ITEM) })
        val removed = mutableListOf<String>()
        rule.setContent {
            LotusTheme(dark = false) {
                Box(Modifier.width(width.dp).testTag("stall")) {
                    Stall(
                        tones = Tones(false), foodPrice = 1, waiting = emptyList(), day = PondDay(feeds = 1),
                        buying = Buying.Idle, cart = picks.value, picks = 0 to "", still = true,
                        onPick = {}, onPail = {},
                        onUnpick = { id -> removed += id; picks.value = picks.value.filterNot { it.id == id } },
                    )
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val out = context.getString(R.string.pond_unpick, context.getString(R.string.pond_cart_food))
        val place = rule.onNodeWithContentDescription(out)
        place.assertIsDisplayed()
        val bounds = place.fetchSemanticsNode().boundsInRoot
        val stall = rule.onNodeWithTag("stall").fetchSemanticsNode().boundsInRoot
        assertTrue("The handfuls picked must stay inside the stall",
            bounds.left >= stall.left && bounds.right <= stall.right && bounds.top >= stall.top && bounds.bottom <= stall.bottom)
        val density = context.resources.displayMetrics.density
        assertTrue("A finger wide", bounds.height >= 48 * density - 1 && bounds.width >= 48 * density - 1)
        java.io.File(context.cacheDir, "pond-market-$width-$picked.png").outputStream().use {
            rule.onNodeWithTag("stall").captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        place.performTouchInput { click() }
        rule.runOnIdle {
            assertEquals(listOf("food-${picked - 1}"), removed)
            assertEquals(picked - 1, picks.value.size)
        }
    }

    @Test fun oneHandfulOnANarrowPhone() = takeOneBack(320, 1)
    @Test fun manyHandfulsOnANarrowPhone() = takeOneBack(320, 40)
    @Test fun manyHandfulsOnARegularPhone() = takeOneBack(360, 40)
}
