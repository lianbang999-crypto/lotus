package org.foyue.lotus.ui.components

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.foyue.lotus.ui.beadRadius
import org.foyue.lotus.ui.guruRadius
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LotusMenuTest {
    private val rows = listOf(
        MenuRowPlace(100f, 200f, 300f, 248f),
        MenuRowPlace(100f, 248f, 300f, 296f),
    )

    private fun touch() = MenuTouch(16f).apply { down(280f, 100f) }

    @Test
    fun aTapLeavesTheMenuUp() {
        val t = touch()
        t.move(281f, 100f, up = true, rows)
        assertEquals(MenuRelease.Stay, t.up(282f, 101f, up = true, rows))
    }

    @Test
    fun sliddenToARowChoosesIt() {
        val t = touch()
        assertEquals(1, t.move(200f, 270f, up = true, rows))
        assertEquals(MenuRelease.Choose(1), t.up(200f, 270f, up = true, rows))
    }

    @Test
    fun aQuickFingerWithOneMoveOrNoneStillChooses() {
        // The menu came up while the finger was already moving, or the whole slide came with the lifting.
        assertEquals(MenuRelease.Choose(0), touch().up(200f, 220f, up = true, rows))
    }

    @Test
    fun letGoElsewhereNothingIsChosen() {
        val t = touch()
        assertEquals(-1, t.move(20f, 900f, up = true, rows))
        assertEquals(MenuRelease.Away, t.up(20f, 900f, up = true, rows))
    }

    @Test
    fun comingBackToTheButtonAfterSlidingIsAwayNotATap() {
        val t = touch()
        t.move(200f, 270f, up = true, rows)
        t.move(280f, 100f, up = true, rows)
        assertEquals(MenuRelease.Away, t.up(280f, 100f, up = true, rows))
    }

    @Test
    fun aFingerWanderingBeforeTheMenuIsUpIsNoSlide() {
        // A long press: the finger may have drifted while it held, over what is now a row.
        val t = MenuTouch(16f).apply { down(195f, 265f) }
        assertEquals(-1, t.move(200f, 270f, up = false, rows))
        assertEquals(-1, t.move(201f, 271f, up = true, rows))
        assertEquals(MenuRelease.Stay, t.up(202f, 272f, up = true, rows))
    }

    @Test
    fun nothingCountsWithTheMenuDown() {
        assertEquals(MenuRelease.Stay, touch().up(200f, 270f, up = false, rows))
    }

    @Test
    fun aNewFingerStartsAfresh() {
        val t = touch()
        t.move(200f, 270f, up = true, rows)
        t.down(200f, 270f)
        t.move(200f, 270f, up = true, rows)
        assertEquals(MenuRelease.Stay, t.up(200f, 270f, up = true, rows))
    }

    @Test
    fun theLastRowsFootBelongsToNoRow() {
        assertEquals(-1, touch().move(200f, 296f, up = true, rows))
    }

    private val window = IntSize(1000, 2000)
    private val card = IntSize(400, 600)

    private fun place(anchor: IntRect, direction: LayoutDirection = LayoutDirection.Ltr, x: Int = 0, y: Int = 0) =
        menuPlace(anchor, window, direction, card, x, y, margin = 20)

    @Test
    fun aButtonAtTheRightHangsFromItsRightEdge() {
        assertEquals(IntOffset(980 - 400, 120), place(IntRect(900, 40, 980, 120)))
    }

    @Test
    fun aButtonAtTheLeftHangsFromItsLeftEdge() {
        assertEquals(IntOffset(40, 120), place(IntRect(40, 40, 120, 120)))
    }

    @Test
    fun inRightToLeftTheSidesTurn() {
        assertEquals(IntOffset(980 - 400, 120), place(IntRect(900, 40, 980, 120), LayoutDirection.Rtl))
        assertEquals(IntOffset(40, 120), place(IntRect(40, 40, 120, 120), LayoutDirection.Rtl))
    }

    @Test
    fun withNoRoomBelowItOpensOverTheButton() {
        assertEquals(1800 - 600, place(IntRect(40, 1800, 120, 1880)).y)
    }

    @Test
    fun anOffsetMovesItAsADropdownsDoes() {
        // A message's menu is lifted to where the finger is.
        assertEquals(IntOffset(100, 500), place(IntRect(0, 0, 300, 800), x = 100, y = -300))
    }

    @Test
    fun itAlwaysStaysOnTheScreen() {
        for (x in 0..900 step 50) for (y in 0..1900 step 50) {
            val at = place(IntRect(x, y, x + 100, y + 100))
            assertTrue("x at $x,$y", at.x >= 20 && at.x + card.width <= window.width - 20)
            assertTrue("y at $x,$y", at.y >= 20 && at.y + card.height <= window.height - 20)
        }
    }

    @Test
    fun itGrowsFromTheButton() {
        val anchor = IntRect(900, 40, 980, 120)
        val at = place(anchor)
        val origin = menuOrigin(anchor, at, card)
        assertEquals((940f - at.x) / 400f, origin.pivotFractionX, 0.001f)
        assertEquals(0f, origin.pivotFractionY, 0.001f)
    }

    @Test
    fun beadsLieAsTheyDidAtRestAndChosen() {
        for (k in 1 until 12) {
            assertEquals(1.3f, beadRadius(0f, k), 0.001f)
            assertEquals(1.65f, beadRadius(1f, k), 0.001f)
        }
        assertEquals(1.8f, guruRadius(0f), 0.001f)
        assertEquals(2.3f, guruRadius(1f), 0.001f)
    }

    @Test
    fun oneBeadGoesAheadOfTheNext() {
        assertTrue(beadRadius(0.3f, 1) > beadRadius(0.3f, 11))
    }
}
