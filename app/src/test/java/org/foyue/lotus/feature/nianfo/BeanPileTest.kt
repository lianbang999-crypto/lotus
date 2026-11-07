package org.foyue.lotus.feature.nianfo

import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeanPileTest {
    private fun ids(n: Int) = (0 until n).map { "bean-$it" }

    private fun settled(ids: List<String>) = BeanPile().apply { ids.forEachIndexed { i, id -> settle(id, i % 2 == 0) } }

    @Test
    fun theSameBeansComeToRestInTheSamePlaces() {
        val a = settled(ids(30)).beans.map { Triple(it.u, it.v, it.rot) }
        val b = settled(ids(30)).beans.map { Triple(it.u, it.v, it.rot) }
        assertEquals(a, b)
    }

    @Test
    fun aBeanFoundAgainLiesWhereItRested() {
        val pile = BeanPile()
        pile.settle("x", true, BeanRest(12f, -7f, 2f))
        val bean = pile.beans.single()
        assertEquals(12f, bean.u)
        assertEquals(-7f, bean.v)
        assertEquals(2f, bean.rot)
        assertFalse(pile.moving)
    }

    @Test
    fun colourMakesNoDifferenceToWhereABeanLies() {
        val allWhite = BeanPile().apply { ids(12).forEach { settle(it, true) } }.beans.map { it.u to it.v }
        val allBlack = BeanPile().apply { ids(12).forEach { settle(it, false) } }.beans.map { it.u to it.v }
        assertEquals(allWhite, allBlack)
    }

    @Test
    fun everyBeanStaysInTheBowlAndRests() {
        val pile = settled(ids(120))
        assertFalse(pile.moving)
        pile.beans.forEach { assertTrue(hypot(it.u, it.v) <= BowlShape.FLOOR + 0.01f) }
    }

    @Test
    fun aDroppedBeanFallsLandsAndStops() {
        val pile = BeanPile()
        pile.drop("x", false, 10f, 5f, 66f)
        assertTrue(pile.moving)
        repeat(600) { pile.advance(1f / 60f) }
        assertFalse(pile.moving)
        assertEquals(0f, pile.beans.single().z)
        assertTrue(pile.drainLandings() > 0)
        assertEquals(0, pile.drainLandings())
    }

    @Test
    fun beansPushEachOtherAside() {
        val pile = settled(ids(8))
        val beans = pile.beans
        for (i in beans.indices) for (j in i + 1 until beans.size) {
            val du = beans[i].u - beans[j].u
            val dv = (beans[i].v - beans[j].v) * 0.58f
            assertTrue("beans $i and $j lie on each other", hypot(du, dv) > BowlShape.BEAN)
        }
    }

    @Test
    fun aTapMakesThemHopAndTheySettleAgain() {
        val pile = settled(ids(10))
        pile.jolt()
        assertTrue(pile.moving)
        repeat(900) { pile.advance(1f / 60f) }
        assertFalse(pile.moving)
    }

    @Test
    fun aSlightTiltLeavesThemWhereTheyLieAndAHardOneMovesThem() {
        val pile = settled(ids(5))
        val before = pile.beans.map { it.u }
        pile.tilt(10f, 0f, 1f / 60f)
        repeat(60) { pile.advance(1f / 60f) }
        assertEquals(before, pile.beans.map { it.u })
        repeat(40) {
            pile.tilt(600f, 0f, 1f / 60f)
            pile.advance(1f / 60f)
        }
        assertTrue(pile.beans.zip(before).all { (b, u) -> b.u > u })
    }

    @Test
    fun takenOutABeanIsGone() {
        val pile = settled(ids(3))
        assertTrue("bean-1" in pile)
        pile.remove("bean-1")
        assertFalse("bean-1" in pile)
        assertEquals(2, pile.beans.size)
    }

    @Test
    fun aFingerFindsTheNearestBeanWithinReach() {
        val pile = BeanPile()
        pile.settle("x", true, BeanRest(0f, 0f, 0f))
        val y = BowlShape.groundY(0f, 0f)
        assertNotNull(pile.at(BowlShape.CENTER_X + 3f, y, 16f))
        assertNull(pile.at(BowlShape.CENTER_X + 40f, y, 16f))
    }

    @Test
    fun aJoltToAVeryFullBowlStillComesToRest() {
        val pile = BeanPile()
        repeat(90) { pile.settle("b$it", it % 2 == 0) }
        pile.jolt()
        pile.hop("b0")
        repeat(1200) { pile.advance(1f / 120f) }
        assertFalse(pile.moving)
    }
}
