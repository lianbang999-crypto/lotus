package org.foyue.lotus.feature.chat

import org.junit.Assert.assertEquals
import org.junit.Test

/** A conversation is named by its first question, on one line and without the quotes shared words come in. */
class ThreadTitleTest {
    @Test
    fun sharedWordsLoseTheirQuotes() {
        assertEquals("明天下午三點去醫院看奶奶", threadTitle("「明天下午三點去醫院看奶奶」\n"))
        assertEquals("念佛一法 這是什麼意思", threadTitle("「念佛一法」\n這是什麼意思"))
    }

    @Test
    fun anOrdinaryQuestionIsKeptOnOneLine() {
        assertEquals("什麼是信願行？ 請說一下", threadTitle("什麼是信願行？\n請說一下"))
        assertEquals("他說「念佛」就好", threadTitle("他說「念佛」就好"))
        assertEquals(40, threadTitle("念".repeat(60)).length)
    }
}
