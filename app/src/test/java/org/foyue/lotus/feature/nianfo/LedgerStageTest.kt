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

    @Test
    fun turningToAnotherDayLeavesNothingOfThisOne() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("old")), mapOf("old" to BeanRest(0f, 0f, 0f)))
        stage.launch("flying", true, stage.seed(true), null, 0f, 0f)
        stage.clearDay()
        assertTrue(stage.pile.beans.isEmpty())
        assertTrue(stage.flights.isEmpty())
        stage.sync(listOf(bean("other")), emptyMap())
        assertEquals(listOf("other"), stage.pile.beans.map { it.id })
    }

    @Test
    fun aBeanIsBackfilledOnlyIfPutDownOnAnotherDay() {
        val zone = java.time.ZoneId.of("Asia/Taipei")
        val noon = java.time.LocalDate.parse("2026-11-06").atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        assertFalse(bean("a", at = noon).backfilled(zone))
        assertTrue(bean("b", at = noon + 86_400_000L).backfilled(zone))
    }

    private fun jar(whites: Int, blacks: Int) = List(whites + blacks) { JarBean("old$it", it < whites, "2026-11-01", if (it == 0) "words" else "") }

    private fun LedgerStage.opened(whites: Int, blacks: Int) = apply {
        setJar(jar(whites, blacks))
        openJar()
        run(0.6f)
    }

    @Test
    fun theJarOpensOverTheBowlAndTheBowlMakesRoom() {
        val stage = LedgerStage()
        val low = stage.jarY()
        stage.opened(3, 3)
        assertTrue(stage.viewing)
        assertTrue(stage.jarY() < low)
        assertEquals(130f, stage.bowlDrop, 0.01f)
    }

    @Test
    fun onlyTheColourChosenPoursAndTheJarGivesNoMoreThanItHas() {
        val stage = LedgerStage().opened(5, 4)
        stage.startPour(true)
        stage.run(3f)
        stage.stopPour()
        stage.run(2f)
        val out = stage.pile.beans.filter { it.id.startsWith("jar:") }
        assertEquals(5, out.size)
        assertTrue(out.all { it.white })
        assertFalse(stage.hasLeft(true))
        assertTrue(stage.hasLeft(false))
    }

    @Test
    fun aPouredColourGathersOnItsOwnSide() {
        val stage = LedgerStage().opened(10, 10)
        stage.startPour(true)
        stage.run(2f)
        stage.stopPour()
        stage.startPour(false)
        stage.run(2f)
        stage.stopPour()
        stage.run(6f)
        val out = stage.pile.beans.filter { it.id.startsWith("jar:") }
        assertTrue(out.filter { it.white }.map { it.u }.average() < -15.0)
        assertTrue(out.filter { !it.white }.map { it.u }.average() > 15.0)
    }

    @Test
    fun aTapPoursAFewAndAHoldPoursOn() {
        val stage = LedgerStage().opened(40, 0)
        stage.startPour(true, once = true)
        stage.run(3f)
        assertEquals(8, stage.pile.beans.size)
    }

    @Test
    fun closingPutsBackAllThatWasLentAndLeavesTheDayInTheBowl() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("today")), mapOf("today" to BeanRest(0f, 0f, 0f)))
        stage.opened(6, 6)
        stage.startPour(true)
        stage.run(2f)
        stage.stopPour()
        var closed = 0
        stage.closeJar { closed++ }
        stage.run(4f)
        assertFalse(stage.viewing)
        assertEquals(1, closed)
        assertEquals(listOf("today"), stage.pile.beans.map { it.id })
        assertTrue(stage.slots.none { it.gone })
        assertEquals(12, stage.slots.size)
        stage.run(2f)
        assertTrue(stage.calm)
    }

    @Test
    fun theDaysRecordsTakeNothingFromTheBowlThatTheJarLentIt() {
        val stage = LedgerStage().opened(4, 0)
        stage.startPour(true)
        stage.run(1.5f)
        stage.stopPour()
        stage.sync(emptyList(), emptyMap())
        assertEquals(4, stage.pile.beans.size)
    }

    @Test
    fun shakingLosesTheOrderAndNoBean() {
        val stage = LedgerStage().opened(20, 20)
        val before = stage.slots.map { it.bean.id }
        stage.stir(60)
        val after = stage.slots.map { it.bean.id }
        assertEquals(before.toSet(), after.toSet())
        assertEquals(before.size, after.size)
        assertFalse(before == after)
    }

    @Test
    fun aBeanPickedOutSaysItsDayAndStaysInTheJar() {
        val stage = LedgerStage().opened(1, 0)
        val one = stage.pickOne()
        assertEquals("old0", one?.id)
        assertEquals("words", stage.picked?.words)
        assertEquals(1, stage.slots.count { !it.gone })
        stage.dropPick()
        assertEquals(null, stage.picked)
    }

    @Test
    fun theJarIsNotOpenedOnWaterOrOnAnEarlierDay() {
        val water = LedgerStage()
        water.setVessel(Vessel.Water)
        water.openJar()
        assertFalse(water.viewing)
        val earlier = LedgerStage()
        earlier.showJar = false
        earlier.openJar()
        assertFalse(earlier.viewing)
    }

    @Test
    fun aPourCarriesTheBowlIntoTheJarAndSaysSoOnceTheLastIsIn() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a"), bean("b", white = false, at = 2)), emptyMap())
        var done = 0
        stage.pourBowl { done++ }
        assertFalse(stage.calm)
        stage.run(0.01f)
        assertEquals(0, done)
        stage.run(2f)
        assertEquals(1, done)
        assertTrue(stage.pile.beans.isEmpty())
        assertEquals(setOf("a", "b"), stage.slots.map { it.bean.id }.toSet())
    }

    @Test
    fun aBeanGoneOverTheLipDoesNotComeBackWithTheRecords() {
        val stage = LedgerStage()
        val day = listOf(bean("a"), bean("b", at = 2), bean("c", at = 3))
        stage.sync(day, emptyMap())
        stage.pourBowl()
        stage.run(2f)
        stage.sync(day, emptyMap())
        assertTrue(stage.pile.beans.isEmpty())
        stage.setJar(emptyList())
        assertEquals(3, stage.slots.size)
    }

    @Test
    fun heldStillOrOnWaterAPourIsAtOnce() {
        val still = LedgerStage()
        still.holdStill(true)
        still.sync(listOf(bean("a")), emptyMap())
        var done = false
        still.pourBowl { done = true }
        assertTrue(done)
        assertTrue(still.pile.beans.isEmpty())
        assertEquals(1, still.slots.size)

        val water = LedgerStage()
        water.setVessel(Vessel.Water)
        water.sync(listOf(bean("a")), emptyMap())
        done = false
        water.pourBowl { done = true }
        assertTrue(done)
        assertTrue(water.pile.beans.isEmpty())
    }

    @Test
    fun heldStillTheJarOpensAndPoursAtOnce() {
        val stage = LedgerStage()
        stage.holdStill(true)
        stage.setJar(jar(3, 2))
        stage.openJar()
        assertEquals(1f, stage.viewT)
        stage.startPour(true)
        assertEquals(3, stage.pile.beans.size)
        assertFalse(stage.pile.moving)
        var closed = false
        stage.closeJar { closed = true }
        assertTrue(closed)
        assertTrue(stage.pile.beans.isEmpty())
        assertEquals(0f, stage.viewT)
    }

    @Test
    fun anotherMonthsJarTakesBackWhatTheLastOneLent() {
        val stage = LedgerStage().opened(5, 0)
        stage.startPour(true)
        stage.run(1.5f)
        stage.stopPour()
        stage.anotherJar(listOf(JarBean("other", false, "2026-10-01", "")))
        assertTrue(stage.pile.beans.isEmpty())
        assertEquals(listOf("other"), stage.slots.map { it.bean.id })
        assertTrue(stage.hasLeft(false))
        assertFalse(stage.hasLeft(true))
    }

    @Test
    fun aHandOnTheBowlPoursOnlyWhereThereIsSomethingToPourAndAJarToPourItIn() {
        var asked = 0
        val stage = LedgerStage()
        stage.onHandPour = { asked++ }
        stage.handPour()
        assertEquals(0, asked)
        stage.sync(listOf(bean("a")), emptyMap())
        stage.handPour()
        assertEquals(1, asked)
        stage.showJar = false
        stage.handPour()
        assertEquals(1, asked)
    }

    @Test
    fun aPetalComesDownNowAndThenAndGoes() {
        val stage = LedgerStage()
        var seen = false
        repeat(60 * 30) {
            stage.advance(1f / 60f)
            if (stage.petalAlpha > 0f) seen = true
        }
        assertTrue(seen)
        stage.run(45f)
        val heldStill = LedgerStage()
        heldStill.holdStill(true)
        assertEquals(0f, heldStill.petalAlpha)
    }

    @Test
    fun aBeanGivesWhenItLandsAndThatDiesAway() {
        val pile = BeanPile()
        pile.drop("x", true, 0f, 0f, 80f)
        var gave = 0f
        repeat(40) {
            pile.advance(1f / 60f)
            gave = maxOf(gave, pile.beans[0].squash)
        }
        assertTrue(gave > 0.2f)
        repeat(600) { pile.advance(1f / 60f) }
        assertEquals(0f, pile.beans[0].squash)
        assertFalse(pile.moving)
    }

    @Test
    fun aWaitingBeanComesUpAfterOneIsPutDown() {
        val stage = LedgerStage()
        stage.run(1f)
        assertEquals(1f, stage.seedGrown(true))
        stage.launch("x", true, stage.seed(true), null, 0f, 0f)
        assertTrue(stage.seedGrown(true) < 0.1f)
        assertEquals(1f, stage.seedGrown(false))
        stage.run(0.3f)
        assertEquals(1f, stage.seedGrown(true))
    }

    @Test
    fun aBeanBroughtBackDropsToItsPlace() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a")), mapOf("a" to BeanRest(5f, 5f, 0f)))
        stage.takeOut("a")
        stage.comeBack("a")
        stage.sync(listOf(bean("a")), mapOf("a" to BeanRest(5f, 5f, 0f)))
        val back = stage.pile.beans.single()
        assertTrue(back.z > 0f)
        assertEquals(5f, back.u)
    }

    @Test
    fun turningToAnotherDayWithTheJarOpenShutsItAndLeavesNothingLent() {
        val stage = LedgerStage().opened(4, 0)
        stage.startPour(true)
        stage.run(1.5f)
        stage.shutJarAtOnce()
        stage.clearDay()
        assertFalse(stage.viewing)
        assertTrue(stage.pile.beans.isEmpty())
        assertTrue(stage.slots.none { it.gone })
        stage.run(1f)
        assertEquals(0f, stage.viewT)
    }

    @Test
    fun aBeanTakenAwayAfterThePouringLeavesTheJarToo() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a"), bean("b", at = 2)), emptyMap())
        stage.run(1f)
        var poured = false
        stage.pourBowl { poured = true }
        stage.run(3f)
        assertTrue(poured)
        stage.setJar(listOf(JarBean("a", true, "2026-11-06", ""), JarBean("b", true, "2026-11-06", "")))
        stage.takeOut("a")
        assertEquals(listOf("b"), stage.slots.map { it.bean.id })
        stage.setJar(listOf(JarBean("b", true, "2026-11-06", "")))
        assertEquals(listOf("b"), stage.slots.map { it.bean.id })
    }

    @Test
    fun aLineWrittenAfterThePouringIsWhatTheJarThenSays() {
        val stage = LedgerStage()
        stage.setJar(listOf(JarBean("a", true, "2026-11-06", "")))
        stage.setJar(listOf(JarBean("a", true, "2026-11-06", "讓座")))
        assertEquals("讓座", stage.slots.single().bean.words)
    }

    @Test
    fun aPouringTakenBackFallsIntoTheBowlAgain() {
        val stage = LedgerStage()
        val records = listOf(bean("a"), bean("b", at = 2))
        stage.sync(records, emptyMap())
        stage.run(1f)
        stage.pourBowl()
        stage.run(3f)
        assertTrue(stage.pile.beans.isEmpty())
        assertEquals(setOf("a", "b"), stage.slots.map { it.bean.id }.toSet())
        stage.takeBackPour(listOf("a", "b"))
        stage.sync(records, emptyMap())
        assertTrue(stage.slots.isEmpty())
        assertEquals(setOf("a", "b"), stage.pile.beans.map { it.id }.toSet())
        assertTrue(stage.pile.beans.all { it.z > 0f })
        stage.run(3f)
        assertFalse(stage.pile.moving)
    }

    private fun LedgerStage.tilt(seconds: Float, force: Float, upright: Boolean) =
        repeat((seconds * 60).toInt()) {
            feel(0f, force, 1f / 60f, upright)
            advance(1f / 60f)
        }

    @Test
    fun pickingThePhoneUpToReadItPoursNothing() {
        var asked = 0
        val stage = LedgerStage()
        stage.onHandPour = { asked++ }
        stage.sync(listOf(bean("a")), emptyMap())
        stage.run(3f)
        // Brought up sharply, to where a phone is read: however long it stays.
        stage.tilt(0.5f, 800f, upright = false)
        stage.tilt(3f, 0f, upright = false)
        assertEquals(0, asked)
    }

    @Test
    fun thePhoneHeldUprightLeansTheBowlThenPoursAndLoweredInTimeNothingHappens() {
        var asked = 0
        val stage = LedgerStage()
        stage.onHandPour = { asked++ }
        stage.sync(listOf(bean("a")), emptyMap())
        stage.run(3f)
        stage.tilt(0.4f, 800f, upright = true)
        assertEquals(0, asked)
        assertTrue(stage.bowlTip > 0.02f)
        stage.tilt(2f, 0f, upright = false)
        assertEquals(0, asked)
        assertTrue(stage.bowlTip < 0.01f)
        stage.tilt(1f, 800f, upright = true)
        assertEquals(1, asked)
    }

    @Test
    fun heldTippedPastUprightPoursWithNoJoltNeeded() {
        var asked = 0
        val stage = LedgerStage()
        stage.onHandPour = { asked++ }
        stage.sync(listOf(bean("a")), emptyMap())
        stage.run(3f)
        // Brought round slowly, as a hand tips a bowl: the posture says it, not the speed.
        stage.tilt(1f, 0f, upright = true)
        assertEquals(1, asked)
    }

    @Test
    fun onlyAPhoneTippedJustPastUprightPours() {
        // Held to read, it leans back; in a stand or against a cup, it leans back too.
        assertFalse(tippedToPour(y = 6.9f, z = 6.9f))
        assertFalse(tippedToPour(y = 9.3f, z = 3.1f))
        assertFalse(tippedToPour(y = 9.8f, z = 0.2f))
        // Flat on the table, or held face down over one's head in bed.
        assertFalse(tippedToPour(y = 0f, z = 9.8f))
        assertFalse(tippedToPour(y = 1f, z = -9.7f))
        // Stood on its foot and tipped a little towards the floor.
        assertTrue(tippedToPour(y = 9.5f, z = -2.2f))
    }

    @Test
    fun aBeanTurnedOverChangesColourWhereItLies() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a", white = true, at = 1L), bean("b", white = true, at = 2L)), emptyMap())
        stage.run(3f)
        val before = stage.pile.beans.first { it.id == "a" }
        stage.sync(listOf(bean("a", white = false, at = 1L), bean("b", white = true, at = 2L)), emptyMap())
        val after = stage.pile.beans.first { it.id == "a" }
        assertFalse(after.white)
        assertEquals(before.u, after.u, 0.001f)
        assertEquals(before.v, after.v, 0.001f)
        assertEquals(listOf("a", "b"), stage.pile.beans.map { it.id })
    }

    @Test
    fun aBeanTurnedOverInTheJarIsSeenThere() {
        val stage = LedgerStage()
        stage.setJar(listOf(JarBean("a", true, "2026-11-01", "")))
        assertTrue(stage.slots.single().bean.white)
        stage.setJar(listOf(JarBean("a", false, "2026-11-01", "")))
        assertFalse(stage.slots.single().bean.white)
    }

    @Test
    fun aBeanWhoseWriteFailsAfterLandingRisesOutAgain() {
        val stage = LedgerStage()
        stage.setVessel(Vessel.Bowl)
        stage.launch("a", true, stage.seed(true), null, 0f, 0f)
        stage.run(1f)
        assertTrue("a" in stage.pile)
        stage.cancel("a")
        assertFalse("a" in stage.pile)
        assertEquals(1, stage.lifted.size)
    }

    @Test
    fun aFullStillPageAsksForNoNewPictures() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a")), emptyMap())
        stage.run(2f)
        var pictures = stage.frame
        var quiet = false
        // Between one petal and the next, nothing at all is drawn.
        repeat(6000) {
            stage.advance(1f / 60f)
            if (stage.frame == pictures) quiet = true
            pictures = stage.frame
        }
        assertTrue(quiet)
    }

    @Test
    fun aBeanTakenUpRisesAndGoesBackDownToWhereItLies() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a"), bean("b", white = false, at = 2)), emptyMap())
        stage.run(5f)
        stage.takeUp("b")
        assertEquals("b", stage.heldId)
        stage.run(0.5f)
        assertEquals(1f, stage.heldT, 0f)
        assertTrue(stage.calm || stage.pile.moving)
        stage.putDown()
        stage.run(0.5f)
        assertEquals(null, stage.heldId)
        // It was never taken out of the pile: the day still holds both.
        assertEquals(setOf("a", "b"), stage.pile.beans.map { it.id }.toSet())
    }

    @Test
    fun aBeanTakenUpThatLeavesTheDayIsNotPutBack() {
        val stage = LedgerStage()
        stage.sync(listOf(bean("a")), emptyMap())
        stage.takeUp("a")
        stage.sync(emptyList(), emptyMap())
        stage.run(0.2f)
        assertEquals(null, stage.heldId)
    }

    @Test
    fun noBeanIsTakenUpThatIsNotInTheBowl() {
        val stage = LedgerStage()
        stage.takeUp("nothing")
        assertEquals(null, stage.heldId)
    }
}
