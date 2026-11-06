package org.foyue.lotus.assistant

import org.foyue.lotus.data.AnswerLength
import org.foyue.lotus.data.SpeakingStyle
import org.junit.Assert.assertFalse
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

    @Test
    fun theWayOfSpeakingIsTheUsersButTheRulesStay() {
        val at = ZonedDateTime.of(2026, 10, 30, 9, 0, 0, 0, ZoneId.of("Asia/Taipei"))
        val usual = Prompt.system(at, emptyList())
        assertTrue(usual.contains("回答先用兩三句直接說重點"))
        assertTrue(usual.contains("簡短、溫和、具體。"))
        assertFalse(usual.contains("分點列出"))
        val short = Prompt.system(at, emptyList(), style = SpeakingStyle(AnswerLength.Short, points = true))
        assertTrue(short.contains("回答盡量短"))
        assertTrue(short.contains("分點列出，每點一兩句"))
        val long = Prompt.system(at, emptyList(), style = SpeakingStyle(AnswerLength.Long))
        assertTrue(long.contains("回答可以詳細些"))
        assertFalse(long.contains("簡短、溫和"))
        // 十善 and what 蓮寶 is do not change with it.
        for (p in listOf(short, long)) {
            assertTrue(p.contains("你的守則是十善"))
            assertTrue(p.contains("不妄語"))
        }
    }

    @Test
    fun aLabelIsReadAsWhatItSaysNeverAsAVerdict() {
        val p = Prompt.system(ZonedDateTime.of(2026, 11, 6, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList())
        assertTrue(p.contains("配料表上沒看到"))
        assertTrue(p.contains("不勸素"))
        // Both halves of 大安法師's words, neither stricter nor looser.
        assertTrue(p.contains("「最好」而不是「一定」"))
        assertTrue(p.contains("真為生死發菩提心，就應該吃長素"))
    }
}
