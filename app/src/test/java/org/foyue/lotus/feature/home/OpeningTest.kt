package org.foyue.lotus.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class OpeningTest {
    @Test
    fun bornOnceThenGreetsEachDay() {
        // The very first open: the lotus birth, whatever the day.
        assertEquals(Opening.Birth, openingOf(born = false, greetedToday = false))
        assertEquals(Opening.Birth, openingOf(born = false, greetedToday = true))
        // After that, palms together once a day, and nothing more that day.
        assertEquals(Opening.Greeting, openingOf(born = true, greetedToday = false))
        assertEquals(Opening.None, openingOf(born = true, greetedToday = true))
    }
}
