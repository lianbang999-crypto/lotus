package org.foyue.lotus.feature.pond

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The stall drawn in the states food is bought in, saved to the app's cache as food-*.png for looking at: this
 * asserts nothing, it is how the stall's art is checked by eye on a throwaway emulator.
 */
@RunWith(AndroidJUnit4::class)
class PondFoodShots {
    @get:Rule val rule = createComposeRule()

    private fun shot(
        name: String,
        dark: Boolean,
        day: PondDay,
        waiting: List<String>,
        cart: List<Pick>,
        width: Int = 360,
        pouring: Long = -1,
    ) {
        if (pouring >= 0) rule.mainClock.autoAdvance = false
        rule.setContent {
            LotusTheme(dark = dark) {
                Box(Modifier.width(width.dp).background(Lotus.colors.paper).testTag("stall")) {
                    Stall(
                        tones = Tones(dark), foodPrice = 1, waiting = waiting, day = day,
                        buying = Buying.Idle, cart = cart, picks = if (pouring >= 0) 1 to FOOD_ITEM else 0 to "", still = pouring < 0,
                        onPick = {}, onPail = {}, onUnpick = {},
                    )
                }
            }
        }
        if (pouring >= 0) rule.mainClock.advanceTimeBy(pouring)
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        java.io.File(context.cacheDir, "food-$name.png").outputStream().use {
            rule.onNodeWithTag("stall").captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private val koi = Species.entries.first().sample.key
    private fun food(n: Int) = List(n) { Pick("f$it", FOOD_ITEM) }

    @Test fun fresh() = shot("fresh", false, PondDay(), emptyList(), emptyList())
    @Test fun usedUp() = shot("used", false, PondDay(pails = 3, feeds = 3), emptyList(), emptyList())
    @Test fun threePicked() = shot("three", false, PondDay(feeds = 3, boughtFood = 1), listOf(koi, koi), food(2) + Pick("k", koi))
    @Test fun manyPicked() = shot("many", false, PondDay(feeds = 1), emptyList(), food(12))
    @Test fun narrow() = shot("narrow", false, PondDay(feeds = 2), listOf(koi), food(2), width = 320)
    @Test fun pouring() = shot("pouring", false, PondDay(feeds = 3), emptyList(), food(1), pouring = 220)
    @Test fun threePickedDark() = shot("three-dark", true, PondDay(feeds = 3, boughtFood = 1), listOf(koi, koi), food(2) + Pick("k", koi))

    /** The map's small stall and the pond's jar seen from above, which carry the same food. */
    @Test fun smallOnes() {
        rule.setContent {
            LotusTheme(dark = false) {
                Row(Modifier.background(Lotus.colors.paper).testTag("stall")) {
                    Canvas(Modifier.size(120.dp)) { scale(density * 2.4f, density * 2.4f, Offset.Zero) { pictureMarket(Tones(false), true) } }
                    Canvas(Modifier.size(120.dp)) { scale(density * 2.4f, density * 2.4f, Offset.Zero) { translate(25f, 25f) { paintJar(Tones(false)) } } }
                }
            }
        }
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        java.io.File(context.cacheDir, "food-small.png").outputStream().use {
            rule.onNodeWithTag("stall").captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
