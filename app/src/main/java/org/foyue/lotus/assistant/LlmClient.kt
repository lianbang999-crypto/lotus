package org.foyue.lotus.assistant

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlinx.coroutines.withContext
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.LenientJson
import org.foyue.lotus.ask.failureFor
import java.io.IOException
import org.foyue.lotus.ask.readSse
import org.foyue.lotus.ask.str
import org.foyue.lotus.ask.streamingCall

/** A call the model asked for: [arguments] is the raw JSON text it produced. */
@Serializable
data class ToolCall(val id: String, val name: String, val arguments: String)

/** One message of an OpenAI-style conversation. */
sealed interface LlmMessage {
    data class System(val text: String) : LlmMessage
    /**
     * In place of a system message: what is true now, from which the project's service puts the
     * instructions together. It goes as the request's `lotus` field, never as a message.
     */
    data class Brief(val brief: PromptBrief) : LlmMessage
    /** [images] are data URLs of pictures the user attached; they go to a model that sees. */
    data class User(val text: String, val images: List<String> = emptyList()) : LlmMessage
    data class Assistant(val text: String, val calls: List<ToolCall> = emptyList()) : LlmMessage
    data class Tool(val callId: String, val result: String) : LlmMessage
}

/** A tool the model may call, described by a JSON Schema for its arguments. */
data class ToolSpec(val name: String, val description: String, val parameters: JsonObject)

sealed interface LlmEvent {
    data class Text(val delta: String) : LlmEvent

    /**
     * The whole assistant turn, once the stream ends. [cut] is the model's own `finish_reason`
     * saying `length`: it wrote to the ceiling and stopped mid-sentence, so the words are not the
     * whole answer and nothing more comes by itself.
     */
    data class Done(val message: LlmMessage.Assistant, val cut: Boolean = false) : LlmEvent
}

fun interface ChatModel {
    /**
     * A cold stream of [LlmEvent.Text] deltas ending in one [LlmEvent.Done]. [turn] names
     * the user's question the rounds belong to, so the project's service counts it once.
     */
    fun chat(messages: List<LlmMessage>, tools: List<ToolSpec>, turn: String?): Flow<LlmEvent>
}

/**
 * Where 蓮寶's model lives: the project's service, which holds the key that pays for it and puts
 * 蓮寶's instructions together itself from the brief. There is no other.
 */
data class ModelEndpoint(val baseUrl: String, val model: String, val key: String?)

/**
 * Any OpenAI-compatible chat-completions endpoint (SiliconFlow by default),
 * streamed, with tool calling. Tool-call fragments are put back together by
 * their index as they arrive.
 */
