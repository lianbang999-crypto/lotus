package org.foyue.lotus.sync

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSink
import org.foyue.lotus.ask.LenientJson
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

// The account's vault on the service (server/README.md, Accounts and sync): sealed rows it cannot open. An interface,
// so the engine's tests can put a vault of their own behind it.

/** The data key as the vault keeps it: sealed with the password's key and with the recovery code's. */
data class VaultKeys(val wrap: String, val rwrap: String?, val keyId: String, val current: Boolean)

/**
 * Whether the account may keep a vault ([keyed]: on login keys), its keys if it has one, the newest database it has seen,
 * and its files: the bytes kept, the bytes it may keep, and the largest one file may be.
 */
data class VaultInfo(
    val keyed: Boolean,
    val keys: VaultKeys?,
    val schema: Int,
    val fileBytes: Long = 0,
    val fileRoom: Long = 5L shl 30,
    val fileLargest: Long = 64L shl 20,
)

data class VaultChange(val seq: Long, val slot: String, val hlc: String, val deleted: Boolean, val blob: String)

data class Pulled(val changes: List<VaultChange>, val next: Long, val more: Boolean, val schema: Int, val reset: Boolean)

/** One row as it is sent: its slot, clock and sealed blob. */
data class Sent(val slot: String, val hlc: String, val deleted: Boolean, val blob: String)

/** What the vault did with a pack: rows it kept a later version of come back in [stale]. */
data class Pushed(val stale: Set<String>, val schema: Int)

/** No answer from the service. */
class VaultOffline(cause: Throwable? = null) : Exception(cause)

/** The service's no, by its code (`update_app`, `clock`, `key_changed`, `no_keys`, `taken`, `changed`, `full`, `signed_out`…). */
class VaultRefused(val code: String, message: String, val keys: VaultKeys? = null) : Exception(message)

interface Vault {
    suspend fun info(): VaultInfo

    /** Makes the vault's keys ([replaces] null) or seals the same key again, replacing the sealing named. */
    suspend fun keys(wrap: String, rwrap: String?, keyId: String, replaces: String?)

    suspend fun push(id: String, schema: Int, keyId: String, changes: List<Sent>): Pushed

    suspend fun pull(after: Long, keyId: String, limit: Int): Pulled

    /** Empties the vault, its files and keys; false while files are still being let go of (ask again). */
    suspend fun delete(): Boolean

    /**
     * Keeps a sealed file under [id] ([size] its sealed length, [write] writing it), unless the vault holds it already:
     * true then, and nothing was sent. `full` when the account's room is used, `too_big` for one file too large.
     */
    suspend fun putFile(id: String, keyId: String, size: Long, write: (OutputStream) -> Unit): Boolean

    /** Hands the sealed file [id] to [read]; `not_found` when the vault has none. */
    suspend fun getFile(id: String, read: (InputStream) -> Unit)

    /** Whether the vault holds the file [id], asked without fetching it. */
    suspend fun hasFile(id: String): Boolean

    suspend fun deleteFile(id: String)
}

