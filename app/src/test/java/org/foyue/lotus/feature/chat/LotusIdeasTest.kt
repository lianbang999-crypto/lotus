package org.foyue.lotus.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** What the panel offers to ask 蓮寶: three a day, in turn, every one of them coming round. */
class LotusIdeasTest {
    @Test
    fun threeADayNoneTwice() {
        for (day in 20_000L until 20_020L) {
            val shown = lotusIdeas(day)
            assertEquals("day $day", 3, shown.size)
            assertEquals("day $day", 3, shown.toSet().size)
        }
    }

    @Test
    fun aDifferentThreeEachDayAndAllOfThemInTurn() {
        assertNotEquals(lotusIdeas(20_000L), lotusIdeas(20_001L))
        // Over nine days every line has come up, and the tenth begins again.
        val round = (20_000L until 20_009L).flatMap { lotusIdeas(it) }.toSet()
        assertEquals(9, round.size)
        assertEquals(lotusIdeas(20_000L), lotusIdeas(20_009L))
    }

    @Test
    fun aDayBeforeTheEpochStillOffersThree() {
        // floorMod, not %: a negative epoch day must not index backwards out of the list.
        assertEquals(3, lotusIdeas(-5L).toSet().size)
    }
}
