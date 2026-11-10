package org.foyue.lotus.feature.nianfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageTouchTest {
    private val touch = PageTouch(far = 96f, outsideReach = 40f)

    @Test
    fun twoFingersInTurnAreTwoTaps() {
        touch.down(1, 100f, 100f)
        touch.down(2, 200f, 100f)
        assertTrue(touch.up(1, 100f, 100f, outside = false))
        touch.down(3, 100f, 100f)
        assertTrue(touch.up(2, 200f, 100f, outside = false))
        assertTrue(touch.up(3, 100f, 100f, outside = false))
    }

    @Test
    fun aThumbThatWandersStillCounts() {
        touch.down(1, 100f, 100f)
        assertEquals(PageMove.None, touch.move(1, 120f, 70f))
        assertTrue(touch.up(1, 120f, 70f, outside = false))
    }

    @Test
    fun drawnUpFarEnoughItEndsTheSittingOnceAndCountsNothing() {
        touch.down(1, 100f, 300f)
        assertEquals(PageMove.None, touch.move(1, 100f, 250f))
        assertEquals(PageMove.Pulled, touch.move(1, 100f, 190f))
        assertEquals(PageMove.None, touch.move(1, 100f, 100f))
        assertFalse(touch.up(1, 100f, 100f, outside = false))
    }

    @Test
    fun drawnClearlyUpAndLetGoShortItDoesNothingAtAll() {
        touch.down(1, 100f, 300f)
        assertEquals(PageMove.None, touch.move(1, 100f, 240f))
        assertFalse(touch.up(1, 100f, 240f, outside = false))
    }

    @Test
    fun acrossThePageItTurnsThePictureEachWayAndCountsNothing() {
        touch.down(1, 300f, 100f)
        assertEquals(PageMove.Left, touch.move(1, 180f, 110f))
        assertFalse(touch.up(1, 180f, 110f, outside = false))
        touch.down(2, 100f, 100f)
        assertEquals(PageMove.Right, touch.move(2, 220f, 90f))
        assertFalse(touch.up(2, 220f, 90f, outside = false))
    }

    @Test
    fun thePullFollowsALoneFingerOnly() {
        touch.down(1, 100f, 300f)
        assertEquals(0f, touch.pull(1, 100f, 280f), 0f)
        assertEquals(0.5f, touch.pull(1, 100f, 240f), 0.01f)
        touch.down(2, 200f, 300f)
        assertEquals(0f, touch.pull(1, 100f, 240f), 0f)
    }

    @Test
    fun aTouchTakenAwayIsNoTap() {
        touch.down(1, 100f, 100f)
        touch.cancel()
        assertFalse(touch.up(1, 100f, 100f, outside = false))
    }

    @Test
    fun letGoOffThePageItCountsOnlyIfItHadHardlyMoved() {
        touch.down(1, 100f, 100f)
        assertTrue(touch.up(1, 100f, 90f, outside = true))
        touch.down(2, 100f, 100f)
        assertFalse(touch.up(2, 100f, 200f, outside = true))
    }
}
