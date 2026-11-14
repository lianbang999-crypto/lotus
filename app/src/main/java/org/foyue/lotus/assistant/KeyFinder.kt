package org.foyue.lotus.assistant

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/**
 * A model service a key of the user's own may belong to: all of them speak OpenAI's chat completions at [baseUrl].
 * [name] is said to the user once the key is accepted, so that they know where their words go.
 */
data class Provider(
    val id: String,
    val name: String,
    val baseUrl: String,
    /** The model taken when none of [prefer] is offered. */
    val fallback: String,
    /** Patterns in order: the first that any offered model matches wins, and among its matches the latest name. */
    val prefer: List<Regex>,
    /** Where a key is proved without spending anything; the model list unless the list is public. */
    val checkPath: String = "/models",
    /** Headers the check needs beyond the bearer (Anthropic's model list asks for its own). */
    val checkHeaders: (String) -> Map<String, String> = { emptyMap() },
)

/**
 * Tells from a key's look which service it is for, proves it there, and picks a model that can call tools.
 * A key is only ever sent to services its look fits, one at a time, and never to the project's service.
 */
class KeyFinder(private val http: OkHttpClient, private val io: CoroutineDispatcher = Dispatchers.IO) {

    sealed interface Found {
        data class Ok(val provider: Provider, val model: String) : Found

        /** Its look fits no service we know: the user may say which. */
        data object Unknown : Found

        /** Every service it fits refused it. */
        data class Refused(val provider: Provider) : Found

        /** The key was accepted but its account has nothing left to pay with. */
        data class NoBalance(val provider: Provider) : Found

        data object Unreachable : Found
    }

    /** Proves [key] at the services its look fits, or at [only] when the user named one. */
    suspend fun find(key: String, only: Provider? = null): Found {
        val k = key.trim()
        val candidates = only?.let(::listOf) ?: candidatesOf(k)
        if (candidates.isEmpty()) return Found.Unknown
        var last: Found = Found.Unknown
        for (p in candidates) {
            when (val r = prove(p, k)) {
                is Proof.Models -> return Found.Ok(p, pickModel(p, r.ids))
                Proof.Refused -> last = Found.Refused(p)
                Proof.NoBalance -> return Found.NoBalance(p)
                // A network that is down is down for all of them; a key is not sent on to the next meanwhile.
                Proof.Unreachable -> return Found.Unreachable
            }
        }
        return last
    }

    private sealed interface Proof {
        data class Models(val ids: List<String>) : Proof
        data object Refused : Proof
        data object NoBalance : Proof
        data object Unreachable : Proof
    }

