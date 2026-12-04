package org.foyue.lotus.feature.pond

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
    fun everyOneLetGoCountsTowardThePlacesBoughtOrGivenAndAPlaceOpensAsTheWaterBeforeIsFull() {
        var d = PondDay("2026-11-28", released = 10)
        repeat(4) { d = d.letGo(5) }
        assertEquals(30, d.released)
        d = d.on("2026-11-29").letGo(5)
        assertEquals(35, d.released)
        assertEquals(5, d.countedToday)
        // The small pond holds 360: the 河 opens with the 360th, and the 湖 as the 河's 600 are in.
        assertFalse(Place.Stream.open(PondDay(released = Place.Pond.room - 1)))
        assertTrue(Place.Stream.open(PondDay(released = 355).letGo(5)))
        assertEquals(Place.Pond.room + Place.Stream.room, Place.Lake.at)
        assertTrue(Place.entries.zipWithNext().all { (a, b) -> a.at < b.at })
    }

    @Test
    fun aDayCountsTowardThePlacesOnceAWholePailOfItIsLetGo() {
        var d = PondDay("2026-11-13").letGo(4)
        assertEquals(0, d.days)
        d = d.letGo(1)
        assertEquals(1, d.days)
        d = d.letGo(10)
        assertEquals(1, d.days)
        // However many are let go, or bought and let go, a day is one day.
        d = d.letGo(30)
        assertEquals(1, d.days)
        // The next day need not follow on: a day is counted whenever a whole pail is let go.
        d = d.on("2026-11-20").letGo(5)
        assertEquals(2, d.days)
        d = d.on("2026-11-21").letGo(5)
        assertEquals(3, d.days)
        // Since 11-28 the days open nothing: the water filling does.
        assertFalse(Place.Stream.open(d))
    }

    @Test
    fun whatTheServiceSaysNeverShortensTheDaysOrClosesAPlace() {
        val phone = PondDay("2026-11-21", days = 5, opened = 3)
        val service = PondDay("2026-11-21", pails = 2, days = 2, opened = 1)
        val heard = phone.heard(service)
        assertEquals(2, heard.pails)
        assertEquals(5, heard.days)
        assertEquals(3, heard.openCount)
        assertEquals(phone.copy(pails = 2), phone.heard(phone.copy(pails = 2)))
    }

    @Test
    fun aPondKeptBeforeTheDaysWereCountedKeepsEveryPlaceItHadOpened() {
        // 160 let go: eleven days, and the river, opened at 150, stays open though eleven days would not reach it.
        val d = PondDay.withDays(PondDay(released = 160), hadDays = false)
        assertEquals(11, d.days)
        assertEquals(4, d.openCount)
        assertTrue(Place.River.open(d))
        assertFalse(Place.Sea.open(d))
        // Once counted, nothing is worked out again.
        val counted = PondDay(released = 160, days = 2, opened = 1)
        assertEquals(counted, PondDay.withDays(counted, hadDays = true))
    }

}
