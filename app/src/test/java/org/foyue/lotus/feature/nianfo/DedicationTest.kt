package org.foyue.lotus.feature.nianfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DedicationTest {
    @Test
    fun theUnpunctuatedVerseIsLaidOutTwoPhrasesToALine() {
        // As 《嘉言錄》 prints it, with what follows it in the book.
        val book = "愿以此功德庄严佛净土上报四重恩下济三涂苦若有见闻者悉发菩提心尽此一报身同生极乐国普为助印及读诵受持辗转流通者回向"
        assertEquals(
            listOf("愿以此功德，庄严佛净土，", "上报四重恩，下济三涂苦，", "若有见闻者，悉发菩提心，", "尽此一报身，同生极乐国。"),
            verseOf(book),
        )
    }

    @Test
    fun aTextThatIsNotTheVerseIsNotLaidOutAsOne() {
        assertNull(verseOf("願以此功德，莊嚴佛淨土，上報四重恩，下濟三途苦。"))
        assertNull(verseOf("愿以此功德"))
    }

    @Test
    fun theVowIsWhatFollowsTheParagraphNamingIt() {
        val answer = listOf(
            "汝既专修净土，宜以莲池大师新定净土发愿文为主。",
            "附：莲池大师发愿文",
            "稽首西方安乐国，接引众生大导师。",
            "我今发愿愿往生，惟愿慈悲哀摄受。",
            " ",
        )
        assertEquals(listOf("稽首西方安乐国，接引众生大导师。", "我今发愿愿往生，惟愿慈悲哀摄受。"), vowOf(answer))
        assertNull(vowOf(listOf("汝既专修净土。")))
    }
}
