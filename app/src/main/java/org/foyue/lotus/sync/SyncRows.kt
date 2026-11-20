package org.foyue.lotus.sync

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import org.foyue.lotus.data.SyncSchema

/**
 * The synced tables as the vault carries them (sync/README.md): a row is its columns as SQLite holds them, named by its
 * table and key (parts joined by U+001F). Every call here runs inside the engine's transaction on [db].
 */
internal class SyncRows(private val db: SupportSQLiteDatabase) {
    private val tables = SyncSchema.TABLES.associateBy { it.table }
    private val columns = HashMap<String, Set<String>>()

    fun knows(table: String) = table in tables

    private fun table(name: String) = tables[name] ?: error("not a synced table: $name")

    private fun whereOf(t: SyncSchema.Synced) = t.key.joinToString(" AND ") { "\"$it\" = ?" }

    private fun partsOf(t: SyncSchema.Synced, key: String): Array<String> {
        val parts = key.split(SEP)
        require(parts.size == t.key.size) { "a key of ${t.table} has ${t.key.size} parts" }
        return parts.toTypedArray()
    }

    private fun columnsOf(table: String): Set<String> = columns.getOrPut(table) {
        db.query("PRAGMA table_info(\"$table\")").use { c ->
            val name = c.getColumnIndexOrThrow("name")
            buildSet { while (c.moveToNext()) add(c.getString(name)) }
        }
    }

    /** The row as it stands, or null when it is not here (a deletion to pass on). */
    fun read(table: String, key: String): JsonObject? {
        val t = table(table)
        return db.query("SELECT * FROM \"$table\" WHERE ${whereOf(t)}", partsOf(t, key)).use { c ->
            if (!c.moveToFirst()) null else JsonObject((0 until c.columnCount).associate { c.getColumnName(it) to valueOf(c, it) })
        }
    }

    private fun valueOf(c: Cursor, i: Int): JsonElement = when (c.getType(i)) {
        Cursor.FIELD_TYPE_NULL -> JsonNull
        Cursor.FIELD_TYPE_INTEGER -> JsonPrimitive(c.getLong(i))
        Cursor.FIELD_TYPE_FLOAT -> JsonPrimitive(c.getDouble(i))
        Cursor.FIELD_TYPE_STRING -> JsonPrimitive(c.getString(i))
        else -> error("a blob in a synced table")
    }

    /**
     * Puts another device's version of a row: what is here is updated in place (never replaced, which would delete it
     * and take its tags and ticks with it), else it is inserted. Columns this database does not have are passed over.
     * A sitting's count is never taken as it is: it is the sum of its parts, here as anywhere.
     */
    fun put(table: String, key: String, row: JsonObject) {
        val t = table(table)
        val parts = partsOf(t, key)
        val known = columnsOf(table)
        val values = ContentValues()
        for ((c, v) in row) if (c in known && c !in t.key) values.putJson(c, v)
        if (table == "recitation_session") values.remove("count")
        val here = if (values.size() > 0) {
            db.update(table, SQLiteDatabase.CONFLICT_NONE, values, whereOf(t), parts) > 0
        } else {
            db.query("SELECT 1 FROM \"$table\" WHERE ${whereOf(t)}", parts).use { it.moveToFirst() }
        }
        if (!here) {
            t.key.forEachIndexed { i, c -> values.put(c, parts[i]) }
            if (table == "recitation_session") values.put("count", 0)
            db.insert(table, SQLiteDatabase.CONFLICT_ABORT, values)
        }
        recount(table, parts)
    }

    fun delete(table: String, key: String) {
        val t = table(table)
        val parts = partsOf(t, key)
        db.delete(table, whereOf(t), parts)
        recount(table, parts)
    }

    /** A sitting's count, after its row or one of its parts came from another device. */
    private fun recount(table: String, parts: Array<String>) {
        val session = when (table) {
            "recitation_session", "recitation_part" -> parts[0]
            else -> return
        }
        db.execSQL(
            "UPDATE recitation_session SET count = COALESCE((SELECT SUM(count) FROM recitation_part WHERE session = ?), 0) WHERE id = ?",
            arrayOf(session, session),
        )
    }

