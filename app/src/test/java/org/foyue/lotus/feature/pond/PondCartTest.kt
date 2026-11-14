package org.foyue.lotus.feature.pond

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PondCartTest {
    private fun fish(n: Int) = List(n) { Pick("f$it", "r") }
    private fun food(n: Int) = List(n) { Pick("h$it", FOOD_ITEM) }

    @Test
    fun aCreatureCanBePickedWhileThePailHasRoomCountingWhatIsPicked() {
        assertNull(refusal("r", 2, inPail = 2, cart = fish(2), day = PondDay(), credits = 50, total = 4))
        assertEquals(Buying.Full, refusal("r", 2, inPail = 2, cart = fish(3), day = PondDay(), credits = 50, total = 6))
        // Food needs no room in the pail.
        assertNull(refusal(FOOD_ITEM, 1, inPail = 5, cart = fish(0), day = PondDay(), credits = 50, total = 0))
    }

    @Test
    fun todaysCeilingCountsWhatIsPickedToo() {
        val day = PondDay(fishToday = PondDay.FISH_DAY - 1, foodToday = PondDay.FOOD_DAY - 1)
        assertNull(refusal("r", 2, 0, emptyList(), day, 50, 0))
        assertEquals(Buying.Enough, refusal("r", 2, 0, fish(1), day, 50, 2))
        assertEquals(Buying.Enough, refusal(FOOD_ITEM, 1, 0, food(1), day, 50, 1))
    }

    @Test
    fun tooFewCreditsForTheWholeCartIsSaidAtThePickAndUnknownCreditsAreLeftToTheService() {
        assertEquals(Buying.NotEnough, refusal("r", 2, 0, fish(2), PondDay(), credits = 5, total = 4))
        assertNull(refusal("r", 2, 0, fish(2), PondDay(), credits = 6, total = 4))
        assertNull(refusal("r", 2, 0, fish(2), PondDay(), credits = null, total = 4))
    }

    @Test
    fun nothingIsPickedBeforeThereIsAPrice() {
        assertEquals(Buying.NoPrice, refusal("r", 0, 0, emptyList(), PondDay(), 50, 0))
    }

    @Test
    fun whatWasPaidForLeavesTheCartAndIsSaidWithWhatItTook() {
        val picks = listOf(Pick("a", "r"), Pick("b", FOOD_ITEM), Pick("c", "sn"))
        val all = settle(picks, mapOf("a" to "ok", "b" to "ok", "c" to "ok")) { if (it == FOOD_ITEM) 1 else 2 }
        assertEquals(picks, all.paid)
        assertEquals(emptyList<Pick>(), all.left)
        assertEquals(Buying.Bought(listOf("r", FOOD_ITEM, "sn"), 5), all.said)
    }

    @Test
    fun aFailureKeepsEveryPickUnderItsIdAndARefusalKeepsWhatItRefused() {
        val picks = listOf(Pick("a", "r"), Pick("b", "r"))
        val failed = settle(picks, mapOf("a" to "failed", "b" to "failed")) { 2 }
        assertEquals(picks, failed.left)
        assertEquals(Buying.Failed, failed.said)
        val short = settle(picks, mapOf("a" to "ok", "b" to "not_enough")) { 2 }
        assertEquals(listOf(picks[1]), short.left)
        assertEquals(Buying.Bought(listOf("r"), 2), short.said)
        assertEquals(Buying.NotEnough, settle(picks, mapOf("a" to "not_enough", "b" to "not_enough")) { 2 }.said)
        assertEquals(Buying.Full, settle(picks, mapOf("a" to "full")) { 2 }.said)
    }
}
