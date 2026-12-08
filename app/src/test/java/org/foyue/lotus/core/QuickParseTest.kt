package org.foyue.lotus.core

import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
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
        // Something to do about a gathering is a to-do; the gathering itself is an event.
        assertEquals(RecordType.Todo, p("整理共修資料新版").kind)
        assertEquals(RecordType.Todo, p("準備法會的供品").kind)
        assertEquals("收經書", p("幫我記下收經書").title)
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

    /** The first day on or after today that is lunar [day] (of [month], when given). */
    private fun nextLunar(day: Int, month: Int? = null): LocalDate =
        generateSequence(today) { it.plusDays(1) }.first { d -> Lunar.of(d)!!.let { !it.leap && it.day == day && (month == null || it.month == month) } }

    @Test
    fun whatRepeatsPlainlyIsHeard() {
        val weekly = p("每週三共修")
        assertEquals(Repeat.Weekly, weekly.repeat)
        assertEquals(LocalDate.of(2026, 11, 4), weekly.date)
        assertEquals("共修", weekly.title)
        assertEquals(RecordType.Event, weekly.kind)
        assertEquals(today, p("每星期五 買香").date)
        assertEquals(LocalDate.of(2026, 11, 1), p("每個禮拜天去寺院").date)

        val daily = p("每天早上6點念佛")
        assertEquals(Repeat.Daily, daily.repeat)
        assertEquals(today, daily.date)
        assertEquals(6 * 60, daily.time)
        assertEquals("念佛", daily.title)
        assertEquals(20 * 60, p("每晚八點晚課").time)
        assertEquals(Repeat.Daily, p("天天拜佛").repeat)

        val rent = p("每月15號繳房租")
        assertEquals(Repeat.Monthly, rent.repeat)
        assertEquals(LocalDate.of(2026, 11, 15), rent.date)
        assertEquals("繳房租", rent.title)
        assertEquals(LocalDate.of(2026, 10, 30), p("每個月30日 繳電費").date)
        assertEquals(LocalDate.of(2026, 10, 31), p("每月31號對帳").date)

        val bow = p("每月初一拜佛")
        assertEquals(Repeat.LunarMonthly, bow.repeat)
        assertEquals(nextLunar(1), bow.date)
        assertEquals("拜佛", bow.title)
        assertEquals(nextLunar(15), p("每逢十五放生").date)
        assertEquals(Repeat.LunarMonthly, p("農曆每月廿三 誦經").repeat)

        // 初一十五 is one repeat of its own, however it is said, and begins on whichever of the two comes first.
        val fast = p("初一十五吃素")
        assertEquals(Repeat.LunarTwiceMonthly, fast.repeat)
        assertEquals(minOf(nextLunar(1), nextLunar(15)), fast.date)
        assertEquals("吃素", fast.title)
        assertFalse(fast.unsure)
        for (line in listOf("每逢初一十五吃素", "每月初一十五吃素", "農曆初一、十五吃素", "初一和十五吃素")) {
            assertEquals(line, Repeat.LunarTwiceMonthly, p(line).repeat)
            assertEquals(line, "吃素", p(line).title)
        }

        val birthday = p("每年三月八日 媽媽生日")
        assertEquals(Repeat.Yearly, birthday.repeat)
        assertEquals(LocalDate.of(2027, 3, 8), birthday.date)
        assertEquals("媽媽生日", birthday.title)
        val guanyin = p("每年農曆九月十九 觀音聖誕")
        assertEquals(Repeat.LunarYearly, guanyin.repeat)
        assertEquals(nextLunar(19, 9), guanyin.date)
        assertEquals("觀音聖誕", guanyin.title)

        // Said with a reminder, an end or a word about the week, it is still one plain repeat.
        assertEquals(19 * 60 to 21 * 60, p("每週三晚上七點到九點共修").let { it.time to it.endTime })
        assertEquals(0, p("每天9點吃藥 提醒我").remind)
        assertEquals(Repeat.Weekly, p("每週打掃佛堂").repeat)
        assertEquals(today, p("每週打掃佛堂").date)
    }

    @Test
    fun aRepeatThePhoneCannotPlaceKeepsItsWords() {
        for (line in listOf("每週一三五運動", "每週一到週五早課", "每兩週回診", "每月底繳房租", "每週末去放生", "每天三次吃藥", "每年九月", "每月初 對帳")) {
            val g = p(line)
            assertEquals(line, Repeat.None, g.repeat)
            assertTrue(line, g.unsure)
        }
        assertEquals("每週一三五運動", p("每週一三五運動").title)
        // An hour is still an hour.
        assertEquals(7 * 60, p("每週一三五早上7點運動").time)
        assertNull(p("每週一三五運動").date)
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
        assertFalse(p("每週三共修").unsure)
        assertTrue(p("每週一三五共修").unsure)
        assertTrue(p("隔週六去放生").unsure)
        assertTrue(p("月底繳房租").unsure)
        assertFalse(p("明天下午三點開會").unsure)
        assertFalse(p("買香").unsure)
        assertFalse(p("幫隔壁收包裹").unsure)
        assertFalse(p("11月10日到16日佛七").unsure)
    }
}
