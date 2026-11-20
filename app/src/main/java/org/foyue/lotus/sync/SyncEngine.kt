package org.foyue.lotus.sync

import android.util.Log
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.core.Secrets
import org.foyue.lotus.data.LotusDatabase
import java.io.File

/** Why sync could not go on just now; it tries again by itself, or says what the user can do. */
enum class SyncProblem { Offline, SignedOut, Password, Recovery, UpdateApp, Clock, Full, Unavailable, Failed }

/** Why sync turned itself off on this phone: the vault deleted or begun again elsewhere, or a backup restored here. */
enum class SyncStopped { Gone, KeyChanged, Restored }

data class SyncStatus(
    val on: Boolean = false,
    val busy: Boolean = false,
    val lastAt: Long? = null,
    val problem: SyncProblem? = null,
    val stopped: SyncStopped? = null,
)

/** Where turning sync on has got to. */
sealed interface Opening {
    data object Started : Opening

    /** This phone has no key from the account's password (signed in before login keys, or an account from before): ask it. */
    data object Password : Opening

    /** The vault is sealed with an earlier password (one set by email): the recovery code opens it. */
    data object Recovery : Opening

    /** The first device: the recovery code to write down, then [SyncEngine.keepCode]. */
    data class NewCode(val code: String) : Opening

    data class Failed(val problem: SyncProblem, val message: String? = null) : Opening
}

/** What sync keeps on this phone alone (never in a backup): whether it is on, where the vault was read to, the clock. */
@Serializable
internal data class SyncMemo(
    val on: Boolean = false,
    val keyId: String? = null,
    /** The account's names (email, phone), so a password set by email on this phone may seal the key it holds. */
    val names: List<String> = emptyList(),
    val after: Long = 0,
    val clock: String? = null,
    val lastAt: Long? = null,
    /** Each shared setting as last sent or taken: its value's text and clock. */
    val settings: Map<String, KeptSetting> = emptyMap(),
    val stopped: SyncStopped? = null,
)

@Serializable
internal data class KeptSetting(val text: String?, val hlc: String)

/**
 * Encrypted sync (docs/SYNC.md): this phone's rows, sealed, through the account's vault. A run pulls what other devices
 * sent, keeping for each row the later of the two (by [Hlc]; a change not yet sent stands against one made before it),
 * then sends what changed here, a database transaction's rows together. The vault sees slots, clocks and sealed blobs.
 */
