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
     * instructions together ([ModelEndpoint.composes]); elsewhere it becomes [OwnPrompt]'s words.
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

    /** The whole assistant turn, once the stream ends. */
    data class Done(val message: LlmMessage.Assistant) : LlmEvent
}

fun interface ChatModel {
    /**
     * A cold stream of [LlmEvent.Text] deltas ending in one [LlmEvent.Done]. [turn] names
     * the user's question the rounds belong to, so the project's service counts it once.
     */
    fun chat(messages: List<LlmMessage>, tools: List<ToolSpec>, turn: String?): Flow<LlmEvent>
}

/**
 * Where the model lives and who pays for it. [composes] is true for the project's service, which
 * puts 蓮寶's instructions together itself; [headers] go with every request to it (a key of the
 * user's own and which service it is for).
 */
data class ModelEndpoint(
    val baseUrl: String,
    val model: String,
    val key: String?,
    val composes: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
)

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
) : ChatModel {

    override fun chat(messages: List<LlmMessage>, tools: List<ToolSpec>, turn: String?): Flow<LlmEvent> = flow {
        val e = endpoint()
        val key = e.key?.takeIf { it.isNotBlank() } ?: throw AskFailure(AskFailure.Kind.NeedsKey)
        val brief = messages.firstNotNullOfOrNull { (it as? LlmMessage.Brief)?.brief }
        val sent = if (e.composes) messages.filterNot { it is LlmMessage.Brief } else messages
        val body = buildJsonObject {
            put("model", modelFor(e, messages))
            put("stream", true)
            put("temperature", 0.3)
            put("messages", buildJsonArray { sent.forEach { add(it.toJson()) } })
            if (e.composes && brief != null) put("lotus", brief.toJson())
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
            .apply { e.headers.forEach { (k, v) -> header(k, v) } }
            .build()

        val text = StringBuilder()
        val calls = sortedMapOf<Int, PartialCall>()
        streamingCall<LlmEvent>(http, request, io) { source ->
            readSse(source) { _, data ->
                if (data.trim() == "[DONE]") return@readSse
                val o = runCatching { LenientJson.parseToJsonElement(data) }.getOrNull() as? JsonObject
                    ?: throw AskFailure(AskFailure.Kind.Protocol, "Malformed stream event")
                (o["error"] as? JsonObject)?.let { err -> throw AskFailure(AskFailure.Kind.Unavailable, err["message"].str()) }
                val delta = ((o["choices"] as? JsonArray)?.firstOrNull() as? JsonObject)?.get("delta") as? JsonObject
                    ?: return@readSse
                delta["content"].str().takeIf { it.isNotEmpty() }?.let {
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
                ),
            )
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

        /** The question a request belongs to, read by `server/` (`turnOf`). */
        const val TURN_HEADER = "X-Lotus-Turn"

        /** Why a request is made, when it is not the user's question: `memory` for keeping 關於我. */
        const val PURPOSE_HEADER = "X-Lotus-Purpose"

        /** A key of the user's own, and the service it is for, passed on by the project's service. */
        const val OWN_KEY_HEADER = "X-Lotus-Own-Key"
        const val OWN_BASE_HEADER = "X-Lotus-Own-Base"

        /**
         * The services the project's service passes a key of the user's own on to (`OWN_BASES` in
         * server/src/prompt.ts). A typed address is not among them and keeps [OwnPrompt].
         */
        val OWN_BASES = setOf(
            SILICONFLOW,
            "https://api.deepseek.com/v1",
            "https://dashscope.aliyuncs.com/compatible-mode/v1",
            "https://api.moonshot.cn/v1",
            "https://openrouter.ai/api/v1",
            "https://api.openai.com/v1",
            "https://api.anthropic.com/v1",
            "https://generativelanguage.googleapis.com/v1beta/openai",
            "https://api.groq.com/openai/v1",
            "https://api.x.ai/v1",
        )

        /** True when [base] is one the project's service passes a key of the user's own on to. */
        fun passedOn(base: String): Boolean = base.trim().trimEnd('/') in OWN_BASES

        /** True for an address the client can call: http(s) with a host. */
        fun isValidBaseUrl(url: String): Boolean =
            url.trim().let { (it.startsWith("https://") || it.startsWith("http://")) && it.toHttpUrlOrNull() != null }

        /** A mistyped address is the user's to fix, not a crash. */
        private fun endpointUrl(base: String, path: String): HttpUrl =
            (base.trim().trimEnd('/') + path).takeIf { isValidBaseUrl(base) }?.toHttpUrlOrNull()
                ?: throw AskFailure(AskFailure.Kind.Protocol, "服務地址無效")
        const val SILICONFLOW = "https://api.siliconflow.cn/v1"
        const val DEFAULT_MODEL = "deepseek-ai/DeepSeek-V3"

        /** SiliconFlow's model that sees, for a question that brings a picture (as `server/` routes it). */
        const val VISION_MODEL = "Qwen/Qwen3-VL-32B-Instruct"

        /**
         * The model a request goes to: on SiliconFlow with the user's own key, the one that sees
         * when a picture is in it. The project's service routes a picture so itself; another
         * provider keeps the model the user named.
         */
        fun modelFor(e: ModelEndpoint, messages: List<LlmMessage>): String {
            val pictures = messages.any { it is LlmMessage.User && it.images.isNotEmpty() }
            // A key of the user's own passed on by the project's service is for the service it names.
            val where = e.headers[OWN_BASE_HEADER] ?: e.baseUrl
            return if (pictures && where.trim().trimEnd('/') == SILICONFLOW) VISION_MODEL else e.model
        }

        internal fun LlmMessage.toJson(): JsonObject = when (this) {
            is LlmMessage.System -> buildJsonObject { put("role", "system"); put("content", text) }
            is LlmMessage.Brief -> buildJsonObject { put("role", "system"); put("content", OwnPrompt.system(brief)) }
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
