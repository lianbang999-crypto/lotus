package org.foyue.lotus.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.foyue.lotus.corpus.CorpusStore
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a backup says about itself; the first entry of the file. */
@Serializable
data class BackupManifest(
    val format: Int,
    /** The database version it was taken at; a newer one than this app's cannot be restored. */
    val schema: Int,
    val createdAt: Long,
    val records: Int,
    val recitations: Int,
    val memories: Int,
    val chats: Int,
    /** Books of the user's own in the file; older backups have none. */
    val books: Int = 0,
    /**
     * The messages whose attached files were on the phone when this was taken. An export carries those files;
     * a snapshot only names them, and for as long as it is kept they are not cleared away, so that restoring
     * it finds them. Older backups name none.
     */
    val attachments: List<String> = emptyList(),
    /** The pages whose photos were on the phone, kept as [attachments] are. Older backups name none. */
    val photos: List<String> = emptyList(),
)

/** A backup kept on this phone, taken by itself. */
data class Snapshot(val file: File, val manifest: BackupManifest)

class BackupException(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause) {
    enum class Reason { NotABackup, Newer, Damaged }
}

/**
 * The user's data as one file, to keep elsewhere or take to a new phone: the
 * journal database, the settings, the books of the user's own and the files attached
 * in conversations, which cannot be had again from anywhere else. Never the keys (they stay on this phone) nor the
 * scripture (it comes with the app and the packs).
 *
 * A backup is a zip of `manifest.json`, `lotus.db` (with its `-wal` when there
 * is one), `settings.preferences_pb`, `books/mine-*.db`, `attachments/<message>/<file>` and `photos/<record>/<file>`. The phone also keeps
 * snapshots of its own, one a day, and one more right before anything is restored,
 * so a restore can always be undone. A snapshot leaves the books and the attached
 * files out: it stays on this phone, where they are already; restoring never takes
 * one away, and the files a kept snapshot names are not cleared away ([attachmentsKept]).
 *
 * Restoring never swaps the database under a running app: [stage] checks the
 * file and puts it aside, the app restarts, and [applyStaged] moves it into
 * place before the database is first opened, whole or not at all ([StagedRestore]).
 */
