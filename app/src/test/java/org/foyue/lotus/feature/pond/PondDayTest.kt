package org.foyue.lotus.feature.pond

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PondDayTest {
    @Test
    fun aDayGivesThreePailsAndThreeHandfulsAndThenNoMore() {
        var d = PondDay().on("2026-11-13")
        assertEquals(PondDay.FREE, d.pailsLeft)
        repeat(PondDay.FREE) { d = d.takePail()!! }
        assertNull(d.takePail())
        repeat(PondDay.FREE) { d = d.takeFeed()!! }
        assertNull(d.takeFeed())
    }

    @Test
    fun aNewDayGivesThemAgainAndWhatWasBoughtKeeps() {
        var d = PondDay().on("2026-11-13")
        repeat(PondDay.FREE) { d = d.takePail()!! }
        d = d.copy(boughtPails = 2, boughtFood = 1, released = 40)
        // Bought ones are used only once the free ones are.
        d = d.takePail()!!
        assertEquals(1, d.boughtPails)
        val next = d.on("2026-11-14")
        assertEquals(PondDay.FREE + 1, next.pailsLeft)
        assertEquals(PondDay.FREE + 1, next.feedsLeft)
        assertEquals(40, next.released)
        val taken = next.takeFeed()!!
        assertEquals(1, taken.boughtFood)
        assertEquals(1, taken.feeds)
    }

    @Test
    fun whatWaitsForThePailOutlastsTheDay() {
        val d = PondDay("2026-11-13", pails = 2, waiting = listOf("k", "st"))
        assertEquals(listOf("k", "st"), d.on("2026-11-14").waiting)
        assertEquals(listOf("st"), d.takeFish("k")!!.waiting)
        assertEquals(null, d.takeFish("r"))
    }

    @Test
    fun aDaysLettingGoCountsTowardThePlacesOnlyUpToItsFreePails() {
        var d = PondDay("2026-11-13", released = 10)
        repeat(4) { d = d.letGo(5) }
        assertEquals(10 + PondDay.COUNTS_DAY, d.released)
        d = d.on("2026-11-14").letGo(5)
        assertEquals(10 + PondDay.COUNTS_DAY + 5, d.released)
        assertEquals(5, d.countedToday)
    }

    @Test
    fun todaysPurchasesStartAgainOnANewDay() {
        val d = PondDay("2026-11-13", fishToday = PondDay.FISH_DAY, foodToday = PondDay.FOOD_DAY)
        assertEquals(true, d.fishEnough)
        assertEquals(true, d.foodEnough)
        val next = d.on("2026-11-14")
        assertEquals(false, next.fishEnough)
        assertEquals(false, next.foodEnough)
    }
}
