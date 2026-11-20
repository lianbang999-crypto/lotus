package org.foyue.lotus.sync

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * One kind of file that sync carries (docs/SYNC.md, 檔案), as this phone keeps it: the photos of diaries and notes,
 * the files attached in conversations, the books of the user's own. Its rows in the vault are keyed `<kind>/<name>`.
 */
interface FileShelf {
    /** The first part of its rows' keys: `photo`, `attachment`, `book`. */
    val kind: String

    /** Every file of this kind on the phone now, by its name (`<record>/<file>`, `<message>/<file>`, a book's id). */
    fun held(): Map<String, File>

    /** Where the file [name] is kept here; null when [name] is no name of this kind's, so a row naming it is passed over. */
    fun placeOf(name: String): File?

    /** What it belongs to (a page, a message) is on this phone, so it is worth fetching. */
    fun owned(name: String): Boolean = true

    /** Put in place from another phone (a book is taken into the library). */
    suspend fun arrived(name: String, file: File) {}

    /** Deleted on another phone, so here too. */
    suspend fun removed(name: String, file: File) {
        file.delete()
    }
}

/** A row of the table `file`, which no database has: the file a key holds (null once deleted) and its size. */
internal data class FileRow(val key: String, val hlc: String, val id: String?, val size: Long)

/** What sync knows of one file: as this phone has it, and as the vault's row says. */
@Serializable
internal data class KeptFile(
    /** The file here (null: not here), and its size and time when its id was worked out, so it is not read again. */
    val id: String? = null,
    val size: Long = 0,
    val stamp: Long = 0,
    /** What the vault's row says (null: no row, or a deletion), and its clock. */
    val vault: String? = null,
    val vaultSize: Long = 0,
    val hlc: String? = null,
    /** Changed here, at [at], and not yet sent. */
    val dirty: Boolean = false,
    val at: Long = 0,
    /** Too large to sync as it is. */
    val big: Boolean = false,
    /** The vault had no such file when it was asked for (its row came, the file did not): not asked for again. */
    val missing: String? = null,
)

@Serializable
internal data class FileMemo(
    val files: Map<String, KeptFile> = emptyMap(),
    /** Set when sync begins on a vault: what the next looks find is new, made at this time (0: the vault's is preferred). */
    val fresh: Long? = null,
)

/** What sending files did: some are left for the next run, or the account's room is used. */
internal data class FilesSent(val more: Boolean, val full: Boolean)

internal data class FilesFetched(val came: Int, val more: Boolean)

/**
 * The files' half of a run. Each file is one row in the vault, sent only once the sealed file itself is there, so a row
 * seen elsewhere always has its file. What changed is found by looking (size, time, then what it holds), against what
 * was written down last time (`files.json` in sync's folder, never in a backup); a file never written down is only ever
 * sent, never taken as deleted. Of two changes the later stands, as with the rows. A file deleted elsewhere is deleted
 * here only as it was when last looked at, and nothing here is deleted to make room.
 */
