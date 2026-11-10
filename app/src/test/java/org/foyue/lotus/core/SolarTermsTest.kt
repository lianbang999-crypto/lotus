package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.sin

class SolarTermsTest {
    private fun d(y: Int, m: Int, day: Int) = LocalDate.of(y, m, day)

    @Test
    fun knownTermsOf2026() {
        assertEquals("小寒", SolarTerms.on(d(2026, 1, 5)))
        assertEquals("立春", SolarTerms.on(d(2026, 2, 4)))
        assertEquals("清明", SolarTerms.on(d(2026, 4, 5)))
        assertEquals("夏至", SolarTerms.on(d(2026, 6, 21)))
        assertEquals("立冬", SolarTerms.on(d(2026, 11, 7)))
        assertEquals("冬至", SolarTerms.on(d(2026, 12, 22)))
        assertNull(SolarTerms.on(d(2026, 11, 8)))
        assertNull(SolarTerms.on(d(1899, 12, 22)))
        assertNull(SolarTerms.on(d(2101, 1, 5)))
    }

    /**
     * Every term from 1900 to 2100 against the sun's apparent longitude (Meeus, low precision),
     * in China's time: the table's day must be the day the sun crosses, unless the crossing is
     * within a quarter hour of midnight, where the rough sum cannot tell.
     */
    @Test
    fun everyTermFallsWhereTheSunCrosses() {
        for (year in SolarTerms.FIRST_YEAR..SolarTerms.LAST_YEAR) {
            val days = SolarTerms.days(year)!!
            for (k in 0 until 24) {
                val target = (285.0 + 15 * k) % 360
                val day = d(year, k / 2 + 1, days[k])
                val start = day.toEpochDay() - 8.0 / 24 // midnight in UTC+8, as days since epoch (UTC)
                val before = longitude(start - 1.0 / 96)
                val after = longitude(start + 1 + 1.0 / 96)
                // The sun passes the target somewhere in the day, give or take fifteen minutes.
                val passed = angle(after - target) in 0.0..180.0 && angle(target - before) in 0.0..180.0
                assert(passed) { "$year ${SolarTerms.NAMES[k]} $day" }
            }
        }
    }

    @Test
    fun yearNames() {
        assertEquals("丙午年", LunarDate(2026, 9, 21).yearName)
        assertEquals("甲子年", LunarDate(1984, 1, 1).yearName)
        assertEquals("庚子年", LunarDate(1900, 1, 1).yearName)
        assertEquals("癸亥年", LunarDate(2043, 1, 1).yearName)
    }

    private fun angle(a: Double) = ((a % 360) + 360) % 360

    /** The sun's apparent longitude in degrees, [t] in days since 1970-01-01 00:00 UTC. */
    private fun longitude(t: Double): Double {
        val n = t - 10957.5 // since J2000
        val c = n / 36525
        val l0 = 280.46646 + 36000.76983 * c + 0.0003032 * c * c
        val m = (357.52911 + 35999.05029 * c - 0.0001537 * c * c) * PI / 180
        val eq = (1.914602 - 0.004817 * c) * sin(m) + (0.019993 - 0.000101 * c) * sin(2 * m) + 0.000289 * sin(3 * m)
        val omega = (125.04 - 1934.136 * c) * PI / 180
        return angle(l0 + eq - 0.00569 - 0.00478 * sin(omega))
    }
}
