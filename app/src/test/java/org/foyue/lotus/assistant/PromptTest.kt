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
        // Asked about it, 蓮寶 says where the user keeps one, and that it is theirs alone.
        assertTrue(p.contains("你看不到，也不替他記"))
    }

    @Test
    fun itActsFirstAndAsksOnlyWhatItCannotTell() {
        val p = Prompt.system(ZonedDateTime.of(2026, 10, 29, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList())
        assertTrue(p.contains("為每件事各呼叫一次 create_record"))
        assertTrue(p.contains("提醒不必問：有時間的日程預設提前 ${RecordTools.EVENT_REMIND_MINUTES} 分鐘"))
        // 關於我 is kept in the background; in chat it only remembers when asked.
        assertTrue(p.contains("你不必在對話中主動提議記住什麼"))
    }

    @Test
    fun theCardAsksForTheYesSoTheWordsDoNot() {
        val p = Prompt.system(ZonedDateTime.of(2026, 10, 30, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList())
        assertTrue(p.contains("不要說「請按確認」"))
        // A done result means it is already written.
        assertTrue(p.contains("status 是 done，表示用戶已經確認、已經寫好"))
    }

    @Test
    fun itMakesUpNoTags() {
        val p = Prompt.system(ZonedDateTime.of(2026, 10, 30, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList())
        assertTrue(p.contains("標籤不必加"))
        assertTrue(p.contains("不要自己想新的"))
    }
}
