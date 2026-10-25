package org.foyue.lotus.corpus

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Downloaded books merged into, and taken out of, the real bundled corpus. */
@RunWith(AndroidJUnit4::class)
class BookPackMergeTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val corpus = CorpusStore(context)
    private val book = "test-pack"

    @After
    fun cleanUp() = runTest { corpus.removeBook(book) }

    /** A pack as make_packs.py writes one: the corpus schema, holding one book. */
    private suspend fun pack(id: String = book, version: String = "v1", text: String = "南無阿彌陀佛"): File {
        corpus.prepare()
        val main = SQLiteDatabase.openDatabase(File(context.noBackupFilesDir, "corpus/corpus.db").path, null, SQLiteDatabase.OPEN_READONLY)
        val schema = main.rawQuery(
            "SELECT sql FROM sqlite_master WHERE sql IS NOT NULL AND name NOT LIKE 'sqlite_%' AND tbl_name != 'pack'", null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        val schemaVersion = main.rawQuery("SELECT value FROM meta WHERE key = 'schema_version'", null).use { it.moveToFirst(); it.getString(0) }
        main.close()

        val file = File(context.cacheDir, "$id-$version.db").apply { delete() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            schema.forEach(db::execSQL)
            db.execSQL("INSERT INTO meta VALUES ('schema_version', ?), ('pack', ?), ('pack_version', ?)", arrayOf(schemaVersion, id, version))
            db.execSQL("INSERT INTO collection VALUES ('daan', '大安法師文庫', '', 3)")
            db.execSQL("INSERT INTO book VALUES (?, 'daan', '測試書', '', 999, 1)", arrayOf(id))
            db.execSQL(
                "INSERT INTO article VALUES (?, ?, 1, '', '', '第一篇', '', '', 0, 6, 'hash', ?)",
                arrayOf("$id-001", id, "src/$id-001"),
            )
            db.execSQL("INSERT INTO paragraph VALUES (?, 0, 'text', ?, NULL, NULL)", arrayOf("$id-001", text))
        }
        return file
    }

    @Test
    fun aMergedBookReadsLikeABundledOne() = runTest {
        corpus.addPack(pack(), book)
        assertEquals("測試書", corpus.book(book)?.title)
        assertEquals("南無阿彌陀佛", corpus.article("$book-001")?.paragraphs?.single()?.orig)
        assertEquals("v1", corpus.packVersions()[book])
        assertTrue(corpus.search("南無阿彌陀佛").any { it.articleId == "$book-001" })
    }

    @Test
    fun aNewerVersionReplacesTheOld() = runTest {
        corpus.addPack(pack(), book)
        corpus.addPack(pack(version = "v2", text = "阿彌陀佛"), book)
        assertEquals("阿彌陀佛", corpus.article("$book-001")?.paragraphs?.single()?.orig)
        assertEquals("v2", corpus.packVersions()[book])
    }

    @Test
    fun aPackForAnotherBookIsRefused() = runTest {
        try {
            corpus.addPack(pack(id = "other-book"), book)
            fail("expected a refusal")
        } catch (_: IllegalStateException) {
        }
        assertNull(corpus.book(book))
        assertNull(corpus.book("other-book"))
    }

    @Test
    fun removingTakesTheBookOutButLeavesBundledOnes() = runTest {
        corpus.addPack(pack(), book)
        corpus.removeBook(book)
        assertNull(corpus.book(book))
        assertNull(corpus.article("$book-001"))
        assertFalse(book in corpus.packVersions())

        corpus.removeBook("jx")
        assertNotNull(corpus.book("jx"))
    }
}
