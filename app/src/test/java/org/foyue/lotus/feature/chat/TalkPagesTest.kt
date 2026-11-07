package org.foyue.lotus.feature.chat

import org.foyue.lotus.data.MessageStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class TalkPagesTest {
    private val zone = ZoneId.of("Asia/Shanghai")

    private fun at(day: Int, hour: Int, minute: Int = 0) = ZonedDateTime.of(2026, 11, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun aNewDayStartsOnAnEmptyPageWithTheDaysBeforeFolded() {
        val said = listOf(at(3, 9), at(3, 21), at(5, 8))
        val pages = talkPages(said, at(6, 7), zone)
        assertEquals(3, pages.current)
        assertEquals(
            listOf(TalkDay(LocalDate.of(2026, 11, 3), 0, 2), TalkDay(LocalDate.of(2026, 11, 5), 2, 3)),
            pages.earlier,
        )
    }

    @Test
    fun todaysWordsStayOnThePage() {
        val pages = talkPages(listOf(at(5, 8), at(6, 9), at(6, 9, 1)), at(6, 10), zone)
        assertEquals(1, pages.current)
        assertEquals(1, pages.earlier.size)
    }

    @Test
    fun aTalkGoingOnAtMidnightIsNotCut() {
        val pages = talkPages(listOf(at(4, 9), at(5, 23, 40), at(5, 23, 55), at(6, 0, 10)), at(6, 0, 11), zone)
        assertEquals(1, pages.current)
        assertEquals(listOf(TalkDay(LocalDate.of(2026, 11, 4), 0, 1)), pages.earlier)
    }

    @Test
    fun lastNightsTalkStaysOpenUntilAnHourHasPassed() {
        val said = listOf(at(5, 23, 50))
        assertEquals(0, talkPages(said, at(6, 0, 20), zone).current)
        assertEquals(1, talkPages(said, at(6, 1, 0), zone).current)
    }

    @Test
    fun nothingSaidIsNothingToFold() {
        val pages = talkPages(emptyList(), at(6, 9), zone)
        assertEquals(0, pages.current)
        assertTrue(pages.earlier.isEmpty())
    }

    private fun said(text: String, fromUser: Boolean = true) =
        MessageUi("x", fromUser, text, null, emptyList(), MessageStatus.Done, null, null, null)

    @Test
    fun aDayIsNamedByTheFirstThingTheUserSaid() {
        assertEquals("念佛時妄念多", dayWords(listOf(said("早上好", false), said("念佛時妄念多"), said("再問一句"))))
    }

    @Test
    fun aQuotedPassageIsNotWhatTheDayWasAbout() {
        assertEquals("這句怎麼講", ownWords("關於《復永嘉某居士書》這一段：「敦倫盡分」\n\n這句怎麼講"))
        assertEquals("再說一點", ownWords("「念佛要至誠」\n再說一點"))
        assertEquals("「念佛要至誠」", ownWords("「念佛要至誠」"))
    }

    @Test
    fun aDayWithNoWordsHasNoLine() {
        assertEquals("", dayWords(listOf(said("", true))))
    }

    @Test
    fun anExcerptShowsTheWordsFound() {
        val text = "前面".repeat(40) + "妄念" + "後面".repeat(60)
        val shown = excerptAround(text, listOf("妄念", "妄想"))
        assertTrue(shown, "妄念" in shown)
        assertTrue(shown.startsWith("…") && shown.endsWith("…"))
        assertEquals("短短一句", excerptAround("短短一句", listOf("沒有")))
    }
}

class BookPagesTest {
    private val day = java.time.LocalDate.of(2026, 11, 5)

    @org.junit.Test
    fun aBookGoesOnFromItsLastDay() {
        val pages = TalkPages(listOf(TalkDay(day.minusDays(1), 0, 2), TalkDay(day, 2, 4)), 4)
        org.junit.Assert.assertEquals(TalkPages(listOf(TalkDay(day.minusDays(1), 0, 2)), 2), pages.lastDayOpen(4))
    }

    @org.junit.Test
    fun wordsTodayLeaveTheDaysBeforeFolded() {
        val pages = TalkPages(listOf(TalkDay(day, 0, 2)), 2)
        org.junit.Assert.assertEquals(pages, pages.lastDayOpen(4))
    }
}
