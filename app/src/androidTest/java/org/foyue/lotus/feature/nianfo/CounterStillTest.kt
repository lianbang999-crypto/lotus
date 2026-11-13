package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The counter's lotus drawn still and small, as the shop shows it: something must be on it. */
@RunWith(AndroidJUnit4::class)
class CounterStillTest {
    @get:Rule
    val rule = createComposeRule()

    private fun drawn(dark: Boolean, animate: Boolean): Int {
        rule.setContent {
            LotusTheme(dark = dark) {
                Box(Modifier.size(88.dp).background(Color.Magenta).testTag("still")) {
                    val stage = remember { CounterStage().also { it.setCount(108 * 2 + 60) } }
                    CounterCanvas(stage, CounterMode.Lotus, animate = animate, modifier = Modifier.fillMaxSize().padding(6.dp))
                }
            }
        }
        rule.waitForIdle()
        // The art is painted off the main thread, which the test's idling does not see.
        Thread.sleep(1_500)
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
        val pixels = rule.onNodeWithTag("still").captureToImage().toPixelMap()
        var n = 0
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) if (pixels[x, y] != Color.Magenta) n++
        return n
    }

    @Test
    fun stillLotusIsDrawnLight() {
        val n = drawn(dark = false, animate = false)
        assertTrue("only $n pixels drawn", n > 1000)
    }

    @Test
    fun stillLotusIsDrawnDark() {
        val n = drawn(dark = true, animate = false)
        assertTrue("only $n pixels drawn", n > 1000)
    }

    @Test
    fun movingLotusIsDrawn() {
        val n = drawn(dark = false, animate = true)
        assertTrue("only $n pixels drawn", n > 1000)
    }
}
