package org.foyue.lotus.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.security.SecureRandom

// What sync keeps in the database (docs/SYNC.md). Changes are not noted by the code that makes them but by triggers
// on each table, so every way of writing (the journal, 蓮寶's tools, the counter, a restore) is noted, and one added
// later cannot be missed. Room knows nothing of triggers, so they are made again, if missing, whenever the database
// opens: an automatic migration that rebuilds a table drops its triggers with it.

/** A row changed while sync records: its table, its key (parts joined by U+001F), and when, in ms. One per row. */
@Entity(tableName = "sync_outbox", primaryKeys = ["tbl", "key"])
data class SyncOutbox(val tbl: String, val key: String, val at: Long)

/** The clock (HLC) of each row's last version, as this phone sent it or took it from the vault. */
@Entity(tableName = "sync_row", primaryKeys = ["tbl", "key"])
data class SyncRow(val tbl: String, val key: String, val hlc: String)

/**
 * One row (id 1): whether changes are being noted ([recording], only while sync is on), whether the vault's are
 * being put in ([applying], so they are not noted and sent back), and this phone's id ([device]), set at every open
 * from a file that never goes into a backup, so a phone restored from another's backup is still itself.
 */
@Entity(tableName = "sync_state")
data class SyncState(@PrimaryKey val id: Int = 1, val recording: Boolean = false, val applying: Boolean = false, val device: String)

/**
 * One phone's share of a sitting's count. A sitting's [RecitationSession.count] is the sum of its parts, and each part
 * is written by its own phone alone, so two phones counting or correcting the same sitting at once lose nothing when
 * they meet. The parts follow the counter by trigger; counts from before sync are the part of [SyncSchema.BEFORE].
 */
@Entity(tableName = "recitation_part", primaryKeys = ["session", "device"])
data class RecitationPart(val session: String, val device: String, val count: Int)

@Dao
interface SyncDao {
    @Query("SELECT * FROM sync_state WHERE id = 1")
    suspend fun state(): SyncState?

    @Query("UPDATE sync_state SET recording = :on WHERE id = 1")
    suspend fun record(on: Boolean)

    @Query("SELECT * FROM sync_outbox ORDER BY at, tbl, key")
    suspend fun outbox(): List<SyncOutbox>

    /** How many changes wait to be sent, so a write is followed by a sync a moment later. */
    @Query("SELECT COUNT(*) FROM sync_outbox")
    fun waiting(): Flow<Int>

    @Query("SELECT * FROM recitation_part WHERE session = :session ORDER BY device")
    suspend fun parts(session: String): List<RecitationPart>

    /** Sittings whose count is not the sum of their parts: none, ever; a test of the triggers. */
    @Query(
        "SELECT COUNT(*) FROM recitation_session s WHERE s.count != " +
            "COALESCE((SELECT SUM(p.count) FROM recitation_part p WHERE p.session = s.id), 0)",
    )
    suspend fun partsAstray(): Int
}

object SyncSchema {
    /** The device of every count made before sync: never written again, so no two phones write it differently. */
    const val BEFORE = "0000000000000000"

    /** A table that syncs and the columns of its key, in order. */
    class Synced(val table: String, val key: List<String>)

    val TABLES = listOf(
        Synced("record", listOf("id")),
        Synced("record_tag", listOf("recordId", "tag")),
        Synced("record_done", listOf("recordId", "day")),
        Synced("record_skip", listOf("recordId", "day")),
        Synced("category", listOf("id")),
        Synced("sticker", listOf("id")),
        Synced("memory", listOf("id")),
        Synced("chat_thread", listOf("id")),
        Synced("chat_message", listOf("id")),
        Synced("reading_position", listOf("articleId")),
        Synced("reading_day", listOf("day", "articleId")),
        Synced("recitation_session", listOf("id")),
        Synced("recitation_part", listOf("session", "device")),
    )

    /** Now, in ms, as SQLite on every Android this app runs on can say it. */
    private const val NOW = "CAST((julianday('now') - 2440587.5) * 86400000.0 AS INTEGER)"
    private const val RECORDING = "COALESCE((SELECT recording AND NOT applying FROM sync_state WHERE id = 1), 0)"
    private const val NOT_APPLYING = "COALESCE((SELECT applying FROM sync_state WHERE id = 1), 0) = 0"
    private const val DEVICE = "COALESCE((SELECT device FROM sync_state WHERE id = 1), '$BEFORE')"

    private fun keyOf(row: String, columns: List<String>) = columns.joinToString(" || char(31) || ") { "$row.$it" }

    private fun note(table: String, key: String) = "INSERT OR REPLACE INTO sync_outbox (tbl, key, at) VALUES ('$table', $key, $NOW);"

