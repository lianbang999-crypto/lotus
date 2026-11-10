package org.foyue.lotus.feature.journal

import org.foyue.lotus.data.Record
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class WeekTimelineTest {
    private val day = LocalDate.of(2026, 11, 11)

    private fun at(id: String, minutes: Int?) = Occurrence(
        Record(id = id, type = "event", date = day.toString(), time = minutes, aiReadable = true, createdAt = 0, updatedAt = 0),
        day,
        done = false,
    )

    private fun places(vararg items: Occurrence) =
        timelineBlocks(items.toList()).associate { it.o.item.id to (it.lane to it.lanes) }

    @Test
    fun whatHasNoHourIsNotABlock() {
        assertEquals(emptyMap<String, Pair<Int, Int>>(), places(at("a", null)))
    }

    @Test
    fun oneAfterAnotherEachHasTheWholeWidth() {
        assertEquals(mapOf("a" to (0 to 1), "b" to (0 to 1)), places(at("a", 9 * 60), at("b", 10 * 60)))
    }

    @Test
    fun overlappingStandSideBySide() {
        assertEquals(mapOf("a" to (0 to 2), "b" to (1 to 2)), places(at("a", 9 * 60), at("b", 9 * 60 + 30)))
    }

    @Test
    fun aPlaceFreedIsTakenAgainAndARunSharesOneWidth() {
        // a 9:00, b 9:30, c 10:00 (a is over, so its place is free): two places for the three of them.
        assertEquals(
            mapOf("a" to (0 to 2), "b" to (1 to 2), "c" to (0 to 2)),
            places(at("c", 10 * 60), at("a", 9 * 60), at("b", 9 * 60 + 30)),
        )
    }

    @Test
    fun aLaterRunStartsAfresh() {
        val p = places(at("a", 9 * 60), at("b", 9 * 60), at("c", 12 * 60))
        assertEquals(0 to 1, p["c"])
        assertEquals(2, p["a"]!!.second)
    }

    @Test
    fun anEndSaidIsHowLongItLasts() {
        val long = at("a", 9 * 60).let { it.copy(item = it.item.copy(endTime = 12 * 60)) }
        // Still running at eleven, so they stand side by side.
        assertEquals(mapOf("a" to (0 to 2), "b" to (1 to 2)), places(long, at("b", 11 * 60)))
        // Ended at ten, so it has the whole width.
        val short = at("a", 9 * 60).let { it.copy(item = it.item.copy(endTime = 10 * 60)) }
        assertEquals(mapOf("a" to (0 to 1), "b" to (0 to 1)), places(short, at("b", 10 * 60)))
    }

    @Test
    fun aTapFallsInItsHalfHour() {
        assertEquals(0, halfHourAt(0f, 100f))
        assertEquals(9 * 60, halfHourAt(949f, 100f))
        assertEquals(9 * 60 + 30, halfHourAt(950f, 100f))
        assertEquals(23 * 60 + 30, halfHourAt(2_399f, 100f))
        assertEquals(23 * 60 + 30, halfHourAt(2_400f, 100f))
    }
}
