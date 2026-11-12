package org.foyue.lotus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterSettingsTest {
    @Test
    fun theThreeComeFirstThenTheUsersOwn() {
        val s = CounterSettings(own = listOf("南無藥師琉璃光如來"))
        assertEquals(listOf("阿彌陀佛", "南無阿彌陀佛", "南無觀世音菩薩", "南無藥師琉璃光如來"), s.choices)
    }

    @Test
    fun aPhraseChosenFromTheOldListStaysAndCanBeRemoved() {
        val s = CounterSettings(phrase = "南無地藏王菩薩")
        assertEquals("南無地藏王菩薩", s.choices.last())
        assertTrue(s.isOwn("南無地藏王菩薩"))
        assertFalse(s.isOwn("南無阿彌陀佛"))
    }

    @Test
    fun aTypedPhraseIsOneTrimmedLine() {
        assertEquals("南無 藥師佛", CounterSettings.clean("  南無\n  藥師佛 "))
        assertNull(CounterSettings.clean("   "))
        assertEquals(CounterSettings.MAX_LENGTH, CounterSettings.clean("佛".repeat(40))!!.length)
    }

    @Test
    fun theUnitIsGuessedFromTheName() {
        assertEquals(PracticeUnit.Bian, PracticeUnit.guess("大悲咒"))
        assertEquals(PracticeUnit.Bian, PracticeUnit.guess("佛說阿彌陀經"))
        assertEquals(PracticeUnit.Bai, PracticeUnit.guess("拜佛"))
        assertEquals(PracticeUnit.Sheng, PracticeUnit.guess("南無藥師琉璃光如來"))
    }

    @Test
    fun theOldGoalBelongsToTheOneChosenUntilGoalsAreKeptApart() {
        val before = CounterSettings(phrase = "南無觀世音菩薩", dailyGoal = 3000)
        assertEquals(3000, before.goal)
        assertEquals(0, before.goalOf("南無阿彌陀佛"))
        val after = before.copy(goals = mapOf("南無觀世音菩薩" to 3000, "大悲咒" to 7))
        assertEquals(7, after.goalOf("大悲咒"))
        assertEquals(0, after.copy(phrase = "阿彌陀佛").goal)
    }

    @Test
    fun aNewInstallHasNoGoalUntilOneIsSet() {
        assertEquals(0, CounterSettings().goal)
        assertEquals(0, CounterSettings(goals = emptyMap()).goal)
    }

    @Test
    fun aRemovedOnesUnitIsStillKnown() {
        val s = CounterSettings(units = mapOf("大悲咒" to PracticeUnit.Bian))
        assertEquals(PracticeUnit.Bian, s.unitOf("大悲咒"))
        assertEquals(PracticeUnit.Sheng, s.unitOf("南無阿彌陀佛"))
    }

    @Test
    fun pairsSurviveTheirWayThroughSettings() {
        val m = mapOf("大悲咒" to "bian", "拜佛" to "bai")
        assertEquals(m, CounterSettings.pairs(CounterSettings.joinPairs(m)))
        assertEquals(emptyMap<String, String>(), CounterSettings.pairs(""))
    }
}
