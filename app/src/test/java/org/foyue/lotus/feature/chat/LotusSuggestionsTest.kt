package org.foyue.lotus.feature.chat

import org.foyue.lotus.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LotusSuggestionsTest {
    @Test
    fun everyHourHasThreeDifferentThingsToSay() {
        for (hour in 0..23) {
            val said = lotusSuggestions(hour)
            assertEquals("hour $hour", 3, said.size)
            assertEquals("hour $hour", 3, said.toSet().size)
        }
    }

    @Test
    fun theyFollowTheTimeOfDay() {
        assertEquals(R.string.chat_suggest_morning_1, lotusSuggestions(7).first())
        assertEquals(R.string.chat_suggest_day_1, lotusSuggestions(14).first())
        assertEquals(R.string.chat_suggest_evening_1, lotusSuggestions(20).first())
        assertEquals(R.string.chat_suggest_night_1, lotusSuggestions(2).first())
        assertNotEquals(lotusSuggestions(10), lotusSuggestions(11))
        assertNotEquals(lotusSuggestions(22), lotusSuggestions(23))
        assertNotEquals(lotusSuggestions(4), lotusSuggestions(5))
    }

    @Test
    fun eachDayOffersADifferentThreeInTurn() {
        val days = (20_000L until 20_005L).map { lotusSuggestions(8, it) }
        days.forEach { assertEquals(3, it.toSet().size) }
        assertEquals(days.size, days.toSet().size)
        // Every one of the morning's words comes up within the week.
        assertEquals(5, days.flatten().toSet().size)
        assertEquals(lotusSuggestions(8, 20_000L), lotusSuggestions(8, 20_005L))
    }

    @Test
    fun todaysOwnQuestionIsNotAskedTwice() {
        // 「今天還有什麼事？」 already asks what 「今天有什麼安排？」 asks: the morning's leaves it out on such a day.
        for (day in 20_000L until 20_005L) {
            for (today in listOf(TodaySuggestion.Open, TodaySuggestion.Events)) {
                val said = lotusSuggestions(8, day, today)
                assertEquals(3, said.toSet().size)
                assert(R.string.chat_suggest_morning_1 !in said) { "day $day $today: $said" }
            }
        }
        assert(lotusSuggestions(7, 0, TodaySuggestion.Fast).first() == R.string.chat_suggest_morning_1)
    }

    @Test
    fun todayComesFirstInThisOrder() {
        assertEquals(TodaySuggestion.Holy("阿彌陀佛聖誕"), todaySuggestion("阿彌陀佛聖誕", fastDay = true, openTodos = 2, events = 1))
        assertEquals(TodaySuggestion.Fast, todaySuggestion(null, fastDay = true, openTodos = 2, events = 1))
        assertEquals(TodaySuggestion.Open, todaySuggestion(null, fastDay = false, openTodos = 2, events = 1))
        assertEquals(TodaySuggestion.Events, todaySuggestion(null, fastDay = false, openTodos = 0, events = 1))
        assertEquals(null, todaySuggestion(null, fastDay = false, openTodos = 0, events = 0))
    }

    @Test
    fun eachBookOffersItsOwnQuestionsADifferentThreeEachDay() {
        val wenchao = bookSuggestions(org.foyue.lotus.ask.Agent.Wenchao, 0)
        val daan = bookSuggestions(org.foyue.lotus.ask.Agent.Daan, 0)
        org.junit.Assert.assertEquals(3, wenchao.toSet().size)
        org.junit.Assert.assertTrue("the two books ask their own", wenchao.intersect(daan.toSet()).isEmpty())
        org.junit.Assert.assertNotEquals(wenchao, bookSuggestions(org.foyue.lotus.ask.Agent.Wenchao, 1))
        // In turn: over a week every one of the book's questions comes.
        val week = (0L until 7L).flatMap { bookSuggestions(org.foyue.lotus.ask.Agent.Daan, it) }.toSet()
        org.junit.Assert.assertEquals(7, week.size)
    }
}
