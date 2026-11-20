package org.foyue.lotus.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TurnSourcesTest {
    private val corpus = """
        {"query":"念佛","sources":[
          {"n":1,"title":"復高邵麟書","book":"印光大師文鈔","excerpt":"念佛之法…","articleId":"a1","paragraph":3,"verified":true},
          {"n":2,"title":"與某居士書","book":"印光大師文鈔","excerpt":"至誠懇切…","articleId":"a2","paragraph":1,"verified":true}]}
    """.trimIndent()

    private val web = """
        {"query":"東林寺","sources":[{"n":1,"title":"東林寺","book":"donglin.org","excerpt":"…","url":"https://donglin.org/a"}]}
    """.trimIndent()

    @Test
    fun countsWhatAnOutcomeFound() {
        assertEquals(2, TurnSources.count(corpus))
        assertEquals(1, TurnSources.count(web))
        assertEquals(0, TurnSources.count("""{"status":"done"}"""))
        assertEquals(0, TurnSources.count("not json"))
    }

    @Test
    fun theSecondToolOfATurnIsNumberedOnFromTheFirst() {
        val moved = TurnSources.renumber(web, from = 2)
        assertTrue(moved.contains("\"n\":3"))
        // The first tool's own numbering is left as it is.
        assertEquals(corpus, TurnSources.renumber(corpus, from = 0))
    }

    @Test
    fun theMarksInARelayedAnswerMoveWithItsSources() {
        val relayed = """
            {"source":"wenchao","answer":"念佛要信願[1]，又要至誠[2]。這一句[9]不是來源。","sources":[
              {"n":1,"title":"甲","book":"印光大師文鈔","excerpt":""},
              {"n":2,"title":"乙","book":"印光大師文鈔","excerpt":""}]}
        """.trimIndent()
        val moved = TurnSources.renumber(relayed, from = 3)
        assertTrue(moved.contains("信願[4]"))
        assertTrue(moved.contains("至誠[5]"))
        // A number that names no source of this outcome is not a mark of ours; it stays as it was.
        assertTrue(moved.contains("這一句[9]"))
        assertTrue(moved.contains("\"n\":4") && moved.contains("\"n\":5"))
    }
}
