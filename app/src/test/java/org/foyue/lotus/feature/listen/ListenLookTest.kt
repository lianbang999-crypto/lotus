package org.foyue.lotus.feature.listen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenLookTest {
    @Test
    fun aLookNotKnownIsPlain() {
        assertEquals(ListenLook.Plain, ListenLook.of(null))
        assertEquals(ListenLook.Plain, ListenLook.of("something-later"))
        assertEquals(ListenLook.Dunhuang, ListenLook.of("dunhuang"))
        // The keys are kept: what a phone has stored must still read the same.
        assertEquals(setOf("dunhuang", "plain"), ListenLook.entries.map { it.key }.toSet())
    }

    @Test
    fun theStripStaysInsideThePaintingAsItDrifts() {
        for (drift in listOf(-1f, -0.5f, 0f, 0.5f, 1f)) {
            val (at, size) = stripOf(1536, 640, MURAL_ASPECT, drift)
            assertTrue(at.x >= 0 && at.y >= 0)
            assertTrue(at.x + size.width <= 1536)
            assertTrue(at.y + size.height <= 640)
            assertEquals(MURAL_ASPECT, size.width.toFloat() / size.height, 0.02f)
        }
        // Still, it rests in the middle; drifting, it goes as far as either side.
        val (middle, shown) = stripOf(1536, 640, MURAL_ASPECT, 0f)
        assertTrue(kotlin.math.abs((1536 - shown.width) / 2 - middle.x) <= 1)
        assertEquals(0, stripOf(1536, 640, MURAL_ASPECT, -1f).first.x)
        assertTrue(kotlin.math.abs(1536 - shown.width - stripOf(1536, 640, MURAL_ASPECT, 1f).first.x) <= 1)
    }

    @Test
    fun aPaintingTooShortForTheStripIsShownByItsHeight() {
        val (at, size) = stripOf(1000, 300, MURAL_ASPECT, 0f)
        assertEquals(300, size.height)
        assertEquals(0, at.y)
        assertTrue(at.x + size.width <= 1000)
    }

    @Test
    fun everyWatchHasItsPaintingAndEveryLabelItsName() {
        assertEquals(6, WATCH_MURALS.size)
        assertEquals(6, WATCH_MURALS.toSet().size)
        assertEquals(Label.entries.size, Label.entries.map(::paintingName).toSet().size)
    }
}
