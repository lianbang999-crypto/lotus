package org.foyue.lotus.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.core.Secrets
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.ChatThread
import org.foyue.lotus.data.DiaryPhotos
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordTag
import org.foyue.lotus.data.RecitationSession
import org.foyue.lotus.data.SyncSchema
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Two phones of one account through a vault that keeps rows as the service does (server/src/vault-store.ts): the
 * later clock stands per slot, a pack is done once, a pull gives whole packs. Each phone has its own database and id.
 */
@RunWith(AndroidJUnit4::class)
class SyncEngineTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    // The sync each engine starts by itself as it is turned on may still be running as a test closes its databases.
    private val scope = CoroutineScope(SupervisorJob() + CoroutineExceptionHandler { _, _ -> })
    private val vault = FakeVault()
    private val wrap = ByteArray(32) { 7 }
    private lateinit var a: Phone
    private lateinit var b: Phone

    inner class Phone(val device: String, pullLimit: Int = 500) {
        val db: LotusDatabase = Room.inMemoryDatabaseBuilder(context, LotusDatabase::class.java)
            .addCallback(SyncSchema.callback { device })
            .build()
        val kept = HashMap<String, String>()
        val settings = HashMap<String, Any>()
        val dir = File(context.cacheDir, "sync-test-$device").apply { deleteRecursively() }
        val photos = File(context.cacheDir, "sync-photos-$device").apply { deleteRecursively() }
        var wrapKey: ByteArray? = wrap
        var names: List<String>? = listOf("a@b.org")
        val engine = SyncEngine(
            database = db,
            vault = vault,
            secrets = object : Secrets {
                override suspend fun get(name: String) = kept[name]
                override suspend fun set(name: String, value: String?) {
                    if (value == null) kept.remove(name) else kept[name] = value
                }
            },
            sharedNames = listOf("assistant.main_thread", "journal.lunar", "counter.phrases"),
            sharedSettings = { HashMap(settings) },
            putSettings = { values -> values.forEach { (k, v) -> if (v == null) settings.remove(k) else settings[k] = v } },
            signedIn = { true },
            accountNames = { names },
            wrapKey = { wrapKey },
            device = { device },
            dir = dir,
            scope = scope,
            pullLimit = pullLimit,
            shelves = listOf(FolderShelf("photo", photos, DiaryPhotos.NAME) { id -> count("SELECT COUNT(*) FROM record WHERE id = '$id'") > 0 }),
            mayTransfer = { true },
        )

        fun sql(q: String) = db.openHelper.writableDatabase.execSQL(q)

        fun text(q: String): String? = db.openHelper.readableDatabase.query(q).use { if (it.moveToFirst()) it.getString(0) else null }

        fun count(q: String): Int = db.openHelper.readableDatabase.query(q).use { it.moveToFirst(); it.getInt(0) }

        fun close() {
            db.close()
            dir.deleteRecursively()
            photos.deleteRecursively()
        }
    }

    @Before
    fun setUp() {
        a = Phone("00000000000000a1")
        b = Phone("00000000000000b2")
    }

    @After
    fun tearDown() {
        scope.cancel()
        a.close()
        b.close()
    }

    private fun record(id: String, title: String) = Record(id = id, type = "todo", title = title, date = "2026-11-20", createdAt = 1, updatedAt = 1)

    /** A turned on first (making the vault, its code written down), then B joining with the same password. */
    private suspend fun bothOn() {
        val opened = a.engine.open()
        assertTrue(opened is Opening.NewCode)
        assertEquals(Opening.Started, a.engine.keepCode())
        a.engine.sync()
        assertEquals(Opening.Started, b.engine.open())
        b.engine.sync()
        a.engine.sync()
    }

    @Test
    fun aPagesPhotoGoesToTheOtherPhoneSealedAndItsDeletionFollows() = runBlocking {
        a.db.records().save(record("r1", "日記"))
        val bytes = ByteArray(150_000) { (it * 31 % 251).toByte() }
        val photo = File(a.photos, "r1/1763600000000-0a1b2c3d.jpg").apply { parentFile!!.mkdirs(); writeBytes(bytes) }

        bothOn()

        val there = File(b.photos, "r1/1763600000000-0a1b2c3d.jpg")
        assertTrue(there.isFile)
        assertTrue(bytes.contentEquals(there.readBytes()))
        val held = vault.files().values.single()
        // The vault holds it sealed: none of the photo's bytes as they are.
        assertTrue(held.size > bytes.size && !held.copyOfRange(9, 9 + 64).contentEquals(bytes.copyOfRange(0, 64)))

        there.delete()
        b.engine.sync()
        a.engine.sync()
        assertTrue(!photo.exists())
        assertTrue(vault.files().isEmpty())
    }

    @Test
    fun aSecondPhoneJoinsAndBothHoldEverything() = runBlocking {
        a.db.records().save(record("r1", "買香"))
        a.db.records().addTags(listOf(RecordTag("r1", "早課")))
        a.settings["journal.lunar"] = true
        a.settings["assistant.main_thread"] = "ta"
        a.db.chat().insertThread(ChatThread("ta", "baolian", "蓮寶", 1, 1))
        a.db.chat().save(ChatMessage(id = "m1", threadId = "ta", fromUser = true, text = "阿彌陀佛", createdAt = 1))
        b.db.records().save(record("r2", "寄書"))
        b.settings["journal.lunar"] = false
        b.settings["counter.phrases"] = "南無觀世音菩薩"
        b.settings["assistant.main_thread"] = "tb"
        b.db.chat().insertThread(ChatThread("tb", "baolian", "蓮寶", 2, 2))
        b.db.chat().save(ChatMessage(id = "m2", threadId = "tb", fromUser = true, text = "晚安", createdAt = 2))

        bothOn()

        for (p in listOf(a, b)) {
            assertEquals("買香", p.text("SELECT title FROM record WHERE id = 'r1'"))
            assertEquals("寄書", p.text("SELECT title FROM record WHERE id = 'r2'"))
            assertEquals("早課", p.text("SELECT tag FROM record_tag WHERE recordId = 'r1'"))
            // The account's setting stands where both had one; one only B had goes to A.
            assertEquals(true, p.settings["journal.lunar"])
            assertEquals("南無觀世音菩薩", p.settings["counter.phrases"])
            // One conversation with 蓮寶: B's words joined to the account's, nothing deleted.
            assertEquals("ta", p.settings["assistant.main_thread"])
            assertEquals(2, p.count("SELECT COUNT(*) FROM chat_message WHERE threadId = 'ta'"))
            assertEquals(0, p.count("SELECT COUNT(*) FROM chat_thread WHERE id = 'tb'"))
        }
        assertEquals(0, a.count("SELECT COUNT(*) FROM sync_outbox"))
        assertEquals(0, b.count("SELECT COUNT(*) FROM sync_outbox"))
        // The vault holds nothing it could read: no words, no table names, in any of its sealed bytes.
        val plain = listOf("買香", "阿彌陀佛", "\"t\":\"record\"", "南無觀世音菩薩").map { it.toByteArray() }
        assertTrue(vault.blobs().map(Seal::unb64url).none { bytes -> plain.any { bytes.holds(it) } })
    }

    @Test
    fun twoPhonesCountingOneSittingLoseNoCount() = runBlocking {
        a.db.recitation().insert(RecitationSession("s", "2026-11-19", "南無阿彌陀佛", 5, startedAt = 1, updatedAt = 1))
        bothOn()
        assertEquals(5, b.count("SELECT count FROM recitation_session WHERE id = 's'"))
        // Both count on in the same sitting before either syncs.
        a.db.recitation().add("s", 2, now = 3)
        b.db.recitation().add("s", 3, now = 3)
        b.engine.sync()
        a.engine.sync()
        b.engine.sync()
        for (p in listOf(a, b)) {
            assertEquals(10, p.count("SELECT count FROM recitation_session WHERE id = 's'"))
            assertEquals(0, p.db.sync().partsAstray())
        }
        assertEquals(3, a.count("SELECT count FROM recitation_part WHERE session = 's' AND device = '00000000000000b2'"))
    }

    @Test
    fun theLaterChangeStandsWhicheverPhoneSyncsFirst() = runBlocking {
        a.db.records().save(record("r", "買香"))
        bothOn()
        b.db.records().save(record("r", "買香和蠟燭"))
        Thread.sleep(20)
        a.db.records().save(record("r", "買香、蠟燭和花"))
        // B sends first, but A's change was made later.
        b.engine.sync()
        a.engine.sync()
        b.engine.sync()
        assertEquals("買香、蠟燭和花", a.text("SELECT title FROM record WHERE id = 'r'"))
        assertEquals("買香、蠟燭和花", b.text("SELECT title FROM record WHERE id = 'r'"))
    }

    @Test
    fun aDeletionTakesTheTagsWithItOnTheOtherPhone() = runBlocking {
        a.db.records().save(record("r", "買香"))
        a.db.records().addTags(listOf(RecordTag("r", "早課"), RecordTag("r", "晚課")))
        bothOn()
        assertEquals(2, b.count("SELECT COUNT(*) FROM record_tag WHERE recordId = 'r'"))
        a.db.records().delete("r")
        a.engine.sync()
        b.engine.sync()
        assertNull(b.text("SELECT title FROM record WHERE id = 'r'"))
        assertEquals(0, b.count("SELECT COUNT(*) FROM record_tag"))
        assertEquals(0, b.count("SELECT COUNT(*) FROM sync_outbox"))
    }

    @Test
    fun aTagThatComesBeforeItsRecordWaitsForIt() = runBlocking {
        val slow = Phone("00000000000000c3", pullLimit = 1)
        try {
            a.db.records().save(record("r", "買香"))
            a.db.records().addTags(listOf(RecordTag("r", "早課")))
            assertTrue(a.engine.open() is Opening.NewCode)
            a.engine.keepCode()
            a.engine.sync()
            // The record changed again: its latest version now lies after its tag in the vault.
            a.db.records().save(record("r", "買香和花"))
            a.engine.sync()
            assertEquals(Opening.Started, slow.engine.open())
            slow.engine.sync()
            assertEquals("買香和花", slow.text("SELECT title FROM record WHERE id = 'r'"))
            assertEquals("早課", slow.text("SELECT tag FROM record_tag WHERE recordId = 'r'"))
        } finally {
            slow.close()
        }
    }

    @Test
    fun aVaultSealedWithAnEarlierPasswordOpensByItsCode() = runBlocking {
        val code = (a.engine.open() as Opening.NewCode).code
        a.engine.keepCode()
        a.db.records().save(record("r", "買香"))
        a.engine.sync()
        // A new password set by email on a phone without the key: the vault is sealed with the old one.
        vault.current = false
        b.wrapKey = ByteArray(32) { 9 }
        assertEquals(Opening.Recovery, b.engine.open())
        assertEquals(Opening.Recovery, b.engine.recover("0000-0000-0000-0000-0000-0000-0000-0000"))
        assertEquals(Opening.Started, b.engine.recover(code.lowercase().replace("-", " ")))
        b.engine.sync()
        assertEquals("買香", b.text("SELECT title FROM record WHERE id = 'r'"))
        // Sealed again with the present password, so a third phone needs no code.
        assertTrue(vault.current)
        assertEquals(Seal.dataKeys(Seal.unwrap(b.wrapKey!!, vault.info().keys!!.wrap)).keyId, vault.info().keys!!.keyId)
    }

    @Test
    fun deletingTheVaultStopsSyncAndKeepsThePhonesData() = runBlocking {
        a.db.records().save(record("r", "買香"))
        bothOn()
        assertEquals(Opening.Started, a.engine.erase())
        assertTrue(!a.engine.status.value.on)
        assertNull(a.kept[SecretStore.SYNC_DATA])
        assertEquals("買香", a.text("SELECT title FROM record WHERE id = 'r'"))
        assertEquals(0, a.count("SELECT recording FROM sync_state"))
        // The other phone finds the vault gone, says so, and keeps its data too.
        b.engine.sync()
        assertEquals(SyncStopped.Gone, b.engine.status.value.stopped)
        assertEquals("買香", b.text("SELECT title FROM record WHERE id = 'r'"))
    }

    @Test
    fun anotherAccountSigningInStopsSyncAndIsToldBeforeThePhonesDataGoesToIt() = runBlocking {
        a.db.records().save(record("r", "買香"))
        bothOn()
        assertTrue(!a.engine.heldForAnother())
        // Another account on phone A: nothing is sent into it; sync stops and says why; the phone keeps its data.
        a.names = listOf("c@d.org", "+8613812345678")
        a.db.records().save(record("mine", "念佛"))
        a.engine.sync()
        assertEquals(SyncStopped.OtherAccount, a.engine.status.value.stopped)
        assertTrue(!a.engine.status.value.on)
        assertNull(a.kept[SecretStore.SYNC_DATA])
        assertEquals("買香", a.text("SELECT title FROM record WHERE id = 'r'"))
        b.engine.sync()
        assertNull(b.text("SELECT title FROM record WHERE id = 'mine'"))
        // Turning it on is asked about first; the same person's names (a phone that bound an email) are not another.
        assertTrue(a.engine.heldForAnother())
        a.names = listOf("+8613800000000", "a@b.org")
        assertTrue(!a.engine.heldForAnother())
        // Not yet told whose the session is: not taken for another.
        a.names = null
        assertTrue(!a.engine.heldForAnother())
    }

    @Test
    fun aPausedPhoneSendsWhatItWroteWhenTurnedOnAgain() = runBlocking {
        bothOn()
        b.engine.pause()
        b.db.records().save(record("later", "放生"))
        b.engine.sync()
        a.engine.sync()
        assertNull(a.text("SELECT title FROM record WHERE id = 'later'"))
        assertEquals(Opening.Started, b.engine.open())
        b.engine.sync()
        a.engine.sync()
        assertEquals("放生", a.text("SELECT title FROM record WHERE id = 'later'"))
    }
}

