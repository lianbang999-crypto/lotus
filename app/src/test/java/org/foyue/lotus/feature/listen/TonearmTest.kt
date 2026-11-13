package org.foyue.lotus.feature.listen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class TonearmTest {
    private fun TonearmStage.run(seconds: Float) = repeat((seconds * 60).toInt()) { step(1f / 60) }

    @Test
    fun atRestTheArmStandsBesideTheRecordNotOverIt() {
        val x = Tonearm.needleX(Tonearm.REST)
        val y = Tonearm.needleY(Tonearm.REST)
        assertTrue(hypot(x - Tonearm.MIDDLE_X, y - Tonearm.MIDDLE_Y) > 0.4f)
        // The whole arm, base to needle, keeps clear of the record.
        for (i in 0..20) {
            val t = i / 20f
            val px = Tonearm.PIVOT_X + (x - Tonearm.PIVOT_X) * t
            val py = Tonearm.PIVOT_Y + (y - Tonearm.PIVOT_Y) * t
            assertTrue(hypot(px - Tonearm.MIDDLE_X, py - Tonearm.MIDDLE_Y) > 0.41f)
        }
        assertNull(Tonearm.progressOf(Tonearm.REST))
    }

    @Test
    fun theNeedleRidesTheGroovesOnTheHalfOfTheRecordThatShows() {
        for (i in 0..10) {
            val a = Tonearm.angleOf(i / 10f)
            // Above the slot, where the record is out.
            assertTrue(Tonearm.needleY(a) < 0.3f)
            val r = Tonearm.radiusAt(a)
            assertTrue(r in 0.188f..0.386f)
            assertEquals(i / 10f, Tonearm.progressOf(a)!!, 0.002f)
        }
        // From the outer groove in, the arm swinging further over as the recording goes.
        assertTrue(Tonearm.angleOf(0f) > Tonearm.angleOf(0.5f))
        assertTrue(Tonearm.angleOf(0.5f) > Tonearm.angleOf(1f))
        assertTrue(Tonearm.FURTHEST < Tonearm.INNER)
    }

    @Test
    fun aFingerKeepsTheArmWithinItsSwing() {
        // Right of the base and below it: no further out than its rest.
        assertEquals(Tonearm.REST, Tonearm.angleToward(1.2f, 0.6f), 0f)
        // Left of the base and below it: no further in than its furthest.
        assertEquals(Tonearm.FURTHEST, Tonearm.angleToward(0.2f, 0.55f), 0f)
        // Over the record, where the finger is.
        val a = Tonearm.angleToward(Tonearm.needleX(Tonearm.angleOf(0.3f)), Tonearm.needleY(Tonearm.angleOf(0.3f)))
        assertEquals(Tonearm.angleOf(0.3f), a, 0.001f)
        assertTrue(Tonearm.distanceTo(Tonearm.PIVOT_X, Tonearm.PIVOT_Y - 0.2f, Tonearm.REST) < 0.001f)
        assertTrue(Tonearm.distanceTo(0.5f, 0.4f, Tonearm.REST) > 0.3f)
    }

    @Test
    fun playingItSwingsOverThenComesDownWhereTheRecordingIs() {
        val arm = TonearmStage()
        assertTrue(arm.atRest)
        arm.progress = 0.25f
        arm.playing = true
        arm.run(0.1f)
        // Lifted off its rest first, not yet gone anywhere.
        assertEquals(Tonearm.REST, arm.angle, 0f)
        assertTrue(arm.lift > 0.4f)
        arm.run(0.25f)
        // Then it swings, raised, towards the record.
        assertTrue(arm.angle < Tonearm.REST)
        assertEquals(1f, arm.lift, 0f)
        arm.run(2f)
        assertEquals(Tonearm.angleOf(0.25f), arm.angle, 0.001f)
        assertEquals(0f, arm.lift, 0f)
        assertEquals(1, arm.landings)
        assertTrue(arm.atRest)
    }

    @Test
    fun stoppedItIsLiftedFirstThenGoesBack() {
        val arm = TonearmStage()
        arm.playing = true
        arm.run(2f)
        val on = arm.angle
        arm.playing = false
        arm.run(0.1f)
        // Lifting, it has not yet left its groove.
        assertEquals(on, arm.angle, 0.0001f)
        assertTrue(arm.lift > 0f)
        arm.run(2f)
        assertEquals(Tonearm.REST, arm.angle, 0.001f)
        // And lies down on its rest, which is no landing to feel.
        assertEquals(0f, arm.lift, 0f)
        assertEquals(1, arm.landings)
        assertTrue(arm.atRest)
    }

    @Test
    fun letGoOverTheGroovesItIsLoweredAndWaitsForTheSound() {
        val arm = TonearmStage()
        arm.hold()
        arm.drag(Tonearm.angleOf(0.6f))
        arm.run(0.2f)
        assertEquals(Tonearm.angleOf(0.6f), arm.angle, 0f)
        assertEquals(1f, arm.lift, 0f)
        arm.release(play = true)
        arm.run(0.5f)
        // Not playing yet, but the needle is down where it was let go.
        assertEquals(Tonearm.angleOf(0.6f), arm.angle, 0.001f)
        assertEquals(0f, arm.lift, 0f)
        arm.progress = 0.6f
        arm.playing = true
        arm.run(1f)
        assertEquals(Tonearm.angleOf(0.6f), arm.angle, 0.001f)
        assertEquals(0f, arm.lift, 0f)
    }

    @Test
    fun ifTheSoundNeverComesTheArmGoesBack() {
        val arm = TonearmStage()
        arm.hold()
        arm.drag(Tonearm.angleOf(0.2f))
        arm.release(play = true)
        arm.run(6f)
        assertEquals(Tonearm.REST, arm.angle, 0.001f)
        assertEquals(0f, arm.lift, 0f)
    }

    @Test
    fun liftedOffWhilePlayingItStaysOffUntilTheSoundStops() {
        val arm = TonearmStage()
        arm.progress = 0.1f
        arm.playing = true
        arm.run(2f)
        arm.hold()
        arm.drag(Tonearm.REST)
        arm.release(play = false)
        arm.run(0.3f)
        // Still playing for a moment: it does not swing back onto the record.
        assertTrue(arm.angle > Tonearm.OUTER)
        arm.playing = false
        arm.run(2f)
        assertEquals(Tonearm.REST, arm.angle, 0.001f)
        assertNotNull(arm)
        assertFalse(arm.held)
    }

    @Test
    fun allAtOnceWhenAnimationsAreOff() {
        val arm = TonearmStage()
        arm.progress = 0.5f
        arm.playing = true
        arm.settle()
        assertEquals(Tonearm.angleOf(0.5f), arm.angle, 0f)
        assertEquals(0f, arm.lift, 0f)
        assertEquals(1, arm.landings)
        arm.playing = false
        arm.settle()
        arm.settle()
        assertEquals(Tonearm.REST, arm.angle, 0f)
        assertEquals(0f, arm.lift, 0f)
        assertEquals(1, arm.landings)
    }

    @Test
    fun itAsksForNoFrameLyingStill() {
        val arm = TonearmStage()
        assertTrue(arm.atRest)
        arm.run(1f)
        assertTrue(arm.atRest)
        assertEquals(Tonearm.REST, arm.angle, 0f)
        assertEquals(0f, arm.lift, 0f)
    }
}
