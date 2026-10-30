package org.foyue.lotus.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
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
import java.util.zip.ZipOutputStream

/** Export, restore and undo, on a database of its own (not the app's). */
@RunWith(AndroidJUnit4::class)
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val home = File(context.cacheDir, "backup-test")
    private val places = Backups.Places(context, dbName = NAME, home = home, settings = File(home, "settings.preferences_pb"))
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
        assertEquals(9, exported.schema)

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