/** The project's service, as this install and the signed-in account (the session is added by `AccountSession`). */
class ServiceVault(
    private val http: OkHttpClient,
    private val baseUrl: String,
    private val install: suspend () -> String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : Vault {
    override suspend fun info(): VaultInfo {
        val o = send("GET", "", null)
        val usage = o["usage"] as? JsonObject
        val limits = o["limits"] as? JsonObject
        fun long(from: JsonObject?, k: String) = (from?.get(k) as? JsonPrimitive)?.longOrNull
        return VaultInfo(
            keyed = o.bool("keyed") == true,
            keys = (o["keys"] as? JsonObject)?.let(::keysOf),
            schema = (o["schema"] as? JsonPrimitive)?.intOrNull ?: 0,
            fileBytes = long(usage, "fileBytes") ?: 0,
            fileRoom = long(limits, "fileBytes") ?: (5L shl 30),
            fileLargest = long(limits, "fileSize") ?: (64L shl 20),
        )
    }

    override suspend fun keys(wrap: String, rwrap: String?, keyId: String, replaces: String?) {
        send("POST", "/keys", buildJsonObject {
            put("wrap", wrap)
            put("keyId", keyId)
            if (rwrap != null) put("rwrap", rwrap)
            if (replaces != null) put("replaces", replaces)
        })
    }

    override suspend fun push(id: String, schema: Int, keyId: String, changes: List<Sent>): Pushed {
        val o = send("POST", "/push", buildJsonObject {
            put("id", id)
            put("schema", schema)
            put("key", keyId)
            putJsonArray("changes") {
                changes.forEach { c ->
                    addJsonObject {
                        put("slot", c.slot)
                        put("hlc", c.hlc)
                        if (c.deleted) put("deleted", true)
                        put("blob", c.blob)
                    }
                }
            }
        })
        val stale = (o["stale"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.toSet()
        return Pushed(stale, (o["schema"] as? JsonPrimitive)?.intOrNull ?: schema)
    }

    override suspend fun pull(after: Long, keyId: String, limit: Int): Pulled {
        val o = send("GET", "/pull?after=$after&limit=$limit&key=${keyId}", null)
        val changes = (o["changes"] as? JsonArray).orEmpty().map { e ->
            val c = e as JsonObject
            VaultChange(
                seq = (c["seq"] as JsonPrimitive).longOrNull ?: 0,
                slot = (c["slot"] as JsonPrimitive).content,
                hlc = (c["hlc"] as JsonPrimitive).content,
                deleted = c.bool("deleted") == true,
                blob = (c["blob"] as JsonPrimitive).content,
            )
        }
        return Pulled(
            changes = changes,
            next = (o["next"] as? JsonPrimitive)?.longOrNull ?: after,
            more = o.bool("more") == true,
            schema = (o["schema"] as? JsonPrimitive)?.intOrNull ?: 0,
            reset = o.bool("reset") == true,
        )
    }

    override suspend fun delete(): Boolean = send("DELETE", "", null).bool("done") == true

    override suspend fun putFile(id: String, keyId: String, size: Long, write: (OutputStream) -> Unit): Boolean {
        val body = object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()
            override fun contentLength() = size

            // Sealed as it goes: a photo is never held whole. Once only, so a retry never sends half of one again.
            override fun isOneShot() = true

            override fun writeTo(sink: BufferedSink) {
                val out = sink.outputStream()
                write(out)
                out.flush()
            }
        }
        return call("PUT", "/file/$id", body, mapOf("x-lotus-key" to keyId)) { answer(it).bool("there") == true }
    }

    override suspend fun getFile(id: String, read: (InputStream) -> Unit) {
        call("GET", "/file/$id", null, emptyMap()) { r ->
            if (!r.isSuccessful) answer(r)
            r.body.byteStream().use(read)
        }
    }

    // Only the answer's head is read: the file itself is left unfetched.
    override suspend fun hasFile(id: String): Boolean = call("GET", "/file/$id", null, emptyMap()) { r ->
        when {
            r.isSuccessful -> true
            r.code == 404 -> false
            else -> answer(r).let { false }
        }
    }

    override suspend fun deleteFile(id: String) {
        call("DELETE", "/file/$id", null, emptyMap(), ::answer)
    }

    private fun JsonObject.bool(k: String) = (this[k] as? JsonPrimitive)?.booleanOrNull

    private fun keysOf(k: JsonObject): VaultKeys? {
        val wrap = (k["wrap"] as? JsonPrimitive)?.contentOrNull ?: return null
        val keyId = (k["keyId"] as? JsonPrimitive)?.contentOrNull ?: return null
        return VaultKeys(wrap, (k["rwrap"] as? JsonPrimitive)?.contentOrNull, keyId, k.bool("current") == true)
    }

    private suspend fun send(method: String, path: String, body: JsonObject?): JsonObject =
        call(method, path, body?.toString()?.toRequestBody("application/json".toMediaType()), emptyMap(), ::answer)

    private suspend fun <T> call(method: String, path: String, body: RequestBody?, headers: Map<String, String>, use: (Response) -> T): T {
        val token = try {
            install()
        } catch (e: Exception) {
            throw VaultOffline(e)
        }
        return withContext(io) {
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/vault" + path)
                .header("Authorization", "Bearer $token")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .method(method, body)
                .build()
            try {
                http.newCall(request).execute().use(use)
            } catch (e: IOException) {
                throw VaultOffline(e)
            }
        }
    }

    private fun answer(r: Response): JsonObject {
        val o = runCatching { LenientJson.parseToJsonElement(r.body.string()) as? JsonObject }.getOrNull()
        if (r.isSuccessful && o != null) return o
        val error = o?.get("error") as? JsonObject
        val code = (error?.get("code") as? JsonPrimitive)?.contentOrNull ?: if (r.code == 404) "not_found" else "failed"
        val message = (error?.get("message") as? JsonPrimitive)?.contentOrNull.orEmpty()
        throw VaultRefused(code, message, (o?.get("keys") as? JsonObject)?.let(::keysOf))
    }
}
