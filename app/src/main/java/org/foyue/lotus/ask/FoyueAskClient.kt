package org.foyue.lotus.ask

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onEach
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * 問法 on foyue.org: answers from 大安法師's lectures and Q&A. Asked through the project's service when there is
 * one ([proxy]: its url and this install's token), so each question is counted in credits as 文鈔's is; an older
 * service without that door (a refusal before anything came) is passed by, and foyue.org asked directly.
 *
 * Request  POST /api/ask {q, history:[{role, content}]}
 * Response text/event-stream: `sources` [{n,title,series,path,x}], `delta` {text}, `done` {verify}
 */
class FoyueAskClient(
    private val http: OkHttpClient,
    private val baseUrl: String = "https://foyue.org",
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val proxy: (suspend () -> Pair<String, String>)? = null,
) : AskClient {

    override fun ask(request: AskRequest): Flow<AskEvent> = flow {
        val body = buildJsonObject {
            put("q", question(request).take(MAX_QUESTION))
            put("history", buildJsonArray {
                AskHistory.window(request.history, HISTORY).forEach { t ->
                    add(buildJsonObject {
                        put("role", if (t.fromUser) "user" else "assistant")
                        put("content", t.text)
                    })
                }
            })
        }.toString()
        val via = proxy?.invoke()
        if (via != null) {
            var started = false
            try {
                emitAll(stream(via.first, via.second, body).onEach { started = true })
                return@flow
            } catch (e: AskFailure) {
                if (started || e.kind != AskFailure.Kind.Protocol) throw e
            }
        }
        emitAll(stream("$baseUrl/api/ask", null, body))
    }

    private fun stream(url: String, token: String?, body: String): Flow<AskEvent> {
        val call = Request.Builder()
            .url(url)
            .post(body.toRequestBody(JSON))
            .header("Accept", "text/event-stream")
            .apply { if (token != null) header("Authorization", "Bearer $token") }
            .build()
        return streamingCall<AskEvent>(http, call, io) { source ->
            readSse(source) { event, data ->
                when (event) {
                    "sources" -> emit(AskEvent.Sources(parseSources(data)))
                    "delta" -> {
                        val text = (LenientJson.parseToJsonElement(data) as? JsonObject)?.get("text").str()
                        if (text.isNotEmpty()) emit(AskEvent.Delta(text))
                    }
                    "done" -> {
                        val verify = (LenientJson.parseToJsonElement(data) as? JsonObject)?.get("verify") as? JsonObject
                        emit(AskEvent.Done(verify?.get("faithful")?.jsonPrimitive?.booleanOrNull))
                    }
                }
            }
        }
    }

    private fun parseSources(data: String): List<RawSource> {
        val arr = LenientJson.parseToJsonElement(data) as? JsonArray
            ?: throw AskFailure(AskFailure.Kind.Protocol, "sources is not a list")
        return arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            val n = o["n"]?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
            RawSource(
                n = n,
                sourceRef = o["path"].str(),
                title = o["title"].str(),
                bookTitle = o["series"].str(),
                excerpt = o["x"].str(),
            )
        }
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()
        private const val MAX_QUESTION = 300

        /** Messages of history the service keeps beside the question (`daanBody`, and foyue.org's own `slice(-6)`). */
        private const val HISTORY = 6

        /** The service takes a single short question, so a quoted passage is folded into it. */
        internal fun question(request: AskRequest): String {
            val q = request.quote ?: return request.question
            val excerpt = q.text.replace('\n', ' ').let { if (it.length > 90) it.take(90) + "…" else it }
            return "关于《${q.title}》这段开示：“$excerpt”。${request.question}"
        }
    }
}
