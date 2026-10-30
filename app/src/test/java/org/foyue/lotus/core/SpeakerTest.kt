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
}
