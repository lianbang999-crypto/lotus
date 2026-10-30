package org.foyue.lotus.assistant

import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PromptTest {
    @Test
    fun todayIsGivenByTheLunarCalendarTooWithItsHolyDay() {
        val p = Prompt.system(ZonedDateTime.of(2026, 10, 28, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList())
        assertTrue(p.contains("2026-10-28（週三，農曆九月十九（觀世音菩薩出家日））"))
        val plain = Prompt.system(ZonedDateTime.of(2026, 10, 27, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList())
        assertTrue(plain.contains("2026-10-27（週二，農曆九月十八）"))
        // It is told to look lunar days up, not to work them out.
        assertTrue(p.contains("lunar_calendar") && p.contains("lunar_monthly"))
    }

    @Test
    fun theTenWholesomeDeedsAreItsOwnRulesNotTheUsersTest() {
        val p = Prompt.system(ZonedDateTime.of(2026, 10, 29, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList())
        assertTrue(p.contains("你的守則是十善"))
        assertTrue(p.contains("不勸用戶反省、不提功過格"))
    }
}
