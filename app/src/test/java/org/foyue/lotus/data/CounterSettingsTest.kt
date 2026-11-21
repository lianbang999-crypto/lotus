package org.foyue.lotus.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterSettingsTest {
    /** A 功課 is held by its id everywhere in the data; the name is only what is shown. */
    private fun id(name: String) = PracticeId.of(name)

    private fun own(vararg names: String) = CounterSettings(own = names.map(::id), names = names.associateBy(::id))

    @Test
    fun theThreeComeFirstThenTheUsersOwn() {
        val s = own("南無藥師琉璃光如來")
        assertEquals(CounterSettings.PRACTICES + id("南無藥師琉璃光如來"), s.choices)
        assertEquals("南無藥師琉璃光如來", s.nameOf(id("南無藥師琉璃光如來")))
    }

    @Test
    fun aPhraseChosenFromTheOldListStaysAndCanBeRemoved() {
        val s = CounterSettings(practice = id("南無地藏王菩薩"))
        assertEquals(id("南無地藏王菩薩"), s.choices.last())
        assertTrue(s.isOwn(id("南無地藏王菩薩")))
        assertFalse(s.isOwn(id("南無阿彌陀佛")))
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
        val before = CounterSettings(practice = id("南無觀世音菩薩"), dailyGoal = 3000)
        assertEquals(3000, before.goal)
        assertEquals(108, before.goalOf(id("南無阿彌陀佛")))
        assertFalse(before.goalChosen(id("南無阿彌陀佛")))
        val after = before.copy(goals = mapOf(id("南無觀世音菩薩") to 3000, id("大悲咒") to 7, id("阿彌陀佛") to 0))
        assertEquals(7, after.goalOf(id("大悲咒")))
        assertTrue(after.goalChosen(id("大悲咒")))
        // None chosen by hand stays none; it is not given the default back.
        assertEquals(0, after.copy(practice = id("阿彌陀佛")).goal)
        assertFalse(after.goalChosen(id("阿彌陀佛")))
    }

    @Test
    fun aGoalIsAStringOfBeadsUntilOneIsSet() {
        assertEquals(108, CounterSettings().goal)
        assertEquals(108, CounterSettings(goals = emptyMap()).goal)
        val sutra = CounterSettings(practice = id("大悲咒"), units = mapOf(id("大悲咒") to PracticeUnit.Bian), goals = emptyMap())
        assertEquals(1, sutra.goal)
        assertEquals(108, sutra.copy(units = mapOf(id("大悲咒") to PracticeUnit.Bai)).goal)
    }

    @Test
    fun aTapCountsAnyStepOnANameAndOneOnASutra() {
        assertEquals(36, CounterSettings(step = 36).tapCounts)
        assertEquals(1, CounterSettings(practice = id("大悲咒"), units = mapOf(id("大悲咒") to PracticeUnit.Bian), step = 36).tapCounts)
    }

    @Test
    fun oneWordToATapCountsOneShengToTheWholeName() {
        assertEquals(listOf("南", "無", "阿", "彌", "陀", "佛"), CounterSettings.wordsOf("南無 阿彌陀佛。"))
        val s = CounterSettings(practice = id("阿彌陀佛"), byWord = true, step = 10)
        assertEquals(4, s.tapsPerCount)
        assertEquals(1, s.tapCounts)
        assertEquals(1, CounterSettings(practice = id("阿彌陀佛"), step = 10).tapsPerCount)
        assertEquals(1, s.copy(practice = id("大悲咒"), units = mapOf(id("大悲咒") to PracticeUnit.Bian)).tapsPerCount)
    }

    @Test
    fun aRemovedOnesUnitIsStillKnown() {
        val s = CounterSettings(units = mapOf(id("大悲咒") to PracticeUnit.Bian))
        assertEquals(PracticeUnit.Bian, s.unitOf(id("大悲咒")))
        assertEquals(PracticeUnit.Sheng, s.unitOf(id("南無阿彌陀佛")))
    }

    @Test
    fun pairsSurviveTheirWayThroughSettings() {
        val m = mapOf("大悲咒" to "bian", "拜佛" to "bai")
        assertEquals(m, CounterSettings.pairs(CounterSettings.joinPairs(m)))
        assertEquals(emptyMap<String, String>(), CounterSettings.pairs(""))
    }

    @Test
    fun anIdFollowsTheNameItWasFirstWrittenUnder() {
        // The three are written out, so they read plainly in the data and in a vault.
        assertEquals("namo-amituofo", id("南無阿彌陀佛"))
        assertEquals("阿彌陀佛", PracticeId.knownName("amituofo"))
        assertNull(PracticeId.knownName(id("大悲咒")))
        // Two the app once offered itself: counted under one and chosen no more, it still reads by its name.
        assertEquals("南無大勢至菩薩", PracticeId.knownName(id("南無大勢至菩薩")))
        // The same name always comes to the same id: a 功課 taken away and written again finds its number,
        // and two phones of one account arrive at one 功課 rather than two.
        assertEquals(id("大悲咒"), PracticeId.of("大悲咒"))
        assertNotEquals(id("大悲咒"), id("大悲咒 "))
        assertTrue(PracticeId.isId(id("大悲咒")))
        assertTrue(PracticeId.isId("amituofo"))
        assertFalse(PracticeId.isId("大悲咒"))
    }

    @Test
    fun aNameWrittenOtherwiseLeavesEveryCountWhereItIs() {
        val made = id("大悲咒")
        val s = CounterSettings(
            practice = made,
            own = listOf(made),
            names = mapOf(made to "大悲咒"),
            units = mapOf(made to PracticeUnit.Bian),
            goals = mapOf(made to 7),
        )
        val renamed = s.copy(names = mapOf(made to "千手千眼大悲神咒"))
        assertEquals("千手千眼大悲神咒", renamed.name)
        // The id, and so the unit, the goal and every count kept under it, stay as they were.
        assertEquals(made, renamed.practice)
        assertEquals(PracticeUnit.Bian, renamed.unit)
        assertEquals(7, renamed.goal)
    }

    @Test
    fun aUnitOfOnesOwnKeepsItsWord() {
        val key = PracticeUnit.ownKey(PracticeUnit.cleanWord(" 支 香 ")!!)
        assertEquals("own:支香", key)
        assertEquals(PracticeUnit.Own, PracticeUnit.of(key))
        assertEquals("支香", PracticeUnit.wordOf(key))
        // The plain key alone is no unit of one's own: with no word it reads as 聲, as an older store would.
        assertEquals(PracticeUnit.Sheng, PracticeUnit.of("own"))
        assertNull(PracticeUnit.wordOf("bian"))
        assertEquals("一二三四", PracticeUnit.cleanWord("一二三四五"))
        assertNull(PracticeUnit.cleanWord(" \t\n"))
        val id = PracticeId.of("香讚")
        val s = CounterSettings(practice = id, units = mapOf(id to PracticeUnit.Own), unitWords = mapOf(id to "支香"))
        assertEquals("支香", s.unitWordOf(id))
        assertEquals(1, s.tapCounts)
        assertEquals(0, s.goal)
    }
}
