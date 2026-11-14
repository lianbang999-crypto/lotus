package org.foyue.lotus.feature.nianfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerLightTest {
    @Test
    fun theLightFollowsTheDayRoundWithNoJump() {
        // Each minute's light is near the last, round midnight too.
        for (m in 0 until 1440) {
            val a = hourLight(m, dark = false)
            val b = hourLight((m + 1) % 1440, dark = false)
            assertTrue("minute $m", kotlin.math.abs(a.strength - b.strength) < 0.01f)
            assertTrue("minute $m", kotlin.math.abs(a.x - b.x) < 0.01f)
        }
    }

    @Test
    fun noonIsHardlyAnyAndDawnAndDuskComeFromEitherSide() {
        val noon = hourLight(12 * 60, dark = false)
        val dawn = hourLight(6 * 60, dark = false)
        val dusk = hourLight(18 * 60, dark = false)
        assertTrue(noon.strength < dawn.strength && noon.strength < dusk.strength)
        assertTrue(dawn.x < 0.5f && dusk.x > 0.5f)
    }

    @Test
    fun aDarkPageGetsOnlyABreathOfIt() {
        for (m in listOf(0, 360, 720, 1080)) assertTrue(hourLight(m, dark = true).strength < hourLight(m, dark = false).strength)
    }

    @Test
    fun eachSeasonHasItsOwnDrift() {
        assertEquals(Drift.Petal, Drift.of(4))
        assertEquals(Drift.Lotus, Drift.of(7))
        assertEquals(Drift.Leaf, Drift.of(11))
        assertEquals(Drift.Snow, Drift.of(12))
        assertEquals(Drift.Snow, Drift.of(1))
    }
}