class Backups(
    private val context: Context,
    private val database: () -> LotusDatabase,
    private val now: () -> Long,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Where the files are; tests point these elsewhere. */
    private val places: Places = Places(context),
) {
    /** The database's name, where snapshots and restores are kept, the settings file, and the corpus's folder. */
    class Places(
        context: Context,
        val dbName: String = DB,
        val home: File = context.noBackupFilesDir,
        val settings: File = settingsFile(context),
        val corpus: File = CorpusStore.dirOf(context),
        /** The files attached in conversations, a folder to a message (the attachment store's own). */
        val attachments: File = File(context.filesDir, ATTACHMENTS),
        /** The photos of diaries and notes, a folder to a record ([DiaryPhotos]). */
        val photos: File = File(context.filesDir, PHOTOS),
    )

    private val lock = Mutex()
    private val snapshotDir get() = File(places.home, SNAPSHOTS).apply { mkdirs() }
    private val incoming get() = File(places.home, "$RESTORE/incoming")

    /** Writes a backup of everything now to [out]. */
    suspend fun export(out: OutputStream): BackupManifest = lock.withLock {
        withContext(io) {
            val temp = File(context.cacheDir, "export.zip")
            try {
                val manifest = write(temp, ownBooks = true)
                temp.inputStream().use { it.copyTo(out) }
                out.flush()
                manifest
            } finally {
                temp.delete()
            }
        }
    }

    /** The snapshots on this phone, newest first. */
    suspend fun snapshots(): List<Snapshot> = withContext(io) {
        snapshotDir.listFiles { f -> f.name.endsWith(".zip") }.orEmpty()
            .mapNotNull { f -> runCatching { Snapshot(f, manifestOf(f)) }.getOrNull() }
            .sortedByDescending { it.manifest.createdAt }
    }

    /**
     * The messages whose attached files a snapshot still on this phone names: restoring it brings those
     * messages back, so their files stay until that snapshot is let go.
     */
    suspend fun attachmentsKept(): Set<String> = snapshots().flatMapTo(HashSet()) { it.manifest.attachments }

    /** The pages whose photos a snapshot still on this phone names, kept for the same reason. */
    suspend fun photosKept(): Set<String> = snapshots().flatMapTo(HashSet()) { it.manifest.photos }

    /** Takes today's snapshot unless there is a recent one, then lets old ones go. */
    suspend fun snapshotIfDue() {
        val newest = snapshots().firstOrNull()?.manifest?.createdAt
        if (newest == null || now() - newest >= SNAPSHOT_EVERY) snapshot()
    }

    /** Takes a snapshot now. */
    suspend fun snapshot(): Snapshot = lock.withLock {
        withContext(io) {
            val at = now()
            val file = File(snapshotDir, "lotus-$at.zip")
            val part = File(snapshotDir, "lotus-$at.zip.part")
            val manifest = write(part)
            if (!part.renameTo(file)) throw IOException("Could not keep snapshot")
            prune()
            Snapshot(file, manifest)
        }
    }

    private fun prune() {
        val all = snapshotDir.listFiles { f -> f.name.endsWith(".zip") }.orEmpty()
            .mapNotNull { f -> runCatching { manifestOf(f).createdAt to f }.getOrNull() }
        val keep = keepSnapshots(all.map { it.first }, now())
        all.filter { it.first !in keep }.forEach { it.second.delete() }
    }

    /**
     * Checks a backup and puts it aside to be restored at the next start. The
     * current data is not touched; [commitStaged] makes the restore happen.
     */
    suspend fun stage(input: InputStream): BackupManifest = lock.withLock {
        withContext(io) {
            val dir = incoming.apply { deleteRecursively(); mkdirs() }
            try {
                unzip(input, dir)
                check(dir, currentSchema())
            } catch (e: BackupException) {
                dir.deleteRecursively()
                throw e
            } catch (e: Exception) {
                dir.deleteRecursively()
                throw BackupException(BackupException.Reason.NotABackup, e)
            }
        }
    }

    /** Forgets a staged backup the user decided not to restore. */
    suspend fun discardStaged() = withContext(io) { incoming.deleteRecursively(); Unit }

    /**
     * Keeps what is here now as a snapshot, then marks the staged backup to
     * replace it at the next start. The caller restarts the app.
     */
    suspend fun commitStaged() {
        snapshot()
        withContext(io) {
            val ready = File(places.home, "$RESTORE/ready")
            ready.deleteRecursively()
            if (!incoming.renameTo(ready)) throw IOException("Could not stage the restore")
        }
    }

    private fun currentSchema(): Int = database().openHelper.readableDatabase.version

    /**
     * Copies the database while no one can write to it. The log is folded in
     * first so the copy is usually the one file; whatever lands in between is
     * copied with it.
     */
    private fun write(target: File, ownBooks: Boolean = false): BackupManifest {
        val db = database().openHelper.writableDatabase
        db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val main = context.getDatabasePath(places.dbName)
        val wal = File(main.path + "-wal")
        val settings = places.settings
        val books = if (ownBooks) ownBookFiles(places) else emptyList()
        val attached = attachedFiles(places.attachments)
        val pictured = photoFiles(places.photos)
        // Under the lock only a plain copy of the two files, a moment's work, so a count or a line written as the app
        // opens waits no longer than that; they are packed into the zip once the database is free again.
        val held = File(target.parentFile, target.name + ".db")
        val heldWal = File(target.parentFile, target.name + ".db-wal")
        ZipOutputStream(target.outputStream().buffered()).use { zip ->
            db.beginTransaction()
            val manifest = try {
                main.copyTo(held, overwrite = true)
                if (wal.length() > 0) wal.copyTo(heldWal, overwrite = true) else heldWal.delete()
                BackupManifest(
                    format = FORMAT,
                    schema = db.version,
                    createdAt = now(),
                    records = db.count("record"),
                    recitations = db.count("recitation_session"),
                    memories = db.count("memory"),
                    chats = db.count("chat_thread"),
                    books = books.size,
                    attachments = attached.map { it.first }.distinct(),
                    photos = pictured.map { it.first }.distinct(),
                )
            } finally {
                db.endTransaction()
            }
            try {
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
                zip.closeEntry()
                zip.add(DB, held)
                if (heldWal.exists()) zip.add(DB_WAL, heldWal)
            } finally {
                held.delete()
                heldWal.delete()
            }
            if (settings.exists()) zip.add(SETTINGS, settings)
            // The books are files of their own: no write to the journal need wait on them.
            books.forEach { zip.add("$BOOKS/${it.name}", it) }
            // So are the attached files; a snapshot only names them, as they are on this phone already.
            if (ownBooks) attached.forEach { (message, file) -> if (file.exists()) zip.add("$ATTACHMENTS/$message/${file.name}", file) }
            // And the pages' photos, as they were picked.
            if (ownBooks) pictured.forEach { (record, file) -> if (file.exists()) zip.add("$PHOTOS/$record/${file.name}", file) }
            return manifest
        }
    }

    companion object {
        const val FORMAT = 1
        private const val DB = "lotus.db"
        private const val DB_WAL = "lotus.db-wal"
        private const val MANIFEST = "manifest.json"
        private const val SETTINGS = "settings.preferences_pb"
        private const val SNAPSHOTS = "snapshots"
        private const val RESTORE = "restore"
        private const val BOOKS = CorpusStore.BOOKS
        private const val ATTACHMENTS = "attachments"
        private const val PHOTOS = DiaryPhotos.FOLDER

        /** A page's photo, by exact form of name: a record's folder and a photo in it, nothing deeper. */
        private val PHOTO_FILE = Regex("$PHOTOS/([0-9A-Za-z-]{1,64})/(${DiaryPhotos.NAME.pattern})")

        /** An attached file, by exact form of name: a message's folder and a picture or words in it, nothing deeper. */
        private val ATTACHED_FILE = Regex("$ATTACHMENTS/([0-9A-Za-z-]{1,64})/([^/\\\\]{1,120}\\.(?:jpg|txt))")

        /** The staging folder of files not yet sent is no message's. */
        private const val STAGED = "staged"
        private val ENTRIES = setOf(MANIFEST, DB, DB_WAL, SETTINGS)

        /** A book of the user's own, by exact form of name, so nothing can be written elsewhere. */
        private val OWN_BOOK_FILE = Regex("${CorpusStore.OWN}-[0-9A-Za-z-]{1,40}\\.db")

        /** A backup much larger than any journal is not one of ours. */
        private const val MAX_ENTRY = 512L shl 20

        private const val DAY = 24 * 60 * 60 * 1000L
        private const val SNAPSHOT_EVERY = 20 * 60 * 60 * 1000L

        private val json = Json { ignoreUnknownKeys = true }

        /**
         * Which snapshots to keep, by when they were taken: the three newest, and
         * the newest that is at least a week old and at least a month old, so a
         * mistake noticed late can still be undone.
         */
        fun keepSnapshots(times: List<Long>, now: Long): Set<Long> {
            val newest = times.sortedDescending()
            return buildSet {
                addAll(newest.take(3))
                newest.firstOrNull { now - it >= 7 * DAY }?.let(::add)
                newest.firstOrNull { now - it >= 30 * DAY }?.let(::add)
            }
        }

        /**
         * Moves a committed restore into place ([StagedRestore]). Call before the
         * database is first opened; does nothing when there is none. False when it
         * could not be done, the data then being as it was; it never throws, so a
         * restore that fails cannot keep the app from opening.
         */
        fun applyStaged(context: Context, places: Places = Places(context)): Boolean {
            val ready = File(places.home, "$RESTORE/ready")
            val staged = File(ready, DB).exists()
            return StagedRestore(
                ready = ready,
                previous = File(places.home, "$RESTORE/previous"),
                database = context.getDatabasePath(places.dbName),
                settings = places.settings,
                stagedDatabase = DB,
                stagedLog = DB_WAL,
                stagedSettings = SETTINGS,
                bringBooks = {
                    bringBooks(File(ready, BOOKS), places.corpus)
                    bringAttachments(File(ready, ATTACHMENTS), places.attachments)
                    bringAttachments(File(ready, PHOTOS), places.photos, ::photoFiles)
                },
            ).run().also { done ->
                // Put in place: the rows are a backup's now, not what sync last told the vault.
                if (done && staged && !File(ready, DB).exists()) SyncDevice.restored(context)
            }
        }

        /**
         * Puts the books of a restored backup beside the packs and has the corpus built again,
         * which merges them in. Books already here stay: a restore never takes one away.
         */
        private fun bringBooks(from: File, corpus: File) {
            val books = from.listFiles().orEmpty().filter { OWN_BOOK_FILE.matches(it.name) }
            if (books.isEmpty()) return
            val target = File(corpus, BOOKS).apply { mkdirs() }
            books.forEach { book ->
                val part = File(target, book.name + ".part")
                book.copyTo(part, overwrite = true)
                if (!part.renameTo(File(target, book.name))) throw IOException("Could not bring back ${book.name}")
            }
            File(corpus, CorpusStore.STAMP).delete()
        }

        /**
         * Puts the attached files of a restored backup back under their messages. Files already here stay as
         * they are: a restore never takes one away, and never writes over one.
         */
        private fun bringAttachments(from: File, to: File, files: (File) -> List<Pair<String, File>> = ::attachedFiles) {
            files(from).forEach { (message, file) ->
                val target = File(File(to, message).apply { mkdirs() }, file.name)
                if (target.exists()) return@forEach
                val part = File(target.path + ".part")
                file.copyTo(part, overwrite = true)
                if (!part.renameTo(target)) throw IOException("Could not bring back ${file.name}")
            }
        }

        /** Every attached file under [root], with the message it belongs to. */
        private fun attachedFiles(root: File): List<Pair<String, File>> =
            root.listFiles().orEmpty().filter { it.isDirectory && it.name != STAGED }.sortedBy { it.name }.flatMap { dir ->
                dir.listFiles().orEmpty().filter { ATTACHED_FILE.matches("$ATTACHMENTS/${dir.name}/${it.name}") }.sortedBy { it.name }.map { dir.name to it }
            }

        /** Every page's photo under [root], with the record it belongs to; none still staged. */
        private fun photoFiles(root: File): List<Pair<String, File>> =
            root.listFiles().orEmpty().filter { it.isDirectory && it.name != DiaryPhotos.STAGED }.sortedBy { it.name }.flatMap { dir ->
                dir.listFiles().orEmpty().filter { PHOTO_FILE.matches("$PHOTOS/${dir.name}/${it.name}") }.sortedBy { it.name }.map { dir.name to it }
            }

        private fun ownBookFiles(places: Places): List<File> =
            File(places.corpus, BOOKS).listFiles().orEmpty().filter { OWN_BOOK_FILE.matches(it.name) }.sortedBy { it.name }

        private fun settingsFile(context: Context) = File(context.filesDir, "datastore/settings.preferences_pb")

        private fun manifestOf(file: File): BackupManifest =
            ZipInputStream(file.inputStream().buffered()).use { zip ->
                generateSequence { zip.nextEntry }.firstOrNull { it.name == MANIFEST }
                    ?: throw BackupException(BackupException.Reason.NotABackup)
                json.decodeFromString(BackupManifest.serializer(), zip.readBytes().decodeToString())
            }

        /** Only the entries a backup has, by exact name, so nothing can be written elsewhere. */
        private fun unzip(input: InputStream, dir: File) {
            ZipInputStream(input.buffered()).use { zip ->
                generateSequence { zip.nextEntry }.forEach { e ->
                    val book = e.name.startsWith("$BOOKS/") && OWN_BOOK_FILE.matches(e.name.removePrefix("$BOOKS/"))
                    val attached = ATTACHED_FILE.matches(e.name) && !e.name.startsWith("$ATTACHMENTS/$STAGED/")
                    val photo = PHOTO_FILE.matches(e.name) && !e.name.startsWith("$PHOTOS/${DiaryPhotos.STAGED}/")
                    if (e.isDirectory || (e.name !in ENTRIES && !book && !attached && !photo)) return@forEach
                    val file = File(dir, e.name).also { it.parentFile?.mkdirs() }
                    file.outputStream().use { out ->
                        val buffer = ByteArray(1 shl 16)
                        var total = 0L
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > MAX_ENTRY) throw BackupException(BackupException.Reason.NotABackup)
                            out.write(buffer, 0, n)
                        }
                    }
                }
            }
        }

        private fun check(dir: File, schema: Int): BackupManifest {
            val manifestFile = File(dir, MANIFEST)
            val dbFile = File(dir, DB)
            if (!manifestFile.exists() || !dbFile.exists()) throw BackupException(BackupException.Reason.NotABackup)
            val manifest = json.decodeFromString(BackupManifest.serializer(), manifestFile.readText())
            if (manifest.format != FORMAT) throw BackupException(BackupException.Reason.NotABackup)
            if (manifest.schema > schema) throw BackupException(BackupException.Reason.Newer)
            // Opening folds in the log and proves the file is a sound database of ours.
            val ok = runCatching {
                SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                    val sound = db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
                    val ours = db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'record'", null).use { it.moveToFirst() }
                    sound && ours && db.version == manifest.schema
                }
            }.getOrDefault(false)
            if (!ok) throw BackupException(BackupException.Reason.Damaged)
            if (!File(dir, BOOKS).listFiles().orEmpty().all(::soundBook)) throw BackupException(BackupException.Reason.Damaged)
            // A log the check left behind still belongs to the copy; it travels with it.
            return manifest
        }

        /** A book's file is a sound database and says it is the book it is named for. */
        private fun soundBook(file: File): Boolean = runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                val sound = db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst() && it.getString(0) == "ok" }
                val named = db.rawQuery("SELECT value FROM meta WHERE key = 'pack'", null).use { it.moveToFirst() && it.getString(0) == file.name.removeSuffix(".db") }
                sound && named
            }
        }.getOrDefault(false)

        private fun ZipOutputStream.add(name: String, file: File) {
            putNextEntry(ZipEntry(name))
            file.inputStream().use { it.copyTo(this) }
            closeEntry()
        }

        private fun SupportSQLiteDatabase.count(table: String): Int =
            query("SELECT COUNT(*) FROM $table").use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }
}
