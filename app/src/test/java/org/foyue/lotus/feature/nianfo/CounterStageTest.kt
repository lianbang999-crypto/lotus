package org.foyue.lotus.feature.nianfo

import kotlin.math.abs
import kotlin.math.hypot
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.CounterSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterStageTest {
    private fun CounterStage.run(seconds: Float = 5f) {
        var t = 0f
        while (t < seconds && !atRest) {
            advance(1f / 60f)
            t += 1f / 60f
        }
    }

    private fun opened(n: Int) = CounterStage().apply { setCount(n) }

    private fun CounterStage.say(n: Int) {
        expectChange()
        setCount(n)
    }

    @Test
    fun theFirstBeadLiesAtTheFootLargestAndTheFurthestIsSmallest() {
        val foot = MalaRing.at(0.0)
        assertEquals(MalaRing.CX, foot.x, 0.5f)
        assertEquals(MalaRing.CY + MalaRing.RY, foot.y, 0.5f)
        assertEquals(MalaRing.NEAR, foot.r, 0.01f)
        val top = MalaRing.at(0.5)
        assertEquals(MalaRing.CY - MalaRing.RY, top.y, 1f)
        assertEquals(MalaRing.far, top.r, 0.1f)
        assertTrue(MalaRing.far > 1.5f && MalaRing.far < 5f)
    }

    @Test
    fun exactly108BeadsGoRoundEachTouchingTheNext() {
        for (i in 0 until MalaRing.BEADS) {
            val a = MalaRing.at(i / 108.0)
            val b = MalaRing.at((i + 1) / 108.0)
            val gap = hypot(a.x - b.x, a.y - b.y)
            // The next bead sits about two radii away, all the way round, including where the string closes.
            assertEquals("bead $i", a.r + b.r, gap, (a.r + b.r) * 0.12f)
        }
    }

    @Test
    fun theStringLooksTheSameEitherSide() {
        for (i in 1 until 54) {
            val a = MalaRing.at(i / 108.0)
            val b = MalaRing.at((108 - i) / 108.0)
            assertEquals(a.r, b.r, 0.05f)
            assertEquals(MalaRing.CX - a.x, b.x - MalaRing.CX, 0.8f)
        }
    }

    @Test
    fun aPlaceBelowZeroOrPastOneIsTheSamePlaceRoundTheString() {
        assertEquals(MalaRing.at(0.25).x, MalaRing.at(-0.75).x, 0.01f)
        assertEquals(MalaRing.at(0.25).y, MalaRing.at(1.25).y, 0.01f)
    }

    @Test
    fun aPageOpenedFindsTheNumberStillNotSpinningUpToIt() {
        val s = CounterStage()
        s.setCount(0)
        s.setCount(5000) // what the database held, arriving after the first empty read
        assertEquals(5000.0, s.shown, 0.0)
        assertFalse(s.awake)
    }

    @Test
    fun anotherPracticeOnThePageSimplyIs() {
        val s = opened(40)
        s.say(41)
        s.forget()
        s.setCount(7)
        assertEquals(7.0, s.shown, 0.0)
        assertFalse(s.awake)
    }

    @Test
    fun aChangeNotOfTheHandSimplyIs() {
        val s = opened(40)
        s.setCount(0) // the day turned over
        assertEquals(0.0, s.shown, 0.0)
        assertFalse(s.awake)
    }

    @Test
    fun aBeadMovesAndArrivesExactly() {
        val s = opened(10)
        s.say(11)
        assertTrue(s.awake)
        assertEquals(10.0, s.shown, 0.0)
        s.advance(1f / 60f)
        assertTrue(s.shown > 10.0 && s.shown < 11.0)
        s.run()
        assertTrue(s.atRest)
        assertEquals(11.0, s.shown, 0.0)
    }

    @Test
    fun undoGoesBackTheOtherWay() {
        val s = opened(11)
        s.say(10)
        s.advance(1f / 60f)
        assertTrue(s.shown < 11.0)
        s.run()
        assertEquals(10.0, s.shown, 0.0)
    }

    @Test
    fun aTapAloneMovesNoBead() {
        // A write that failed: the hand's answer dies away and the number has not moved.
        val s = opened(10)
        s.expectChange()
        s.tap()
        s.run()
        assertTrue(s.atRest)
        assertEquals(10.0, s.shown, 0.0)
        assertEquals(10, s.count)
    }

    @Test
    fun aNumberSetRightFarAwayIsNotSpunThrough() {
        val s = opened(10)
        s.say(2000)
        assertEquals(2000.0, s.shown, 0.0)
        assertFalse(s.awake)
    }

    @Test
    fun everythingComesToRest() {
        val s = opened(0)
        repeat(30) { i ->
            s.expectChange()
            s.tap()
            s.setCount(i + 1)
            repeat(4) { s.advance(1f / 60f) }
        }
        assertTrue(s.awake)
        s.run(10f)
        assertTrue(s.atRest)
        assertEquals(30.0, s.shown, 0.0)
        assertEquals(0f, s.swing, 0f)
        assertEquals(CounterStage.MALLET_REST, s.mallet, 0f)
        assertEquals(0f, s.give, 0f)
        assertTrue(s.rings.isEmpty() && s.arcs.isEmpty() && s.leaving.isEmpty())
    }

    @Test
    fun aLongSkipOfFramesDoesNotThrowAnythingAbout() {
        val s = opened(0)
        s.expectChange()
        s.tap()
        s.setCount(1)
        repeat(200) {
            s.advance(0.05f)
            assertTrue(abs(s.swing) < 1f)
            assertTrue(abs(s.bump) < 1f)
            assertTrue(s.mallet >= CounterStage.MALLET_DOWN - 0.001f && s.mallet <= CounterStage.MALLET_REST + 0.001f)
        }
    }

    @Test
    fun theMalletComesDownOnceAndTheFishAnswersOnContact() {
        val s = opened(0)
        s.tap()
        assertEquals(CounterStage.MALLET_REST, s.mallet, 0f)
        assertTrue(s.arcs.isEmpty())
        var low = s.mallet
        var gave = 0f
        repeat(10) {
            s.advance(1f / 60f)
            low = minOf(low, s.mallet)
            gave = maxOf(gave, s.give)
        }
        assertEquals(CounterStage.MALLET_DOWN, low, 0.01f)
        assertTrue(gave > 0.5f)
        assertEquals(1, s.arcs.size)
    }

    @Test
    fun tappingFasterThanTheMalletFallsNeverMakesItJump() {
        val s = opened(0)
        var was = s.mallet
        repeat(120) { i ->
            if (i % 2 == 0) s.tap()
            s.advance(1f / 60f)
            assertTrue(abs(s.mallet - was) <= CounterStage.MALLET_REST - CounterStage.MALLET_DOWN + 0.001f)
            assertTrue(s.mallet >= CounterStage.MALLET_DOWN - 0.001f)
            was = s.mallet
        }
    }

    @Test
    fun theFlowerGrowsThroughItsRoundAndSizesStayInOrder() {
        assertEquals(0.62f, CounterStage.flowerSize(0f), 0.001f)
        assertEquals(2.37f, CounterStage.flowerSize(1f), 0.001f)
        assertEquals(0f, CounterStage.flowerOpen(0f), 0.001f)
        assertEquals(1f, CounterStage.flowerOpen(1f), 0.001f)
        val s = opened(53)
        s.say(54)
        assertEquals(0.5f, s.growthGoal, 0.001f)
        s.run()
        assertEquals(0.5f, s.growth, 0f)
    }

    @Test
    fun aRoundFinishedGoesAsideAndTheNewBudIsNeverABigFlowerFirst() {
        val s = opened(107)
        s.say(108)
        assertEquals(1, s.rounds)
        assertEquals(0f, s.growth, 0f)
        assertEquals(listOf(0), s.leaving.map { it.round })
        s.run()
        assertTrue(s.leaving.isEmpty())
        assertEquals(1, s.rounds)
    }

    @Test
    fun undoAcrossARoundTakesTheFlowerBackAtOnce() {
        val s = opened(107)
        s.say(108)
        s.advance(0.1f)
        s.say(107)
        assertTrue(s.leaving.isEmpty())
        assertEquals(0, s.rounds)
        assertEquals(107f / 108f, s.growth, 0.001f)
    }

    @Test
    fun aTapWorth108FinishesARoundWithNoFlowerStretched() {
        val s = opened(0)
        s.say(108)
        s.say(216)
        assertEquals(2, s.rounds)
        assertEquals(0f, s.growth, 0f)
        assertEquals(listOf(0, 1), s.leaving.map { it.round })
    }

    @Test
    fun withAnimationsOffEverythingArrivesAtOnceAndNothingWakes() {
        val s = opened(10)
        s.holdStill(true)
        s.tap()
        s.say(11)
        assertEquals(11.0, s.shown, 0.0)
        assertFalse(s.awake)
        assertEquals(CounterStage.MALLET_REST, s.mallet, 0f)
        assertEquals(0f, s.give, 0f)
        assertTrue(s.rings.isEmpty())
    }

    @Test
    fun turningAnimationsOffMidMoveLaysItDown() {
        val s = opened(10)
        s.tap()
        s.say(11)
        s.advance(0.02f)
        s.holdStill(true)
        assertEquals(11.0, s.shown, 0.0)
        assertFalse(s.awake)
    }

    @Test
    fun theLotusShowsOnlyWhereItIsUnlocked() {
        // A backup can bring the choice to a phone that has not unlocked it.
        assertEquals(CounterMode.Mala, CounterSettings(mode = CounterMode.Lotus).shownMode)
        assertEquals(CounterMode.Lotus, CounterSettings(mode = CounterMode.Lotus, lotusUnlocked = true).shownMode)
        assertEquals(CounterMode.Fish, CounterSettings(mode = CounterMode.Fish).shownMode)
    }

    @Test
    fun aModeSavedUnderAnUnknownKeyIsTheString() {
        assertEquals(CounterMode.Mala, CounterMode.of(null))
        assertEquals(CounterMode.Mala, CounterMode.of("water"))
        assertEquals(CounterMode.Lotus, CounterMode.of("lotus"))
        assertEquals(CounterMode.Fish, CounterMode.of("fish"))
    }
}
