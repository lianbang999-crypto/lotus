package org.foyue.lotus.data

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * Moves a checked backup from [ready] into place at the start of the app, so that at every moment
 * the data as it was or the data restored can be had whole:
 *
 * 1. Each file is copied beside where it will go, forced to disk and compared with the original.
 *    Nothing in use has been touched; a full disk or a bad write ends here with the data as it was.
 * 2. A mark says all of them are complete. From here on the restore can always go forward.
 * 3. What is there moves aside into [previous] and each copy is renamed into place. Killed
 *    anywhere, the next start finds the mark and carries on from where it got to. A rename that
 *    fails puts everything back.
 * 4. The books come over, the stage is cleared, and what was set aside is let go.
 *
 * A restore that fails is dropped, not tried again at a later start: by then the user will have
 * written new things, and an old backup coming in unasked would take them away.
 */
internal class StagedRestore(
    private val ready: File,
    private val previous: File,
    private val database: File,
    private val settings: File,
    private val stagedDatabase: String,
    private val stagedLog: String,
    private val stagedSettings: String,
    private val bringBooks: () -> Unit,
    /** Called at each step by name; tests fail or end the process there. */
    private val step: (String) -> Unit = {},
) {
    private val databaseCopy = File(database.path + COPY)
    private val logCopy = File(database.path + "-wal" + COPY)
    private val settingsCopy = File(settings.path + COPY)
    private val copies = listOf(
        File(ready, stagedDatabase) to databaseCopy,
        File(ready, stagedLog) to logCopy,
        File(ready, stagedSettings) to settingsCopy,
    )

    /** Whether the data is whole and as it should be: restored, or nothing was waiting. False: it failed, and the data is as it was. */
    fun run(): Boolean {
        if (!File(ready, stagedDatabase).exists()) {
            ready.deleteRecursively()
            previous.deleteRecursively()
            return true
        }
        try {
            if (!File(ready, MARK).exists()) prepare()
            setAside()
            database.parentFile?.mkdirs()
            settings.parentFile?.mkdirs()
            move(databaseCopy, database)
            step("database")
            move(logCopy, File(database.path + "-wal"))
            step("log")
            move(settingsCopy, settings)
            step("settings")
            bringBooks()
            step("books")
            // The database first: without it, a stage half cleared is no longer a restore waiting.
            File(ready, stagedDatabase).delete()
            step("cleared")
            ready.deleteRecursively()
            previous.deleteRecursively()
            return true
        } catch (e: Exception) {
            return putBack()
        }
    }

    private fun prepare() {
        previous.deleteRecursively()
        copies.forEach { (from, to) ->
            if (!from.exists()) {
                to.delete()
                return@forEach
            }
            to.parentFile?.mkdirs()
            copySynced(from, to)
            step("copied ${from.name}")
            if (from.length() != to.length() || !sameBytes(from, to)) throw IOException("${to.name} did not copy whole")
        }
        step("copied")
        FileOutputStream(File(ready, MARK)).use { out ->
            out.write(1)
            out.fd.sync()
        }
        step("marked")
    }

    /** Only while the database's copy waits: after that, what is in its place is the restored one. */
    private fun setAside() {
        if (!databaseCopy.exists()) return
        previous.mkdirs()
        SIDE_FILES.forEach { suffix ->
            val file = File(database.path + suffix)
            if (file.exists()) {
                move(file, File(previous, DATABASE + suffix))
                step("aside $suffix")
            }
        }
        if (settingsCopy.exists() && settings.exists()) {
            val kept = File(previous, SETTINGS)
            if (!kept.exists()) {
                val part = File(previous, "$SETTINGS.part")
                copySynced(settings, part)
                move(part, kept)
            }
            step("aside settings")
        }
        File(previous, ASIDE).writeText("")
        step("aside")
    }

    /** A step failed with the process alive: the data goes back as it was and the restore is dropped. */
    private fun putBack(): Boolean {
        try {
            copies.forEach { (_, to) -> to.delete() }
            // All set aside: whatever is in place now is the restored. If not, only the old is there.
            val allAside = File(previous, ASIDE).exists()
            if (allAside) SIDE_FILES.forEach { suffix -> File(database.path + suffix).delete() }
            SIDE_FILES.forEach { suffix -> move(File(previous, DATABASE + suffix), File(database.path + suffix)) }
            val oldSettings = File(previous, SETTINGS)
            if (oldSettings.exists()) move(oldSettings, settings)
            else if (allAside && File(ready, stagedSettings).exists()) settings.delete()
            ready.deleteRecursively()
            previous.deleteRecursively()
        } catch (e: Exception) {
            // Everything is still there, moved or not; the stage stays so the next start can finish it.
        }
        return false
    }

    private fun move(from: File, to: File) {
        if (from.exists() && !from.renameTo(to)) throw IOException("Could not move ${from.name}")
    }

    private fun copySynced(from: File, to: File) {
        from.inputStream().use { input ->
            FileOutputStream(to).use { out ->
                input.copyTo(out)
                out.flush()
                out.fd.sync()
            }
        }
    }

    private fun sameBytes(a: File, b: File): Boolean = digest(a).contentEquals(digest(b))

    private fun digest(file: File): ByteArray {
        val sha = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                sha.update(buffer, 0, n)
            }
        }
        return sha.digest()
    }

    private companion object {
        const val COPY = ".restoring"
        const val MARK = "copied"
        const val DATABASE = "database"
        const val SETTINGS = "settings"
        const val ASIDE = "aside"
        val SIDE_FILES = listOf("", "-wal", "-shm", "-journal")
    }
}
