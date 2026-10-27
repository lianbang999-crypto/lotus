package org.foyue.lotus.core

import android.icu.util.ChineseCalendar
import android.icu.util.TimeZone
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Checks `Lunar` (the Hong Kong Observatory's table) against Android's own ICU Chinese
 * calendar, day by day. They must agree everywhere but in the years where ICU is known to
 * differ. `-e generateLunar 1` prints ICU's months per year to logcat, for comparing again.
 */
@RunWith(AndroidJUnit4::class)
class LunarTableTest {
    /** Lunar year, its 正月初一 as an epoch day, and its months (leap marker, 29 or 30 days) in order. */
    private fun icuMonths(): List<Triple<Int, Long, List<Pair<Boolean, Int>>>> {
        val cal = ChineseCalendar(TimeZone.GMT_ZONE)
        val years = ArrayList<Triple<Int, Long, List<Pair<Boolean, Int>>>>()
        var day = LocalDate.of(1900, 1, 1)
        var year = -1
        var yearStart = 0L
        var months = ArrayList<Pair<Boolean, Int>>()
        var length = 0
        var leap = false
        while (day <= LocalDate.of(2102, 3, 1)) {
            cal.timeInMillis = day.toEpochDay() * 86_400_000L
            val y = cal.get(ChineseCalendar.EXTENDED_YEAR) - 2637
            val d = cal.get(ChineseCalendar.DAY_OF_MONTH)
            if (d == 1) {
                if (length > 0) months.add(leap to length)
                if (cal.get(ChineseCalendar.MONTH) == 0 && cal.get(ChineseCalendar.IS_LEAP_MONTH) == 0) {
                    if (year >= 1900) years.add(Triple(year, yearStart, months))
                    year = y
                    yearStart = day.toEpochDay()
                    months = ArrayList()
                }
                leap = cal.get(ChineseCalendar.IS_LEAP_MONTH) == 1
                length = 0
            }
            length++
            day = day.plusDays(1)
        }
        return years.filter { it.first in 1900..2100 }
    }

    @Test
    fun theTableAgreesWithIcuOutsideTheKnownYears() {
        val cal = ChineseCalendar(TimeZone.GMT_ZONE)
        val disagree = sortedSetOf<Int>()
        var day = LocalDate.of(1900, 2, 1)
        while (day < LocalDate.of(2100, 12, 1)) {
            cal.timeInMillis = day.toEpochDay() * 86_400_000L
            val icu = LunarDate(
                cal.get(ChineseCalendar.EXTENDED_YEAR) - 2637,
                cal.get(ChineseCalendar.MONTH) + 1,
                cal.get(ChineseCalendar.DAY_OF_MONTH),
                cal.get(ChineseCalendar.IS_LEAP_MONTH) == 1,
            )
            val ours = Lunar.of(day)!!
            if (ours != icu) disagree += ours.year
            day = day.plusDays(1)
        }
        assertEquals(ICU_DIFFERS, disagree.toList())
    }

    @Test
    fun generate() {
        // Only on request; an ordinary run passes straight through.
        if (InstrumentationRegistry.getArguments().getString("generateLunar") != "1") return
        icuMonths().forEach { (y, start, months) ->
            // Bit i: month i (in order) has 30 days. Bits 13–16: the leap month's place (0 = none).
            var bits = 0
            months.forEachIndexed { i, (_, len) -> if (len == 30) bits = bits or (1 shl i) }
            val leapAt = months.indexOfFirst { it.first }
            if (leapAt >= 0) bits = bits or (leapAt shl 13)
            Log.i("LunarTable", "$y $start $bits ${months.size}")
        }
    }

    companion object {
        /**
         * Lunar years with days where the Observatory and ICU part ways: a new moon near midnight
         * in Beijing moves a month's first day, or the leap month is placed after another month.
         */
        val ICU_DIFFERS = listOf(1917, 1922, 1954, 1955, 1987, 1998, 2012, 2018, 2027, 2029, 2030, 2057, 2070)
    }
}
