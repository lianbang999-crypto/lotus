package org.foyue.lotus.feature.journal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import org.foyue.lotus.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InkStageTest {
    private fun flight(id: String = "a") = InkFlight(
        id = id,
        text = "看牙",
        kind = RecordType.Event,
        color = Color.Black,
        onColor = Color.White,
        from = Rect(0f, 500f, 300f, 530f),
        to = Rect(10f, 10f, 60f, 24f),
        startSp = 20f,
    )

    /** Runs the stage at 60 frames a second until it rests; the time it took, in ms. */
    private fun InkStage.settle(limit: Float = 5_000f): Float {
        var t = 0f
        while (awake && t < limit) {
            advance(16f)
            t += 16f
        }
        return t
    }

    @Test
    fun aStageLeftAloneAsksForNoFrames() {
        assertFalse(InkStage().awake)
    }

    @Test
    fun aLineLandsOnceThenComesThroughAndRests() {
        val landed = mutableListOf<String>()
        val stage = InkStage { landed += it.id }
        stage.fly(flight())
        assertTrue(stage.awake)
        assertEquals("a", stage.pendingId)
        assertEquals(0f, stage.uncovered)
        val took = stage.settle()
        assertEquals(listOf("a"), landed)
        assertNull(stage.flight)
        assertNull(stage.pendingId)
        assertEquals(1f, stage.uncovered)
        assertFalse(stage.awake)
        assertTrue("about the flight and its uncovering, took $took", took < FLIGHT_MS + UNCOVER_MS + 40f)
    }

    @Test
    fun aSecondLineLandsTheFirstAtOnce() {
        val landed = mutableListOf<String>()
        val stage = InkStage { landed += it.id }
        stage.fly(flight("a"))
        stage.advance(16f)
        stage.fly(flight("b"))
        assertEquals(listOf("a"), landed)
        assertEquals("b", stage.pendingId)
        stage.settle()
        assertEquals(listOf("a", "b"), landed)
    }

    @Test
    fun aLineCanBeReaimedOnlyByItsOwnId() {
        val stage = InkStage()
        val f = flight("a")
        stage.fly(f)
        val there = Rect(1f, 2f, 3f, 4f)
        stage.retarget("b", there)
        assertEquals(Rect(10f, 10f, 60f, 24f), f.to)
        stage.retarget("a", there)
        assertEquals(there, f.to)
    }

    @Test
    fun inkDries() {
        val stage = InkStage()
        stage.halo(Offset(5f, 5f), Color.Black, 20f)
        assertTrue(stage.awake)
        stage.settle()
        assertTrue(stage.halos.isEmpty())
        assertFalse(stage.awake)
    }

    @Test
    fun theClosedSheetGoesDownAndIsGone() {
        val stage = InkStage()
        stage.sheetLeaving(top = 400f, floor = 800f)
        stage.advance(100f)
        val partway = stage.sheetTop!!
        assertTrue(partway > 400f && partway < 800f)
        stage.settle()
        assertNull(stage.sheetTop)
        assertFalse(stage.awake)
    }
}
