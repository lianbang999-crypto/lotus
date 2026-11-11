package org.foyue.lotus.feature.reader

import org.foyue.lotus.data.Bookmark
import org.foyue.lotus.data.readBookmarks
import org.foyue.lotus.data.toggled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReciteTest {
    // The books' titles are in Simplified, the user's 功課 often in Traditional: both are put into one script.
    private val same: (String) -> String = { it.replace('彌', '弥').replace('陀', '陀').replace('經', '经').replace('無', '无').replace('壽', '寿').replace('觀', '观').replace('說', '说').replace('賢', '贤').replace('願', '愿').replace('薩', '萨') }

    @Test
    fun aSutraFinishesTheUsersOwnPracticeOfIt() {
        assertEquals("阿彌陀經", recitedPractice("佛说阿弥陀经", "御制无量寿佛赞", listOf("大悲咒", "阿彌陀經"), same))
        // A chapter is named with its scripture and 菩薩 in its title; the practice without them still finds it.
        assertEquals("普賢行願品", recitedPractice("大方广佛华严经普贤菩萨行愿品", null, listOf("普賢行願品"), same))
    }

    @Test
    fun aNameInsideAnotherIsNotTakenForIt() {
        assertNull(recitedPractice("佛说观无量寿佛经", null, listOf("無量壽經"), same))
        assertNull(recitedPractice("校印说明", "净土五经重刊序", listOf("阿彌陀經"), same))
    }

    @Test
    fun aSutraInTwoArticlesIsFinishedByTheLast() {
        assertNull(recitedPractice("佛说无量寿经卷上", "佛说无量寿经卷下", listOf("無量壽經"), same))
        assertEquals("無量壽經", recitedPractice("佛说无量寿经卷下", "大佛顶首楞严经大势至菩萨念佛圆通章", listOf("無量壽經"), same))
    }

    @Test
    fun aBookmarkTappedAgainIsTakenAway() {
        val a = Bookmark("jing-04", 3, "佛说阿弥陀经", "尔时佛告长老舍利弗", 1)
        val b = Bookmark("jing-06", 0, "佛说观无量寿佛经", "如是我闻", 2)
        val both = toggled(toggled(emptyList(), a), b)
        assertEquals(listOf(b, a), both)
        assertEquals(listOf(b), toggled(both, a.copy(at = 9)))
        assertEquals(emptyList<Bookmark>(), readBookmarks("not json"))
        assertEquals(emptyList<Bookmark>(), readBookmarks(null))
    }
}
