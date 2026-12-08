package org.foyue.lotus.ask

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.job
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okio.BufferedSource
import java.io.IOException

internal val LenientJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * Runs [request] and hands the streaming body to [read]. Cancelling the collector
 * cancels the HTTP call; transport errors surface as [AskFailure].
 */
internal fun <T> streamingCall(
    http: OkHttpClient,
    request: Request,
    io: CoroutineDispatcher,
    read: suspend FlowCollector<T>.(BufferedSource) -> Unit,
): Flow<T> = flow {
    val call = http.newCall(request)
    val job = currentCoroutineContext().job
    val handle = job.invokeOnCompletion { call.cancel() }
    try {
        val response = try {
            call.execute()
        } catch (e: IOException) {
            throw AskFailure(AskFailure.Kind.Network, e.message, e)
        }
        response.use {
            if (!it.isSuccessful) throw failureFor(it)
            try {
                read(it.body.source())
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
        }
    } finally {
        handle.dispose()
    }
}.flowOn(io)

internal fun failureFor(response: Response): AskFailure {
    val body = runCatching { response.body.string() }.getOrDefault("").take(2_000)
    // Services explain refusals in their own words; keep them when they give some.
    val message = runCatching {
        val o = LenientJson.parseToJsonElement(body) as? JsonObject
        o?.get("reply")?.jsonPrimitive?.content
            ?: (o?.get("error") as? JsonObject)?.get("message")?.jsonPrimitive?.content
            ?: o?.get("message")?.jsonPrimitive?.content
    }.getOrNull() ?: body.takeIf { it.isNotBlank() && it.length < 200 && !it.trimStart().startsWith("<") }
    // Its own name for the refusal, so the app can say it in the user's language (AskFailure.code).
    val code = runCatching {
        ((LenientJson.parseToJsonElement(body) as? JsonObject)?.get("error") as? JsonObject)?.get("code")?.jsonPrimitive?.content
    }.getOrNull()?.takeIf { it.isNotBlank() }
    val kind = when (response.code) {
        401, 403 -> AskFailure.Kind.Unauthorized
        429 -> AskFailure.Kind.RateLimited
        in 500..599 -> AskFailure.Kind.Unavailable
        else -> AskFailure.Kind.Protocol
    }
    return AskFailure(kind, message, code = code)
}

/** Server-Sent Events: calls [onEvent] with each event name and its joined data lines. */
internal suspend fun readSse(source: BufferedSource, onEvent: suspend (event: String, data: String) -> Unit) {
    var event = "message"
    val data = StringBuilder()
    while (true) {
        val line = source.readUtf8Line() ?: break
        when {
            line.isEmpty() -> {
                if (data.isNotEmpty()) onEvent(event, data.toString())
                event = "message"
                data.setLength(0)
            }
            line.startsWith(":") -> Unit // comment / keep-alive
            line.startsWith("event:") -> event = line.substringAfter(':').trim()
            line.startsWith("data:") -> {
                if (data.isNotEmpty()) data.append('\n')
                data.append(line.substringAfter(':').removePrefix(" "))
            }
        }
    }
    if (data.isNotEmpty()) onEvent(event, data.toString())
}

/** Newline-delimited JSON: one object per non-blank line. */
internal suspend fun readNdjson(source: BufferedSource, onObject: suspend (JsonObject) -> Unit) {
    while (true) {
        val line = source.readUtf8Line() ?: break
        if (line.isBlank()) continue
        val obj = runCatching { LenientJson.parseToJsonElement(line) }.getOrNull() as? JsonObject
            ?: throw AskFailure(AskFailure.Kind.Protocol, "Malformed stream line")
        onObject(obj)
    }
}

internal fun JsonElement?.str(): String =
    (this as? JsonPrimitive)?.takeUnless { it is JsonNull }?.content.orEmpty()
