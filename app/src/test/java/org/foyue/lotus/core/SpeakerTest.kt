package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakerTest {
    @Test
    fun longTextIsReadInPiecesEndingAtASentence() {
        val sentence = "南無阿彌陀佛，一心念佛。"
        val text = sentence.repeat(30)
        val pieces = Speaker.pieces(text, max = 100)
        assertEquals(text, pieces.joinToString(""))
        assertTrue(pieces.all { it.length <= 100 && it.endsWith("。") })
    }

    @Test
    fun withNoSentenceEndAPieceIsCutAtTheLimit() {
        val pieces = Speaker.pieces("念".repeat(250), max = 100)
        assertEquals(listOf(100, 100, 50), pieces.map { it.length })
        assertEquals(listOf("短句。"), Speaker.pieces("  短句。 "))
    }

    @Test
    fun aStreamingAnswerIsReadOneWholeSentenceAtATime() {
        // Half a sentence waits; whole ones are read and the place moves past them.
        val (first, at) = Speaker.sentences("好的，明天三點。我先看看那天", 0, done = false)
        assertEquals(listOf("好的，明天三點。"), first)
        assertEquals(8, at)
        val (none, same) = Speaker.sentences("好的，明天三點。我先看看那天", at, done = false)
        assertTrue(none.isEmpty())
        assertEquals(at, same)
        // Once the answer is in, the rest is read too; marks alone are not.
        val (rest, end) = Speaker.sentences("好的，明天三點。我先看看那天有沒有事！\n——", at, done = true)
        assertEquals(listOf("我先看看那天有沒有事！"), rest)
        assertEquals("好的，明天三點。我先看看那天有沒有事！\n——".length, end)
    }

    /** Takes every part [q] would give the engine while it says part [at] of [id]. */
    private fun drain(q: SpeakQueue, id: String, at: Int): List<Int> = generateSequence { q.next(id, at) }.map { it.first }.toList()

    @Test
    fun aLongReadingIsHandedOverAFewPartsAhead() {
        val q = SpeakQueue(ahead = 4)
        q.start("a", List(500) { "句$it。" })
        // Five at the start (the one said and four beyond), not five hundred.
        assertEquals(listOf(0, 1, 2, 3, 4), drain(q, "a", 0))
        // One more as each part begins, in order, none twice.
        assertEquals(listOf(5), drain(q, "a", 1))
        assertEquals(emptyList<Int>(), drain(q, "a", 1))
        assertEquals(listOf(6, 7), drain(q, "a", 3))
        // At the end nothing is left to give.
        assertEquals((8..499).toList(), drain(q, "a", 499))
        assertEquals(emptyList<Int>(), drain(q, "a", 499))
    }

    @Test
    fun anotherReadingOrAStopLeavesTheOldOneAlone() {
        val q = SpeakQueue(ahead = 2)
        q.start("a", List(10) { "a$it" })
        drain(q, "a", 0)
        q.start("b", List(3) { "b$it" })
        // The engine still says "a"'s parts for a moment; they bring nothing more.
        assertEquals(emptyList<Int>(), drain(q, "a", 2))
        assertEquals(listOf(0, 1, 2), drain(q, "b", 0))
        assertEquals(null, q.add("a", listOf("late")))
        q.clear()
        assertEquals(emptyList<Int>(), drain(q, "b", 0))
    }

    @Test
    fun wordsAddedWhileStreamingAreGivenAsThereIsRoom() {
        val q = SpeakQueue(ahead = 1)
        q.start("v", listOf("一。"))
        assertEquals(listOf(0), drain(q, "v", 0))
        assertEquals(2, q.add("v", listOf("二。", "三。")))
        assertEquals(listOf(1), drain(q, "v", 0))
        assertEquals(listOf(2), drain(q, "v", 1))
    }
}
