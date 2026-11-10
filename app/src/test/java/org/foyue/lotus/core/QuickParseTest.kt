package org.foyue.lotus.core

import org.foyue.lotus.data.RecordType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class QuickParseTest {
    // A Friday.
    private val today = LocalDate.of(2026, 10, 30)
    private fun p(text: String) = QuickParse.parse(text, today)

    @Test
    fun aTimeMakesAnEventAndLeavesTheTitle() {
        val g = p("明早8點看醫生")
        assertEquals(RecordType.Event, g.kind)
        assertEquals(today.plusDays(1), g.date)
        assertEquals(8 * 60, g.time)
        assertEquals("看醫生", g.title)

        assertEquals(15 * 60 + 30, p("下午三點半 共修").time)
        assertEquals(19 * 60 + 30, p("19:30 法會").time)
        assertEquals(20 * 60, p("今晚8點打電話給媽媽").time)
        assertEquals("打電話給媽媽", p("今晚8點打電話給媽媽").title)
        assertEquals(12 * 60 + 15, p("中午12點一刻吃飯").time)
    }

    @Test
    fun dayWordsGiveTheDate() {
        assertEquals(today.plusDays(2), p("後天交報告").date)
        assertEquals(LocalDate.of(2026, 11, 3), p("11月3日 繳費").date)
        assertEquals(LocalDate.of(2026, 10, 15), p("十月十五號 補記放生").date)
        assertEquals(LocalDate.of(2026, 11, 2), p("週一開會").date)
        assertEquals(today, p("星期五 買香").date)
        assertEquals(LocalDate.of(2026, 11, 6), p("下週五 回診").date)
        assertEquals(LocalDate.of(2026, 10, 20), p("20號 繳電費").date)
        assertEquals("繳電費", p("20號 繳電費").title)
    }

    @Test
    fun theRestIsATodoAGatheringOrADiary() {
        val todo = p("記得買香")
        assertEquals(RecordType.Todo, todo.kind)
        assertEquals("買香", todo.title)
        assertNull(todo.date)
        assertNull(todo.time)

        assertEquals(RecordType.Event, p("週日共修").kind)

        val words = "今天念佛的時候心比較靜，想起師父說的話，覺得要更珍惜每一天的時間，好好用功，不再浪費。"
        val diary = p(words)
        assertEquals(RecordType.Diary, diary.kind)
        // A diary keeps every word, the day words too.
        assertEquals(words, diary.title)
        assertEquals(RecordType.Diary, p("早課\n晚課").kind)
    }

    @Test
    fun aReminderAskedForIsHeard() {
        val morning = p("明天早上六點提醒我做早課")
        assertEquals(RecordType.Event, morning.kind)
        assertEquals("做早課", morning.title)
        assertEquals(6 * 60, morning.time)
        assertEquals(0, morning.remind)

        val after = p("明天六點做早課，提醒我")
        assertEquals("做早課", after.title)
        assertEquals(0, after.remind)

        val ahead = p("明天三點看醫生，提前一小時提醒我。")
        assertEquals("看醫生", ahead.title)
        assertEquals(15 * 60, p("下午三點看醫生，提前半小时").time)
        assertEquals(3 * 60, ahead.time)
        assertEquals(60, ahead.remind)
        assertEquals(30, p("下午三點看醫生，提前半小时").remind)
        assertEquals(2880, p("下午三點開會提前兩天提醒").remind)

        // Asked with no hour yet: the sheet asks for one.
        val noHour = p("提醒我買香")
        assertEquals("買香", noHour.title)
        assertNull(noHour.time)
        assertEquals(0, noHour.remind)

        assertNull(p("明天六點做早課").remind)
        assertNull(p("明天六點做早課，不用提醒我").remind)
    }

    @Test
    fun aPassageStaysAPassageWhateverItMentions() {
        val words = "今天早上八點起床，" + "念佛的時候心比較靜，想起師父說的話，覺得要更珍惜每一天的時間。".repeat(3) + "提醒我自己。"
        val diary = p(words)
        assertEquals(RecordType.Diary, diary.kind)
        assertEquals(words, diary.title)
        assertNull(diary.remind)
    }

    @Test
    fun nothingRecognisedLeavesTheLineAsItIs() {
        assertEquals("八正道", p("八正道").title)
        assertNull(p("八正道").time)
        assertNull(p("25:70 會").time)
    }

    @Test
    fun moreWaysOfSayingTheDay() {
        assertEquals(LocalDate.of(2026, 11, 2), p("三天後 回電").date)
        assertEquals(LocalDate.of(2026, 10, 31), p("週末 大掃除").date)
        assertEquals(LocalDate.of(2026, 11, 7), p("下週末 爬山").date)
        assertEquals(LocalDate.of(2026, 11, 5), p("下個月5號 繳費").date)
        assertEquals("繳費", p("下個月5號 繳費").title)
    }

    @Test
    fun lunarDaysAreTheNextSuchDay() {
        // 2026-10-30 is 九月廿一; 十月初一 falls on 9 November.
        assertEquals(LocalDate.of(2026, 11, 9), p("初一 去寺裡").date)
        assertEquals("去寺裡", p("初一 去寺裡").title)
        assertEquals(LocalDate.of(2026, 11, 23), p("十五 放生").date)
        assertEquals(LocalDate.of(2026, 11, 1), p("廿三 拜佛").date)
        assertEquals(Lunar.toDate(2026, 12, 8), p("臘月初八 煮粥").date)
        // 九月十九 has passed this year, so it is next year's.
        val guanyin = p("農曆九月十九 觀音出家日").date!!
        val lunar = Lunar.of(guanyin)!!
        assertEquals(9 to 19, lunar.month to lunar.day)
        assertEquals(true, guanyin > today)
        // Numbers that are not lunar days stay where they are.
        assertEquals(LocalDate.of(2026, 10, 15), p("十月十五號 補記").date)
        assertEquals(8 * 60 + 15, p("八點十五分 開會").time)
        assertNull(p("八點十五分 開會").date)
        assertNull(p("十五個人吃飯").date)
    }

    @Test
    fun whatRepeatsKeepsItsWords() {
        // It used to lose its 週三 and stand on one Wednesday as 每共修.
        val g = p("每週三共修")
        assertEquals("每週三共修", g.title)
        assertNull(g.date)
        assertEquals("每月15號繳房租", p("每月15號繳房租").title)
        assertEquals("每月初一拜佛", p("每月初一拜佛").title)
        // An hour is still an hour.
        assertEquals(6 * 60, p("每天早上6點念佛").time)
    }

    @Test
    fun howADayFeltIsADiary() {
        assertEquals(RecordType.Diary, p("今天很開心").kind)
        assertEquals("今天很開心", p("今天很開心").title)
        assertEquals(RecordType.Diary, p("覺得累了").kind)
        // Words that only look like it, or one with an hour, stay what they are.
        assertEquals(RecordType.Todo, p("買開心果").kind)
        assertEquals(RecordType.Todo, p("準備感恩節禮物").kind)
        assertEquals(RecordType.Event, p("下午三點開心聚餐").kind)
    }

    @Test
    fun aStretchOfHoursGivesAnEnd() {
        val today = LocalDate.of(2026, 11, 7)
        fun of(text: String) = QuickParse.parse(text, today)
        assertEquals(14 * 60 to 16 * 60, of("下午兩點到四點共修").let { it.time to it.endTime })
        assertEquals("共修", of("下午兩點到四點共修").title)
        assertEquals(14 * 60 to 16 * 60, of("14:00-16:00開會").let { it.time to it.endTime })
        assertEquals(9 * 60 + 30 to 11 * 60, of("上午9點半到11點讀文鈔").let { it.time to it.endTime })
        // Past noon by itself.
        assertEquals(11 * 60 to 13 * 60, of("上午十一點到一點聚餐").let { it.time to it.endTime })
        assertEquals(RecordType.Event, of("明天2點到4點看牙醫").kind)
        assertEquals(today.plusDays(1), of("明天2點到4點看牙醫").date)
        // One hour alone has no end.
        assertEquals(null, of("下午三點開會").endTime)
    }

    @Test
    fun aStretchOfDaysIsWholeDays() {
        val today = LocalDate.of(2026, 11, 7)
        fun of(text: String) = QuickParse.parse(text, today)
        val retreat = of("11月10日到16日佛七")
        assertEquals(RecordType.Event, retreat.kind)
        assertEquals(LocalDate.of(2026, 11, 10), retreat.date)
        assertEquals(LocalDate.of(2026, 11, 16), retreat.endDate)
        assertEquals(null, retreat.time)
        assertEquals("佛七", retreat.title)
        assertEquals(LocalDate.of(2026, 11, 9) to LocalDate.of(2026, 11, 13), of("下週一到週五閉關").let { it.date to it.endDate })
        assertEquals(today.plusDays(1) to today.plusDays(2), of("明天到後天出差").let { it.date to it.endDate })
        assertEquals(LocalDate.of(2026, 12, 3) to LocalDate.of(2026, 12, 5), of("12月3日-5日法會").let { it.date to it.endDate })
        // What repeats names no one stretch.
        assertEquals(null, of("每週三共修").endDate)
    }

    @Test
    fun aToDoForNoDayIsOnNone() {
        val g = p("哪天要買香")
        assertEquals(RecordType.Todo, g.kind)
        assertTrue(g.undated)
        assertNull(g.date)
        assertEquals("買香", g.title)
        assertEquals("打給媽媽", p("有空打給媽媽").title)
        assertTrue(p("整理書架 不急").undated)
        assertEquals("整理書架", p("整理書架 不急").title)
        // A day or an hour said wins; and a line that is only the words is left as it is.
        assertFalse(p("明天有空打給媽媽").undated)
        assertFalse(p("有空").undated)
        assertFalse(p("買香").undated)
    }

    @Test
    fun whatThePhoneCannotPlaceIsSaid() {
        assertTrue(p("每週三共修").unsure)
        assertTrue(p("初一十五吃素").unsure)
        assertTrue(p("隔週六去放生").unsure)
        assertTrue(p("月底繳房租").unsure)
        assertFalse(p("明天下午三點開會").unsure)
        assertFalse(p("買香").unsure)
        assertFalse(p("幫隔壁收包裹").unsure)
        assertFalse(p("11月10日到16日佛七").unsure)
    }
}