internal class SyncFiles(
    private val shelves: List<FileShelf>,
    dir: File,
    private val now: () -> Long,
    /** Files may be sent and fetched in the background on this network (Wi-Fi, or the user said mobile data too). */
    private val mayTransfer: suspend () -> Boolean,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(dir, "files.json")
    private var memo: FileMemo = read()

    /** Sync begins on a vault ([at]: when this phone's files were made, 0 to prefer the vault's): nothing known of it yet. */
    fun reset(at: Long) {
        memo = FileMemo(fresh = at)
        save()
    }

    /** No vault any more. */
    fun clear() {
        memo = FileMemo()
        file.delete()
    }

    /** Looks at the phone's files for what changed since the last look. True when some were left for the next run. */
    fun scan(fileIdKey: ByteArray): Boolean {
        val files = memo.files.toMutableMap()
        val at = now()
        var read = 0L
        var left = false
        for (shelf in shelves) {
            val held = shelf.held()
            for ((name, f) in held) {
                val key = shelf.kind + SEP + name
                val e = files[key]
                val size = f.length()
                val stamp = f.lastModified()
                if (e?.id != null && e.size == size && e.stamp == stamp) continue
                // So that the first look at a phone of photos does not keep the words waiting: the rest the next time.
                if (read >= READ_BYTES) {
                    left = true
                    continue
                }
                read += size
                val id = runCatching { f.inputStream().use { Seal.fileIdOf(fileIdKey, it) } }.getOrNull() ?: continue
                files[key] = if (e != null && e.id == id) e.copy(size = size, stamp = stamp)
                else (e ?: KeptFile()).copy(id = id, size = size, stamp = stamp, dirty = true, at = memo.fresh ?: at, big = false)
            }
            val prefix = shelf.kind + SEP
            for ((key, e) in memo.files) {
                if (e.id == null || !key.startsWith(prefix) || key.substring(prefix.length) in held) continue
                files[key] = e.copy(id = null, size = 0, stamp = 0, dirty = true, at = at, big = false)
            }
        }
        memo = memo.copy(files = files, fresh = if (left) memo.fresh else null)
        save()
        return left
    }

    /** Rows of `file` from the vault, each the later of the two; a file changed here after the vault's row stands. */
    fun take(rows: List<FileRow>) {
        if (rows.isEmpty()) return
        val files = memo.files.toMutableMap()
        for (r in rows) {
            if (placeOf(r.key) == null) continue
            val e = files[r.key] ?: KeptFile()
            if (e.hlc != null && r.hlc <= e.hlc) continue
            files[r.key] = if (e.dirty && e.at > Hlc.msOf(r.hlc)) e.copy(vault = r.id, vaultSize = r.size, hlc = r.hlc)
            else e.copy(vault = r.id, vaultSize = r.size, hlc = r.hlc, dirty = false, at = 0)
        }
        memo = memo.copy(files = files)
        save()
    }

    /** After a pull from the beginning: rows the vault no longer holds were deleted, unless changed here since. */
    fun dropMissing(whole: Set<String>) {
        memo = memo.copy(files = memo.files.mapValues { (key, e) ->
            if (e.hlc == null || e.dirty || key in whole) e else e.copy(vault = null, vaultSize = 0, hlc = null)
        })
        save()
    }

    /**
     * Sends what changed here: each new file sealed into the vault first (on a network that allows it, and while there
     * is room), then its row; a deletion's row at once. [send] sends rows and answers the keys the vault kept a later
     * row of. A file no row uses any more is let go of in the vault.
     */
    suspend fun push(vault: Vault, keys: Seal.DataKeys, clock: HlcClock, send: suspend (List<FileRow>) -> Set<String>): FilesSent {
        val files = memo.files.toMutableMap()
        val inVault = files.values.mapNotNull { it.vault }.toHashSet()
        val transfer = mayTransfer()
        var room: Long? = null
        var largest = Long.MAX_VALUE
        var full = false
        var more = false
        var sent = 0L
        val going = mutableListOf<FileRow>()
        val replaced = HashMap<String, String?>()
        for ((key, e) in memo.files) {
            if (!e.dirty) continue
            if (e.id == null && e.vault == null && e.hlc == null) {
                files.remove(key)
                continue
            }
            if (e.id != null && e.id == e.vault && e.hlc != null) {
                files[key] = e.copy(dirty = false)
                continue
            }
            val id = e.id
            if (id != null && id !in inVault) {
                if (e.big || full || !transfer) continue
                if (sent >= SEND_BYTES) {
                    more = true
                    continue
                }
                val f = placeOf(key)?.let { (shelf, name) -> shelf.placeOf(name) } ?: continue
                // Changed again since it was looked at: the next look finds it.
                if (!f.isFile || f.length() != e.size || f.lastModified() != e.stamp) {
                    more = true
                    continue
                }
                val sealed = Seal.sealedSize(e.size)
                if (room == null) {
                    val info = vault.info()
                    room = info.fileRoom - info.fileBytes
                    largest = info.fileLargest
                }
                if (sealed > largest) {
                    files[key] = e.copy(big = true)
                    continue
                }
                if (sealed > room!!) {
                    full = true
                    continue
                }
                try {
                    // Asked first, as a file is named by what it holds: one already there is not sent again.
                    if (!vault.hasFile(id)) {
                        vault.putFile(id, keys.keyId, sealed) { out -> f.inputStream().use { Seal.sealFile(keys.file, id, it, out) } }
                        room = room!! - sealed
                    }
                } catch (x: VaultRefused) {
                    when (x.code) {
                        "full" -> full = true
                        "too_big" -> files[key] = e.copy(big = true)
                        else -> throw x
                    }
                    continue
                }
                sent += e.size
                inVault += id
            }
            going += FileRow(key, clock.next(if (e.at > 0) e.at else now()).toString(), id, if (id == null) 0 else e.size)
            replaced[key] = e.vault
        }
        going.chunked(PUSH_ROWS).forEach { pack ->
            val stale = send(pack)
            for (r in pack) {
                val e = files[r.key] ?: continue
                // Kept, or a later row is in the vault and comes with the next pull: either way it went.
                files[r.key] = if (r.key in stale) e.copy(dirty = false)
                else e.copy(vault = r.id, vaultSize = r.size, hlc = r.hlc, dirty = false)
            }
            memo = memo.copy(files = files.toMap())
            save()
            for (r in pack) {
                val old = replaced[r.key] ?: continue
                if (r.key in stale || old == r.id || files.values.any { it.vault == old || (it.dirty && it.id == old) }) continue
                runCatching { vault.deleteFile(old) }
            }
        }
        memo = memo.copy(files = files.toMap())
        save()
        return FilesSent(more, full)
    }

    /**
     * Follows what other phones did: a file deleted there is deleted here, one added or changed there is fetched, for
     * what is still on this phone (its page, its message) and on a network that allows it. [only] fetches those keys
     * alone, on any network (a page being opened).
     */
    suspend fun fetch(vault: Vault, keys: Seal.DataKeys, only: ((String) -> Boolean)? = null): FilesFetched {
        val transfer = only != null || mayTransfer()
        var got = 0L
        var came = 0
        var more = false
        for ((key, e) in memo.files) {
            if (e.dirty || e.id == e.vault) continue
            if (only != null && !only(key)) continue
            val (shelf, name) = placeOf(key) ?: continue
            val target = shelf.placeOf(name) ?: continue
            val id = e.vault
            if (id == null) {
                // Deleted elsewhere: here too, as it was when last looked at, never one changed since.
                if (e.id != null && target.isFile) {
                    if (target.length() != e.size || target.lastModified() != e.stamp) continue
                    withContext(io) { shelf.removed(name, target) }
                }
                change(key) { null }
                continue
            }
            if (e.missing == id || !transfer) continue
            if (!withContext(io) { shelf.owned(name) }) continue
            if (got >= FETCH_BYTES) {
                more = true
                continue
            }
            val part = File(target.path + PART)
            try {
                withContext(io) { target.parentFile?.mkdirs() }
                vault.getFile(id) { input -> part.outputStream().use { Seal.openFile(keys.file, id, input, it) } }
                // Named by what it holds, so what came is that or it is let go; never half a file in its place.
                val ok = withContext(io) { part.inputStream().use { Seal.fileIdOf(keys.fileId, it) } == id && part.renameTo(target) }
                if (!ok) {
                    part.delete()
                    change(key) { it.copy(missing = id) }
                    continue
                }
            } catch (x: VaultRefused) {
                part.delete()
                if (x.code != "not_found") throw x
                change(key) { it.copy(missing = id) }
                continue
            } catch (x: VaultOffline) {
                part.delete()
                throw x
            } catch (x: Exception) {
                // Sealed with something else, or cut short: not this file.
                part.delete()
                change(key) { it.copy(missing = id) }
                continue
            }
            change(key) { it.copy(id = id, size = target.length(), stamp = target.lastModified(), missing = null) }
            runCatching { shelf.arrived(name, target) }
            got += e.vaultSize
            came++
        }
        save()
        return FilesFetched(came, more)
    }

    private fun change(key: String, how: (KeptFile) -> KeptFile?) {
        val e = memo.files[key] ?: return
        val next = how(e)
        memo = memo.copy(files = if (next == null) memo.files - key else memo.files + (key to next))
    }

    /** The shelf and name a key names; null for any other key. */
    private fun placeOf(key: String): Pair<FileShelf, String>? {
        val kind = key.substringBefore(SEP, "")
        val name = key.substringAfter(SEP, "")
        val shelf = shelves.firstOrNull { it.kind == kind } ?: return null
        return if (name.isNotEmpty() && shelf.placeOf(name) != null) shelf to name else null
    }

    private fun read(): FileMemo = runCatching { json.decodeFromString(FileMemo.serializer(), file.readText()) }.getOrDefault(FileMemo())

    private fun save() {
        file.parentFile?.mkdirs()
        val part = File(file.path + PART)
        part.writeText(json.encodeToString(FileMemo.serializer(), memo))
        check(part.renameTo(file)) { "could not keep what sync knows of the files" }
    }

    internal fun known(): Map<String, KeptFile> = memo.files

    companion object {
        const val SEP = '/'
        const val PART = ".part"

        /** A file's id as the vault names it. */
        val ID = Regex("[0-9a-f]{64}")

        /** What one run reads to find what changed, sends and fetches; the rest waits for the next, a moment later. */
        private const val READ_BYTES = 64L shl 20
        private const val SEND_BYTES = 32L shl 20
        private const val FETCH_BYTES = 32L shl 20
        private const val PUSH_ROWS = 400
    }
}
