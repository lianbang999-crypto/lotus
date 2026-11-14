package org.foyue.lotus.feature.home

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class MonthPaintingTest {
    @Test
    fun theFlowerFollowsTheLunarMonth() {
        // 2026-02-17 is 正月初一 (丙午), so the plum; the day before is still 臘月's narcissus.
        assertEquals(1, flowerMonth(LocalDate.of(2026, 2, 17)))
        assertEquals(12, flowerMonth(LocalDate.of(2026, 2, 16)))
        // 2026-11-14 is in 十月 (lunar), the cotton rose's month.
        assertEquals(10, flowerMonth(LocalDate.of(2026, 11, 14)))
    }

    @Test
    fun aLeapMonthKeepsTheMonthItFollows() {
        // 2025 has 閏六月 from 07-25: it keeps 六月's lotus.
        assertEquals(6, flowerMonth(LocalDate.of(2025, 8, 1)))
    }

    @Test
    fun beyondTheTableTheMonthIsTheDays() {
        assertEquals(3, flowerMonth(LocalDate.of(2150, 3, 10)))
    }

    @Test
    fun everyMonthHasItsPaintingAndItsFlower() {
        assertEquals(12, MONTH_MURALS.size)
        assertEquals(12, MONTH_FLOWERS.size)
        assertEquals(12, MONTH_MURALS.toSet().size)
    }
}
