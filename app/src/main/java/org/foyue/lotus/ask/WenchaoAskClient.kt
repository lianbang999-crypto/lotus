package org.foyue.lotus.ask

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 問文鈔 on wenchao.foyue.org: answers from 印光大師文鈔. Requires an access key for
 * non-browser callers; [key] supplies it at call time (null when not configured).
 *
 * Request  POST /api/ai {messages:[{role, content}], articleId?}  Authorization: Bearer <key>
 * Response application/x-ndjson: {type:meta, passages:[{n,aid,title,text,volName}]}, {type:delta,text}, {type:done,verify}
 */
class WenchaoAskClient(
    private val http: OkHttpClient,
    /** Where to ask and with what bearer: the service with the user's own key, or the project's proxy with this install's token. */
    private val endpoint: suspend () -> Pair<String, String>,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) : AskClient {

    override fun ask(request: AskRequest): Flow<AskEvent> = flow {
        val (url, token) = endpoint()
        val body = buildJsonObject {
            put("messages", buildJsonArray {
                AskHistory.window(request.history, MESSAGES - 1).forEach { t ->
                    add(buildJsonObject {
                        put("role", if (t.fromUser) "user" else "assistant")
                        put("content", t.text)
                    })
                }
                add(buildJsonObject {
                    put("role", "user")
                    put("content", userMessage(request))
                })
            })
            request.quote?.let { put("articleId", it.sourceRef) }
        }
        val call = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(JSON))
            .header("Authorization", "Bearer $token")
            .build()
        streamingCall<AskEvent>(http, call, io) { source ->
            readNdjson(source) { o ->
                when (o["type"].str()) {
                    "meta" -> emit(AskEvent.Sources(parsePassages(o["passages"] as? JsonArray)))
                    "delta" -> o["text"].str().takeIf { it.isNotEmpty() }?.let { emit(AskEvent.Delta(it)) }
                    "done" -> {
                        val verify = o["verify"] as? JsonObject
                        emit(AskEvent.Done(verify?.get("faithful")?.jsonPrimitive?.booleanOrNull))
                    }
                }
            }
        }.collect { emit(it) }
    }

    private fun parsePassages(arr: JsonArray?): List<RawSource> = arr.orEmpty().mapNotNull { e ->
        val o = e as? JsonObject ?: return@mapNotNull null
        val n = o["n"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
        RawSource(
            n = n,
            sourceRef = o["aid"].str(),
            title = o["title"].str(),
            bookTitle = o["volName"].str(),
            excerpt = o["text"].str(),
        )
    }

    companion object {
        /** Messages the service keeps, the question among them (`scriptureBody`, and wenchao's own `slice(-6)`). */
        private const val MESSAGES = 6

        private val JSON = "application/json; charset=utf-8".toMediaType()

        internal fun userMessage(request: AskRequest): String {
            val q = request.quote ?: return request.question
            return "我正在读《${q.title}》这一段：\n“${q.text.take(600)}”\n\n${request.question}"
        }
    }
}
