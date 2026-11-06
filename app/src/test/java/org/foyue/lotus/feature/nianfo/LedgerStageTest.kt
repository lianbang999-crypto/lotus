package org.foyue.lotus.feature.nianfo

import androidx.compose.ui.geometry.Offset
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerStageTest {
    private fun bean(id: String, white: Boolean = true, at: Long = 1L) = Record(
        id = id,
        type = (if (white) RecordType.Merit else RecordType.Fault).id,
        date = "2026-11-06",
        aiReadable = false,
        createdAt = at,
        updatedAt = at,
    )

    private fun LedgerStage.run(seconds: Float) = repeat((seconds * 60).toInt()) { advance(1f / 60f) }

    @Test
    fun aRecordFoundLiesInTheBowlAndOneGoneLeavesIt() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a"), bean("b", white = false, at = 2)), emptyMap())
        assertEquals(listOf("a", "b"), stage.pile.beans.map { it.id })
        stage.sync(listOf(bean("b", white = false, at = 2)), emptyMap())
        assertEquals(listOf("b"), stage.pile.beans.map { it.id })
    }

    @Test
    fun aNewDayIsEmpty() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a")), emptyMap())
        stage.sync(emptyList(), emptyMap())
        assertTrue(stage.pile.beans.isEmpty())
    }

    @Test
    fun aBeanFliesLandsAndRestsWithBothColoursAlike() {
        val stage = LedgerStage()
        stage.launch("w", true, stage.seed(true), null, 5f, 5f)
        stage.launch("k", false, stage.seed(false), null, -5f, 5f)
        assertEquals(2, stage.flights.size)
        assertTrue(stage.pile.beans.isEmpty())
        stage.run(0.5f)
        assertTrue(stage.flights.isEmpty())
        assertEquals(setOf("w", "k"), stage.pile.beans.map { it.id }.toSet())
        stage.run(10f)
        assertFalse(stage.pile.moving)
    }

    @Test
    fun aBeanWhoseWriteHasNotArrivedIsNotTakenAway() {
        val stage = LedgerStage()
        stage.launch("new", true, stage.seed(true), null, 0f, 0f)
        stage.sync(emptyList(), emptyMap())
        assertEquals(1, stage.flights.size)
        stage.run(0.5f)
        stage.sync(emptyList(), emptyMap())
        assertEquals(listOf("new"), stage.pile.beans.map { it.id })
        stage.sync(listOf(bean("new")), emptyMap())
        assertEquals(listOf("new"), stage.pile.beans.map { it.id })
    }

    @Test
    fun aFailedWriteLeavesNoBean() {
        val stage = LedgerStage()
        stage.launch("x", false, stage.seed(false), null, 0f, 0f)
        stage.cancel("x")
        stage.run(1f)
        assertTrue(stage.pile.beans.isEmpty())
        assertTrue(stage.flights.isEmpty())
    }

    @Test
    fun onWaterABeanRipplesAndSinksYetLiesInTheBowlWhenTurnedTo() {
        val stage = LedgerStage()
        stage.setVessel(Vessel.Water)
        stage.launch("x", true, stage.seed(true), null, 0f, 0f)
        stage.run(0.5f)
        assertEquals(1, stage.sinking.size)
        assertTrue(stage.ripples.isNotEmpty())
        assertEquals(listOf("x"), stage.pile.beans.map { it.id })
        stage.run(2f)
        assertTrue(stage.sinking.isEmpty())
    }

    @Test
    fun turningChangesOverAndSettles() {
        val stage = LedgerStage()
        stage.setVessel(Vessel.Bowl)
        assertEquals(0f, stage.change)
        stage.setVessel(Vessel.Water)
        stage.advance(0.1f)
        assertTrue(stage.change in 0.01f..0.99f)
        stage.run(1f)
        assertEquals(1f, stage.change)
    }

    @Test
    fun theFirstVesselKnownIsNotAChange() {
        val stage = LedgerStage()
        stage.setVessel(Vessel.Water)
        assertEquals(1f, stage.change)
    }

    @Test
    fun heldStillEverythingArrivesAtOnce() {
        val stage = LedgerStage()
        stage.holdStill(true)
        stage.launch("x", true, stage.seed(true), null, 0f, 0f)
        assertTrue(stage.flights.isEmpty())
        assertEquals(listOf("x"), stage.pile.beans.map { it.id })
        assertFalse(stage.pile.moving)
    }

    @Test
    fun aTapOnABeanFindsItAndATapOnTheBowlFindsNone() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("x")), mapOf("x" to BeanRest(0f, 0f, 0f)))
        val at = Offset(BowlShape.CENTER_X, BowlShape.groundY(0f, 0f))
        assertEquals("x", stage.touch(at)?.id)
        assertEquals(null, stage.touch(Offset(BowlShape.CENTER_X, BowlShape.RIM_Y + 90f)))
    }

    @Test
    fun anUnknownVesselKeyIsTheBowl() {
        assertEquals(Vessel.Bowl, Vessel.of(null))
        assertEquals(Vessel.Bowl, Vessel.of("nonsense"))
        assertEquals(Vessel.Water, Vessel.of("water"))
    }

    @Test
    fun aBeanLetGoOverTheBowlFallsFromTheFingerAndATappedOneArcs() {
        val stage = LedgerStage()
        val over = Offset(BowlShape.CENTER_X, BowlShape.RIM_Y - 20f)
        stage.launch("carried", true, over, null, 0f, 0f)
        val fall = stage.flights.single()
        assertTrue("does not rise from the finger", fall.high >= over.y - 0.01f)
        assertTrue(fall.to.y > over.y)
        stage.run(0.3f)
        assertEquals(listOf("carried"), stage.pile.beans.map { it.id })

        stage.launch("tapped", false, stage.seed(false), null, 5f, 5f)
        val arc = stage.flights.single()
        assertTrue(arc.high < arc.to.y)
    }

    @Test
    fun aBeanLetGoOnTheWaterFallsWhereItWasLetGo() {
        val stage = LedgerStage()
        stage.setVessel(Vessel.Water)
        val at = Offset(POND_CENTER.x, POND_CENTER.y)
        stage.launch("x", true, at, at, 0f, 0f)
        assertTrue(stage.flights.single().high >= at.y - 0.01f)
        stage.run(0.3f)
        assertEquals(at.x, stage.ripples.first().at.x)
    }

    @Test
    fun onlyAnEmptyPageGreetsAndOnlyOnce() {
        val empty = LedgerStage()
        empty.sync(emptyList(), emptyMap())
        var hopped = 0f
        repeat(180) {
            empty.advance(1f / 60f)
            hopped = maxOf(hopped, empty.seedHop(true))
        }
        assertTrue(hopped > 0f)
        assertEquals(0f, empty.seedHop(true))

        val full = LedgerStage()
        full.sync(listOf(bean("a")), emptyMap())
        hopped = 0f
        repeat(180) {
            full.advance(1f / 60f)
            hopped = maxOf(hopped, full.seedHop(false))
        }
        assertEquals(0f, hopped)
    }

    @Test
    fun aPageWithNothingHappeningIsCalmAndABeanEndsIt() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a")), mapOf("a" to BeanRest(0f, 0f, 0f)))
        stage.run(2f)
        assertTrue(stage.calm)
        stage.launch("b", true, stage.seed(true), null, 0f, 0f)
        assertFalse(stage.calm)
        stage.run(8f)
        assertTrue(stage.calm)
    }

    @Test
    fun aBeanStaysWithinTheRimAtTheBackOfTheBowl() {
        val stage = LedgerStage()
        stage.launch("x", true, stage.seed(true), null, 0f, -60f)
        repeat(100) { i -> stage.pile.tilt(0f, -900f, 1f / 60f); stage.advance(1f / 60f) }
        val b = stage.pile.beans.single()
        assertTrue(BowlShape.groundY(b.u, b.v) - BowlShape.BEAN > BowlShape.RIM_Y - BowlShape.RIM_RY + 7f)
    }
}
