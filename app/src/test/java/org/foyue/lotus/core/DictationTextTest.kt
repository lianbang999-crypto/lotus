package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Test

class DictationTextTest {
    @Test
    fun wordsComeAfterWhatWasThereAndChangeAsTheyAreHeard() {
        val box = DictationText("今天")
        var now = box.heard("念", "今天")
        assertEquals("今天念", now)
        now = box.heard("念佛", now)
        assertEquals("今天念佛", now)
        assertEquals("今天念佛一千", box.heard("念佛一千", now))
    }

    @Test
    fun whatTheUserTypesBeforeTheWordsStays() {
        val box = DictationText("今天")
        val now = box.heard("念佛", "今天")
        assertEquals("今天早上念佛一千", box.heard("念佛一千", now.replace("今天", "今天早上")))
    }

    @Test
    fun whatTheUserTypesAfterTheWordsStays() {
        val box = DictationText("")
        val now = box.heard("念佛", "")
        assertEquals("念佛一千。好", box.heard("念佛一千", "$now。好"))
    }

    @Test
    fun whatTheUserDeletesBeforeTheWordsStaysDeleted() {
        val box = DictationText("今天早上")
        val now = box.heard("念佛", "今天早上")
        assertEquals("早上念佛一千", box.heard("念佛一千", now.removePrefix("今天")))
    }

    @Test
    fun anEditIntoTheWordsMakesThemTheUsersAndOnlyWhatComesLaterIsAdded() {
        val box = DictationText("")
        box.heard("念佛一千", "")
        // The user corrects a word the recognizer gave.
        val now = box.heard("念佛一千聲", "念佛兩千")
        assertEquals("念佛兩千聲", now)
        assertEquals("念佛兩千聲回向", box.heard("念佛一千聲回向", now))
    }

    @Test
    fun aBoxTheUserClearedIsNotFilledAgainWithTheOldWords() {
        val box = DictationText("")
        box.heard("念佛", "")
        assertEquals("", box.heard("念佛", ""))
        assertEquals("一千", box.heard("念佛一千", ""))
    }

    @Test
    fun aRestartDropsTheRecognizersWordsAndTheNewOnesComeAfterTheUsers() {
        val box = DictationText("原有")
        var now = box.heard("念佛", "原有")
        now = box.restart(now + "補字")
        assertEquals("原有補字", now)
        // A recording starts over from nothing: its words are all new.
        assertEquals("原有補字重說", box.heard("重說", now))
    }

    @Test
    fun aRestartKeepsWordsTheUserHasMadeTheirOwn() {
        val box = DictationText("")
        box.heard("念佛", "")
        assertEquals("念號佛", box.restart("念號佛"))
    }

    @Test
    fun theCaretStaysWhereTheUserIs() {
        // At the end, it follows the words.
        assertEquals(4, caretAfter("今天", 2, "今天念佛"))
        // Before the change, it stays.
        assertEquals(1, caretAfter("今天念", 1, "今天念佛"))
        // After a change before it, it moves along.
        assertEquals(5, caretAfter("今念佛號", 3, "今天早念佛號"))
        // Text put into an empty box lands with the caret after it.
        assertEquals(2, caretAfter("", 0, "念佛"))
    }
}
