package org.foyue.lotus.corpus

import org.junit.Assert.assertEquals
import org.junit.Test

class SnippetTest {
    @Test
    fun centersOnTheMatchWithEllipses() {
        val body = "一".repeat(30) + "念佛" + "二".repeat(30)
        val s = CorpusStore.snippet(body, "念佛", radius = 5)
        assertEquals("…一一一一一念佛二二二二二…", s)
    }

    @Test
    fun noEllipsisAtTheEdges() {
        assertEquals("念佛是因", CorpusStore.snippet("念佛是因", "念佛"))
    }

    @Test
    fun flattensLineBreaks() {
        assertEquals("信愿 念佛", CorpusStore.snippet("信愿\n念佛", "念佛"))
    }
}