private fun ByteArray.holds(part: ByteArray): Boolean =
    (0..size - part.size).any { i -> part.indices.all { this[i + it] == part[it] } }

/** The service's vault, kept in memory: the same rules as `server/src/vault-store.ts`. */
class FakeVault : Vault {
    private class Row(val seq: Long, val slot: String, val hlc: String, val deleted: Boolean, val blob: String, val pack: String)

    private var keys: VaultKeys? = null
    var current = true
    private val rows = ArrayList<Row>()
    private val packs = HashMap<String, Pushed>()
    private var seq = 0L
    private var schema = 0

    fun blobs() = rows.map { it.blob }

    override suspend fun info() = synchronized(this) { VaultInfo(keyed = true, keys = keys?.copy(current = current), schema = schema) }

    override suspend fun keys(wrap: String, rwrap: String?, keyId: String, replaces: String?): Unit = synchronized(this) {
        val held = keys
        if (held == null) {
            if (replaces != null || rwrap == null) throw VaultRefused("missing", "")
            keys = VaultKeys(wrap, rwrap, keyId, true)
            current = true
            return@synchronized
        }
        if (replaces == null) throw VaultRefused("taken", "", held.copy(current = current))
        if (replaces != held.wrap || keyId != held.keyId) throw VaultRefused("changed", "", held.copy(current = current))
        keys = held.copy(wrap = wrap, rwrap = rwrap ?: held.rwrap)
        current = true
    }

