package org.foyue.lotus.corpus

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import android.os.OperationCanceledException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Read-only access to the bundled scripture corpus.
 *
 * The database ships compressed inside the APK and is expanded to app storage on
 * first use (and again after every app update, since the text may have changed).
 */
class CorpusStore(
    private val context: Context,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    @Volatile
    private var db: SQLiteDatabase? = null

    private suspend fun database(): SQLiteDatabase =
        db ?: mutex.withLock { db ?: withContext(io) { install() }.also { db = it } }

    /** Expands the corpus if needed. Safe to call early to warm up. */
    suspend fun prepare() {
        database()
    }

    private fun install(): SQLiteDatabase {
        val dir = File(context.noBackupFilesDir, "corpus").apply { mkdirs() }
        val target = File(dir, "corpus.db")
        val stamp = File(dir, "corpus.stamp")
        val key = installKey()
        if (!target.exists() || !stamp.exists() || stamp.readText() != key) {
            val tmp = File(dir, "corpus.db.tmp")
            context.assets.open(ASSET).use { input ->
                tmp.outputStream().use { input.copyTo(it, bufferSize = 1 shl 16) }
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                check(tmp.renameTo(target)) { "Could not install corpus" }
            }
            stamp.writeText(key)
        }
        return SQLiteDatabase.openDatabase(
            target.path,
            null,
            SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
    }

    @Suppress("DEPRECATION")
    private fun installKey(): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return "${info.lastUpdateTime}:${info.versionName}"
    }

    suspend fun shelf(): Shelf = query { db ->
        val books = db.rawQuery(
            "SELECT id, collection_id, title, subtitle, article_count FROM book ORDER BY sort", null,
        ).map { BookInfo(it.str(0), it.str(1), it.str(2), it.str(3), it.getInt(4)) }
            .groupBy { it.collectionId }
        val collections = db.rawQuery("SELECT id, title, subtitle FROM collection ORDER BY sort", null)
            .map { CollectionInfo(it.str(0), it.str(1), it.str(2), books[it.str(0)].orEmpty()) }
        Shelf(collections)
    }

    suspend fun book(bookId: String): BookInfo? = query { db -> db.bookInfo(bookId) }

    suspend fun contents(bookId: String): List<ArticleEntry> = query { db ->
        db.rawQuery(
            "SELECT id, book_id, sort, part, chapter, title, summary, has_trans, chars " +
                "FROM article WHERE book_id = ? ORDER BY sort",
            arrayOf(bookId),
        ).map {
            ArticleEntry(
                id = it.str(0), bookId = it.str(1), sort = it.getInt(2), part = it.str(3),
                chapter = it.str(4), title = it.str(5), summary = it.str(6),
                hasTrans = it.getInt(7) == 1, chars = it.getInt(8),
            )
        }
    }

    /** Titles only, for lists such as "continue reading". */
    suspend fun titles(articleIds: List<String>): Map<String, Pair<String, String>> {
        if (articleIds.isEmpty()) return emptyMap()
        return query { db ->
            val marks = articleIds.joinToString(",") { "?" }
            db.rawQuery(
                "SELECT a.id, a.title, b.title FROM article a JOIN book b ON b.id = a.book_id WHERE a.id IN ($marks)",
                articleIds.toTypedArray(),
            ).map { it.str(0) to (it.str(1) to it.str(2)) }.toMap()
        }
    }

    suspend fun article(articleId: String): Article? = query { db ->
        val head = db.rawQuery(
            "SELECT book_id, sort, title, translator, summary, has_trans, content_hash, source_ref FROM article WHERE id = ?",
            arrayOf(articleId),
        ).map { Head(it.str(0), it.getInt(1), it.str(2), it.str(3), it.str(4), it.getInt(5) == 1, it.str(6), it.str(7)) }
            .firstOrNull() ?: return@query null
        val book = db.bookInfo(head.bookId) ?: return@query null

        val notes = db.rawQuery(
            "SELECT para_idx, n, term, body FROM note WHERE article_id = ? ORDER BY para_idx, n",
            arrayOf(articleId),
        ).map { it.getInt(0) to Note(it.getInt(1), it.str(2), it.str(3)) }
            .groupBy({ it.first }, { it.second })

        val paragraphs = db.rawQuery(
            "SELECT idx, kind, orig, trans, source FROM paragraph WHERE article_id = ? ORDER BY idx",
            arrayOf(articleId),
        ).map {
            val idx = it.getInt(0)
            Paragraph(
                index = idx,
                kind = kindOf(it.str(1)),
                orig = it.str(2),
                trans = it.strOrNull(3),
                source = it.strOrNull(4),
                notes = notes[idx].orEmpty(),
            )
        }

        fun neighbour(op: String, order: String) = db.rawQuery(
            "SELECT id FROM article WHERE book_id = ? AND sort $op ? ORDER BY sort $order LIMIT 1",
            arrayOf(head.bookId, head.sort.toString()),
        ).map { it.str(0) }.firstOrNull()

        Article(
            id = articleId,
            book = book,
            title = head.title,
            translator = head.translator,
            summary = head.summary,
            hasTrans = head.hasTrans,
            contentHash = head.contentHash,
            sourceRef = head.sourceRef,
            paragraphs = paragraphs,
            previousId = neighbour("<", "DESC"),
            nextId = neighbour(">", "ASC"),
        )
    }

    /** Maps the id a source site uses (wenchao article id, foyue text path) to ours. */
    suspend fun articleIdForSource(sourceRef: String): String? = if (sourceRef.isBlank()) null else query { db ->
        db.rawQuery("SELECT id FROM article WHERE source_ref = ?", arrayOf(sourceRef)).map { it.str(0) }.firstOrNull()
    }

    /** Where an article comes from: its collection and the id its source site uses. */
    suspend fun origin(articleId: String): Pair<String, String>? = query { db ->
        db.rawQuery(
            "SELECT b.collection_id, a.source_ref FROM article a JOIN book b ON b.id = a.book_id WHERE a.id = ?",
            arrayOf(articleId),
        ).map { it.str(0) to it.str(1) }.firstOrNull()
    }

    /** (original, vernacular) per paragraph, for locating quoted passages. */
    suspend fun paragraphTexts(articleId: String): List<Pair<String, String?>> = query { db ->
        db.rawQuery("SELECT orig, trans FROM paragraph WHERE article_id = ? ORDER BY idx", arrayOf(articleId))
            .map { it.str(0) to it.strOrNull(1) }
    }

    /**
     * Title matches first, then passages. Plain substring search: the corpus is
     * small enough that a scan stays well under a second on current phones, and
     * it needs no Chinese word segmentation. [variants] are other spellings of
     * the query to match too (its simplified and traditional forms); [cancel]
     * aborts a superseded search.
     */
    suspend fun search(
        text: String,
        limit: Int = 60,
        cancel: CancellationSignal? = null,
        variants: List<String> = emptyList(),
    ): List<SearchHit> {
        val terms = (listOf(text.trim()) + variants.map { it.trim() }).filter { it.isNotEmpty() }.distinct()
        if (terms.isEmpty()) return emptyList()
        val patterns = terms.map { "%" + it.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%" }
        fun anyOf(column: String) = patterns.joinToString(" OR ", "(", ")") { "$column LIKE ? ESCAPE '\\'" }
        return query { db ->
            val titles = db.rawQuery(
                "SELECT a.id, a.title, b.title, a.summary FROM article a JOIN book b ON b.id = a.book_id " +
                    "WHERE ${anyOf("a.title")} ORDER BY b.sort, a.sort LIMIT ?",
                (patterns + limit.toString()).toTypedArray(),
                cancel,
            ).map { SearchHit(it.str(0), it.str(1), it.str(2), null, it.str(3)) }

            val passages = db.rawQuery(
                "SELECT p.article_id, a.title, b.title, p.idx, p.orig, p.trans FROM paragraph p " +
                    "JOIN article a ON a.id = p.article_id JOIN book b ON b.id = a.book_id " +
                    "WHERE ${anyOf("p.orig")} OR ${anyOf("p.trans")} LIMIT ?",
                (patterns + patterns + (limit - titles.size).coerceAtLeast(0).toString()).toTypedArray(),
                cancel,
            ).map {
                val orig = it.str(4)
                val trans = it.strOrNull(5).orEmpty()
                val inOrig = terms.firstOrNull { t -> orig.contains(t) }
                val body = if (inOrig != null) orig else trans
                val term = inOrig ?: terms.firstOrNull { t -> trans.contains(t) } ?: terms.first()
                SearchHit(it.str(0), it.str(1), it.str(2), it.getInt(3), snippet(body, term))
            }
            titles + passages
        }
    }

    private suspend fun <T> query(block: (SQLiteDatabase) -> T): T {
        val db = database()
        return withContext(io) {
            try {
                block(db)
            } catch (e: OperationCanceledException) {
                throw CancellationException("Superseded query").apply { initCause(e) }
            }
        }
    }

    private class Head(
        val bookId: String,
        val sort: Int,
        val title: String,
        val translator: String,
        val summary: String,
        val hasTrans: Boolean,
        val contentHash: String,
        val sourceRef: String,
    )

    private fun SQLiteDatabase.bookInfo(bookId: String): BookInfo? = rawQuery(
        "SELECT id, collection_id, title, subtitle, article_count FROM book WHERE id = ?", arrayOf(bookId),
    ).map { BookInfo(it.str(0), it.str(1), it.str(2), it.str(3), it.getInt(4)) }.firstOrNull()

    companion object {
        const val ASSET = "corpus/corpus.db"

        private fun kindOf(s: String) = when (s) {
            "heading" -> ParagraphKind.Heading
            "verse" -> ParagraphKind.Verse
            "question" -> ParagraphKind.Question
            "answer" -> ParagraphKind.Answer
            "source" -> ParagraphKind.Source
            else -> ParagraphKind.Text
        }

        /** About forty characters of context around the first match. */
        internal fun snippet(body: String, q: String, radius: Int = 20): String {
            val flat = body.replace('\n', ' ')
            val at = flat.indexOf(q)
            if (at < 0) return flat.take(radius * 2)
            val start = (at - radius).coerceAtLeast(0)
            val end = (at + q.length + radius).coerceAtMost(flat.length)
            return (if (start > 0) "…" else "") + flat.substring(start, end) + (if (end < flat.length) "…" else "")
        }
    }
}

private inline fun <T> Cursor.map(transform: (Cursor) -> T): List<T> = use {
    val out = ArrayList<T>(count.coerceAtLeast(0))
    while (moveToNext()) out.add(transform(this))
    out
}

private fun Cursor.str(i: Int): String = getString(i) ?: ""
private fun Cursor.strOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
