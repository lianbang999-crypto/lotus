package org.foyue.lotus.feature.listen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.foyue.lotus.ui.theme.LotusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The discs of 聽 are drawn in code: something must be on them, the hole must be a hole, and no two series the same. */
@RunWith(AndroidJUnit4::class)
class DiscDrawTest {
    @get:Rule
    val rule = createComposeRule()

    private val res get() = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.resources

    @Test
    fun aRecordIsRoundWithAHoleInIt() {
        val image = DiscImages.record(res, recordDesign("amtj", "讲经", 7), 200).toPixelMap()
        assertEquals("the corner is outside the record", 0f, image[2, 2].alpha, 0f)
        assertEquals("the middle is the hole it turns on", 0f, image[100, 100].alpha, 0f)
        assertEquals("the vinyl is painted", 1f, image[100, 8].alpha, 0.01f)
        assertEquals("the label is painted", 1f, image[100, 70].alpha, 0.01f)
    }

    @Test
    fun everyLabelIsPainted() {
        for (label in Label.entries) {
            val image = DiscImages.label(res, label)
            assertTrue("${label.name} is ${image.width} wide", image.width >= 256)
        }
    }

    @Test
    fun twoKindsDoNotShareARecord() {
        val a = DiscImages.record(res, recordDesign("amtj", "讲经", 7), 120).toPixelMap()
        val b = DiscImages.record(res, recordDesign("jtbw", "问答", 151), 120).toPixelMap()
        var differ = 0
        for (x in 0 until 120 step 3) for (y in 0 until 120 step 3) if (a[x, y] != b[x, y]) differ++
        assertTrue("only $differ points differ", differ > 200)
    }

    private fun albumDrawn(dark: Boolean): Int {
        rule.setContent {
            LotusTheme(dark = dark) {
                Box(Modifier.size(200.dp).background(Color.Magenta).testTag("album"), contentAlignment = Alignment.Center) {
                    RoundCover(recordDesign("gjszs", "讲经", 43), 124.dp)
                }
            }
        }
        rule.waitForIdle()
        val pixels = rule.onNodeWithTag("album").captureToImage().toPixelMap()
        var n = 0
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) if (pixels[x, y] != Color.Magenta) n++
        return n
    }

    @Test
    fun aRoundCoverIsDrawnLight() {
        val n = albumDrawn(dark = false)
        assertTrue("only $n pixels drawn", n > 5_000)
    }

    @Test
    fun aRoundCoverIsDrawnDark() {
        val n = albumDrawn(dark = true)
        assertTrue("only $n pixels drawn", n > 5_000)
    }

    @Test
    fun aDiscLyingStillOnTheStageIsDrawn() {
        rule.setContent {
            LotusTheme(dark = false) {
                Box(Modifier.size(120.dp).background(Color.Magenta).testTag("disc")) {
                    val stage = remember { DiscStage() }
                    SpinningDisc(recordDesign("amtj", "讲经", 7), 120.dp, stage, playing = false)
                }
            }
        }
        rule.waitForIdle()
        val pixels = rule.onNodeWithTag("disc").captureToImage().toPixelMap()
        assertNotEquals(Color.Magenta, pixels[pixels.width / 2, pixels.height / 5])
    }
}
