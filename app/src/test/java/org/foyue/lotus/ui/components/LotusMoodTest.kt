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
}
