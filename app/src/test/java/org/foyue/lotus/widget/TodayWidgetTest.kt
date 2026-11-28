package org.foyue.lotus.widget

import org.foyue.lotus.data.Record
import org.foyue.lotus.feature.journal.Occurrence
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class TodayWidgetTest {
    private val day = LocalDate.of(2026, 11, 27)

    private fun at(id: String, minutes: Int?, created: Long = 0) = Occurrence(
        Record(id = id, type = "event", date = day.toString(), time = minutes, aiReadable = true, createdAt = created, updatedAt = 0),
        day,
        false,
    )

    @Test
    fun itListsTheDayAsTheDrawerDoes() {
        val order = TodayWidget.todayOrder(listOf(at("noon", 720), at("all day", null), at("dawn", 360), at("noon", 720), at("late all day", null, created = 5)))
        assertEquals(listOf("all day", "late all day", "dawn", "noon"), order.map { it.item.id })
    }

    @Test
    fun itHoldsAsManyLinesAsItsHeight() {
        // Two cells' height (about 235dp) shows three lines and a "+N" under them when there are more.
        assertEquals(3, TodayWidget.rowsFor(235, 6))
        assertEquals(3, TodayWidget.rowsFor(235, 3))
        assertEquals(2, TodayWidget.rowsFor(235, 2))
        // Four lines fit only without the "+N" line.
        assertEquals(4, TodayWidget.rowsFor(250, 4))
        assertEquals(3, TodayWidget.rowsFor(250, 5))
        // Never fewer than one, and a height not known shows a few.
        assertEquals(1, TodayWidget.rowsFor(60, 5))
        assertEquals(2, TodayWidget.rowsFor(0, 6))
        assertEquals(3, TodayWidget.rowsFor(0, 3))
        assertEquals(0, TodayWidget.rowsFor(235, 0))
    }
}
