package org.foyue.lotus.feature.journal

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class GridGeometryTest {
    private val rows = WeekRows(DayOfWeek.SUNDAY)
    private val first = rows.indexOf(LocalDate.of(2026, 10, 4))

    // Three week rows of 100px each, scrolled 40px up under the weekday names: the list shows y 300–560.
    private val grid = GridGeometry(
        bounds = Rect(0f, 260f, 700f, 560f),
        days = (first until first + 3).flatMap(rows::week),
        rows = 3,
        clip = Rect(0f, 300f, 700f, 560f),
    )

    @Test
    fun aDropLandsOnTheDayUnderIt() {
        // Second row (Oct 11–17), fourth column: Wednesday the 14th.
        assertEquals(LocalDate.of(2026, 10, 14), grid.hit(Offset(350f, 400f))?.first)
    }

    @Test
    fun theHiddenPartOfARowTakesNoDrop() {
        // Above the list's top edge the first row is scrolled out of sight.
        assertNull(grid.hit(Offset(350f, 280f)))
        assertEquals(LocalDate.of(2026, 10, 7), grid.hit(Offset(350f, 320f))?.first)
    }
}
