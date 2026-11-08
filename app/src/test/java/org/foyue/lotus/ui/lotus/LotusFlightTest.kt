package org.foyue.lotus.ui.lotus

import org.junit.Assert.assertEquals
import org.junit.Test

class LotusFlightTest {
    @Test
    fun itStaysOnThePageUntilThePageReachesTheBar() {
        assertEquals(0f, flightOf(heroTop = 300f, listTop = 200f, heroHeight = 500f), 0f)
        assertEquals(0f, flightOf(heroTop = 200f, listTop = 200f, heroHeight = 500f), 0f)
    }

    @Test
    fun itIsInTheBarBeforeItsPlaceHasGoneBy() {
        assertEquals(1f, flightOf(heroTop = 200f - 350f, listTop = 200f, heroHeight = 500f), 1e-4f)
        assertEquals(1f, flightOf(heroTop = -900f, listTop = 200f, heroHeight = 500f), 0f)
    }

    @Test
    fun theEndsOfTheFlightAreTheBigAndTheSmallChild() {
        val hero = LotusFrame.whole(660f, 528f)
        val onPage = flightFrame(1080f, 660f, 528f, heroTop = 400f, barTop = 60f, barSize = 144f, gone = 0f)
        assertEquals(hero.scale, onPage.frame.scale, 1e-4f)
        assertEquals(400f + hero.top, onPage.frame.top, 1e-3f)
        assertEquals(1f, onPage.flower, 0f)

        val bar = LotusFrame.bust(144f, 144f)
        val inBar = flightFrame(1080f, 660f, 528f, heroTop = 400f, barTop = 60f, barSize = 144f, gone = 1f)
        assertEquals(bar.scale, inBar.frame.scale, 1e-4f)
        assertEquals(60f + bar.top, inBar.frame.top, 1e-3f)
        assertEquals((1080f - 144f) / 2f + bar.left, inBar.frame.left, 1e-3f)
        assertEquals(SMALL_FLOWER, inBar.flower, 1e-4f)
        // In the bar the bust fades out at its own foot, and on the page nothing fades.
        assertEquals(60f + 144f * BUST_FADE_TO, inBar.fadeTo, 1e-2f)
        assertEquals(Float.MAX_VALUE, onPage.fadeFrom, 0f)
    }
}

class SmallFigureArrivesTest {
    private fun quietOnArriving(minute: Int): Boolean {
        val s = LotusStage(frugal = true)
        s.arriveAt(minute)
        return !s.wantsFrames
    }

    @Test
    fun aNewSmallFigureAsksForNoFramesWhateverTheHour() {
        listOf(30, 300, 720, 19 * 60, 23 * 60).forEach { assertEquals("minute $it", true, quietOnArriving(it)) }
    }
}
