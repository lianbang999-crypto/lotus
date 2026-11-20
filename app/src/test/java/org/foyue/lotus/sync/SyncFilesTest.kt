package org.foyue.lotus.sync

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.data.DiaryPhotos
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Two phones' files through a vault that keeps sealed files as the service does (a file once by its id, room and a
 * largest size) and rows of `file` with the later clock standing. Each sync is a scan, a whole pull, a push, a fetch,
 * in the engine's order.
 */
class SyncFilesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val keys = Seal.dataKeys(ByteArray(32) { 3 })
    private val vault = FileVault()
    private val rows = HashMap<String, FileRow>()
    private var time = 1_763_600_000_000L

    internal inner class Phone(name: String, device: String) {
        val root: File = tmp.newFolder(name)
        val photos = File(root, "photos")
        val owners = mutableSetOf("r1", "r2")
        var transfer = true
        private val clock = HlcClock(device, null)
        val files = SyncFiles(
            listOf(FolderShelf("photo", photos, DiaryPhotos.NAME) { it in owners }),
            File(root, "sync"),
            now = { time },
            mayTransfer = { transfer },
            io = Dispatchers.Unconfined,
        )

        fun sync(): FilesSent = runBlocking {
            files.scan(keys.fileId)
            rows.values.forEach { clock.seen(it.hlc) }
            files.take(rows.values.toList())
            val sent = files.push(vault, keys, clock, ::send)
            files.fetch(vault, keys)
            sent
        }

        fun photo(owner: String, name: String) = File(photos, "$owner/$name")

        fun put(owner: String, name: String, bytes: ByteArray, at: Long = time): File =
            photo(owner, name).apply { parentFile!!.mkdirs(); writeBytes(bytes); setLastModified(at) }
    }

    private val a: Phone by lazy { Phone("a", "00000000000000a1") }
    private val b: Phone by lazy { Phone("b", "00000000000000b2") }

    private fun send(pack: List<FileRow>): Set<String> {
        val stale = HashSet<String>()
        for (r in pack) {
            val held = rows[r.key]
            if (held != null && r.hlc <= held.hlc) {
                if (held.hlc != r.hlc) stale += r.key
                continue
            }
            rows[r.key] = r
        }
        return stale
    }

    private fun bytes(n: Int, seed: Int) = ByteArray(n) { (it * seed % 251).toByte() }

    private val p1 = "1763600000000-0a1b2c3d.jpg"
    private val p2 = "1763600000001-0e0f1a2b.jpg"

    @Test
    fun aPhotoGoesOverAsItIsSealedAndOnceForTwoPages() {
        val photo = bytes(150_000, 31)
        a.put("r1", p1, photo)
        a.put("r2", p2, photo)
        a.sync()

        // The same photo on two pages is one file in the vault, sealed: none of its bytes as they are.
        assertEquals(1, vault.files.size)
        val held = vault.files.values.single()
        assertEquals(Seal.sealedSize(photo.size.toLong()), held.size.toLong())
        assertFalse(held.copyOfRange(9, 73).contentEquals(photo.copyOfRange(0, 64)))
        assertEquals(setOf("photo/r1/$p1", "photo/r2/$p2"), rows.keys)

        b.sync()
        assertArrayEquals(photo, b.photo("r1", p1).readBytes())
        assertArrayEquals(photo, b.photo("r2", p2).readBytes())
        // What came is not sent back as a change of B's.
        val before = rows.toMap()
        b.sync()
        assertEquals(before, rows)
    }

    @Test
    fun aDeletionFollowsAndTheFileGoesFromTheVaultOnlyOnceNoRowUsesIt() {
        val photo = bytes(40_000, 7)
        a.put("r1", p1, photo)
        a.put("r2", p2, photo)
        a.sync()
        b.sync()

        a.photo("r1", p1).delete()
        a.sync()
        assertNull(rows.getValue("photo/r1/$p1").id)
        assertEquals(1, vault.files.size)
        b.sync()
        assertFalse(b.photo("r1", p1).exists())
        assertTrue(b.photo("r2", p2).exists())

        a.photo("r2", p2).delete()
        a.sync()
        assertTrue(vault.files.isEmpty())
        b.sync()
        assertFalse(b.photo("r2", p2).exists())
    }

    @Test
    fun onMobileDataNothingIsSentOrFetchedUntilAllowed() {
        a.transfer = false
        a.put("r1", p1, bytes(10_000, 3))
        a.sync()
        assertTrue(vault.files.isEmpty())
        assertTrue(rows.isEmpty())

        a.transfer = true
        a.sync()
        assertEquals(1, rows.size)

        b.transfer = false
        b.sync()
        assertFalse(b.photo("r1", p1).exists())
        // A page being opened fetches its own on any network.
        runBlocking { b.files.fetch(vault, keys, only = { it.startsWith("photo/r1/") }) }
        assertTrue(b.photo("r1", p1).exists())
    }

    @Test
    fun aFileNeverWrittenDownIsNeverTakenAsDeleted() {
        a.put("r1", p1, bytes(10_000, 3))
        a.put("r2", p2, bytes(12_000, 5))
        a.sync()
        b.sync()

        // B's bookkeeping begun again (sync turned on anew) with a photo gone from it meanwhile: fetched back, not deleted.
        b.photo("r2", p2).delete()
        b.files.reset(0)
        b.sync()
        assertTrue(b.photo("r2", p2).exists())
        assertTrue(rows.values.all { it.id != null })
    }

    @Test
    fun theLaterOfTwoChangesStands() {
        a.put("r1", p1, bytes(10_000, 3))
        a.sync()
        b.sync()

        // B deletes it; A, later, puts other bytes under the same name before hearing of it: A's stands.
        time += 60_000
        b.photo("r1", p1).delete()
        b.sync()
        time += 60_000
        val changed = bytes(10_000, 11)
        a.put("r1", p1, changed, at = time)
        a.sync()
        assertEquals(changed.size.toLong(), rows.getValue("photo/r1/$p1").size)
        b.sync()
        assertArrayEquals(changed, b.photo("r1", p1).readBytes())

        // Now A changes it again but B's deletion is made later, and sent first: the deletion stands on both.
        time += 60_000
        a.put("r1", p1, bytes(10_000, 13), at = time)
        runBlocking { a.files.scan(keys.fileId) }
        time += 60_000
        b.photo("r1", p1).delete()
        b.sync()
        a.sync()
        assertFalse(a.photo("r1", p1).exists())
        assertNull(rows.getValue("photo/r1/$p1").id)
    }

    @Test
    fun aPhotoWaitsForItsPage() {
        a.owners += "r3"
        a.put("r3", p1, bytes(8_000, 3))
        a.sync()
        b.sync()
        assertFalse(b.photo("r3", p1).exists())
        b.owners += "r3"
        b.sync()
        assertTrue(b.photo("r3", p1).exists())
    }

    @Test
    fun oneTooLargeIsLeftAndTheRestGo() {
        vault.largest = 20_000
        a.put("r1", p1, bytes(30_000, 3))
        a.put("r2", p2, bytes(1_000, 5))
        a.sync()
        assertEquals(setOf("photo/r2/$p2"), rows.keys)
        assertTrue(a.files.known().getValue("photo/r1/$p1").big)
    }

    @Test
    fun withNoRoomFilesWaitAndSaySo() {
        vault.room = 500
        a.put("r1", p1, bytes(1_000, 3))
        val sent = a.sync()
        assertTrue(sent.full)
        assertTrue(rows.isEmpty())

        vault.room = 5L shl 30
        assertFalse(a.sync().full)
        assertEquals(1, rows.size)
    }

    @Test
    fun aFileTheVaultDoesNotHoldIsLeftWithoutFailingTheRun() {
        a.put("r1", p1, bytes(1_000, 3))
        a.sync()
        vault.files.clear()
        b.sync()
        assertFalse(b.photo("r1", p1).exists())
        val asked = vault.gets
        b.sync()
        assertEquals(asked, vault.gets)
    }

    @Test
    fun halfAFileIsNeverInItsPlace() {
        a.put("r1", p1, bytes(200_000, 3))
        a.sync()
        vault.cut = true
        try {
            b.sync()
            error("the network went")
        } catch (_: VaultOffline) {
        }
        assertFalse(b.photo("r1", p1).exists())
        assertTrue(b.photo("r1", p1).parentFile!!.listFiles().orEmpty().isEmpty())

        vault.cut = false
        b.sync()
        assertTrue(b.photo("r1", p1).exists())
    }

    @Test
    fun anEditorSavingKeepsAPhotoThatCameWhileItWasOpen() {
        val store = DiaryPhotos(a.photos)
        val mine = a.put("r1", p1, bytes(1_000, 3))
        // Opened with p1; p2 came from another phone meanwhile; the user took p1 off and saved.
        a.put("r1", p2, bytes(1_000, 5))
        store.keep("r1", emptyList(), known = listOf(mine))
        assertFalse(a.photo("r1", p1).exists())
        assertTrue(a.photo("r1", p2).exists())
    }
}