    private suspend fun prove(p: Provider, key: String): Proof = withContext(io) {
        val request = Request.Builder()
            .url(p.baseUrl + p.checkPath)
            .header("Authorization", "Bearer $key")
            .apply { p.checkHeaders(key).forEach { (n, v) -> header(n, v) } }
            .build()
        val response = try {
            http.newCall(request).execute()
        } catch (e: IOException) {
            return@withContext Proof.Unreachable
        }
        response.use {
            when {
                it.code == 402 -> Proof.NoBalance
                !it.isSuccessful -> Proof.Refused
                else -> Proof.Models(if (p.checkPath == "/models") idsOf(it.body.string()) else emptyList())
            }
        }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        private fun r(vararg patterns: String) = patterns.map(::Regex)

        val SiliconFlow = Provider(
            "siliconflow", "硅基流動", OpenAiCompatModel.SILICONFLOW, OpenAiCompatModel.DEFAULT_MODEL,
            r("^deepseek-ai/DeepSeek-V\\d+(\\.\\d+)?(-Flash)?$"),
        )
        val DeepSeek = Provider("deepseek", "DeepSeek", "https://api.deepseek.com/v1", "deepseek-chat", r("^deepseek-chat$"))
        val OpenRouter = Provider(
            "openrouter", "OpenRouter", "https://openrouter.ai/api/v1", "deepseek/deepseek-chat",
            r("^deepseek/deepseek-chat(-v\\d+(\\.\\d+)?)?$"),
            // Its model list is open to anyone; this answers only to a good key.
            checkPath = "/key",
        )
        val OpenAI = Provider("openai", "OpenAI", "https://api.openai.com/v1", "gpt-4o-mini", r("^gpt-\\d+(\\.\\d+)?-mini$", "^gpt-4o-mini$"))
        val Anthropic = Provider(
            "anthropic", "Claude", "https://api.anthropic.com/v1", "claude-sonnet-4-5", r("^claude-sonnet-\\d"),
            checkHeaders = { key -> mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01") },
        )
        val Gemini = Provider(
            "gemini", "Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", "gemini-2.5-flash",
            r("^gemini-\\d+(\\.\\d+)?-flash$"),
        )
        val Moonshot = Provider("moonshot", "Kimi（月之暗面）", "https://api.moonshot.cn/v1", "kimi-k2-0905-preview", r("^kimi-k2-\\d{4}-preview$"))
        val Qwen = Provider("qwen", "通義千問", "https://dashscope.aliyuncs.com/compatible-mode/v1", "qwen-plus", r("^qwen-plus$"))
        val Groq = Provider("groq", "Groq", "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile", r("^llama-3\\.3-70b-versatile$"))
        val Xai = Provider("xai", "xAI", "https://api.x.ai/v1", "grok-4-fast", r("^grok-\\d+(\\.\\d+)?-fast$", "^grok-\\d"))

        /** Every service known, in the order the user is offered them when a key's look fits none. */
        val ALL = listOf(SiliconFlow, DeepSeek, Qwen, Moonshot, OpenRouter, OpenAI, Anthropic, Gemini, Groq, Xai)

        /** The services a key's look fits, likeliest first; empty when it fits none. */
        fun candidatesOf(key: String): List<Provider> {
            val k = key.trim()
            return when {
                k.startsWith("sk-or-") -> listOf(OpenRouter)
                k.startsWith("sk-ant-") -> listOf(Anthropic)
                k.startsWith("AIza") -> listOf(Gemini)
                k.startsWith("gsk_") -> listOf(Groq)
                k.startsWith("xai-") -> listOf(Xai)
                k.startsWith("sk-proj-") || k.startsWith("sk-svcacct-") || k.startsWith("sk-admin-") -> listOf(OpenAI)
                Regex("^sk-[a-z]{48}$").matches(k) -> listOf(SiliconFlow)
                Regex("^sk-[0-9a-f]{32}$").matches(k) -> listOf(DeepSeek, Qwen)
                Regex("^sk-[A-Za-z0-9]{48}$").matches(k) -> listOf(Moonshot, OpenAI)
                else -> emptyList()
            }
        }

        /** The service an address is, for saying where the words go; null for one typed by hand. */
        fun providerOf(baseUrl: String): Provider? {
            val b = baseUrl.trim().trimEnd('/').ifEmpty { OpenAiCompatModel.SILICONFLOW }
            return ALL.firstOrNull { it.baseUrl == b }
        }

        /** The model to use there: the first preferred pattern any offered model matches, its latest name; else the fallback. */
        fun pickModel(p: Provider, offered: List<String>): String {
            val ids = offered.map { it.removePrefix("models/") }
            for (pattern in p.prefer) {
                val hits = ids.filter { pattern.containsMatchIn(it) }
                if (hits.isNotEmpty()) return hits.maxWith(::compareNames)
            }
            return p.fallback
        }

        /** Names compared with their numbers as numbers, so V10 comes after V9 and 4.5 after 4. */
        internal fun compareNames(a: String, b: String): Int {
            val pa = Regex("\\d+|\\D+").findAll(a).map { it.value }.toList()
            val pb = Regex("\\d+|\\D+").findAll(b).map { it.value }.toList()
            for (i in 0 until minOf(pa.size, pb.size)) {
                val x = pa[i]
                val y = pb[i]
                val c = if (x[0].isDigit() && y[0].isDigit()) x.toBigInteger().compareTo(y.toBigInteger()) else x.compareTo(y)
                if (c != 0) return c
            }
            return pa.size - pb.size
        }

        /** What a key's start and end look like, for showing that one is kept without showing it. */
        fun masked(key: String): String {
            val k = key.trim()
            if (k.length <= 10) return "…"
            val head = k.take(if (k.startsWith("sk-")) k.indexOf('-', 3).takeIf { it in 3..8 }?.plus(1) ?: 3 else 4)
            return head + "…" + k.takeLast(4)
        }

        internal fun idsOf(body: String): List<String> {
            val o = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return emptyList()
            val list = (o["data"] as? JsonArray) ?: (o["models"] as? JsonArray) ?: return emptyList()
            return list.mapNotNull { m -> ((m as? JsonObject)?.get("id") as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() } }
        }
    }
}
