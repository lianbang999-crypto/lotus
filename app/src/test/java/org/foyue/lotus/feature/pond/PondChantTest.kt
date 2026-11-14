package org.foyue.lotus.feature.pond

import org.foyue.lotus.data.PondSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PondChantTest {
    @Test
    fun nothingIsSungWithTheSoundOffOrBeforeSettingsAreRead() {
        assertNull(chantOf(null))
        assertNull(chantOf(PondSettings(sound = false, chant = "guanyin")))
    }

    @Test
    fun theChosenNameIsSungAndAnUnknownKeyIsAmituofo() {
        assertEquals(Chant.Guanyin, chantOf(PondSettings(sound = true, chant = "guanyin")))
        assertEquals(Chant.Amituofo, chantOf(PondSettings(sound = true, chant = "amituofo")))
        assertEquals(Chant.Amituofo, chantOf(PondSettings(sound = true, chant = "someday")))
    }

    @Test
    fun byTheJewelPondOnlyAmituofoIsSung() {
        val open = PondDay(released = Place.Jewel.opensAt)
        assertEquals(Chant.Amituofo, chantOf(PondSettings(sound = true, chant = "guanyin", place = "jewel", day = open)))
        // Not yet reached, the small pond is where the water is, and the chosen name is sung there.
        assertEquals(Chant.Guanyin, chantOf(PondSettings(sound = true, chant = "guanyin", place = "jewel", day = PondDay())))
    }

    @Test
    fun theOtherNameIsTheOther() {
        assertEquals(Chant.Guanyin, Chant.Amituofo.other)
        assertEquals(Chant.Amituofo, Chant.Guanyin.other)
    }
}
