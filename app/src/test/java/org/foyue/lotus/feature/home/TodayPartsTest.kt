package org.foyue.lotus.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test

class TodayPartsTest {
    @Test
    fun aDayWithNothingHasNoLine() {
        assertEquals(emptyList<TodayPart>(), todayParts(counted = 0, practices = 0, things = 0))
    }

    @Test
    fun noCountBeforeTheFirstRecitation() {
        assertEquals(listOf(TodayPart.Practice), todayParts(counted = 0, practices = 2, things = 0))
        assertEquals(listOf(TodayPart.Count), todayParts(counted = 1, practices = 0, things = 0))
    }

    @Test
    fun theLineHoldsWhatIsThereInOneOrder() {
        assertEquals(
            listOf(TodayPart.Count, TodayPart.Practice, TodayPart.Things),
            todayParts(counted = 300, practices = 1, things = 2),
        )
    }
}
