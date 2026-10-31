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
}
