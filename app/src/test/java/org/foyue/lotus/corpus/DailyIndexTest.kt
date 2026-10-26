package org.foyue.lotus.corpus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DailyIndexTest {
    private val start = LocalDate.of(2026, 10, 26)

    @Test
    fun theSameAllDayAndAlwaysInRange() {
        assertEquals(dailyIndex(start, 114), dailyIndex(start, 114))
        repeat(1_000) { d ->
            val i = dailyIndex(start.plusDays(d.toLong()), 114)
            assertTrue(i in 0 until 114)
        }
    }

    @Test
    fun argumentsAndBookListsAreReadInPlace() {
        fun p(title: String) = Passage("a", 0, "…", title, "嘉言录", "s", "wenchao")
        assertTrue(dailyWorthy(p("甲、示真信切愿")))
        assertTrue(dailyWorthy(p("乙、明对治习气")))
        assertTrue(!dailyWorthy(p("八、释普通疑惑")))
        assertTrue(!dailyWorthy(p("十、标应读典籍")))
    }

    @Test
    fun aReferenceAtTheEndOfTheTextMovesToTheCitation() {
        val inline = Passage("a", 0, "生死大事，须当预办。若待临行方修，恐被业力所夺。卷一·书一·复永嘉周群铮居士书", "甲、警人命无常", "嘉言录", "s", "wenchao")
        assertEquals("生死大事，须当预办。若待临行方修，恐被业力所夺。" to "卷一·书一·复永嘉周群铮居士书", inline.shown())
        val apart = Passage("a", 0, "试问心外无佛，佛外无心，不恳切而能然乎？", "甲、示真信切愿", "嘉言录", "s", "wenchao", "卷一·书一·拟答某居士书")
        assertEquals("试问心外无佛，佛外无心，不恳切而能然乎？" to "卷一·书一·拟答某居士书", apart.shown())
        // A middle dot inside the words themselves is left alone.
        val plain = Passage("a", 0, "念佛·持戒，皆是正行。", "t", "嘉言录", "s", "wenchao")
        assertEquals("念佛·持戒，皆是正行。" to null, plain.shown())
    }

    @Test
    fun neighbouringDaysDoNotWalkInOrder() {
        val days = (0 until 30).map { dailyIndex(start.plusDays(it.toLong()), 114) }
        // Not simply the next passage each day.
        assertTrue(days.zipWithNext().count { (a, b) -> b == a + 1 } < 3)
        // A month brings many different passages, few repeats.
        assertTrue(days.toSet().size >= 24)
    }
}
