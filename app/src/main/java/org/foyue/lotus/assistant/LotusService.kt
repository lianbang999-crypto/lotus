package org.foyue.lotus.assistant

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.LenientJson
import org.foyue.lotus.ask.failureFor
import java.io.IOException

/** Today's allowance on the project's service: questions asked and allowed. */
data class Quota(val used: Int, val limit: Int) {
    val left: Int get() = (limit - used).coerceAtLeast(0)

    /** Four fifths gone: time to say so, once. */
    val nearlyUsed: Boolean get() = limit > 0 && used * 5 >= limit * 4

    val usedUp: Boolean get() = limit > 0 && used >= limit
}

/**
 * The project's model service (`server/`), for everyone without a key of their
 * own: the key stays on the server and each install has a daily allowance. The
 * install is known by a token the service signs on first use; it is kept with
 * the app's other secrets, through [load] and [save].
 */
class LotusService(
    private val http: OkHttpClient,
    private val load: suspend () -> String?,
    private val save: suspend (String) -> Unit,
    val baseUrl: String = BASE_URL,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val lock = Mutex()
    private val _quota = MutableStateFlow<Quota?>(null)

    /** Today's allowance as last seen; null until asked, or before this install has asked anything. */
    val quota: StateFlow<Quota?> = _quota.asStateFlow()

    /**
     * Asks the service how much of today's allowance is left. Never registers an
     * install just to ask, and a failure leaves the last answer in place.
     */
    suspend fun refreshQuota() {
        val token = load()?.takeIf { it.isNotBlank() } ?: return
        withContext(io) {
            runCatching {
                val request = Request.Builder().url(baseUrl.trimEnd('/') + "/quota").header("Authorization", "Bearer $token").build()
                http.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    val o = LenientJson.parseToJsonElement(r.body.string()) as? JsonObject ?: return@use null
                    val used = o["used"]?.jsonPrimitive?.intOrNull ?: return@use null
                    val limit = o["limit"]?.jsonPrimitive?.intOrNull ?: return@use null
                    Quota(used, limit)
                }
            }.getOrNull()?.let { _quota.value = it }
        }
    }

    /** This install's token, asking the service for one the first time. */
    suspend fun token(): String = lock.withLock {
        load()?.takeIf { it.isNotBlank() } ?: register().also { save(it) }
    }

    private suspend fun register(): String = withContext(io) {
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/install")
            .post("{}".toRequestBody("application/json".toMediaType()))
            .build()
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            throw AskFailure(AskFailure.Kind.Network, e.message, e)
        }
        response.use {
            if (!it.isSuccessful) throw failureFor(it)
            val o = runCatching { LenientJson.parseToJsonElement(it.body.string()) as JsonObject }.getOrNull()
            o?.get("token")?.jsonPrimitive?.content?.takeIf { t -> t.isNotBlank() }
                ?: throw AskFailure(AskFailure.Kind.Protocol, "Malformed install reply")
        }
    }

    companion object {
        /** Not a secret: the address of the proxy, which holds the key. */
        const val BASE_URL = "https://lotus-api.foyue.org/v1"
    }
}
