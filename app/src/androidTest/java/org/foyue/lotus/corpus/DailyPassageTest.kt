package org.foyue.lotus.corpus

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.foyue.lotus.LotusApp

/** 今日一則 against the corpus the APK carries: every passage is word for word where it says it is. */
@RunWith(AndroidJUnit4::class)
class DailyPassageTest {
    // The app's own store: a second one would race it to unpack the corpus on a fresh install.
    private val corpus = (ApplicationProvider.getApplicationContext<Context>() as LotusApp).container.corpus

    @Test
    fun everyPassageIsExactlyInItsArticle() = runTest {
        val passages = corpus.shortPassages("jy", 24, 120)
        assertTrue("the 嘉言錄 should offer many passages", passages.size >= 50)
        assertTrue("enough remain for a different passage most days", passages.count(::dailyWorthy) >= 50)
        for (p in passages) {
            assertTrue(p.text.length in 24..120)
            assertFalse("an editor's note is not the master's words", p.articleTitle.startsWith("《"))
            val article = corpus.article(p.articleId)!!
            assertEquals(p.text, article.paragraphs.first { it.index == p.paragraph }.orig)
            assertEquals(p.sourceRef, article.sourceRef)
        }
    }
}
