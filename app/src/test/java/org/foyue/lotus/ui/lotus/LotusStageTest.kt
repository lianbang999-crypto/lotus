package org.foyue.lotus.ui.lotus

import kotlin.math.abs
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LotusStageTest {
    private fun stage(frugal: Boolean = false) = LotusStage(frugal, Random(7))

    private fun LotusStage.run(seconds: Float) {
        var left = seconds
        while (left > 0f) {
            advance(1f / 60f)
            left -= 1f / 60f
        }
    }

    private fun worldOfRig(a: Float, b: Float) = (RIG_LEFT + a * RIG_SCALE) to (RIG_TOP + b * RIG_SCALE)

    private fun LotusStage.tapRig(a: Float, b: Float) {
        val (x, y) = worldOfRig(a, b)
        down(x, y)
        advance(1f / 60f)
        up()
    }

    @Test
    fun theBudOpensAndOnlyThenTheEyesOpen() {
        val s = stage()
        s.beginBirth()
        assertEquals(0f, s.t, 0f)
        assertFalse(s.born)
        s.run(1f)
        assertTrue("it knocks before anything opens", s.t in 0f..CRACK_AT)
        s.run(3f)
        assertTrue("it is opening", s.t > CRACK_AT && s.t < 1f)
        assertFalse(s.born)
        assertEquals("eyes shut", 1f, s.eye.x, .01f)
        s.run(2.4f)
        assertEquals(1f, s.t, 0f)
        assertTrue(s.born)
        assertTrue("one tick as it wakes", s.drainTicks() > 0)
    }

    @Test
    fun aFingerOnTheBudHurriesIt() {
        val alone = stage().apply { beginBirth() }
        val pressed = stage().apply { beginBirth() }
        pressed.down(WORLD_CX, 400f)
        alone.run(4f)
        pressed.run(4f)
        assertTrue(pressed.t > alone.t * 1.3f)
    }

    @Test
    fun aHandFoldsTheFlowerAndLettingGoItIsBornAgain() {
        val s = stage()
        s.run(.2f)
        val (x, y) = worldOfRig(400f, 1260f) // the petal at the very front
        assertEquals(LotusPart.Flower, s.partAt(x, y))
        s.down(x, y)
        s.run(.4f)
        assertEquals("not yet: it might only be a tap", 1f, s.t, 0f)
        s.run(1.5f)
        assertTrue("folded", s.t < .5f)
        assertFalse(s.born)
        s.up()
        s.run(5f)
        assertEquals(1f, s.t, 0f)
        assertTrue(s.born)
    }

    @Test
    fun eachPartIsFoundWhereItIs() {
        val s = stage()
        fun at(a: Float, b: Float): LotusPart {
            val (x, y) = worldOfRig(a, b)
            return s.partAt(x, y)
        }
        assertEquals(LotusPart.Tuft, at(400f, 85f))
        assertEquals(LotusPart.Head, at(400f, 400f))
        assertEquals(LotusPart.Bib, at(400f, 780f))
        assertEquals(LotusPart.HandLeft, at(205f, 870f))
        assertEquals(LotusPart.HandRight, at(595f, 870f))
        assertEquals(LotusPart.FootLeft, at(335f, 1060f))
        assertEquals(LotusPart.FootRight, at(465f, 1060f))
        assertEquals(LotusPart.Body, at(160f, 700f))
        assertEquals("the air above", LotusPart.Air, at(60f, 80f))
        assertEquals("a petal out at the side", LotusPart.Flower, at(-120f, 1090f))
    }

    @Test
    fun aTapMovesWhatWasTapped() {
        val s = stage()
        s.tapRig(335f, 1060f)
        s.run(.08f)
        assertTrue("the foot kicks", abs(s.footL.x) > .5f)
        assertEquals("the other stays", 0f, s.footR.x, .001f)

        val hand = stage()
        hand.tapRig(205f, 870f)
        hand.run(.08f)
        assertTrue("the hand pats", abs(hand.handL.x) > .5f)

        val bib = stage()
        bib.tapRig(400f, 780f)
        assertTrue(bib.ripple > 0f)
    }

    @Test
    fun theBibFollowsTheFingerAndComesBack() {
        val s = stage()
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.move(x + 18f, y)
        s.run(1f)
        assertTrue(s.bibX.x > 20f)
        s.up()
        s.run(4f)
        assertEquals(0f, s.bibX.x, .5f)
    }

    @Test
    fun rubbingTheBellyMakesItGiggle() {
        val s = stage()
        val (x, y) = worldOfRig(160f, 700f)
        s.down(x, y)
        repeat(12) { i ->
            s.move(x + (if (i % 2 == 0) 16f else 0f), y)
            s.advance(1f / 60f)
        }
        s.move(x, y)
        s.run(.3f)
        assertTrue(s.smile.x > .3f)
    }

    /** Every roll comes up high, so nothing happens by chance. */
    private class High : Random() {
        override fun nextBits(bitCount: Int) = -1 ushr (32 - bitCount)
    }

    /** Every roll comes up the middle: flowers fall straight down the middle, into the bib. */
    private class Middle : Random() {
        override fun nextBits(bitCount: Int) = 1 shl (bitCount - 1)
    }

    @Test
    fun byDayLeftAloneItSitsStillAndAtLastAsksForNoFrames() {
        val s = LotusStage(false, High())
        s.run(32f)
        assertEquals(LotusPosture.Still, s.posture)
        assertFalse(s.asleep)
        assertEquals("eyes shut", 1f, s.eye.x, .05f)
        var guard = 0
        while (s.wantsFrames && guard++ < 60 * 120) s.advance(1f / 60f)
        assertFalse("it comes to rest", s.wantsFrames)
        val (x, y) = worldOfRig(400f, 400f)
        s.down(x, y)
        s.up()
        s.run(.5f)
        assertEquals(LotusPosture.Seated, s.posture)
    }

    @Test
    fun aFingerAcrossTheBibOrTheFlowerChangesWhatIsWorn() {
        val s = stage()
        var told: LotusLook? = null
        s.onLook = { told = it }
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.move(x + 40f, y)
        s.up()
        assertEquals(BIBS[1].key, told?.bib)
        assertEquals("it turns over", 0f, s.bibTurn, .01f)
        s.run(.5f)
        assertEquals(1f, s.bibTurn, 0f)

        val (fx, fy) = worldOfRig(400f, 1260f)
        s.down(fx, fy)
        s.move(fx - 70f, fy)
        s.up()
        assertEquals(BLOOMS.last().key, told?.bloom)
        assertTrue(s.bloomWave < 1f)
        s.run(1f)
        assertEquals(1f, s.bloomWave, 0f)
    }

    @Test
    fun withLegsCrossedOrUpOnItsFeetAFingerAcrossStillChangesWhatIsWorn() {
        val s = stage()
        var told: LotusLook? = null
        s.onLook = { told = it }
        s.crossLegs()
        s.run(1f)
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.move(x + 40f, y)
        s.up()
        assertEquals("the bib, legs crossed", BIBS[1].key, told?.bib)

        val (fx, fy) = worldOfRig(400f, 1260f)
        s.down(fx, fy)
        s.move(fx - 70f, fy)
        s.up()
        assertEquals("the flower, legs crossed", BLOOMS.last().key, told?.bloom)

        s.standUp()
        s.run(1f)
        // Up on its feet the chest stands higher, by as much as the head.
        val (sx, sy) = worldOfRig(400f, 780f + s.headRise.x)
        s.down(sx, sy)
        s.move(sx + 40f, sy)
        s.up()
        assertEquals("the bib, standing", BIBS[2].key, told?.bib)
    }

    @Test
    fun holdingAPetalWhileStandingSitsItDownAndFoldsTheFlower() {
        val s = stage()
        s.standUp()
        s.run(1f)
        val (fx, fy) = worldOfRig(400f, 1260f)
        s.down(fx, fy)
        s.run(1.2f)
        assertEquals(LotusPosture.Seated, s.posture)
        assertTrue("folding", s.t < 1f)
        s.up()
    }

    @Test
    fun aFlowerSlippingOffTheCrownGoesRoundTheHeadNotAcrossTheFace() {
        val s = stage()
        val crown = Falling(WORLD_CX + 30f, RIG_TOP + 125f * RIG_SCALE, 0f, 0f, toCrown = true).also { it.state = Falling.SLIDE }
        s.flowers += crown
        val eyes = RIG_TOP + 300f * RIG_SCALE
        var lowestOverFace = 0f
        repeat(240) {
            s.advance(1f / 120f)
            if (abs(crown.x - WORLD_CX) < 50f) lowestOverFace = maxOf(lowestOverFace, crown.y)
        }
        assertTrue("it went outward", crown.x > WORLD_CX + 70f)
        assertTrue("never down over the eyes", lowestOverFace < eyes)
    }

    @Test
    fun rubbingTheBibBackAndForthGigglesAndKeepsTheBib() {
        val s = stage()
        var told: LotusLook? = null
        s.onLook = { told = it }
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        repeat(4) {
            s.move(x + 30f, y)
            s.move(x - 30f, y)
        }
        s.move(x + 40f, y)
        s.up()
        assertEquals("the bib stays", null, told)
        s.run(.2f)
        assertEquals("a giggle", 1f, s.smile.t, 0f)
    }

    @Test
    fun betweenTheShinsTheFlowerIsTheFlower() {
        val s = stage()
        val (x, y) = worldOfRig(400f, 1080f)
        assertEquals(LotusPart.Flower, s.partAt(x, y))
        val (fx, fy) = worldOfRig(330f, 1080f)
        assertEquals(LotusPart.FootLeft, s.partAt(fx, fy))
    }

    @Test
    fun aSlowDragAcrossTheBibOrTheFlowerIsOnlyPlay() {
        val s = stage()
        var told: LotusLook? = null
        s.onLook = { told = it }
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.run(.3f)
        s.move(x + 40f, y)
        s.run(.4f)
        s.up()
        val (fx, fy) = worldOfRig(400f, 1260f)
        s.down(fx, fy)
        s.move(fx - 30f, fy)
        s.run(.3f)
        s.move(fx - 70f, fy)
        s.run(.3f)
        s.up()
        assertEquals(null, told)
    }

    @Test
    fun aSlightDragChangesNothing() {
        val s = stage()
        var told: LotusLook? = null
        s.onLook = { told = it }
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.move(x + 10f, y)
        s.up()
        assertEquals(null, told)
    }

    @Test
    fun theDaysOwnBibIsOnWhenTheDayOpensAndAFingerDecidesAfter() {
        val s = stage()
        s.wear(LotusLook(bib = "azurite"), "bath")
        assertEquals("bath", s.bib.key)
        s.wear(LotusLook(bib = "azurite"), "bath")
        assertEquals("azurite", s.bib.key)
        assertEquals(null, holyBibOf(3, 3))
        assertEquals("bath", holyBibOf(4, 8))
        assertEquals("amitabha", holyBibOf(11, 17))
        assertEquals("guanyin", holyBibOf(9, 19))
        assertTrue("nothing to collect: none but today's is on the rack", bibsFor(null).none { it.kind == BibKind.Holy })
        assertEquals("bath", bibsFor("bath").first().key)
    }

    @Test
    fun nothingWornWaitsOnAnUnlock() {
        assertEquals(9, BLOOMS.size)
        assertTrue(BIBS.all { it.kind == BibKind.Free || it.kind == BibKind.Holy })
    }

    @Test
    fun flowersFillTheBibAndAreTossedAwayAndNothingIsKept() {
        val s = LotusStage(false, Middle())
        var caught = false
        var thrown = false
        var left = 40f
        while (left > 0f) {
            s.advance(1f / 60f)
            left -= 1f / 60f
            if (s.flowers.any { it.state == Falling.BIB }) caught = true
            if (s.flowers.any { it.state == Falling.THROWN }) thrown = true
        }
        assertTrue(caught)
        assertTrue(thrown)
    }

    @Test
    fun aPinchBringsThePalmsTogetherForAWhile() {
        val s = LotusStage(false, High())
        s.joinPalms()
        s.run(.5f)
        assertEquals(LotusPosture.Palms, s.posture)
        assertEquals(1f, s.postureMix, 0f)
        s.run(4f)
        assertEquals(LotusPosture.Seated, s.posture)

        s.show(LotusPose.Greeting)
        s.run(.3f)
        assertEquals("a greeting is palms together", LotusPosture.Palms, s.posture)
        s.run(2f)
        assertEquals(LotusPosture.Seated, s.posture)
    }

    @Test
    fun drawnUpItStandsOnTheFlowerAndDrawnDownItSits() {
        val s = LotusStage(false, High())
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.move(x, y - 50f)
        s.up()
        s.run(.6f)
        assertEquals(LotusPosture.Standing, s.posture)
        assertEquals("the head has risen", -269f, s.headRise.x, 30f)

        s.down(WORLD_CX, 200f)
        s.move(WORLD_CX, 260f)
        s.up()
        s.run(1f)
        assertEquals(LotusPosture.Seated, s.posture)
        assertEquals(0f, s.headRise.x, 5f)
    }

    @Test
    fun leftStandingItSitsAgainByItself() {
        val s = LotusStage(false, High())
        s.standUp()
        s.run(1f)
        assertEquals(LotusPosture.Standing, s.posture)
        s.run(9f)
        assertEquals(LotusPosture.Seated, s.posture)
    }

    @Test
    fun drawnDownItCrossesItsLegsUntilTouched() {
        val s = LotusStage(false, High())
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.move(x, y + 50f)
        s.up()
        s.run(5f)
        assertEquals(LotusPosture.Still, s.posture)
        s.tapRig(400f, 780f)
        s.run(.5f)
        assertEquals(LotusPosture.Seated, s.posture)
    }

    @Test
    fun aDrawnPostureChangesNoBib() {
        val s = stage()
        var told: LotusLook? = null
        s.onLook = { told = it }
        val (x, y) = worldOfRig(400f, 780f)
        s.down(x, y)
        s.move(x + 12f, y - 50f)
        s.up()
        assertEquals(null, told)
    }

    @Test
    fun leftAloneAtNightItYawnsSleepsAndAsksForNoFrames() {
        val s = stage()
        s.setClock(23 * 60)
        s.run(46f)
        assertTrue(s.asleep)
        assertTrue("awake or settling it still draws", s.wantsFrames)
        s.run(.8f)
        assertTrue("a yawn first", s.yawn.x > .3f)
        var guard = 0
        while (s.wantsFrames && guard++ < 60 * 60) s.advance(1f / 60f)
        assertFalse("it comes to rest", s.wantsFrames)
        assertTrue(s.close.x > .9f)

        // The sensor's small noise does not wake a sleeping page.
        s.feelTilt(.4f)
        assertEquals(0f, s.tilt, 0f)

        val (x, y) = worldOfRig(400f, 400f)
        s.down(x, y)
        assertFalse(s.asleep)
    }

    @Test
    fun theSmallFigureOnlyMovesWhenSomethingIsDue() {
        val s = stage(frugal = true)
        var guard = 0
        while (s.wantsFrames && guard++ < 600) s.advance(1f / 60f)
        assertFalse(s.wantsFrames)
        assertTrue(s.nextDue > 0f)
        s.run(60f)
        assertFalse("by day it does not sleep", s.asleep)
        assertTrue("no flower falls on a page about something else", s.flowers.isEmpty())
        s.show(LotusPose.Working)
        assertTrue(s.wantsFrames)
    }

    /** Frames drawn in [seconds] left alone, as the page's loop asks for them: every frame while it moves, one when something is due. */
    private fun LotusStage.framesAlone(seconds: Float): Int {
        var frames = 0
        var t = 0f
        while (t < seconds) {
            if (wantsFrames) {
                advance(1f / 60f)
                t += 1f / 60f
            } else {
                val due = nextDue
                skip(due)
                t += due
                advance(1f / 60f)
            }
            frames++
        }
        return frames
    }

    @Test
    fun theSmallFigureIsQuietByDay() {
        // In every bar and on the day's page: a blink now and then, its eyes at rest, and no frames in between.
        val s = stage(frugal = true)
        s.arriveAt(14 * 60)
        s.show(LotusPose.Idle)
        val frames = s.framesAlone(120f)
        assertTrue("$frames frames in two minutes", frames < 800)
        assertEquals("its eyes rest", 0f, s.lookX.x, 0f)
    }

    @Test
    fun aSpringComesToRestOnceItsMotionCannotBeSeen() {
        val sp = Spring(0f, 95f, 5f)
        sp.t = 1f
        var steps = 0
        while (sp.busy && steps++ < 120 * 10) sp.step(1f / 120f, false)
        assertFalse(sp.busy)
        assertEquals(1f, sp.x, 0f)
        assertTrue("a lightly damped tuft settles within a few seconds, $steps steps", steps < 120 * 4)
    }

    @Test
    fun theChildIsHiddenInTheBudUntilItCracks() {
        assertTrue(CRACK_AT > 0f && CRACK_AT < .3f)
    }

    @Test
    fun theFlowerKeepsTheHoursAndTheSmallFigureSleepsThroughTheNight() {
        assertEquals(0f, nightCloseOf(12 * 60), 0f)
        assertEquals(1f, nightCloseOf(2 * 60), 0f)
        assertEquals(1f, nightCloseOf(23 * 60), 0f)
        assertTrue(nightCloseOf(19 * 60) in .1f..0.9f)
        assertTrue(isClearDawn(6 * 60))
        assertFalse(isClearDawn(13 * 60))

        val s = stage(frugal = true)
        val open = s.openFlower
        s.setClock(2 * 60)
        s.run(1f)
        assertTrue(s.asleep)
        assertTrue("half shut", s.openFlower < open)
        s.show(LotusPose.Working)
        assertFalse("work wakes it", s.asleep)
    }

    @Test
    fun openedInTheNightItIsAsleepAndATouchWakesItWithNothingSaid() {
        val s = stage()
        s.setClock(2 * 60)
        s.beginAsleep()
        assertTrue(s.asleep)
        val (x, y) = worldOfRig(400f, 400f)
        s.down(x, y)
        assertFalse(s.asleep)
        s.up()
    }

    @Test
    fun gladnessHopsThenSettlesToASofterSmileAndAsksForNoMoreFrames() {
        val s = stage(frugal = true)
        s.run(.1f)
        s.show(LotusPose.Happy)
        s.run(1f)
        assertEquals("glad at first", 1f, s.smile.t, 0f)
        assertTrue(s.wantsFrames)
        s.run(3f)
        assertTrue("then a softer smile that stays", s.smile.t in .3f..0.9f)
        s.run(2f)
        assertFalse("its act over, a small one asks for no frame", s.wantsFrames)
    }

    @Test
    fun sorryBowsLooksUpOnceAndStaysLow() {
        val s = stage()
        s.run(.1f)
        s.show(LotusPose.Sorry)
        s.run(.5f)
        assertEquals("a small bow", 22f, s.headY.t, 0f)
        s.run(1.8f)
        assertTrue("looks up once", s.lookY.t < 0f)
        s.run(1.5f)
        assertEquals("and stays low", 16f, s.headY.t, 0f)
        assertTrue(s.lookY.t > 0f)
    }

    @Test
    fun workingThinksBeforeItReads() {
        val s = stage()
        s.run(.1f)
        s.show(LotusPose.Working)
        s.run(.5f)
        assertTrue("eyes up first", s.lookY.t < 0f)
        s.run(1f)
        assertTrue("then down to read", s.lookY.t > 0f)
    }

    @Test
    fun underRemoveAnimationsEverythingArrivesAtOnce() {
        val s = stage()
        s.beginBirth()
        s.still = true
        assertEquals(1f, s.t, 0f)
        assertTrue(s.born)
        s.show(LotusPose.Sorry)
        s.advance(0f)
        assertEquals(16f, s.headY.x, 0f)
        assertEquals(-1f, s.brow.x, 0f)
        assertFalse(s.wantsFrames)
        s.tapRig(400f, 400f)
        s.advance(0f)
        assertEquals("a tap still gets a look, with no motion", 1f, s.smile.t, 0f)
    }

    @Test
    fun aPetalKeepsToItsPlaceOpenAndShut() {
        val left = FloatArray((PETAL_STEPS + 1) * 2)
        val right = FloatArray((PETAL_STEPS + 1) * 2)
        val all = farPetals() + nearPetals()
        assertEquals(20, all.size)
        assertEquals("each its own place", 20, all.map { it.index }.toSet().size)
        all.forEach { p ->
            p.edges(0f, 0f, left, right)
            for (i in 0..PETAL_STEPS) {
                assertTrue("shut, inside the bud", abs(left[i * 2] - WORLD_CX) < 110f && abs(right[i * 2] - WORLD_CX) < 110f)
                assertTrue(left[i * 2 + 1] >= BUD_TOP - 1f && left[i * 2 + 1] <= BUD_BOTTOM + 1f)
            }
            p.edges(1f, 0f, left, right)
            for (i in 0..PETAL_STEPS) {
                assertTrue("open, on the page", left[i * 2] in 0f..360f && right[i * 2] in 0f..360f)
            }
        }
    }
}
