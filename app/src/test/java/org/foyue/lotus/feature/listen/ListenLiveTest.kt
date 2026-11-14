package org.foyue.lotus.feature.listen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenLiveTest {
    private fun series(id: String, cat: String, vararg minutes: Int) =
        ListenSeries(id, id, cat, minutes.sum() * 60L, "b", minutes.mapIndexed { i, m -> ListenEpisode("$id-$i", "$id/$i.mp3", m * 60L, 1) })

    private val catalog = listOf(
        series("sutra", "讲经", 90, 90, 90),
        series("story", "故事", 10, 10, 10),
        series("life", "传记", 20),
        series("ask", "问答", 30, 30),
        series("chant", "课诵", 25, 15),
    )
    private val live = LiveSchedule(catalog)

    private val hour = 3_600_000L
    private val minute = 60_000L

    /** China's clock: [day] days after the epoch, [h]:[m]. */
    private fun china(day: Long, h: Int, m: Int = 0) = day * 24 * hour + h * hour + m * minute - 8 * hour

    @Test
    fun theSixWatchesOfFourHours() {
        assertEquals(listOf(5, 5, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4), listOf(2, 5, 6, 9, 10, 13, 14, 17, 18, 21, 22, 23).map(::watchOf))
        assertEquals(4, watchOf(0))
        assertEquals(4, watchOf(1))
        assertEquals(6, chinaHour(china(3, 6)))
        assertEquals(23, chinaHour(china(3, 23, 59)))
    }

    @Test
    fun theCardsDayIsChinasDayAsItsWatchIs() {
        // Just past midnight in China: the 中夜 watch, and China's new day, whatever the phone's clock says.
        val justPast = china(20_405, 0, 2)
        assertEquals(4, watchOf(chinaHour(justPast)))
        assertEquals(java.time.LocalDate.ofEpochDay(20_405), chinaDay(justPast))
        assertEquals(java.time.LocalDate.ofEpochDay(20_404), chinaDay(china(20_405, 0) - 1))
        // Before the epoch too, the day turns at China's midnight.
        assertEquals(java.time.LocalDate.ofEpochDay(-1), chinaDay(china(-1, 23, 59)))
    }

    @Test
    fun eachWatchPlaysItsOwnKind() {
        assertEquals("sutra", live.at(china(100, 7))!!.series.id)
        assertEquals("sutra", live.at(china(100, 19))!!.series.id)
        assertTrue(live.at(china(100, 11))!!.series.id in setOf("story", "life"))
        assertEquals("ask", live.at(china(100, 15))!!.series.id)
        assertEquals("chant", live.at(china(100, 23))!!.series.id)
        assertEquals("chant", live.at(china(100, 3))!!.series.id)
    }

    @Test
    fun everyoneHearsTheSameAtTheSameMoment() {
        val a = LiveSchedule(catalog).at(china(321, 8, 17))!!
        val b = LiveSchedule(catalog.map { it.copy() }).at(china(321, 8, 17))!!
        assertEquals(a.series.id, b.series.id)
        assertEquals(a.index, b.index)
        assertEquals(a.offsetMs, b.offsetMs)
    }

    @Test
    fun aMinuteLaterItIsAMinuteFurtherOn() {
        val a = live.at(china(100, 6, 10))!!
        val b = live.at(china(100, 6, 11))!!
        assertEquals(a.index, b.index)
        assertEquals(a.offsetMs + minute, b.offsetMs)
    }

    @Test
    fun theEveningTakesTheLecturesUpWhereTheMorningLeftThem() {
        // The lane's tape is 270 minutes, and a watch is 240: it runs only while its watch is on.
        val endOfMorning = live.at(china(100, 9, 59))!!
        val startOfEvening = live.at(china(100, 18, 0))!!
        val along = { s: LiveSpot -> s.index * 90 * minute + s.offsetMs }
        assertEquals((along(endOfMorning) + minute) % (270 * minute), along(startOfEvening))
    }

    @Test
    fun theNightIsOneTapeThroughBothItsWatches() {
        assertTrue(sameLane(4, 5))
        assertFalse(sameLane(0, 1))
        assertTrue(sameLane(0, 3))
        val before = live.at(china(100, 1, 59))!!
        val after = live.at(china(100, 2, 0))!!
        val along = { s: LiveSpot -> (if (s.index == 0) 0 else 25 * minute) + s.offsetMs }
        assertEquals((along(before) + minute) % (40 * minute), along(after))
        assertEquals(4, before.watch)
        assertEquals(5, after.watch)
    }

    @Test
    fun whatFollowsRunsOnInTheSameLane() {
        val queue = live.from(china(100, 11), 5)
        assertEquals(6, queue.size)
        assertTrue(queue.all { it.series.id in setOf("story", "life") })
        assertTrue(queue.drop(1).all { it.offsetMs == 0L })
        // Four recordings in the lane: the fifth after the first is the first again.
        assertEquals(queue[0].series.id to queue[0].index, queue[4].series.id to queue[4].index)
        val more = live.after(queue.last(), 2)
        assertEquals(queue[2].series.id to queue[2].index, more[0].series.id to more[0].index)
    }

    @Test
    fun aKindTheTimetableDoesNotKnowIsPlayedInTheAfternoon() {
        val odd = LiveSchedule(catalog + series("new", "新类", 60))
        val heard = (0 until 240).map { odd.at(china(7, 14, 0) + it * minute)!!.series.id }.toSet()
        assertTrue("new" in heard)
    }

    @Test
    fun aWatchWithNothingOfItsOwnPlaysFromEverything() {
        val few = LiveSchedule(listOf(series("sutra", "讲经", 60)))
        assertEquals("sutra", few.at(china(5, 23))!!.series.id)
        assertEquals("sutra", few.at(china(5, 12))!!.series.id)
    }

    @Test
    fun recordingsOfNoLengthAreLeftOut() {
        val s = LiveSchedule(listOf(series("sutra", "讲经", 0, 30, 0)))
        repeat(50) { assertEquals(1, s.at(china(9, 6) + it * 7 * minute)!!.index) }
    }

    @Test
    fun anEmptyCatalogHasNoChannel() {
        assertTrue(LiveSchedule(emptyList()).empty)
        assertNull(LiveSchedule(emptyList()).at(china(1, 1)))
        assertTrue(LiveSchedule(listOf(series("x", "讲经", 0))).from(china(1, 1), 3).isEmpty())
    }

    @Test
    fun timesBeforeTheEpochStillHaveAPlace() {
        val spot = live.at(-5 * 24 * hour + 3 * hour)!!
        assertTrue(spot.offsetMs >= 0)
        assertTrue(spot.offsetMs < spot.episode.dur * 1_000)
    }

    @Test
    fun theDayAheadIsTheWatchOnThenTheFiveAfterIt() {
        val now = china(200, 11, 25)
        val day = live.ahead(now)
        assertEquals(6, day.size)
        assertEquals(listOf(1, 2, 3, 4, 5, 0), day.map { it.spot.watch })
        assertEquals(china(200, 10), day[0].from)
        assertEquals(live.at(now)!!.series.id, day[0].spot.series.id)
        assertEquals(live.at(now)!!.offsetMs, day[0].spot.offsetMs)
        day.zipWithNext().forEach { (a, b) -> assertEquals(4 * hour, b.from - a.from) }
        assertEquals(china(201, 6), day[5].from)
        // Each later watch opens on what the timetable has on at its start.
        assertEquals(live.at(china(200, 18))!!.index, day[2].spot.index)
        assertEquals("sutra", day[2].spot.series.id)
    }

    @Test
    fun theDayAheadFromTheSmallHours() {
        val day = live.ahead(china(50, 1, 30))
        assertEquals(china(49, 22), day[0].from)
        assertEquals(4, day[0].spot.watch)
        assertEquals(5, day[1].spot.watch)
        assertEquals(china(50, 2), day[1].from)
        assertTrue(LiveSchedule(emptyList()).ahead(china(50, 1)).isEmpty())
    }
}
