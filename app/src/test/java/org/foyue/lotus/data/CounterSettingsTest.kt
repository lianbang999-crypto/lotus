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
}
