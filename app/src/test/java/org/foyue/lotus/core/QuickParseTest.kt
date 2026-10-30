package org.foyue.lotus.core

import org.foyue.lotus.data.RecordType
import org.junit.Assert.assertEquals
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
    fun nothingRecognisedLeavesTheLineAsItIs() {
        assertEquals("八正道", p("八正道").title)
        assertNull(p("八正道").time)
        assertNull(p("25:70 會").time)
    }
}
