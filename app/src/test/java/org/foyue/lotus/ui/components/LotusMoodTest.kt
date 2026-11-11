package org.foyue.lotus.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LotusMoodTest {
    @Test
    fun aCardWaitingForTheUserComesFirst() {
        assertEquals(LotusMood.Waiting, moodOf(pending = 1, working = true, afterglow = LotusMood.Happy))
        assertEquals(LotusMood.Waiting, moodOf(pending = 2, working = false, afterglow = null))
    }

    @Test
    fun workingOutranksTheAfterglow() {
        assertEquals(LotusMood.Working, moodOf(pending = 0, working = true, afterglow = LotusMood.Sorry))
    }

    @Test
    fun writingAConfirmedChangeShowsUntilItsMomentPasses() {
        assertEquals(LotusMood.Writing, moodOf(pending = 0, working = true, afterglow = null, writing = true))
        // A card still waiting comes first: the user's yes is what matters.
        assertEquals(LotusMood.Waiting, moodOf(pending = 1, working = false, afterglow = null, writing = true))
    }

    @Test
    fun theAfterglowFadesToRest() {
        assertEquals(LotusMood.Happy, moodOf(pending = 0, working = false, afterglow = LotusMood.Happy))
        assertEquals(LotusMood.Idle, moodOf(pending = 0, working = false, afterglow = null))
    }

    @Test
    fun howAnAnswerEndedSetsTheAfterglow() {
        assertEquals(LotusMood.Happy, afterglowOf(AnswerEnd.Done))
        assertEquals(LotusMood.Sorry, afterglowOf(AnswerEnd.Failed))
        // A stop the user asked for ends quietly.
        assertNull(afterglowOf(AnswerEnd.Stopped))
    }

    @Test
    fun aShortGreetingIsMetBeforeAnyAnswer() {
        assertEquals(LotusMood.Greeting, momentOf("阿彌陀佛"))
        assertEquals(LotusMood.Greeting, momentOf("南无阿弥陀佛！"))
        assertEquals(LotusMood.Greeting, momentOf("蓮寶，晚安。"))
        assertEquals(LotusMood.Happy, momentOf("謝謝你"))
        assertEquals(LotusMood.Happy, momentOf("感恩 🙏"))
        // Palms come before thanks when both are said.
        assertEquals(LotusMood.Greeting, momentOf("謝謝，阿彌陀佛"))
    }

    @Test
    fun aRequestIsNoGreetingWhateverWordsAreInIt() {
        assertNull(momentOf("明天早上六點提醒我做早課"))
        assertNull(momentOf("阿彌陀佛有什麼大願？請依文鈔回答"))
        assertNull(momentOf("謝謝，另外幫我記下明天要買菜這件事"))
        assertNull(momentOf(""))
        assertNull(momentOf("。。。"))
    }

    @Test
    fun whatTheUserIsDoingLiesOverTheMood() {
        // A card waiting still comes first.
        assertEquals(LotusMood.Waiting, moodWith(LotusMood.Waiting, LotusMood.Greeting, listening = true))
        // The greeting is met even as the answer starts.
        assertEquals(LotusMood.Greeting, moodWith(LotusMood.Working, LotusMood.Greeting, listening = false))
        // It listens only when nothing else is going on.
        assertEquals(LotusMood.Listening, moodWith(LotusMood.Idle, null, listening = true))
        assertEquals(LotusMood.Working, moodWith(LotusMood.Working, null, listening = true))
        assertEquals(LotusMood.Idle, moodWith(LotusMood.Idle, null, listening = false))
    }
}
