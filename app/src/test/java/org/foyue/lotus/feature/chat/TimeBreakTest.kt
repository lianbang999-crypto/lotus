package org.foyue.lotus.feature.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class TimeBreakTest {
    private val zone = ZoneId.of("Asia/Taipei")
    private fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 10, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun theFirstWordsShowWhenTheyWereSaid() = assertTrue(opensTalk(null, at(30, 9), zone))

    @Test
    fun aTalkGoingOnShowsNoTime() = assertFalse(opensTalk(at(30, 9), at(30, 11, 59), zone))

    @Test
    fun hoursOfQuietOrANewDayShowTheTimeAgain() {
        assertTrue(opensTalk(at(30, 9), at(30, 12), zone))
        assertTrue(opensTalk(at(29, 23, 50), at(30, 0, 5), zone))
    }
}