class SyncEngine(
    private val database: LotusDatabase,
    private val vault: Vault,
    private val secrets: Secrets,
    /** The shared settings as they are held now, and putting another device's. */
    private val sharedNames: List<String>,
    private val sharedSettings: suspend () -> Map<String, Any>,
    private val putSettings: suspend (Map<String, Any?>) -> Unit,
    private val signedIn: () -> Boolean,
    /** The signed-in account's names, when known. */
    private val accountNames: () -> List<String>?,
    /** The key the account's password made on this phone, if it was signed in to here with it. */
    private val wrapKey: suspend () -> ByteArray?,
    private val device: () -> String,
    private val dir: File,
    private val scope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    /** Told which tables another device's rows changed, after they are in (reminders are made again). */
    private val changed: suspend (Set<String>) -> Unit = {},
    private val pullLimit: Int = 500,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val file = File(dir, "state.json")
    private val restoredMark = File(dir, RESTORED)
    private val lock = Mutex()
    private var memo: SyncMemo = read()
    private val _status = MutableStateFlow(SyncStatus(on = memo.on, lastAt = memo.lastAt, stopped = memo.stopped))
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    /** The vault was looked at in this run of the app (its keys, whether they are sealed with the present password). */
    private var looked = false
    private var pending: ByteArray? = null
    private var waiting: Job? = null
    private var schema = 0

    /** Asks for a sync a little later, so a burst of writes goes as one; a later ask replaces it. */
    fun request(after: Long = 3_000) {
        if (!memo.on) return
        waiting?.cancel()
        waiting = scope.launch {
            delay(after)
            sync()
        }
    }

    // Turning on.

    /** Turns sync on, as far as can be without the user: [Opening.Started] or what is wanted of them. */
    suspend fun open(): Opening = lock.withLock {
        tidyAfterRestore()
        if (!signedIn()) return@withLock Opening.Failed(SyncProblem.SignedOut)
        val info = try {
            vault.info()
        } catch (e: Exception) {
            return@withLock failed(e)
        }
        val wrap = wrapKey()
        if (!info.keyed || wrap == null) return@withLock Opening.Password
        val keys = info.keys
        if (keys == null) {
            // The first of the account's devices: a data key made here, sealed once the code is written down.
            val data = Seal.randomBytes(32)
            pending = data
            return@withLock Opening.NewCode(Seal.recoveryCode(recoveryOf(data)))
        }
        held(keys.keyId)?.let { data ->
            if (!keys.current) reseal(data, keys)
            return@withLock begin(data, keys.keyId)
        }
        if (!keys.current) return@withLock Opening.Recovery
        val data = runCatching { Seal.unwrap(wrap, keys.wrap) }.getOrNull()?.takeIf { Seal.dataKeys(it).keyId == keys.keyId }
            ?: return@withLock Opening.Failed(SyncProblem.Failed)
        begin(data, keys.keyId)
    }

    /** The recovery code of the key being made: kept beside it in memory until the vault has it. */
    private var pendingCode: ByteArray? = null

    private fun recoveryOf(data: ByteArray): ByteArray = Seal.randomBytes(20).also { pendingCode = it; pending = data }

    /** The code is written down: the vault keeps the key, sealed with the password and with the code. */
    suspend fun keepCode(): Opening = lock.withLock {
        val data = pending ?: return@withLock Opening.Failed(SyncProblem.Failed)
        val code = pendingCode ?: return@withLock Opening.Failed(SyncProblem.Failed)
        val wrap = wrapKey() ?: return@withLock Opening.Password
        val keyId = Seal.dataKeys(data).keyId
        try {
            vault.keys(Seal.wrap(wrap, data), Seal.wrap(Seal.recoveryKey(code), data, aad = Seal.RWRAP_AAD), keyId, null)
        } catch (e: VaultRefused) {
            // Another of the account's devices made one at the same moment: its key is the account's.
            val theirs = e.keys
            if (e.code == "taken" && theirs != null && theirs.current) {
                val data2 = runCatching { Seal.unwrap(wrap, theirs.wrap) }.getOrNull()?.takeIf { Seal.dataKeys(it).keyId == theirs.keyId }
                    ?: return@withLock Opening.Failed(SyncProblem.Failed)
                forgetPending()
                return@withLock begin(data2, theirs.keyId)
            }
            return@withLock failed(e)
        } catch (e: Exception) {
            return@withLock failed(e)
        }
        forgetPending()
        begin(data, keyId)
    }

    /** Opens a vault sealed with an earlier password by its recovery code, and seals it with the present one. */
    suspend fun recover(typed: String): Opening = lock.withLock {
        val bytes = Seal.recoveryBytes(typed) ?: return@withLock Opening.Recovery
        val info = try {
            vault.info()
        } catch (e: Exception) {
            return@withLock failed(e)
        }
        val keys = info.keys ?: return@withLock Opening.Failed(SyncProblem.Failed)
        val rwrap = keys.rwrap ?: return@withLock Opening.Failed(SyncProblem.Failed)
        val data = runCatching { Seal.unwrap(Seal.recoveryKey(bytes), rwrap, Seal.RWRAP_AAD) }.getOrNull()
            ?.takeIf { Seal.dataKeys(it).keyId == keys.keyId } ?: return@withLock Opening.Recovery
        if (!keys.current) reseal(data, keys)
        begin(data, keys.keyId)
    }

    private fun forgetPending() {
        pending = null
        pendingCode = null
    }

    /** Seals the data key with the present password, in place of the sealing [keys] has (an earlier password's). */
    private suspend fun reseal(data: ByteArray, keys: VaultKeys) {
        val wrap = wrapKey() ?: return
        runCatching { vault.keys(Seal.wrap(wrap, data), null, keys.keyId, keys.wrap) }
            .onFailure { Log.w(TAG, "could not seal the key again", it) }
    }

    /** This phone holds the key named [keyId]. */
    private suspend fun held(keyId: String): ByteArray? =
        secrets.get(SecretStore.SYNC_DATA)?.let { runCatching { Seal.unhex(it) }.getOrNull() }?.takeIf { Seal.dataKeys(it).keyId == keyId }

    private suspend fun begin(data: ByteArray, keyId: String): Opening {
        secrets.set(SecretStore.SYNC_DATA, Seal.hex(data))
        val restored = memo.stopped == SyncStopped.Restored
        val again = memo.keyId == keyId && !restored
        withContext(io) {
            database.runInTransaction {
                val db = database.openHelper.writableDatabase
                val rows = SyncRows(db)
                // Another vault, or this phone's rows put back from a backup: what the vault holds is not known here.
                if (!again) db.execSQL("DELETE FROM sync_row")
                db.execSQL("UPDATE sync_state SET recording = 1 WHERE id = 1")
                // Joining, what the vault already has under a key is preferred; after a restore, what was restored is.
                rows.noteAll(if (restored) now() else 0)
            }
        }
        memo = when {
            again -> memo.copy(on = true, stopped = null)
            // Restored: each shared setting as this phone holds it is sent as the latest, as the rows are.
            restored -> SyncMemo(on = true, keyId = keyId, clock = memo.clock, settings = sharedNames.associateWith { KeptSetting(RESTORED_TEXT, "0") })
            else -> SyncMemo(on = true, keyId = keyId, clock = memo.clock)
        }
        memo = memo.copy(names = accountNames()?.map(String::lowercase) ?: memo.names)
        looked = true
        save()
        _status.value = SyncStatus(on = true, lastAt = memo.lastAt)
        scope.launch { sync() }
        return Opening.Started
    }

    /** Turns sync off on this phone. Changes go on being noted, so turning it on again sends them. */
    suspend fun pause() = lock.withLock {
        waiting?.cancel()
        memo = memo.copy(on = false)
        save()
        _status.value = SyncStatus(on = false, lastAt = memo.lastAt)
    }

    /** Deletes the account's vault, its files and keys, and forgets it here; this phone's own data stays. */
    suspend fun erase(): Opening = lock.withLock {
        waiting?.cancel()
        try {
            var done = false
            repeat(10) { if (!done) done = vault.delete() }
            if (!done) return@withLock Opening.Failed(SyncProblem.Offline)
        } catch (e: Exception) {
            return@withLock failed(e)
        }
        forgetVault(null)
        Opening.Started
    }

    /** No vault any more, or another one: off, its bookkeeping gone, the key with it. */
    private suspend fun forgetVault(why: SyncStopped?) {
        secrets.set(SecretStore.SYNC_DATA, null)
        withContext(io) {
            database.runInTransaction {
                val db = database.openHelper.writableDatabase
                db.execSQL("UPDATE sync_state SET recording = 0 WHERE id = 1")
                db.execSQL("DELETE FROM sync_row")
                db.execSQL("DELETE FROM sync_outbox")
            }
        }
        memo = SyncMemo(clock = memo.clock, stopped = why)
        save()
        _status.value = SyncStatus(on = false, stopped = why)
    }

    /**
     * Sync's data key for sealing with a new password: for a change ([old], the key the password being changed made),
     * the vault's, held here or opened with it; for a password set by email, only one held for that account here.
     */
    suspend fun dataKeyFor(login: String, old: ByteArray?): ByteArray? = lock.withLock {
        val keyId = memo.keyId
        val mine = keyId?.let { held(it) }
        if (old == null) return@withLock mine?.takeIf { login in memo.names }
        val keys = runCatching { vault.info().keys }.getOrNull() ?: return@withLock null
        if (mine != null && keyId == keys.keyId) return@withLock mine
        if (!keys.current) return@withLock null
        runCatching { Seal.unwrap(old, keys.wrap) }.getOrNull()?.takeIf { Seal.dataKeys(it).keyId == keys.keyId }
    }

    /** A backup put back on this phone: its rows are not what the vault was told, so sync stops until turned on again. */
    private suspend fun tidyAfterRestore() {
        if (!restoredMark.exists()) return
        restoredMark.delete()
        if (memo.keyId == null) return
        memo = memo.copy(on = false, after = 0, settings = emptyMap(), stopped = SyncStopped.Restored)
        save()
        _status.value = SyncStatus(on = false, lastAt = memo.lastAt, stopped = SyncStopped.Restored)
    }

    // A run.

    /** Pulls and sends now, if sync is on; one run at a time. */
    suspend fun sync() = lock.withLock {
        tidyAfterRestore()
        if (!memo.on) return@withLock
        if (!signedIn()) {
            _status.update { it.copy(on = true, busy = false, problem = SyncProblem.SignedOut) }
            return@withLock
        }
        _status.update { it.copy(on = true, busy = true) }
        val problem = try {
            run()
        } catch (e: VaultOffline) {
            SyncProblem.Offline
        } catch (e: VaultRefused) {
            when (e.code) {
                "update_app" -> SyncProblem.UpdateApp
                "clock" -> SyncProblem.Clock
                "full", "too_big" -> SyncProblem.Full
                "signed_out" -> SyncProblem.SignedOut
                "not_found" -> SyncProblem.Unavailable
                "key_changed" -> null.also { forgetVault(SyncStopped.KeyChanged) }
                "no_keys" -> null.also { forgetVault(SyncStopped.Gone) }
                else -> SyncProblem.Failed.also { Log.w(TAG, "sync refused: ${e.code}") }
            }
        } catch (e: Exception) {
            Log.w(TAG, "sync failed", e)
            SyncProblem.Failed
        }
        save()
        _status.value = if (!memo.on) SyncStatus(on = false, lastAt = memo.lastAt, stopped = memo.stopped)
        else SyncStatus(on = true, lastAt = memo.lastAt, problem = problem)
    }

    /** One run: the key, the vault looked at once, then pull and push. Null when all went. */
    private suspend fun run(): SyncProblem? {
        val keyId = memo.keyId ?: return SyncProblem.Failed
        accountNames()?.let { names -> memo = memo.copy(names = names.map(String::lowercase)) }
        var data = held(keyId)
        if (data == null || !looked) {
            val info = vault.info()
            val keys = info.keys
            if (keys == null) {
                forgetVault(SyncStopped.Gone)
                return null
            }
            if (keys.keyId != keyId) {
                forgetVault(SyncStopped.KeyChanged)
                return null
            }
            if (data == null) {
                val wrap = wrapKey()
                if (!info.keyed || wrap == null) return SyncProblem.Password
                if (!keys.current) return SyncProblem.Recovery
                data = runCatching { Seal.unwrap(wrap, keys.wrap) }.getOrNull()?.takeIf { Seal.dataKeys(it).keyId == keyId }
                    ?: return SyncProblem.Password
                secrets.set(SecretStore.SYNC_DATA, Seal.hex(data))
            } else if (!keys.current && info.keyed) {
                // A password set by email on a phone without the key: this one has it, and seals it with the new one.
                reseal(data, keys)
            }
            looked = true
        }
        if (schema == 0) schema = withContext(io) { database.openHelper.readableDatabase.version }
        val keys = Seal.dataKeys(data)
        val clock = HlcClock(device(), memo.clock)
        try {
            if (!pull(keys, clock)) return SyncProblem.UpdateApp
            push(keys, clock)
        } finally {
            memo = memo.copy(clock = clock.last?.toString())
        }
        memo = memo.copy(lastAt = now())
        return null
    }

    /** A row from the vault, opened. */
    private class Opened(val table: String, val key: String, val hlc: String, val row: JsonObject?)

    /** Pulls everything after the last place read; false when the vault holds a newer database's rows. */
    private suspend fun pull(keys: Seal.DataKeys, clock: HlcClock): Boolean {
        var after = memo.after
        var safe = after
        var held = mutableListOf<Opened>()
        var whole: HashSet<String>? = null
        val touched = HashSet<String>()
        val settingsIn = HashMap<String, Any?>()
        val merges = mutableListOf<Pair<String, String>>()
        while (true) {
            val page = vault.pull(after, keys.keyId, pullLimit)
            if (page.schema > schema) return false
            if (page.reset) {
                // Deletions this phone missed were let go of: everything again, and what the vault no longer has goes.
                after = 0
                safe = 0
                whole = HashSet()
                held = mutableListOf()
                continue
            }
            val opened = page.changes.mapNotNull { c ->
                clock.seen(c.hlc)
                open(keys, c)
            }
            whole?.let { w -> opened.forEach { w.add(it.table + SEP2 + it.key) } }
            val settings = opened.filter { it.table == SETTING }
            takeSettings(settings, settingsIn, merges)
            val rows = opened.filter { it.table != SETTING }
            held = withContext(io) { applyPage(rows, held, touched) }
            after = page.next
            if (held.isEmpty()) safe = after
            if (!page.more) {
                whole?.let { w -> withContext(io) { dropMissing(w, touched) } }
                memo = memo.copy(after = after)
                break
            }
            memo = memo.copy(after = safe)
            save()
        }
        putSettings(settingsIn)
        merges.forEach { (from, to) -> withContext(io) { mergeThreads(from, to) } }
        if (touched.isNotEmpty()) changed(touched)
        return true
    }

    private fun open(keys: Seal.DataKeys, c: VaultChange): Opened? = try {
        val payload = json.parseToJsonElement(Seal.openRow(keys.row, c.slot, c.blob).toString(Charsets.UTF_8)).jsonObject
        val table = (payload["t"] as JsonPrimitive).content
        val key = (payload["k"] as JsonPrimitive).content
        // A row is only ever what its slot names: one moved to another slot does not open as it.
        if (Seal.slotOf(keys.slot, table, key) != c.slot) null
        else Opened(table, key, c.hlc, if ((payload["d"] as? JsonPrimitive)?.booleanOrNull == true) null else payload["r"] as? JsonObject)
    } catch (e: Exception) {
        Log.w(TAG, "a row did not open", e)
        null
    }

    /**
     * Puts a page's rows in, in one transaction that notes none of them, with the rows held from earlier pages whose
     * parent had not come. Returns those still waiting for a parent.
     */
    private fun applyPage(rows: List<Opened>, held: List<Opened>, touched: MutableSet<String>): MutableList<Opened> {
        val waiting = mutableListOf<Opened>()
        database.runInTransaction {
            val db = database.openHelper.writableDatabase
            val r = SyncRows(db)
            db.execSQL("PRAGMA defer_foreign_keys = ON")
            db.execSQL("UPDATE sync_state SET applying = 1 WHERE id = 1")
            val all = held + rows
            val byKey = HashMap<String, Opened>()
            for (o in all) {
                if (!r.knows(o.table)) continue
                val mine = r.clock(o.table, o.key)
                if (mine != null && o.hlc <= mine) continue
                // A change here not yet sent, made after the vault's, stands; it is sent at the end of the run.
                val at = r.changedAt(o.table, o.key)
                if (at != null && at > Hlc.msOf(o.hlc)) continue
                if (o.row == null) r.delete(o.table, o.key) else r.put(o.table, o.key, o.row)
                r.setClock(o.table, o.key, o.hlc)
                r.sent(o.table, o.key)
                byKey[o.table + SEP2 + o.key] = o
                touched.add(o.table)
            }
            r.takeOrphans().forEach { (table, key) -> byKey[table + SEP2 + key]?.let(waiting::add) }
            db.execSQL("UPDATE sync_state SET applying = 0 WHERE id = 1")
        }
        return waiting
    }

    /** After a pull from the beginning: rows the vault no longer holds, and this phone has not changed since, go. */
    private fun dropMissing(whole: Set<String>, touched: MutableSet<String>) {
        database.runInTransaction {
            val db = database.openHelper.writableDatabase
            val r = SyncRows(db)
            db.execSQL("UPDATE sync_state SET applying = 1 WHERE id = 1")
            for ((table, key) in r.clocked()) {
                if (table + SEP2 + key in whole || r.changedAt(table, key) != null) continue
                if (r.knows(table)) r.delete(table, key)
                r.dropClock(table, key)
                touched.add(table)
            }
            db.execSQL("UPDATE sync_state SET applying = 0 WHERE id = 1")
        }
    }

    /** The account's settings from the vault, each the later of the two; one changed here and not yet sent stands. */
    private suspend fun takeSettings(rows: List<Opened>, into: MutableMap<String, Any?>, merges: MutableList<Pair<String, String>>) {
        if (rows.isEmpty()) return
        val here = sharedSettings()
        var kept = memo.settings
        for (o in rows) {
            if (o.key !in sharedNames) continue
            val was = kept[o.key]
            if (was != null && o.hlc <= was.hlc) continue
            // As it stands here now, with what earlier pages of this pull put in.
            val current = if (o.key in into) into[o.key]?.let(::textOf) else here[o.key]?.let(::textOf)
            if (was != null && current != was.text) continue
            val text = (o.row?.get("v") as? JsonObject)?.toString()
            val value = text?.let(::valueOf)
            if (o.row != null && value == null) continue
            // The account keeps one conversation with 蓮寶: this phone's is joined to it, nothing deleted.
            if (o.key == MAIN_THREAD) {
                val mine = (if (MAIN_THREAD in into) into[MAIN_THREAD] else here[MAIN_THREAD]) as? String
                if (!mine.isNullOrEmpty() && value is String && value.isNotEmpty() && mine != value) merges += mine to value
            }
            into[o.key] = value
            kept = kept + (o.key to KeptSetting(text, o.hlc))
        }
        memo = memo.copy(settings = kept)
    }

    /** This phone's conversation with 蓮寶 joined to the account's: its messages moved over, sent as changes made here. */
    private fun mergeThreads(from: String, to: String) {
        database.runInTransaction {
            val db = database.openHelper.writableDatabase
            val there = db.query("SELECT 1 FROM chat_thread WHERE id = ?", arrayOf(to)).use { it.moveToFirst() }
            if (!there) return@runInTransaction
            db.execSQL("UPDATE chat_message SET threadId = ? WHERE threadId = ?", arrayOf(to, from))
            db.execSQL("DELETE FROM chat_thread WHERE id = ?", arrayOf(from))
        }
    }

    private class Going(val noted: SyncRows.Noted?, val setting: String?, val text: String?, val sent: Sent)

    /** Sends what changed here, a pack at a time, until nothing is waiting. */
    private suspend fun push(keys: Seal.DataKeys, clock: HlcClock) {
        val passed = HashSet<String>()
        var settingsDone = false
        // A row changed again while it was being sent goes again; a run stops after so many packs all the same.
        repeat(MAX_PACKS) {
            val going = mutableListOf<Going>()
            var chars = 0
            if (!settingsDone) {
                settingsDone = true
                val here = sharedSettings()
                for (name in sharedNames) {
                    val text = here[name]?.let(::textOf)
                    val was = memo.settings[name]
                    if (text == was?.text) continue
                    val payload = buildJsonObject {
                        put("t", SETTING)
                        put("k", name)
                        if (text == null) put("d", true) else put("r", buildJsonObject { put("v", json.parseToJsonElement(text)) })
                    }
                    going += seal(keys, clock, SETTING, name, payload, text == null, now()).let { Going(null, name, text, it) }
                }
            }
            withContext(io) {
                database.runInTransaction {
                    val r = SyncRows(database.openHelper.writableDatabase)
                    for (n in r.noted(PUSH_ROWS * 2)) {
                        if (going.size >= PUSH_ROWS || chars >= PUSH_CHARS) break
                        if (n.table + SEP2 + n.key in passed) continue
                        if (!r.knows(n.table)) {
                            r.sent(n.table, n.key, n.at)
                            continue
                        }
                        val row = r.read(n.table, n.key)
                        if (r.unfinished(n.table, row)) {
                            passed += n.table + SEP2 + n.key
                            continue
                        }
                        val payload = buildJsonObject {
                            put("t", n.table)
                            put("k", n.key)
                            if (row == null) put("d", true) else put("r", row)
                        }
                        // Stamped when it was made, so the later of two changes stands, not the later of two syncs.
                        val sent = seal(keys, clock, n.table, n.key, payload, row == null, if (n.at > 0) n.at else now())
                        if (sent.blob.length > MAX_BLOB) {
                            passed += n.table + SEP2 + n.key
                            Log.w(TAG, "a row too long to send: ${n.table}")
                            continue
                        }
                        chars += sent.blob.length
                        going += Going(n, null, null, sent)
                    }
                }
            }
            if (going.isEmpty()) return
            val answer = vault.push(Seal.b64url(Seal.randomBytes(12)), schema, keys.keyId, going.map { it.sent })
            withContext(io) {
                database.runInTransaction {
                    val r = SyncRows(database.openHelper.writableDatabase)
                    for (g in going) {
                        val n = g.noted ?: continue
                        // Kept, or a later version is in the vault and comes with the next pull: either way it went.
                        r.sent(n.table, n.key, n.at)
                        if (g.sent.slot !in answer.stale) r.setClock(n.table, n.key, g.sent.hlc)
                    }
                }
            }
            var kept = memo.settings
            for (g in going) {
                val name = g.setting ?: continue
                if (g.sent.slot !in answer.stale) kept = kept + (name to KeptSetting(g.text, g.sent.hlc))
            }
            memo = memo.copy(settings = kept, clock = clock.last?.toString())
            save()
        }
    }

    private fun seal(keys: Seal.DataKeys, clock: HlcClock, table: String, key: String, payload: JsonObject, deleted: Boolean, at: Long): Sent {
        val slot = Seal.slotOf(keys.slot, table, key)
        return Sent(slot, clock.next(at).toString(), deleted, Seal.sealRowSmall(keys.row, slot, payload.toString().toByteArray(Charsets.UTF_8)))
    }

    private fun failed(e: Exception): Opening = when (e) {
        is VaultOffline -> Opening.Failed(SyncProblem.Offline)
        // An account from before login keys moves on when its password is given once more.
        is VaultRefused if e.code == "update_login" -> Opening.Password
        // A service from before sync.
        is VaultRefused if e.code == "not_found" -> Opening.Failed(SyncProblem.Unavailable)
        is VaultRefused -> Opening.Failed(if (e.code == "signed_out") SyncProblem.SignedOut else SyncProblem.Failed, e.message?.takeIf { it.isNotBlank() })
        else -> Opening.Failed(SyncProblem.Failed).also { Log.w(TAG, "could not open sync", e) }
    }

    private fun read(): SyncMemo = runCatching { json.decodeFromString(SyncMemo.serializer(), file.readText()) }.getOrDefault(SyncMemo())

    private fun save() {
        dir.mkdirs()
        val part = File(dir, "state.json.part")
        part.writeText(json.encodeToString(SyncMemo.serializer(), memo))
        check(part.renameTo(file)) { "could not keep sync's state" }
    }

    companion object {
        private const val TAG = "LotusSync"
        /** The settings' rows in the vault: a table no database has, named so (sync/README.md). */
        const val SETTING = "setting"
        const val MAIN_THREAD = "assistant.main_thread"
        /** Left in sync's folder by a restore, so sync stops before the restored rows are taken for the vault's. */
        const val RESTORED = "restored"
        private const val SEP2 = '\u001e'
        private const val PUSH_ROWS = 400
        private const val PUSH_CHARS = 3_000_000
        private const val MAX_BLOB = 350_000
        private const val MAX_PACKS = 50

        /** A setting's text after a restore, matching nothing: what this phone holds is taken as changed here. */
        private const val RESTORED_TEXT = "\u0000restored"

        /** A setting's value as the vault carries it: its kind and value, e.g. {"b":true}. */
        fun textOf(v: Any): String? = when (v) {
            is String -> buildJsonObject { put("s", v) }
            is Boolean -> buildJsonObject { put("b", v) }
            is Int -> buildJsonObject { put("i", v) }
            is Long -> buildJsonObject { put("l", v) }
            is Float -> buildJsonObject { put("f", v) }
            else -> null
        }?.toString()

        fun valueOf(text: String): Any? {
            val o = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: return null
            val (kind, v) = o.entries.singleOrNull() ?: return null
            val p = v as? JsonPrimitive ?: return null
            return when (kind) {
                "s" -> p.content.takeIf { p.isString }
                "b" -> p.booleanOrNull
                "i" -> p.intOrNull
                "l" -> p.longOrNull
                "f" -> p.floatOrNull
                else -> null
            }
        }
    }
}
