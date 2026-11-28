package org.foyue.lotus.corpus

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.foyue.lotus.LotusApp
import java.time.LocalDate

/** 今日一則 against the corpus the APK carries: every passage is word for word where it says it is. */
@RunWith(AndroidJUnit4::class)
class DailyPassageTest {
    // The app's own store: a second one would race it to unpack the corpus on a fresh install.
    private val corpus = (ApplicationProvider.getApplicationContext<Context>() as LotusApp).container.corpus

    @Test
    fun everyEveLineIsWordForWordInTheBookTheApkCarries() = runTest {
        val list = corpus.eveList()
        assertTrue(list.isNotEmpty())
        for (ref in list) assertTrue("${ref.kind}|${ref.articleId}|${ref.paragraph} holds its words", corpus.holds(ref.articleId, ref.paragraph, ref.words))
    }

    @Test
    fun everyLineOfTheListIsExactlyInItsArticle() = runTest {
        val list = corpus.dailyList()
        assertTrue("the list should hold months of days", list.size >= 100)
        assertEquals("no line twice", list.size, list.map { it.articleId to it.paragraph }.toSet().size)
        for (ref in list) {
            val p = corpus.passage(ref.articleId, ref.paragraph)
            assertNotNull("${ref.articleId}|${ref.paragraph} is on the phone", p)
            assertTrue("${ref.articleId}|${ref.paragraph} opens with its words", p!!.text.startsWith(ref.opening))
            assertTrue("${ref.articleId}|${ref.paragraph} reads at a glance", p.text.length <= 175)
            assertFalse("an editor's note is not the master's words", p.articleTitle.startsWith("《"))
            val article = corpus.article(p.articleId)!!
            assertEquals(p.text, article.paragraphs.first { it.index == p.paragraph }.orig)
            assertEquals(p.sourceRef, article.sourceRef)
        }
    }

    @Test
    fun aLineTheBookNoLongerHoldsGivesWayToTheNext() = runTest {
        val good = corpus.dailyList().first()
        val gone = DailyRef("no-such-article", 0, "x")
        val changed = DailyRef(good.articleId, good.paragraph, "不是這幾個字")
        val day = LocalDate.of(2026, 11, 6)
        for (list in listOf(listOf(gone, good), listOf(changed, good), listOf(good, gone))) {
            assertEquals(good.articleId, corpus.dailyPassage(day, list)?.articleId)
        }
        assertNull(corpus.dailyPassage(day, emptyList()))
        assertNull(corpus.dailyPassage(day, listOf(gone, changed)))
    }
}
