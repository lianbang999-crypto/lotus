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
)

/** A backup kept on this phone, taken by itself. */
data class Snapshot(val file: File, val manifest: BackupManifest)

class BackupException(val reason: Reason, cause: Throwable? = null) : IOException(reason.name, cause) {
    enum class Reason { NotABackup, Newer, Damaged }
}

/**
 * The user's data as one file, to keep elsewhere or take to a new phone: the
 * journal database and the settings. Never the keys (they stay on this phone)
 * nor the scripture (it comes with the app and the packs).
 *
 * A backup is a zip of `manifest.json`, `lotus.db` (with its `-wal` when there
 * is one) and `settings.preferences_pb`. The phone also keeps snapshots of its
 * own, one a day, and one more right before anything is restored, so a restore
 * can always be undone.
 *
 * Restoring never swaps the database under a running app: [stage] checks the
 * file and puts it aside, the app restarts, and [applyStaged] moves it into
 * place before the database is first opened.
 */
class Backups(
    private val context: Context,
    private val database: () -> LotusDatabase,
    private val now: () -> Long,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Where the files are; tests point these elsewhere. */
    private val places: Places = Places(context),
) {
    /** The database's name, where snapshots and restores are kept, and the settings file. */
    class Places(context: Context, val dbName: String = DB, val home: File = context.noBackupFilesDir, val settings: File = settingsFile(context))

    private val lock = Mutex()
    private val snapshotDir get() = File(places.home, SNAPSHOTS).apply { mkdirs() }
    private val incoming get() = File(places.home, "$RESTORE/incoming")

    /** Writes a backup of everything now to [out]. */
    suspend fun export(out: OutputStream): BackupManifest = lock.withLock {
        withContext(io) {
            val temp = File(context.cacheDir, "export.zip")
            try {
                val manifest = write(temp)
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
    private fun write(target: File): BackupManifest {
        val db = database().openHelper.writableDatabase
        db.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        val main = context.getDatabasePath(places.dbName)
        val wal = File(main.path + "-wal")
        val settings = places.settings
        db.beginTransaction()
        try {
            val manifest = BackupManifest(
                format = FORMAT,
                schema = db.version,
                createdAt = now(),
                records = db.count("record"),
                recitations = db.count("recitation_session"),
                memories = db.count("memory"),
                chats = db.count("chat_thread"),
            )
            ZipOutputStream(target.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(json.encodeToString(BackupManifest.serializer(), manifest).toByteArray())
                zip.closeEntry()
                zip.add(DB, main)
                if (wal.length() > 0) zip.add(DB_WAL, wal)
                if (settings.exists()) zip.add(SETTINGS, settings)
            }
            return manifest
        } finally {
            db.endTransaction()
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
        private val ENTRIES = setOf(MANIFEST, DB, DB_WAL, SETTINGS)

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
         * Moves a committed restore into place. Call before the database is
         * first opened; does nothing when there is none.
         */
        fun applyStaged(context: Context, places: Places = Places(context)) {
            val ready = File(places.home, "$RESTORE/ready")
            val db = File(ready, DB)
            if (!db.exists()) return
            val main = context.getDatabasePath(places.dbName)
            main.parentFile?.mkdirs()
            for (suffix in listOf("", "-wal", "-shm", "-journal")) File(main.path + suffix).delete()
            db.copyTo(main, overwrite = true)
            File(ready, DB_WAL).takeIf { it.exists() }?.copyTo(File(main.path + "-wal"), overwrite = true)
            val settings = File(ready, SETTINGS)
            if (settings.exists()) {
                val target = places.settings
                target.parentFile?.mkdirs()
                settings.copyTo(target, overwrite = true)
            }
            ready.deleteRecursively()
        }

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
                    if (e.isDirectory || e.name !in ENTRIES) return@forEach
                    File(dir, e.name).outputStream().use { out ->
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
            // A log the check left behind still belongs to the copy; it travels with it.
            return manifest
        }

        private fun ZipOutputStream.add(name: String, file: File) {
            putNextEntry(ZipEntry(name))
            file.inputStream().use { it.copyTo(this) }
            closeEntry()
        }

        private fun SupportSQLiteDatabase.count(table: String): Int =
            query("SELECT COUNT(*) FROM $table").use { if (it.moveToFirst()) it.getInt(0) else 0 }
    }
}
