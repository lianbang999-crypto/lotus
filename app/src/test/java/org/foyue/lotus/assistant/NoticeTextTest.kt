package org.foyue.lotus.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class NoticeTextTest {
    @Test
    fun marksAndCitationsAreLeftOut() {
        assertEquals("要點 念佛要信願[a]", noticeText("## 要點\n\n**念佛**要信願[1][2,3][a]"))
        assertEquals("一 二", noticeText("- 一\n> 二"))
        assertEquals("1.5 倍", noticeText("1.5 倍"))
    }

    @Test
    fun aLongAnswerIsCut() {
        val said = noticeText("念".repeat(300), max = 10)
        assertEquals("念".repeat(10) + "…", said)
    }
}
