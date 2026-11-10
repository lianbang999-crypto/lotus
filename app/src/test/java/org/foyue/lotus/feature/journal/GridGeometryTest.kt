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

    @Test
    fun aPlacedStickerIsFoundWhereItWasDropped() {
        // The menu after a drop opens where the sticker landed: the same point back.
        val (day, x, y) = grid.hit(Offset(350f, 400f))!!
        assertEquals(Offset(350f, 400f), grid.at(day, x, y))
        // The 14th, three quarters across and a third down its cell.
        assertEquals(Offset(375f, 393.3333f).x, grid.at(LocalDate.of(2026, 10, 14), 0.75f, 1 / 3f)!!.x, 0.01f)
    }

    @Test
    fun aDayOffScreenHasNoPlaceForTheMenu() {
        // The first row is scrolled under the weekday names; a day of another month is not in the grid at all.
        assertNull(grid.at(LocalDate.of(2026, 10, 7), 0.5f, 0.2f))
        assertNull(grid.at(LocalDate.of(2026, 12, 1), 0.5f, 0.5f))
    }
}
