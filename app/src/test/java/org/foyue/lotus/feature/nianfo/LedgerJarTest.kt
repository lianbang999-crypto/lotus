package org.foyue.lotus.feature.nianfo

import java.time.LocalDate
import java.time.YearMonth
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerJarTest {
    private fun jarBean(i: Int, white: Boolean = i % 2 == 0) = JarBean("b$i", white, "2026-11-01", "")

    private fun bean(id: String, date: String, at: Long, white: Boolean = true) = Record(
        id = id,
        type = (if (white) RecordType.Merit else RecordType.Fault).id,
        date = date,
        aiReadable = false,
        createdAt = at,
        updatedAt = at,
    )

    private val today = LocalDate.parse("2026-11-06")
    private val month = YearMonth.of(2026, 11)

    private fun view(all: List<Record>, pouredAt: Long = 0L, seen: LocalDate? = today, earlier: LocalDate? = null, m: YearMonth = month) =
        ledgerView(all, today, pouredAt, seen, earlier, m)

    private fun List<Record>.ids() = map { it.id }

    @Test
    fun everyBeanHasItsOwnPlaceWhileThereIsRoom() {
        val beans = List(40) { jarBean(it) }
        val slots = JarShape.slots(beans)
        assertEquals(40, slots.size)
        assertEquals(beans.map { it.id }, slots.map { it.bean.id })
    }

    @Test
    fun aVeryFullMonthStaysInTheJarAndShowsAllOfIt() {
        val beans = List(2000) { jarBean(it) }
        val slots = JarShape.slots(beans)
        assertEquals(JarShape.capacity, slots.size)
        assertTrue(JarShape.capacity in 100..170)
        assertTrue("oldest at the foot", slots.first().bean.id < slots.last().bean.id || slots.first().y > slots.last().y)
        assertTrue(slots.first().y > slots.last().y)
        assertTrue(slots.first().bean.id in setOf("b7", "b6", "b8"))
    }

    @Test
    fun noBeanLiesOutsideTheGlass() {
        for (s in JarShape.slots(List(500) { jarBean(it) })) {
            assertTrue("${s.x},${s.y}", kotlin.math.abs(s.x) + JarShape.BEAN < JarShape.halfWidth(s.y) + 1f)
            assertTrue(s.y + JarShape.BEAN < JarShape.BOTTOM + 1f)
        }
    }

    @Test
    fun theJarsOutlineHasNoFlatsAndPassesItsPoints() {
        assertEquals(44.5f, JarShape.halfWidth(10f), 0.01f)
        assertEquals(12f, JarShape.halfWidth(-41f), 0.01f)
        assertEquals(15.5f, JarShape.halfWidth(-60f), 0.01f)
        assertEquals(25.5f, JarShape.halfWidth(60f), 0.01f)
    }

    @Test
    fun aLookShowsEveryBeanOfASmallMonthAndTheProportionOfABigOne() {
        assertEquals(3 to 2, JarShape.shares(listOf(jarBean(0), jarBean(2), jarBean(4), jarBean(1), jarBean(3))))
        val (white, black) = JarShape.shares(List(300) { jarBean(it, white = it < 75) })
        assertEquals(58, white + black)
        assertEquals(15, white, 1)
        assertEquals(0 to 0, JarShape.shares(emptyList()))
    }

    private fun assertEquals(expected: Int, actual: Int, within: Int) =
        assertTrue("$actual is not near $expected", kotlin.math.abs(expected - actual) <= within)

    @Test
    fun todaysBeansLieInTheBowlAndEarlierDaysInTheJar() {
        val v = view(listOf(bean("old", "2026-11-03", 10), bean("now", "2026-11-06", 20)))
        assertEquals(listOf("now"), v.bowl.ids())
        assertEquals(listOf("old"), v.jar.ids())
        assertTrue(v.toPour.isEmpty())
    }

    @Test
    fun whatWasPouredTodayLiesInTheJar() {
        val v = view(listOf(bean("poured", "2026-11-06", 20), bean("after", "2026-11-06", 40)), pouredAt = 30)
        assertEquals(listOf("after"), v.bowl.ids())
        assertEquals(listOf("poured"), v.jar.ids())
    }

    @Test
    fun theFirstOpeningOnANewDayPoursTheLastDayStillInTheBowl() {
        val all = listOf(bean("older", "2026-11-03", 5), bean("a", "2026-11-05", 20), bean("b", "2026-11-05", 21))
        val v = view(all, pouredAt = 10, seen = LocalDate.parse("2026-11-05"))
        assertEquals(listOf("a", "b"), v.toPour.ids())
        assertEquals(listOf("older"), v.jar.ids())
        assertTrue(v.bowl.isEmpty())
    }

    @Test
    fun onDaysAwayOnlyTheLastBowlIsPoured() {
        val all = listOf(bean("first", "2026-11-02", 20), bean("last", "2026-11-04", 21))
        val v = view(all, pouredAt = 10, seen = LocalDate.parse("2026-11-02"))
        assertEquals(listOf("last"), v.toPour.ids())
        assertEquals(listOf("first"), v.jar.ids())
    }

    @Test
    fun aBeanMovedOffTodayLeavesTheBowlForItsDaysJar() {
        // Put down today at 20, after the bowl was last poured at 10, then moved to the 4th.
        val v = view(listOf(bean("moved", "2026-11-04", 20), bean("stays", "2026-11-06", 21)), pouredAt = 10)
        assertEquals(listOf("stays"), v.bowl.ids())
        assertEquals(listOf("moved"), v.jar.ids())
        assertTrue(v.toPour.isEmpty())
    }

    @Test
    fun aBeanBroughtToTodayIsPutDownNowAndLiesInTheBowl() {
        // Moved from the 2nd, it is given the hour it was moved at, past the last pouring.
        val v = view(listOf(bean("brought", "2026-11-06", 40)), pouredAt = 30)
        assertEquals(listOf("brought"), v.bowl.ids())
        assertTrue(v.jar.isEmpty())
    }

    @Test
    fun theFirstEverOpeningPoursNothing() {
        val v = view(listOf(bean("a", "2026-11-05", 20)), seen = null)
        assertTrue(v.toPour.isEmpty())
        assertEquals(listOf("a"), v.jar.ids())
    }

    @Test
    fun aDayAddedToAfterwardsGoesStraightIntoTheJar() {
        val v = view(listOf(bean("added", "2026-10-30", 50), bean("added2", "2026-11-01", 50)), pouredAt = 10, seen = today)
        assertTrue(v.toPour.isEmpty())
        assertEquals(listOf("added2"), v.jar.ids())
    }

    @Test
    fun anEarlierDayIsItsOwnBowlWithNoJar() {
        val all = listOf(bean("that", "2026-11-02", 20), bean("other", "2026-11-03", 5))
        val v = view(all, pouredAt = 100, earlier = LocalDate.parse("2026-11-02"))
        assertEquals(listOf("that"), v.bowl.ids())
        assertTrue(v.jar.isEmpty())
        assertTrue(v.toPour.isEmpty())
    }

    @Test
    fun aJarHoldsOnlyItsOwnMonth() {
        val all = listOf(bean("oct", "2026-10-30", 5), bean("nov", "2026-11-02", 6))
        assertEquals(listOf("nov"), view(all).jar.ids())
        assertEquals(listOf("oct"), view(all, m = YearMonth.of(2026, 10)).jar.ids())
    }

    @Test
    fun aMonthsEndPoursIntoTheOldJar() {
        val first = LocalDate.parse("2026-12-01")
        val all = listOf(bean("last", "2026-11-30", 20))
        val into = ledgerView(all, first, 0L, LocalDate.parse("2026-11-30"), null, YearMonth.of(2026, 11))
        assertEquals(listOf("last"), into.toPour.ids())
        assertFalse(into.jar.any { it.id == "last" })
    }
}
