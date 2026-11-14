package org.foyue.lotus.feature.listen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenTextTest {
    @Test
    fun partByPartTheSameNumberOpens() {
        val amtj = LECTURE_TEXTS.getValue("amtj")
        assertEquals("da-s02-01", notesArticle(amtj, 0))
        assertEquals("da-s02-07", notesArticle(amtj, 6))
    }

    @Test
    fun otherwiseTheWrittenLecturesOpenFromTheirStart() {
        val wlsjy = LECTURE_TEXTS.getValue("wlsjy")
        assertEquals("da-s01-01", notesArticle(wlsjy, 0))
        assertEquals("da-s01-01", notesArticle(wlsjy, 41))
        // A lecture with only its text has no written lectures to open.
        assertNull(notesArticle(LECTURE_TEXTS.getValue("pxxyp"), 3))
    }

    @Test
    fun everyEntryHasSomethingToRead() {
        assertTrue(LECTURE_TEXTS.values.all { it.original != null || it.notes != null })
        // Part by part only where there are written lectures to go part by part.
        assertTrue(LECTURE_TEXTS.values.filter { it.partByPart }.all { it.notes != null })
    }
}
