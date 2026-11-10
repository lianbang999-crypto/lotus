package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CrashNoteTest {
    @Test
    fun aCrashIsKeptUntilSentOrPutAway() {
        val f = File.createTempFile("crash", ".txt").apply { writeText("版本 1 · trace") }
        val note = CrashNote(f)
        assertEquals("版本 1 · trace", note.last.value)
        note.clear()
        assertNull(note.last.value)
        assertNull(CrashNote(f).last.value)
    }

    @Test
    fun whatIsKeptSaysWhereAndIsCutToWhatTheServiceKeeps() {
        val d = CrashNote.describe("0.9", "Android 15", "main", IllegalStateException("x"))
        assertTrue(d.startsWith("版本 0.9 · Android 15 · main\njava.lang.IllegalStateException: x"))
        val long = RuntimeException("y".repeat(40_000))
        assertEquals(CrashNote.MAX, CrashNote.describe("0.9", "A", "t", long).length)
    }
}
