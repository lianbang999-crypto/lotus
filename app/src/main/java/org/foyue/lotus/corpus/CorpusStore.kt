package org.foyue.lotus.corpus

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import android.os.OperationCanceledException
import androidx.core.database.sqlite.transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * The scripture corpus: the books bundled in the APK plus the book packs the
 * user downloaded ([BookPacks]).
 *
 * The bundled database ships compressed inside the APK and is expanded to app
 * storage on first use, and again after every app update since the text may have
 * changed; each downloaded pack, kept beside it in `books/`, is then merged in
 * again. Only [addPack] and [removeBook] write; everything else reads.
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

    private val dir: File get() = dirOf(context)

    /** Where downloaded packs are kept, one `<book>.db` each, to merge again after an app update. */
    val packDir: File get() = File(dir, BOOKS).apply { mkdirs() }

    private fun install(): SQLiteDatabase {
        val dir = dir.apply { mkdirs() }
        val target = File(dir, "corpus.db")
        val stamp = File(dir, STAMP)
        val key = installKey()
        val fresh = !target.exists() || !stamp.exists() || stamp.readText() != key
        if (fresh) {
            stamp.delete()
            val tmp = File(dir, "corpus.db.tmp")
            context.assets.open(ASSET).use { input ->
                tmp.outputStream().use { input.copyTo(it, bufferSize = 1 shl 16) }
            }
            if (!tmp.renameTo(target)) {
                target.delete()
                check(tmp.renameTo(target)) { "Could not install corpus" }
            }
        }
        val db = SQLiteDatabase.openDatabase(
            target.path,
            null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
        db.execSQL("CREATE TABLE IF NOT EXISTS pack (book_id TEXT PRIMARY KEY, version TEXT NOT NULL)")
        if (fresh) {
            // A pack that no longer fits (a newer schema in this version of the app) is dropped, to be downloaded again.
            // A book of the user's own cannot be had again, so its file is always kept.
            packDir.listFiles { f -> f.name.endsWith(".db") }.orEmpty().forEach { f ->
                if (runCatching { db.merge(f, f.name.removeSuffix(".db")) }.isFailure && !f.name.startsWith("$OWN-")) f.delete()
            }
            stamp.writeText(key)
        }
        return db
    }

    /**
     * Merges a downloaded pack for [bookId] into the corpus, replacing an older
     * version of that book. Only rows of that book are taken from the file.
     */
    suspend fun addPack(file: File, bookId: String) {
        val db = database()
        withContext(io) { db.merge(file, bookId) }
    }

    /**
     * Takes in a book of the user's own: written as a pack in the corpus's own form,
     * kept with the downloaded packs (so it is merged again after an app update), and
     * merged now. Returns its id. It sits in the [OWN] collection, which the assistant
     * and 今日一則 never read.
     */
    suspend fun addOwnBook(book: OwnBook): String {
        val db = database()
        return withContext(io) {
            val id = "$OWN-" + java.util.UUID.randomUUID().toString().take(8)
            val file = File(packDir, "$id.db")
            val tmp = File(packDir, "$id.db.tmp").apply { delete() }
            val schema = db.rawQuery(
                "SELECT sql FROM sqlite_master WHERE sql IS NOT NULL AND tbl_name IN ('meta','collection','book','article','paragraph','note')", null,
            ).map { it.str(0) }
            val version = db.rawQuery("SELECT value FROM meta WHERE key = 'schema_version'", null).map { it.str(0) }.firstOrNull().orEmpty()
            val sort = db.rawQuery("SELECT COALESCE(MAX(sort), 0) + 1 FROM book WHERE collection_id = ?", arrayOf(OWN)).map { it.getInt(0) }.first()
            val pack = SQLiteDatabase.openOrCreateDatabase(tmp, null)
            try {
                pack.transaction {
                    schema.forEach { execSQL(it) }
                    val digest = java.security.MessageDigest.getInstance("SHA-256")
                    book.chapters.forEach { c -> c.paragraphs.forEach { digest.update(it.toByteArray()) } }
                    val hash = digest.digest().joinToString("") { "%02x".format(it) }.take(16)
                    execSQL("INSERT INTO meta VALUES ('pack', ?), ('schema_version', ?), ('pack_version', ?)", arrayOf(id, version, hash))
                    execSQL("INSERT INTO collection VALUES (?, ?, '', ?)", arrayOf<Any>(OWN, OWN_TITLE, 1_000_000))
                    execSQL("INSERT INTO book VALUES (?, ?, ?, '', ?, ?)", arrayOf<Any>(id, OWN, book.title, sort, book.chapters.size))
                    book.chapters.forEachIndexed { n, c ->
                        val articleId = "$id-${n + 1}"
                        val text = c.paragraphs.joinToString("\n")
                        val h = java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
                        execSQL(
                            "INSERT INTO article VALUES (?, ?, ?, '', '', ?, '', '', 0, ?, ?, ?)",
                            arrayOf<Any>(articleId, id, n + 1, c.title, text.length, h, "$OWN/$id/${n + 1}"),
                        )
                        c.paragraphs.forEachIndexed { i, para ->
                            execSQL("INSERT INTO paragraph VALUES (?, ?, 'text', ?, NULL, NULL)", arrayOf<Any>(articleId, i, para))
                        }
                    }
                }
            } finally {
                pack.close()
            }
            File(tmp.path + "-journal").delete()
            check(tmp.renameTo(file)) { "Could not keep $id" }
            db.merge(file, id)
            id
        }
    }

    /** Takes a downloaded book out again. Bundled books stay. */
    suspend fun removeBook(bookId: String) {
        val db = database()
        withContext(io) {
            if (bookId in db.bundled()) return@withContext
            db.transaction {
                deleteBook(bookId)
                execSQL("DELETE FROM pack WHERE book_id = ?", arrayOf(bookId))
            }
            File(packDir, "$bookId.db").delete()
        }
    }

    /** The version of every downloaded book, by id. */
    suspend fun packVersions(): Map<String, String> = query { db ->
        db.rawQuery("SELECT book_id, version FROM pack", null).map { it.str(0) to it.str(1) }.toMap()
    }

    private fun SQLiteDatabase.bundled(): Set<String> =
        rawQuery("SELECT value FROM meta WHERE key = 'bundled'", null).map { it.str(0) }.firstOrNull()
            ?.removeSurrounding("[", "]")?.split(',')?.map { it.trim().removeSurrounding("\"") }?.toSet().orEmpty()

    /** Whether [schema] holds the table [name]: `subhead` came after packs already given out, which lack it. */
    private fun SQLiteDatabase.hasTable(name: String, schema: String = "main"): Boolean =
        rawQuery("SELECT 1 FROM $schema.sqlite_master WHERE type = 'table' AND name = ?", arrayOf(name)).use { it.moveToFirst() }

    /** The topics of [bookId]'s articles, by article, in paragraph order. */
    private fun SQLiteDatabase.subheadsOf(where: String, arg: String): Map<String, List<Subhead>> =
        if (!hasTable("subhead")) emptyMap()
        else rawQuery("SELECT article_id, para_idx, title FROM subhead WHERE $where ORDER BY article_id, para_idx", arrayOf(arg))
            .map { it.str(0) to Subhead(it.getInt(1), it.str(2)) }
            .groupBy({ it.first }, { it.second })

    private fun SQLiteDatabase.deleteBook(bookId: String) {
        val ids = arrayOf(bookId)
        if (hasTable("subhead")) execSQL("DELETE FROM subhead WHERE article_id IN (SELECT id FROM article WHERE book_id = ?)", ids)
        execSQL("DELETE FROM note WHERE article_id IN (SELECT id FROM article WHERE book_id = ?)", ids)
        execSQL("DELETE FROM paragraph WHERE article_id IN (SELECT id FROM article WHERE book_id = ?)", ids)
        execSQL("DELETE FROM article WHERE book_id = ?", ids)
        execSQL("DELETE FROM book WHERE id = ?", ids)
    }

    private fun SQLiteDatabase.merge(file: File, bookId: String) {
        execSQL("ATTACH DATABASE ? AS incoming", arrayOf(file.path))
        try {
            fun meta(schema: String, key: String) =
                rawQuery("SELECT value FROM $schema.meta WHERE key = ?", arrayOf(key)).map { it.str(0) }.firstOrNull()
            check(meta("incoming", "pack") == bookId) { "Pack is not $bookId" }
            check(meta("incoming", "schema_version") == meta("main", "schema_version")) { "Pack schema differs" }
            val version = meta("incoming", "pack_version").orEmpty()
            val ids = arrayOf(bookId)
            transaction {
                deleteBook(bookId)
                execSQL("INSERT OR IGNORE INTO collection SELECT * FROM incoming.collection")
                execSQL("INSERT INTO book SELECT * FROM incoming.book WHERE id = ?", ids)
                execSQL("INSERT INTO article SELECT * FROM incoming.article WHERE book_id = ?", ids)
                execSQL("INSERT INTO paragraph SELECT * FROM incoming.paragraph WHERE article_id IN (SELECT id FROM incoming.article WHERE book_id = ?)", ids)
                execSQL("INSERT INTO note SELECT * FROM incoming.note WHERE article_id IN (SELECT id FROM incoming.article WHERE book_id = ?)", ids)
                if (hasTable("subhead") && hasTable("subhead", "incoming")) {
                    execSQL("INSERT INTO subhead SELECT * FROM incoming.subhead WHERE article_id IN (SELECT id FROM incoming.article WHERE book_id = ?)", ids)
                }
                execSQL("INSERT OR REPLACE INTO pack (book_id, version) VALUES (?, ?)", arrayOf(bookId, version))
            }
        } finally {
            execSQL("DETACH DATABASE incoming")
        }
    }

    @Suppress("DEPRECATION")
    private fun installKey(): String {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        return "${info.lastUpdateTime}:${info.versionName}"
    }

    suspend fun shelf(): Shelf = query { db ->
        val books = db.rawQuery(
            "SELECT id, collection_id, title, subtitle, article_count, sort FROM book ORDER BY sort", null,
        ).map { BookInfo(it.str(0), it.str(1), it.str(2), it.str(3), it.getInt(4), it.getInt(5)) }
            .groupBy { it.collectionId }
        val collections = db.rawQuery("SELECT id, title, subtitle FROM collection ORDER BY sort", null)
            .map { CollectionInfo(it.str(0), it.str(1), it.str(2), books[it.str(0)].orEmpty()) }
        Shelf(collections)
    }

    suspend fun book(bookId: String): BookInfo? = query { db -> db.bookInfo(bookId) }

    suspend fun contents(bookId: String): List<ArticleEntry> = query { db ->
        val subheads = db.subheadsOf("article_id IN (SELECT id FROM article WHERE book_id = ?)", bookId)
        db.rawQuery(
            "SELECT id, book_id, sort, part, chapter, title, summary, has_trans, chars " +
                "FROM article WHERE book_id = ? ORDER BY sort",
            arrayOf(bookId),
        ).map {
            ArticleEntry(
                id = it.str(0), bookId = it.str(1), sort = it.getInt(2), part = it.str(3),
                chapter = it.str(4), title = it.str(5), summary = it.str(6),
                hasTrans = it.getInt(7) == 1, chars = it.getInt(8),
                subheads = subheads[it.str(0)].orEmpty(),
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

        val subheads = db.subheadsOf("article_id = ?", articleId)[articleId].orEmpty().associate { it.paragraph to it.title }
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
                subhead = subheads[idx],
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

    /**
     * The paragraph [paragraph] of [articleId], with where it is. Null when it is not on the phone
     * or is not plain text.
     */
    suspend fun passage(articleId: String, paragraph: Int): Passage? = query { db ->
        db.rawQuery(
            "SELECT a.id, p.idx, p.orig, a.title, b.title, a.source_ref, b.collection_id, p.source FROM paragraph p " +
                "JOIN article a ON a.id = p.article_id JOIN book b ON b.id = a.book_id " +
                "WHERE p.article_id = ? AND p.idx = ? AND p.kind = 'text'",
            arrayOf(articleId, paragraph.toString()),
        ).map { Passage(it.str(0), it.getInt(1), it.str(2), it.str(3), it.str(4), it.str(5), it.str(6), it.strOrNull(7)) }.firstOrNull()
    }

    /** The hand-chosen lines of 齋日提醒 (`daily/eve.txt`). */
    suspend fun eveList(): List<org.foyue.lotus.reminder.EveRef> = withContext(io) {
        runCatching { context.assets.open(EVE_LIST).bufferedReader().use { org.foyue.lotus.reminder.parseEveList(it.readText()) } }
            .getOrDefault(emptyList())
    }

    /** Whether [words] stand, exactly, in [paragraph] of [articleId] as the book on the phone has it. */
    suspend fun holds(articleId: String, paragraph: Int, words: String): Boolean =
        passageText(articleId, paragraph)?.first?.contains(words) == true

    /** The hand-chosen list of 今日一則. */
    suspend fun dailyList(): List<DailyRef> = withContext(io) {
        runCatching { context.assets.open(DAILY_LIST).bufferedReader().use { parseDailyList(it.readText()) } }.getOrDefault(emptyList())
    }

    /**
     * [day]'s passage, read from the book so its words are exact. Should a revised book no longer
     * hold a line of the list, the next line stands in for it.
     */
    suspend fun dailyPassage(day: LocalDate, list: List<DailyRef>): Passage? {
        if (list.isEmpty()) return null
        val from = dailyIndex(day, list.size)
        for (i in list.indices) {
            val ref = list[(from + i) % list.size]
            passage(ref.articleId, ref.paragraph)?.takeIf { it.text.startsWith(ref.opening) }?.let { return it }
        }
        return null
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

    /**
     * One paragraph as (original, vernacular), whatever kind it is (a 600問 answer as well as plain
     * text), for checking a quote against the text itself and showing the 原文 of a citation.
     */
    suspend fun passageText(articleId: String, paragraph: Int): Pair<String, String?>? = query { db ->
        db.rawQuery(
            "SELECT orig, trans FROM paragraph WHERE article_id = ? AND idx = ?",
            arrayOf(articleId, paragraph.toString()),
        ).map { it.str(0) to it.strOrNull(1) }.firstOrNull()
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
     * aborts a superseded search. [titleLimit] keeps title matches from taking the
     * whole [limit] when passages matter more.
     */
    suspend fun search(
        text: String,
        limit: Int = 60,
        cancel: CancellationSignal? = null,
        variants: List<String> = emptyList(),
        titleLimit: Int = limit,
        /** False for the assistant: the user's own books are theirs to read, not 蓮寶's. */
        withOwn: Boolean = true,
    ): List<SearchHit> {
        val terms = (listOf(text.trim()) + variants.map { it.trim() }).filter { it.isNotEmpty() }.distinct()
        if (terms.isEmpty()) return emptyList()
        val patterns = terms.map { "%" + it.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%" }
        fun anyOf(column: String) = patterns.joinToString(" OR ", "(", ")") { "$column LIKE ? ESCAPE '\\'" }
        val own = if (withOwn) "" else " AND b.collection_id != '$OWN'"
        return query { db ->
            val titles = db.rawQuery(
                "SELECT a.id, a.title, b.title, a.summary FROM article a JOIN book b ON b.id = a.book_id " +
                    "WHERE ${anyOf("a.title")}$own ORDER BY b.sort, a.sort LIMIT ?",
                (patterns + minOf(limit, titleLimit).toString()).toTypedArray(),
                cancel,
            ).map { SearchHit(it.str(0), it.str(1), it.str(2), null, it.str(3)) }

            val passages = db.rawQuery(
                "SELECT p.article_id, a.title, b.title, p.idx, p.orig, p.trans FROM paragraph p " +
                    "JOIN article a ON a.id = p.article_id JOIN book b ON b.id = a.book_id " +
                    "WHERE (${anyOf("p.orig")} OR ${anyOf("p.trans")})$own LIMIT ?",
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
        /** The collection of the user's own books. */
        const val OWN = "mine"
        const val OWN_TITLE = "我的書"

        const val ASSET = "corpus/corpus.db"
        const val DAILY_LIST = "daily/passages.txt"
        const val EVE_LIST = "daily/eve.txt"

        /** Beside the corpus: the packs, and the stamp without which it is built again and they are all merged in. */
        const val BOOKS = "books"
        const val STAMP = "corpus.stamp"

        fun dirOf(context: Context): File = File(context.noBackupFilesDir, "corpus")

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