    fun triggers(): List<String> = TABLES.flatMap { t ->
        val old = keyOf("OLD", t.key)
        val new = keyOf("NEW", t.key)
        listOf(
            "CREATE TRIGGER IF NOT EXISTS sync_${t.table}_ins AFTER INSERT ON ${t.table} WHEN $RECORDING BEGIN ${note(t.table, new)} END",
            // A key changed (a completion handed on to the record that carries a repeat on) is the old row gone.
            "CREATE TRIGGER IF NOT EXISTS sync_${t.table}_upd AFTER UPDATE ON ${t.table} WHEN $RECORDING BEGIN ${note(t.table, old)} ${note(t.table, new)} END",
            "CREATE TRIGGER IF NOT EXISTS sync_${t.table}_del AFTER DELETE ON ${t.table} WHEN $RECORDING BEGIN ${note(t.table, old)} END",
        )
    } + listOf(
        // This phone's part follows every change to a sitting's count, in the same statement, whoever makes it.
        "CREATE TRIGGER IF NOT EXISTS part_ins AFTER INSERT ON recitation_session WHEN $NOT_APPLYING AND NEW.count != 0 BEGIN " +
            "INSERT OR IGNORE INTO recitation_part (session, device, count) VALUES (NEW.id, $DEVICE, 0); " +
            "UPDATE recitation_part SET count = count + NEW.count WHERE session = NEW.id AND device = $DEVICE; END",
        "CREATE TRIGGER IF NOT EXISTS part_upd AFTER UPDATE OF count ON recitation_session WHEN $NOT_APPLYING AND NEW.count != OLD.count BEGIN " +
            "INSERT OR IGNORE INTO recitation_part (session, device, count) VALUES (NEW.id, $DEVICE, 0); " +
            "UPDATE recitation_part SET count = count + (NEW.count - OLD.count) WHERE session = NEW.id AND device = $DEVICE; END",
        "CREATE TRIGGER IF NOT EXISTS part_del AFTER DELETE ON recitation_session WHEN $NOT_APPLYING BEGIN " +
            "DELETE FROM recitation_part WHERE session = OLD.id; END",
    )

    /** The state's one row, with [device], and every trigger: done at each open, changing nothing that is there. */
    fun install(db: SupportSQLiteDatabase, device: String) {
        db.execSQL("INSERT OR IGNORE INTO sync_state (id, recording, applying, device) VALUES (1, 0, 0, ?)", arrayOf(device))
        db.execSQL("UPDATE sync_state SET device = ?, applying = 0 WHERE id = 1", arrayOf(device))
        triggers().forEach(db::execSQL)
    }

    /** Version 12: every count so far becomes the part of [BEFORE], so each sitting is the sum of its parts from the start. */
    fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO sync_state (id, recording, applying, device) VALUES (1, 0, 0, '$BEFORE')")
        db.execSQL("INSERT OR IGNORE INTO recitation_part (session, device, count) SELECT id, '$BEFORE', count FROM recitation_session WHERE count != 0")
        triggers().forEach(db::execSQL)
    }

    /**
     * Puts the state and the triggers in place when the database is made and whenever it opens. [device] is asked for
     * then, on the database's own thread, as it reads a file.
     */
    fun callback(device: () -> String) = object : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) = install(db, device())
        override fun onOpen(db: SupportSQLiteDatabase) = install(db, device())
    }
}

/** This phone's id for sync: 16 hex, made once and kept where no backup takes it, so a restored phone stays itself. */
object SyncDevice {
    fun id(context: Context): String = id(File(context.noBackupFilesDir, "sync-device"))

    /** Where the engine keeps what is this phone's alone (`SyncEngine`): never in a backup either. */
    fun dir(context: Context): File = File(context.noBackupFilesDir, "sync")

    /**
     * A backup was put back: sync stops before its rows are taken for what the vault was told ([org.foyue.lotus.sync.SyncEngine]).
     */
    fun restored(context: Context) {
        val dir = dir(context).apply { mkdirs() }
        File(dir, org.foyue.lotus.sync.SyncEngine.RESTORED).writeText("1")
    }

    @Synchronized
    fun id(file: File): String {
        file.takeIf { it.exists() }?.readText()?.trim()?.takeIf { Regex("^[0-9a-f]{16}$").matches(it) && it != SyncSchema.BEFORE }?.let { return it }
        val made = generateSequence { ByteArray(8).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it.toInt() and 0xff) } }
            .first { it != SyncSchema.BEFORE }
        file.parentFile?.mkdirs()
        val part = File(file.parentFile, file.name + ".part")
        part.writeText(made)
        check(part.renameTo(file)) { "could not keep the device id" }
        return made
    }
}