class OpenAiCompatModel(
    private val http: OkHttpClient,
    private val endpoint: suspend () -> ModelEndpoint,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    /** Sent with every request; the project's service reads [PURPOSE_HEADER] to count it apart. */
    private val headers: Map<String, String> = emptyMap(),
    /**
     * How long a round took, for the beta's figures (docs/PERFORMANCE.md, docs/INSIGHT.md): whether
     * the question was a 請教 (from the brief itself, so it is right even for a round that became one
     * mid-question), the milliseconds to its first word and to its last, and whether it wrote
     * nothing at all because it was asking for a tool. Nothing of the question or the answer goes
     * with it — it is counted in buckets, as everything in the usage log is. Null measures nothing.
     */
    private val timed: ((kind: String, toFirstWord: Long, toLast: Long, wroteNothing: Boolean) -> Unit)? = null,
) : ChatModel {

    override fun chat(messages: List<LlmMessage>, tools: List<ToolSpec>, turn: String?): Flow<LlmEvent> = flow {
        val e = endpoint()
        val key = e.key?.takeIf { it.isNotBlank() } ?: throw AskFailure(AskFailure.Kind.NeedsKey)
        val brief = messages.firstNotNullOfOrNull { (it as? LlmMessage.Brief)?.brief }
        val sent = messages.filterNot { it is LlmMessage.Brief }
        val body = buildJsonObject {
            put("model", e.model)
            put("stream", true)
            put("temperature", 0.3)
            put("messages", buildJsonArray { sent.forEach { add(it.toJson()) } })
            if (brief != null) put("lotus", brief.toJson())
            if (tools.isNotEmpty()) {
                put("tools", buildJsonArray {
                    tools.forEach { t ->
                        add(buildJsonObject {
                            put("type", "function")
                            put("function", buildJsonObject {
                                put("name", t.name)
                                put("description", t.description)
                                put("parameters", t.parameters)
                            })
                        })
                    }
                })
            }
        }
        val request = Request.Builder()
            .url(endpointUrl(e.baseUrl, "/chat/completions"))
            .post(body.toString().toRequestBody(JSON))
            .header("Authorization", "Bearer $key")
            .header("Accept", "text/event-stream")
            // A header, not a body field: other services ignore it, where a strict one might refuse an unknown field.
            .apply { turn?.let { header(TURN_HEADER, it) } }
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()

        val text = StringBuilder()
        val calls = sortedMapOf<Int, PartialCall>()
        // Why the model stopped, from the last chunk that says: LENGTH means the answer is cut.
        var stop = ""
        // Nothing is measured unless someone asked: the clock is read twice a round at most.
        val began = if (timed == null) 0L else System.nanoTime()
        var firstWordAt = 0L
        streamingCall<LlmEvent>(http, request, io) { source ->
            readSse(source) { _, data ->
                if (data.trim() == "[DONE]") return@readSse
                val o = runCatching { LenientJson.parseToJsonElement(data) }.getOrNull() as? JsonObject
                    ?: throw AskFailure(AskFailure.Kind.Protocol, "Malformed stream event")
                (o["error"] as? JsonObject)?.let { err -> throw AskFailure(AskFailure.Kind.Unavailable, err["message"].str()) }
                val choice = (o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject
                choice?.get("finish_reason").str().takeIf { it.isNotEmpty() }?.let { stop = it }
                val delta = choice?.get("delta") as? JsonObject ?: return@readSse
                delta["content"].str().takeIf { it.isNotEmpty() }?.let {
                    if (timed != null && firstWordAt == 0L) firstWordAt = System.nanoTime()
                    text.append(it)
                    emit(LlmEvent.Text(it))
                }
                (delta["tool_calls"] as? JsonArray)?.forEach { c ->
                    val call = c as? JsonObject ?: return@forEach
                    val index = call["index"]?.jsonPrimitive?.intOrNull ?: 0
                    val part = calls.getOrPut(index) { PartialCall() }
                    call["id"].str().takeIf { it.isNotEmpty() }?.let { part.id = it }
                    val fn = call["function"] as? JsonObject
                    fn?.get("name").str().takeIf { it.isNotEmpty() }?.let { part.name = it }
                    part.arguments.append(fn?.get("arguments").str())
                }
            }
            emit(
                LlmEvent.Done(
                    LlmMessage.Assistant(
                        text = text.toString(),
                        calls = calls.entries.filter { it.value.name.isNotEmpty() }.map { (i, p) ->
                            ToolCall(p.id.ifEmpty { "call_$i" }, p.name, p.arguments.toString().ifBlank { "{}" })
                        },
                    ),
                    cut = stop == LENGTH,
                ),
            )
            timed?.let { tell ->
                val last = System.nanoTime()
                val ms = { from: Long -> (from - began) / 1_000_000 }
                // A round that asked only for a tool wrote no word; its first word is its last.
                val wroteNothing = firstWordAt == 0L
                tell(if (brief?.asking == true) "ask" else "do", ms(if (wroteNothing) last else firstWordAt), ms(last), wroteNothing)
            }
        }.collect { emit(it) }
    }

    /**
     * The chat models the endpoint offers, to check a key and pick a model.
     * SiliconFlow narrows the list with `sub_type=chat`; other services ignore it.
     */
    suspend fun listModels(): List<String> = withContext(io) {
        val e = endpoint()
        val key = e.key?.takeIf { it.isNotBlank() } ?: throw AskFailure(AskFailure.Kind.NeedsKey)
        val request = Request.Builder()
            .url(endpointUrl(e.baseUrl, "/models?type=text&sub_type=chat"))
            .header("Authorization", "Bearer $key")
            .build()
        val response = try {
            http.newCall(request).execute()
        } catch (ex: IOException) {
            throw AskFailure(AskFailure.Kind.Network, ex.message, ex)
        }
        response.use {
            if (!it.isSuccessful) throw failureFor(it)
            val o = runCatching { LenientJson.parseToJsonElement(it.body.string()) as JsonObject }.getOrNull()
                ?: throw AskFailure(AskFailure.Kind.Protocol, "Malformed model list")
            (o["data"] as? JsonArray).orEmpty().mapNotNull { m -> (m as? JsonObject)?.get("id").str().takeIf { id -> id.isNotEmpty() } }.sorted()
        }
    }

    private class PartialCall {
        var id = ""
        var name = ""
        val arguments = StringBuilder()
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        /** The `finish_reason` of an answer the model's length ceiling cut off. */
        private const val LENGTH = "length"

        /** The question a request belongs to, read by `server/` (`turnOf`). */
        const val TURN_HEADER = "X-Lotus-Turn"

        /** Why a request is made, when it is not the user's question: `memory` for keeping 關於我. */
        const val PURPOSE_HEADER = "X-Lotus-Purpose"

        /** True for an address the client can call: http(s) with a host. */
        fun isValidBaseUrl(url: String): Boolean =
            url.trim().let { (it.startsWith("https://") || it.startsWith("http://")) && it.toHttpUrlOrNull() != null }

        /** A mistyped address is the user's to fix, not a crash. */
        private fun endpointUrl(base: String, path: String): HttpUrl =
            (base.trim().trimEnd('/') + path).takeIf { isValidBaseUrl(base) }?.toHttpUrlOrNull()
                ?: throw AskFailure(AskFailure.Kind.Protocol, "服務地址無效")
        /** The model named in a request; the service picks its own, and routes a picture to one that sees. */
        const val DEFAULT_MODEL = "deepseek-ai/DeepSeek-V3"

        internal fun LlmMessage.toJson(): JsonObject = when (this) {
            is LlmMessage.System -> buildJsonObject { put("role", "system"); put("content", text) }
            // Never sent as a message: [chat] takes it out and sends it as the request's `lotus` field.
            is LlmMessage.Brief -> error("the brief goes in `lotus`, not among the messages")
            is LlmMessage.User -> buildJsonObject {
                put("role", "user")
                if (images.isEmpty()) put("content", text) else put("content", buildJsonArray {
                    if (text.isNotBlank()) add(buildJsonObject { put("type", "text"); put("text", text) })
                    images.forEach { url -> add(buildJsonObject { put("type", "image_url"); put("image_url", buildJsonObject { put("url", url) }) }) }
                })
            }
            is LlmMessage.Assistant -> buildJsonObject {
                put("role", "assistant")
                put("content", if (text.isEmpty() && calls.isNotEmpty()) JsonPrimitive(null as String?) else JsonPrimitive(text))
                if (calls.isNotEmpty()) {
                    put("tool_calls", buildJsonArray {
                        calls.forEach { c ->
                            add(buildJsonObject {
                                put("id", c.id)
                                put("type", "function")
                                put("function", buildJsonObject {
                                    put("name", c.name)
                                    put("arguments", c.arguments)
                                })
                            })
                        }
                    })
                }
            }
            is LlmMessage.Tool -> buildJsonObject {
                put("role", "tool")
                put("tool_call_id", callId)
                put("content", result)
            }
        }
    }
}
