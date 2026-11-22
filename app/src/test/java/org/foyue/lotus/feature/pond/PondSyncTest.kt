package org.foyue.lotus.feature.pond

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PondSyncTest {
    @Test
    fun pendingOpsAreWrittenAndReadBackAsTheyWere() {
        val ops = listOf(PondOp("a1", "pail"), PondOp("b2", "released", 5), PondOp("c3", "buy_food"))
        assertEquals(ops, decodeOps(encodeOps(ops)))
        assertEquals(emptyList<PondOp>(), decodeOps(""))
        // Anything unreadable is left out, not guessed at.
        assertEquals(listOf(PondOp("x", "feed", 0)), decodeOps("x:feed:0,broken,:pail:0"))
    }

    @Test
    fun whatWaitsIsShownAsTheServiceWillDoIt() {
        val day = PondDay().on("2026-11-13")
        val shown = applyPending(day, listOf(PondOp("1", "pail"), PondOp("2", "feed"), PondOp("3", "released", 4), PondOp("4", "buy_pail")))
        assertEquals(PondDay.FREE - 1, shown.pailsLeft)
        assertEquals(PondDay.FREE - 1, shown.feedsLeft)
        assertEquals(4, shown.released)
        // A purchase waits for the service: nothing is shown as bought before it says so.
        assertEquals(0, shown.boughtPails)
        // More taken than there are: the rest simply change nothing.
        val emptied = applyPending(day, List(5) { PondOp("p$it", "pail") })
        assertEquals(0, emptied.pailsLeft)
    }

    @Test
    fun theServicesAnswerIsRead() {
        val reply = parsePondReply(
            """{"day":"2026-11-13","pails":1,"feeds":2,"boughtPails":3,"boughtFood":0,"released":42,"free":3,""" +
                """"waiting":["r","st"],"results":{"a":"ok","b":"not_enough"},"prices":{"pail":5,"food":1,"fish":{"r":2,"st":5}}}""",
        )!!
        assertEquals(PondDay("2026-11-13", 1, 2, 3, 0, 42, waiting = listOf("r", "st")), reply.state)
        assertEquals(mapOf("a" to "ok", "b" to "not_enough"), reply.results)
        assertEquals(PondPrices(pail = 5, food = 1, fish = mapOf("r" to 2, "st" to 5)), reply.prices)
        assertNull(parsePondReply("""{"pails":1}"""))
        // The days of letting go and the places open, as the service counts them.
        val counted = parsePondReply("""{"day":"2026-11-21","pails":0,"feeds":0,"days":9,"opened":4}""")!!
        assertEquals(9, counted.state.days)
        assertEquals(4, counted.state.openCount)
    }

    @Test
    fun thePricesAreKeptOnThePhoneAndReadBackAsTheyWere() {
        val prices = PondPrices(pail = 5, food = 1, fish = mapOf("r" to 2, "st" to 5))
        assertEquals(prices, decodePrices(encodePrices(prices)))
        // Nothing kept yet: no price at all, and the market says so rather than guessing one.
        assertEquals(PondPrices(), decodePrices(""))
        // Anything unreadable is left out.
        assertEquals(PondPrices(food = 1), decodePrices("food:1,broken,:2,r:x"))
    }

    @Test
    fun thePondsDayIsChinasDay() {
        // 16:30 UTC is already the next day at UTC+8.
        assertEquals("2026-11-14", pondDayOf(Instant.parse("2026-11-13T16:30:00Z")))
        assertEquals("2026-11-13", pondDayOf(Instant.parse("2026-11-13T15:59:00Z")))
    }

    @Test
    fun aCreatureBoughtWaitsForThePailAndIsTakenOnce() {
        val ops = listOf(PondOp("a", "buy_fish", look = "st"), PondOp("b", "take_fish", look = "r"), PondOp("c", "pail"))
        assertEquals(ops, decodeOps(encodeOps(ops)))
        val day = PondDay("2026-11-13", waiting = listOf("r", "st", "r"))
        val shown = applyPending(day, listOf(PondOp("b", "take_fish", look = "r")))
        assertEquals(listOf("st", "r"), shown.waiting)
        // A purchase is not shown as waiting before the service says so.
        assertEquals(day.waiting, applyPending(day, listOf(PondOp("a", "buy_fish", look = "st"))).waiting)
    }
}
