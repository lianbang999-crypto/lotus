package org.foyue.lotus.corpus

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.foyue.lotus.core.ChineseScript
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Search over the real bundled corpus, which is mostly in simplified script. */
@RunWith(AndroidJUnit4::class)
class CorpusSearchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val corpus = CorpusStore(context)
    private val script = ChineseScript(open = { context.assets.open(it) })

    @Test
    fun aTraditionalQueryFindsSimplifiedPassages() = runTest {
        val q = "淨手潔案"
        val hits = corpus.search(q, variants = script.variants(q))
        assertTrue(hits.any { it.articleId == "jy-001" && it.paragraph == 0 })
        // The snippet is cut around whichever spelling matched.
        assertTrue(hits.first { it.articleId == "jy-001" }.snippet.contains("净手洁案"))
    }

    @Test
    fun aTraditionalQueryFindsSimplifiedTitles() = runTest {
        val q = "印光法師語"
        val hits = corpus.search(q, variants = script.variants(q))
        assertTrue(hits.any { it.articleId == "jy-001" && it.paragraph == null })
    }

    @Test
    fun aSimplifiedQueryStillWorksAlone() = runTest {
        assertTrue(corpus.search("净手洁案").any { it.articleId == "jy-001" })
    }
}
