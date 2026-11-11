package org.foyue.lotus.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.corpus.OwnBook
import org.foyue.lotus.corpus.OwnChapter
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Export, restore and undo, on a database of its own (not the app's). */
@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val home = File(context.cacheDir, "backup-test")
    private val corpus = File(home, "corpus")
    private val books = File(corpus, "books")
    private val stamp = File(corpus, "corpus.stamp")
    private val places = Backups.Places(context, dbName = NAME, home = home, settings = File(home, "settings.preferences_pb"), corpus = corpus, attachments = File(home, "attachments"), photos = File(home, "photos"))
    private var clock = 1_800_000_000_000L
    private lateinit var db: LotusDatabase
    private lateinit var backups: Backups

    @Before
    fun open() {
        close()
        home.deleteRecursively()
        context.deleteDatabase(NAME)
        home.mkdirs()
        db = LotusDatabase.open(context, NAME)
        backups = Backups(context, { db }, { clock }, places = places)
    }

    @After
    fun close() {
        if (::db.isInitialized) db.close()
    }

    private fun reopen() {
        db.close()
        Backups.applyStaged(context, places)
        db = LotusDatabase.open(context, NAME)
    }

    private suspend fun memories() = db.memories().allNow().map { it.text }

    private suspend fun remember(text: String) = db.memories().save(Memory(text, text, Memory.SOURCE_USER, clock, clock))

    @Test
    fun aBackupRestoresWhatWasThereAndTheRestoreCanBeUndone() = runBlocking {
        remember("早晚各念佛一千聲")
        places.settings.writeText("before")
        val file = ByteArrayOutputStream()
        val exported = backups.export(file)
        assertEquals(1, exported.memories)
        // Whatever version the database is at now, not a number that goes stale with each migration.
        assertEquals(db.openHelper.readableDatabase.version, exported.schema)

        // Life goes on after the backup.
        db.memories().delete("早晚各念佛一千聲")
        remember("週六陪媽媽看醫生")
        places.settings.writeText("after")
        clock += 60_000

        val staged = backups.stage(ByteArrayInputStream(file.toByteArray()))
        assertEquals(exported, staged)
        // Nothing changes until the user confirms and the app restarts.
        assertEquals(listOf("週六陪媽媽看醫生"), memories())
        backups.commitStaged()
        reopen()
        assertEquals(listOf("早晚各念佛一千聲"), memories())
        assertEquals("before", places.settings.readText())

        // What was there before the restore was kept, and comes back.
        val before = backups.snapshots().first()
        assertEquals(1, before.manifest.memories)
        clock += 60_000
        before.file.inputStream().use { backups.stage(it) }
        backups.commitStaged()
        reopen()
        assertEquals(listOf("週六陪媽媽看醫生"), memories())
        assertEquals("after", places.settings.readText())
    }

    /** A file in the form of a book of the user's own. */
    private fun ownBook(id: String, words: String): File {
        books.mkdirs()
        val file = File(books, "$id.db")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT)")
            db.execSQL("CREATE TABLE paragraph (text TEXT)")
            db.execSQL("INSERT INTO meta VALUES ('pack', ?)", arrayOf(id))
            db.execSQL("INSERT INTO paragraph VALUES (?)", arrayOf(words))
        }
        return file
    }

    private fun wordsOf(file: File): String =
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("SELECT text FROM paragraph", null).use { it.moveToFirst(); it.getString(0) }
        }

    @Test
    fun ownBooksComeBackFromAnExportAndNothingIsTakenAway() = runBlocking {
        val words = "自己的書，一字不差。"
        ownBook("mine-aaaa1111", words)
        val file = ByteArrayOutputStream()
        assertEquals(1, backups.export(file).books)
        // A book that is only a download is not the backup's to carry.
        File(books, "wenchao.db").writeText("a pack")

        // A new phone: the book is gone, another of its own is there, and the corpus has been built.
        File(books, "mine-aaaa1111.db").delete()
        ownBook("mine-bbbb2222", "這本留著")
        stamp.writeText("built")
        assertEquals(1, backups.stage(ByteArrayInputStream(file.toByteArray())).books)
        assertTrue(File(books, "mine-aaaa1111.db").exists().not())
        backups.commitStaged()
        reopen()

        assertEquals(words, wordsOf(File(books, "mine-aaaa1111.db")))
        assertEquals("這本留著", wordsOf(File(books, "mine-bbbb2222.db")))
        // Without its stamp the corpus is built again at the next open, merging every pack in.
        assertTrue(!stamp.exists())
    }

    /** The whole way, on the real corpus: added, exported, gone from the phone, restored, and read again. */
    @Test
    fun anOwnBookIsReadWordForWordAfterARestoreOnAPhoneWithoutIt() = runBlocking {
        val real = Backups.Places(context, dbName = NAME, home = home, settings = File(home, "settings.preferences_pb"))
        val store = CorpusStore(context)
        val id = store.addOwnBook(OwnBook("自己的書", listOf(OwnChapter("第一章", listOf("第一段，一字不差。", "第二段。")))))
        try {
            val file = ByteArrayOutputStream()
            val exporting = Backups(context, { db }, { clock }, places = real)
            assertTrue(exporting.export(file).books >= 1)
            store.removeBook(id)
            assertTrue(CorpusStore(context).article("$id-1") == null)

            exporting.stage(ByteArrayInputStream(file.toByteArray()))
            exporting.commitStaged()
            db.close()
            Backups.applyStaged(context, real)
            db = LotusDatabase.open(context, NAME)

            val article = CorpusStore(context).article("$id-1")
            assertEquals(listOf("第一段，一字不差。", "第二段。"), article?.paragraphs?.map { it.orig })
        } finally {
            CorpusStore(context).removeBook(id)
        }
    }

    @Test
    fun aRestoreWithNoBooksLeavesTheCorpusAlone() = runBlocking {
        val file = ByteArrayOutputStream()
        assertEquals(0, backups.export(file).books)
        corpus.mkdirs()
        stamp.writeText("built")
        backups.stage(ByteArrayInputStream(file.toByteArray()))
        backups.commitStaged()
        reopen()
        assertEquals("built", stamp.readText())
    }

    @Test
    fun aSnapshotLeavesTheBooksWhereTheyAre() = runBlocking {
        ownBook("mine-aaaa1111", "不用再存一份")
        assertEquals(0, backups.snapshot().manifest.books)
    }

    @Test
    fun aBookThatIsNotWhatItIsNamedIsRefused() = runBlocking {
        val good = ByteArrayOutputStream().also { backups.export(it) }.toByteArray()
        val bad = ownBook("mine-cccc3333", "另一本").readBytes()
        val entries = entriesOf(good) + ("books/mine-dddd4444.db" to bad)
        assertRefused(BackupException.Reason.Damaged, zip(*entries.toTypedArray()))
        // Names of any other form are not written anywhere.
        val escaping = entriesOf(good) + ("books/../../evil.db" to bad)
        // Newer Androids refuse such a zip outright; on older ones it is staged with the entry left out.
        runCatching { backups.stage(ByteArrayInputStream(zip(*escaping.toTypedArray()))) }
        assertTrue(!File(home, "evil.db").exists() && !File(home, "restore/evil.db").exists())
        backups.discardStaged()
    }

    /** A file attached to message [id], as the attachment store keeps it. */
    private fun attached(id: String, name: String, words: String): File =
        File(File(places.attachments, id).apply { mkdirs() }, name).apply { writeText(words) }

    @Test
    fun attachedFilesComeBackFromAnExportAndNothingIsTakenAway() = runBlocking {
        attached("11111111-aaaa", "00-早課.txt", "大悲咒")
        attached("11111111-aaaa", "01-配料表.jpg", "picture")
        // Not yet sent, so no message's: it does not travel.
        attached("staged", "abcd1234-草稿.txt", "還沒送出")
        val file = ByteArrayOutputStream()
        assertEquals(listOf("11111111-aaaa"), backups.export(file).attachments)
        assertTrue(entriesOf(file.toByteArray()).map { it.first }.containsAll(listOf("attachments/11111111-aaaa/00-早課.txt", "attachments/11111111-aaaa/01-配料表.jpg")))
        assertTrue(entriesOf(file.toByteArray()).none { it.first.startsWith("attachments/staged/") })

        // On a phone without them, with one of its own.
        File(places.attachments, "11111111-aaaa").deleteRecursively()
        attached("22222222-bbbb", "00-這支手機的.txt", "留著")
        backups.stage(ByteArrayInputStream(file.toByteArray()))
        backups.commitStaged()
        reopen()
        assertEquals("大悲咒", File(places.attachments, "11111111-aaaa/00-早課.txt").readText())
        assertEquals("picture", File(places.attachments, "11111111-aaaa/01-配料表.jpg").readText())
        assertEquals("留著", File(places.attachments, "22222222-bbbb/00-這支手機的.txt").readText())
    }

    @Test
    fun aPagesPhotosComeBackFromAnExportAsTheyWereAndASnapshotOnlyNamesThem() = runBlocking {
        val page = File(places.photos, "33333333-cccc").apply { mkdirs() }
        File(page, "1762800000000-0a1b2c3d.heic").writeText("the photo as picked")
        // Picked and not yet saved, so no page's: it does not travel.
        File(places.photos, "staged").apply { mkdirs() }.resolve("1762800000001-0a1b2c3e.jpg").writeText("waiting")
        // Not a photo's name: never taken, never written back.
        File(page, "evil.sh").writeText("no")
        assertEquals(listOf("33333333-cccc"), backups.snapshot().manifest.photos)
        assertTrue(backups.photosKept().contains("33333333-cccc"))
        val file = ByteArrayOutputStream()
        assertEquals(listOf("33333333-cccc"), backups.export(file).photos)
        val names = entriesOf(file.toByteArray()).map { it.first }
        assertTrue(names.contains("photos/33333333-cccc/1762800000000-0a1b2c3d.heic"))
        assertTrue(names.none { it.startsWith("photos/staged/") || it.endsWith("evil.sh") })

        page.deleteRecursively()
        backups.stage(ByteArrayInputStream(file.toByteArray()))
        backups.commitStaged()
        reopen()
        assertEquals("the photo as picked", File(places.photos, "33333333-cccc/1762800000000-0a1b2c3d.heic").readText())
    }

    @Test
    fun aRestoreNeverWritesOverAnAttachedFileThatIsHere() = runBlocking {
        attached("11111111-aaaa", "00-note.txt", "備份時的")
        val file = ByteArrayOutputStream().also { backups.export(it) }
        attached("11111111-aaaa", "00-note.txt", "手機上的")
        backups.stage(ByteArrayInputStream(file.toByteArray()))
        backups.commitStaged()
        reopen()
        assertEquals("手機上的", File(places.attachments, "11111111-aaaa/00-note.txt").readText())
    }

    @Test
    fun aSnapshotNamesTheAttachedFilesItWouldNeedAndCarriesNone() = runBlocking {
        attached("11111111-aaaa", "00-note.txt", "在手機上")
        val snapshot = backups.snapshot()
        assertEquals(listOf("11111111-aaaa"), snapshot.manifest.attachments)
        assertTrue(entriesOf(snapshot.file.readBytes()).none { it.first.startsWith("attachments/") })
        // For as long as it is kept, those files are not to be cleared away.
        assertEquals(setOf("11111111-aaaa"), backups.attachmentsKept())
    }

    @Test
    fun anAttachedFileOfAnyOtherFormIsNotWrittenAnywhere() = runBlocking {
        val good = ByteArrayOutputStream().also { backups.export(it) }.toByteArray()
        val odd = entriesOf(good) + listOf(
            "attachments/11111111-aaaa/run.sh" to "x".toByteArray(),
            "attachments/11111111-aaaa/deeper/00-a.txt" to "x".toByteArray(),
            "attachments/staged/abcd-a.txt" to "x".toByteArray(),
            "attachments/11111111-aaaa/00-ok.txt" to "好".toByteArray(),
        )
        backups.stage(ByteArrayInputStream(zip(*odd.toTypedArray())))
        backups.commitStaged()
        reopen()
        assertEquals(listOf("00-ok.txt"), File(places.attachments, "11111111-aaaa").list()!!.toList())
        assertTrue(!File(places.attachments, "staged").exists())
    }

    private fun entriesOf(bytes: ByteArray): List<Pair<String, ByteArray>> =
        ZipInputStream(ByteArrayInputStream(bytes)).use { z ->
            generateSequence { z.nextEntry }.map { it.name to z.readBytes() }.toList()
        }

    @Test
    fun aDailySnapshotIsTakenOnce() = runBlocking {
        backups.snapshotIfDue()
        backups.snapshotIfDue()
        assertEquals(1, backups.snapshots().size)
        clock += 21 * 60 * 60 * 1000L
        backups.snapshotIfDue()
        assertEquals(2, backups.snapshots().size)
    }

    @Test
    fun otherFilesAreRefusedAndChangeNothing() = runBlocking {
        remember("不變")
        assertRefused(BackupException.Reason.NotABackup, "not a zip at all".toByteArray())
        assertRefused(BackupException.Reason.NotABackup, zip("notes.txt" to "hello".toByteArray()))
        val newer = """{"format":1,"schema":99,"createdAt":0,"records":0,"recitations":0,"memories":0,"chats":0}"""
        assertRefused(BackupException.Reason.Newer, zip("manifest.json" to newer.toByteArray(), "lotus.db" to ByteArray(10)))
        val broken = """{"format":1,"schema":7,"createdAt":0,"records":0,"recitations":0,"memories":0,"chats":0}"""
        assertRefused(BackupException.Reason.Damaged, zip("manifest.json" to broken.toByteArray(), "lotus.db" to "garbage".toByteArray()))
        assertTrue(!File(home, "restore/incoming").exists())
        reopen()
        assertEquals(listOf("不變"), memories())
    }

    private suspend fun assertRefused(reason: BackupException.Reason, bytes: ByteArray) {
        try {
            backups.stage(ByteArrayInputStream(bytes))
            fail("expected $reason")
        } catch (e: BackupException) {
            assertEquals(reason, e.reason)
        }
    }

    private fun zip(vararg entries: Pair<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            entries.forEach { (name, bytes) ->
                z.putNextEntry(ZipEntry(name))
                z.write(bytes)
                z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private companion object {
        const val NAME = "backup-test.db"
    }
}