    override suspend fun push(id: String, schema: Int, keyId: String, changes: List<Sent>): Pushed = synchronized(this) {
        packs[id]?.let { return@synchronized it }
        if (keyId != keys?.keyId) throw VaultRefused("key_changed", "")
        if (schema < this.schema) throw VaultRefused("update_app", "")
        val stale = HashSet<String>()
        for (c in changes) {
            val held = rows.firstOrNull { it.slot == c.slot }
            if (held != null && c.hlc <= held.hlc) {
                if (held.hlc != c.hlc) stale += c.slot
                continue
            }
            if (held != null) rows.remove(held)
            rows += Row(++seq, c.slot, c.hlc, c.deleted, c.blob, id)
        }
        this.schema = maxOf(this.schema, schema)
        return Pushed(stale, this.schema).also { packs[id] = it }
    }

    override suspend fun pull(after: Long, keyId: String, limit: Int): Pulled = synchronized(this) {
        if (keyId != keys?.keyId) throw VaultRefused(if (keys == null) "no_keys" else "key_changed", "")
        val sorted = rows.sortedBy { it.seq }.filter { it.seq > after }
        val taken = sorted.take(limit).toMutableList()
        taken.lastOrNull()?.let { last -> taken += sorted.filter { it.seq > last.seq && it.pack == last.pack } }
        val next = taken.lastOrNull()?.seq ?: after
        return Pulled(
            changes = taken.map { VaultChange(it.seq, it.slot, it.hlc, it.deleted, it.blob) },
            next = next,
            more = rows.any { it.seq > next },
            schema = schema,
            reset = false,
        )
    }

    override suspend fun delete(): Boolean = synchronized(this) {
        rows.clear()
        packs.clear()
        files.clear()
        keys = null
        return true
    }

    private val files = HashMap<String, ByteArray>()

    fun files(): Map<String, ByteArray> = synchronized(this) { HashMap(files) }

    override suspend fun putFile(id: String, keyId: String, size: Long, write: (OutputStream) -> Unit): Boolean {
        synchronized(this) {
            if (keyId != keys?.keyId) throw VaultRefused("key_changed", "")
            if (id in files) return true
        }
        val out = ByteArrayOutputStream().also(write)
        if (out.size().toLong() != size) throw VaultRefused("short", "")
        synchronized(this) { files[id] = out.toByteArray() }
        return false
    }

    override suspend fun getFile(id: String, read: (InputStream) -> Unit) {
        val bytes = synchronized(this) { files[id] } ?: throw VaultRefused("not_found", "")
        read(ByteArrayInputStream(bytes))
    }

    override suspend fun hasFile(id: String): Boolean = synchronized(this) { id in files }

    override suspend fun deleteFile(id: String) {
        synchronized(this) { files.remove(id) }
    }
}