    private fun ContentValues.putJson(column: String, v: JsonElement) {
        val p = v as? JsonPrimitive
        when {
            v is JsonNull || p == null -> putNull(column)
            p.isString -> put(column, p.content)
            else -> p.longOrNull?.let { put(column, it) } ?: p.doubleOrNull?.let { put(column, it) } ?: put(column, p.content)
        }
    }

    /** The clock of the version of a row this phone last sent or took, or null. */
    fun clock(table: String, key: String): String? =
        db.query("SELECT hlc FROM sync_row WHERE tbl = ? AND key = ?", arrayOf(table, key)).use { if (it.moveToFirst()) it.getString(0) else null }

    fun setClock(table: String, key: String, hlc: String) =
        db.execSQL("INSERT OR REPLACE INTO sync_row (tbl, key, hlc) VALUES (?, ?, ?)", arrayOf(table, key, hlc))

    fun dropClock(table: String, key: String) = db.execSQL("DELETE FROM sync_row WHERE tbl = ? AND key = ?", arrayOf(table, key))

    /** When this phone changed a row it has not sent yet (0: there before sync, sent but never preferred), or null. */
    fun changedAt(table: String, key: String): Long? =
        db.query("SELECT at FROM sync_outbox WHERE tbl = ? AND key = ?", arrayOf(table, key)).use { if (it.moveToFirst()) it.getLong(0) else null }

    /** Lets go of a change noted, only as it was when read ([at]) if given: one made since is still to be sent. */
    fun sent(table: String, key: String, at: Long? = null) {
        if (at == null) db.execSQL("DELETE FROM sync_outbox WHERE tbl = ? AND key = ?", arrayOf(table, key))
        else db.execSQL("DELETE FROM sync_outbox WHERE tbl = ? AND key = ? AND at = ?", arrayOf<Any>(table, key, at))
    }

    data class Noted(val table: String, val key: String, val at: Long)

    /** The changes waiting to be sent, earliest first. */
    fun noted(limit: Int): List<Noted> = db.query("SELECT tbl, key, at FROM sync_outbox ORDER BY at, tbl, key LIMIT $limit").use { c ->
        buildList { while (c.moveToNext()) add(Noted(c.getString(0), c.getString(1), c.getLong(2))) }
    }

    /**
     * Notes every row the vault has not had from this phone, so it is sent: at [at], 0 for a phone joining a vault
     * (what the vault already holds under the same key is preferred), now after a restore (what was restored is).
     */
    fun noteAll(at: Long) {
        for (t in SyncSchema.TABLES) {
            val key = t.key.joinToString(" || char(31) || ") { "x.\"$it\"" }
            db.execSQL(
                "INSERT ${if (at == 0L) "OR IGNORE" else "OR REPLACE"} INTO sync_outbox (tbl, key, at) " +
                    "SELECT '${t.table}', $key, $at FROM \"${t.table}\" x " +
                    "WHERE NOT EXISTS (SELECT 1 FROM sync_row r WHERE r.tbl = '${t.table}' AND r.key = $key)",
            )
        }
    }

    /** Every row the vault is known to hold a version of, for a pull that starts again from the beginning. */
    fun clocked(): List<Pair<String, String>> = db.query("SELECT tbl, key FROM sync_row").use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
    }

    /**
     * Rows whose parent is not here (a tag before its record, a message before its conversation), taken out again and
     * named, so the transaction can end; they are put back once the parent has come.
     */
    fun takeOrphans(): List<Pair<String, String>> {
        val astray = db.query("PRAGMA foreign_key_check").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) }
        }
        return astray.mapNotNull { (table, rowid) ->
            val t = tables[table] ?: return@mapNotNull null
            val key = db.query("SELECT ${t.key.joinToString(" || char(31) || ") { "\"$it\"" }} FROM \"$table\" WHERE rowid = ?", arrayOf(rowid)).use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: return@mapNotNull null
            db.execSQL("DELETE FROM \"$table\" WHERE rowid = ?", arrayOf(rowid))
            dropClock(table, key)
            table to key
        }
    }

    /** Whether a message is still being written: sent once it is finished. */
    fun unfinished(table: String, row: JsonObject?): Boolean =
        table == "chat_message" && (row?.get("status") as? JsonPrimitive)?.content == "Streaming"

    companion object {
        const val SEP = '\u001f'
    }
}
