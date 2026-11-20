package org.foyue.lotus.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HlcTest {
    private val me = "00000000000000a1"
    private val other = "00000000000000b2"

    @Test
    fun aClockIsWrittenAsTheVaultReadsIt() {
        assertEquals("1763500000000-000003-00000000000000a1", Hlc(1_763_500_000_000, 3, me).toString())
        assertEquals(Hlc(1_763_500_000_000, 3, me), Hlc.of("1763500000000-000003-00000000000000a1"))
        assertNull(Hlc.of("1763500000000-3-00000000000000a1"))
        assertEquals(0, Hlc.msOf("not one"))
    }

    @Test
    fun eachClockIsLaterThanTheLastEvenWhenThePhonesTimeGoesBack() {
        val clock = HlcClock(me, null)
        val a = clock.next(1000)
        val b = clock.next(1000)
        val c = clock.next(900)
        val d = clock.next(2000)
        assertTrue(a < b && b < c && c < d)
        assertEquals(Hlc(1000, 2, me), c)
        assertEquals(Hlc(2000, 0, me), d)
    }

    @Test
    fun aClockSeenFromAnotherDeviceIsPassed() {
        val clock = HlcClock(me, "0000000001000-000000-$me")
        clock.seen("0000000005000-000007-$other")
        val next = clock.next(3000)
        assertEquals(Hlc(5000, 8, me), next)
        assertTrue(next.toString() > "0000000005000-000007-$other")
        // An earlier one changes nothing.
        clock.seen("0000000004000-000000-$other")
        assertEquals(Hlc(5000, 9, me), clock.next(3000))
    }

    @Test
    fun aFullCounterMovesOnAMillisecond() {
        val clock = HlcClock(me, "0000000001000-999999-$me")
        assertEquals(Hlc(1001, 0, me), clock.next(500))
    }

    @Test
    fun aSettingTravelsAsItsKindAndValue() {
        for (v in listOf<Any>("南無阿彌陀佛", true, 42, 1_763_500_000_000L, 1.25f)) {
            val text = SyncEngine.textOf(v)!!
            assertEquals(v, SyncEngine.valueOf(text))
        }
        assertEquals("""{"b":true}""", SyncEngine.textOf(true))
        assertNull(SyncEngine.valueOf("""{"s":1}"""))
        assertNull(SyncEngine.valueOf("""{"x":"y"}"""))
    }
}