/** A vault of files alone, as the service keeps them. */
class FileVault : Vault {
    val files = HashMap<String, ByteArray>()
    var room = 5L shl 30
    var largest = 64L shl 20
    /** The network goes halfway through a file. */
    var cut = false
    var gets = 0

    override suspend fun info() = VaultInfo(true, null, 0, fileBytes = files.values.sumOf { it.size.toLong() }, fileRoom = room, fileLargest = largest)

    override suspend fun keys(wrap: String, rwrap: String?, keyId: String, replaces: String?) = error("rows only")

    override suspend fun push(id: String, schema: Int, keyId: String, changes: List<Sent>): Pushed = error("rows only")

    override suspend fun pull(after: Long, keyId: String, limit: Int): Pulled = error("rows only")

    override suspend fun delete(): Boolean = true.also { files.clear() }

    override suspend fun putFile(id: String, keyId: String, size: Long, write: (OutputStream) -> Unit): Boolean {
        if (id in files) return true
        if (size > largest) throw VaultRefused("too_big", "")
        if (files.values.sumOf { it.size.toLong() } + size > room) throw VaultRefused("full", "")
        val out = ByteArrayOutputStream().also(write)
        assertEquals(size, out.size().toLong())
        files[id] = out.toByteArray()
        return false
    }

    override suspend fun getFile(id: String, read: (InputStream) -> Unit) {
        gets++
        val bytes = files[id] ?: throw VaultRefused("not_found", "")
        val input: InputStream = if (!cut) ByteArrayInputStream(bytes) else object : FilterInputStream(ByteArrayInputStream(bytes, 0, bytes.size / 2)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it < 0) throw IOException("cut") }
            override fun read(): Int = super.read().also { if (it < 0) throw IOException("cut") }
        }
        try {
            read(input)
        } catch (e: IOException) {
            throw VaultOffline(e)
        }
    }

    override suspend fun hasFile(id: String): Boolean = id in files

    override suspend fun deleteFile(id: String) {
        files.remove(id)
    }
}
