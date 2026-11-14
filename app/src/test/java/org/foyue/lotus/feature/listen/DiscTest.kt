package org.foyue.lotus.feature.listen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DiscTest {
    @Test
    fun aKindOfSeriesHasItsOwnPainting() {
        assertEquals(Label.Pond, labelOf("讲经"))
        assertEquals(Label.Pond, labelOf("講經"))
        assertEquals(Label.Trees, labelOf("问答"))
        assertEquals(Label.Flowers, labelOf("诗偈"))
        assertEquals(Label.Bridge, labelOf("故事"))
        assertEquals(Label.Tower, labelOf("传记"))
        assertEquals(Label.Scrolls, labelOf("有声书"))
        assertEquals(Label.Mala, labelOf("课诵"))
        assertEquals(Label.Music, labelOf("讲座"))
        // A kind the catalog adds later still has a record.
        assertEquals(Label.Music, labelOf("新类"))
    }

    @Test
    fun eachSutraLectureHasItsOwnPainting() {
        assertEquals(Label.Basket, recordDesign("amtj", "讲经", 7).label)
        assertEquals(Label.Sunset, recordDesign("gjszs", "讲经", 43).label)
        assertEquals(Label.Pond, recordDesign("wlsjy", "讲经", 60).label)
        assertEquals(Label.Pond, recordDesign("a-new-sutra", "讲经", 3).label)
        val own = listOf("wlsjy", "gjszs", "ssbdy", "amtj", "pxxyp", "yttz", "xyxz", "xyxx", "xffyw", "xgzz", "yhbf", "lzsdy")
        assertEquals(own.size, own.map { recordDesign(it, "讲经", 1).label }.toSet().size)
    }

    @Test
    fun aSeriesKeepsItsRecord() {
        val a = recordDesign("amtj", "讲经", 7)
        assertEquals(a, recordDesign("amtj", "讲经", 7))
        assertEquals(7, a.bands)
        assertTrue(a.turn in 0..359)
        assertNotEquals(recordDesign("amtj", "讲经", 7).turn, recordDesign("wlsjy", "讲经", 60).turn)
    }

    @Test
    fun theGroovesHaveABandForEachRecordingUpToNine() {
        assertEquals(1, recordDesign("x", "讲经", 0).bands)
        assertEquals(1, recordDesign("x", "讲经", 1).bands)
        assertEquals(MAX_BANDS, recordDesign("x", "讲经", 196).bands)
    }

    @Test
    fun theLiveRecordHasTheBirdsAndSixBandsForTheSixWatches() {
        assertEquals(Label.Birds, LIVE_RECORD.label)
        assertEquals(6, LIVE_RECORD.bands)
    }

    @Test
    fun playingItComesUpToSpeedAndStoppedItLiesStill() {
        val stage = DiscStage()
        assertTrue(stage.atRest)
        stage.playing = true
        stage.step(5f)
        assertEquals(DiscStage.SPIN, stage.speed, 0.01f)
        assertFalse(stage.atRest)
        stage.playing = false
        stage.step(8f)
        assertEquals(0f, stage.speed, 0f)
        assertTrue(stage.atRest)
        val lying = stage.angle
        stage.step(1f)
        assertEquals(lying, stage.angle, 0f)
    }

    @Test
    fun itStartsAsABreathIsDrawnAndStopsMoreSlowlyStill() {
        val stage = DiscStage()
        stage.playing = true
        // No jolt: a quarter second in, it has barely begun.
        stage.step(0.25f)
        assertTrue(stage.speed < DiscStage.SPIN * 0.1f)
        stage.step(0.75f)
        assertTrue(stage.speed > DiscStage.SPIN * 0.3f)
        // And it never goes past its speed on the way.
        var most = 0f
        repeat(600) { stage.step(1f / 120); most = maxOf(most, stage.speed) }
        assertTrue(most <= DiscStage.SPIN + 1e-4f)
        stage.playing = false
        stage.step(1f)
        // A second after stopping, still turning more than halfway as fast: it runs down, not off.
        assertTrue(stage.speed > DiscStage.SPIN * 0.5f)
        stage.step(2f)
        assertTrue(stage.speed > 0f)
        stage.step(6f)
        assertTrue(stage.atRest)
    }

    @Test
    fun underAFingerItGoesOnlyWhereTheFingerTakesIt() {
        val stage = DiscStage()
        stage.playing = true
        stage.step(2f)
        stage.hold()
        val at = stage.angle
        stage.step(1f)
        assertEquals(at, stage.angle, 0f)
        stage.turn(0.5f)
        assertEquals((at + 0.5f) % DiscStage.TURN, stage.angle, 1e-4f)
        stage.release()
        stage.step(5f)
        assertNotEquals(at, stage.angle)
        assertEquals(DiscStage.SPIN, stage.speed, 0.01f)
    }

    @Test
    fun theSameFrameAskedTwiceMovesItOnce() {
        val a = DiscStage().apply { playing = true }
        val b = DiscStage().apply { playing = true }
        var t = 1_000_000_000L
        repeat(120) {
            t += 16_666_667L
            a.advanceTo(t)
            a.advanceTo(t)
            b.advanceTo(t)
        }
        assertEquals(b.angle, a.angle, 0f)
        assertTrue(a.angle > 0f)
    }

    @Test
    fun aLongGapBetweenFramesDoesNotThrowItRound() {
        val stage = DiscStage().apply { playing = true }
        stage.advanceTo(1L)
        stage.advanceTo(60_000_000_000L)
        assertTrue(stage.angle < 0.2f)
        stage.wake()
        stage.advanceTo(120_000_000_000L)
        assertTrue(stage.angle < 0.2f)
    }

    @Test
    fun theAngleStaysWithinOneTurn() {
        val stage = DiscStage()
        stage.turn(-0.1f)
        assertTrue(stage.angle in 0f..DiscStage.TURN)
        stage.turn(100f)
        assertTrue(stage.angle in 0f..DiscStage.TURN)
    }

    @Test
    fun aFingerGoesTheShortWayRound() {
        assertEquals(0.2f, turned(3.0f, 3.2f), 1e-5f)
        // Across the join at ±π.
        assertTrue(abs(turned(3.1f, -3.1f) - 0.0832f) < 1e-3f)
        assertTrue(abs(turned(-3.1f, 3.1f) + 0.0832f) < 1e-3f)
    }

    @Test
    fun aTurnWindsAMinute() {
        assertEquals(60_000L, woundBy(DiscStage.TURN))
        assertEquals(-30_000L, woundBy(-DiscStage.TURN / 2))
        assertEquals(0L, woundBy(0f))
    }
}
