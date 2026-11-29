package org.foyue.lotus.assistant

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.put
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.LenientJson
import org.foyue.lotus.ask.failureFor
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The install's credits on the project's service: today's free ones ([used] of [limit],
 * topped up at midnight), those bought or redeemed ([paid], kept until used), and
 * membership months still to pay in. A question costs [price].
 */
data class Quota(
    val used: Int,
    val limit: Int,
    val paid: Int = 0,
    val memberLeft: Int = 0,
    val price: Int = 1,
    /** A question to a book agent. */
    val scripturePrice: Int = 1,
    /** A web search 蓮寶 makes; 0 before the service said. */
    val searchPrice: Int = 0,
    /** 1 元 buys this many credits; fixed. */
    val perYuan: Int = 0,
    /** What this install or account has unlocked; null from a service that does not say. */
    val unlocks: Set<String>? = null,
    /** The lotus on the counter, once and for good; 0 before the service said. */
    val lotusPrice: Int = 0,
    /** The set of 蓮寶's bibs, likewise; 0 before the service said. */
    val lotusBibsPrice: Int = 0,
    /** One more pail let go at the 放生池, or handful of food, beyond the day's free three; 0 before the service said. */
    val pondPailPrice: Int = 0,
    val pondFoodPrice: Int = 0,
) {
    /** [credits] in 元 at the fixed rate, as "12" or "0.4"; null before the service said the rate. */
    fun yuan(credits: Int): String? = perYuan.takeIf { it > 0 }?.let {
        java.math.BigDecimal(credits).divide(java.math.BigDecimal(it), 2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    /** Today's free credits left. */
    val freeLeft: Int get() = (limit - used).coerceAtLeast(0)

    /** All the credits there are, given today and bought alike: one kind, spent the same way everywhere. */
    val total: Int get() = freeLeft + paid

    /** Questions that can still be asked, free and bought together. */
    val left: Int get() = (freeLeft + paid) / price.coerceAtLeast(1)

    /** Four fifths of today's free credits gone and nothing bought: time to say so, once. */
    val nearlyUsed: Boolean get() = paid < price && limit > 0 && used * 5 >= limit * 4

    val usedUp: Boolean get() = left == 0
}

/** How an unlock went. */
sealed interface Unlocked {
    data object Done : Unlocked

    /** Not enough bought credits; nothing was taken. */
    data object NotEnough : Unlocked
}

/** How a redeem code went. */
sealed interface Redeemed {
    data class Done(val credits: Int, val months: Int) : Redeemed

    /** The service's own words: wrong code, used already, too many tries. */
    data class Refused(val message: String) : Redeemed
}

/** What goes with a feedback message, said on the page before it is sent. */
data class FeedbackAbout(val version: String, val android: String, val device: String) {
    val line: String get() = "$version · $android · $device"
}

/**
 * One credit pack: [amount] in the smallest unit of [currency] (分 for cny), every pack at the same rate; [methods] names
 * the only ways it may be paid (the service's words, "wechat"), empty for any. [play] is its product id on Google Play
 * ("credits_1500"), where the service sells it there; its price is then Play's own, in the buyer's own money.
 */
data class Pack(
    val id: String,
    val credits: Int,
    val amount: Int,
    val currency: String,
    val methods: List<String> = emptyList(),
    val play: String? = null,
) {
    /** The price as written: "¥10" or "¥12.5". */
    val price: String get() {
        val whole = java.math.BigDecimal(amount).movePointLeft(2).stripTrailingZeros().toPlainString()
        return if (currency == "cny") "¥$whole" else "$whole ${currency.uppercase()}"
    }
}

/** Something credits are exchanged for, once and for good, by its unlock id ("lotus"). */
data class ShopItem(val id: String, val price: Int)

/**
 * What the shop sells; [open] is false until the project has set up payment. Items are exchanged whether or not it is.
 * [buyer] is the service's word for whose credits a Google Play payment buys, handed to Play with it (docs/PLAY.md).
 */
data class Shop(val open: Boolean, val packs: List<Pack>, val items: List<ShopItem> = emptyList(), val buyer: String? = null)

/** What the service found of one Google Play payment it was told of. */
sealed interface PlayVerdict {
    /**
     * Paid and counted: [credits] were added now (0 when this payment was counted before). [consumed]: the service
     * told Play it is used up, so it can be bought again; when it could not, the phone tells Play itself.
     */
    data class Counted(val credits: Int, val consumed: Boolean) : PlayVerdict

    /** Not paid yet (cash at a shop): nothing is added until Play says it is. */
    data object Pending : PlayVerdict

    /** Not a payment that adds credits here: cancelled, or another's. Nothing is added, and it is not asked again. */
    data class Refused(val reason: String) : PlayVerdict
}

/** One line of where credits came from or went: [kind] as the service names it ("purchase", "unlock", "question"…). */
data class CreditLine(val at: Long, val delta: Int, val kind: String)

/** The kinds a question is paid with, and paid back with when it could not be answered. */
private val ASKING = setOf("question", "scripture", "search", "chat", "refund", "vision", "memory")

/**
 * The history as it is read: anything bought, redeemed, exchanged or paid back on its own line, and the
 * questions of one day as one line, so that a day of asking is not a page of threes. Newest first.
 */
fun creditLines(lines: List<CreditLine>, zone: java.time.ZoneId): List<CreditLine> {
    val out = mutableListOf<CreditLine>()
    lines.sortedByDescending { it.at }.forEach { l ->
        if (l.kind !in ASKING) { out += l; return@forEach }
        val day = java.time.Instant.ofEpochMilli(l.at).atZone(zone).toLocalDate()
        val last = out.lastOrNull()
        if (last != null && last.kind == "asking" && java.time.Instant.ofEpochMilli(last.at).atZone(zone).toLocalDate() == day) {
            out[out.lastIndex] = last.copy(delta = last.delta + l.delta)
        } else {
            out += CreditLine(l.at, l.delta, "asking")
        }
    }
    return out.filter { it.delta != 0 }
}

/** The shop as the service tells it; anything malformed is left out, never guessed. */
fun parseShop(text: String): Shop {
    val o = runCatching { LenientJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return Shop(false, emptyList())
    val packs = (o["products"] as? JsonArray).orEmpty().mapNotNull { e ->
        val p = e as? JsonObject ?: return@mapNotNull null
        val id = (p["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
        val credits = (p["credits"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
        val amount = (p["amount"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null
        val methods = (p["methods"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
        val play = (p["play"] as? JsonPrimitive)?.content?.takeIf { PLAY_PRODUCT.matches(it) }
        Pack(id, credits, amount, (p["currency"] as? JsonPrimitive)?.content ?: "cny", methods, play)
    }
    val items = (o["items"] as? JsonArray).orEmpty().mapNotNull { e ->
        val p = e as? JsonObject ?: return@mapNotNull null
        val id = (p["id"] as? JsonPrimitive)?.content ?: return@mapNotNull null
        ShopItem(id, (p["price"] as? JsonPrimitive)?.intOrNull?.takeIf { it > 0 } ?: return@mapNotNull null)
    }
    val buyer = (o["buyer"] as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() && it.length <= 64 }
    return Shop((o["open"] as? JsonPrimitive)?.booleanOrNull == true && packs.isNotEmpty(), packs, items, buyer)
}

/** What a product id on Google Play may be: lower-case letters, digits, underscores and dots, from a letter or digit. */
private val PLAY_PRODUCT = Regex("[a-z0-9][a-z0-9_.]{0,138}")

/** The service's answer to a Google Play payment it was told of; null where it says nothing this app knows. */
fun parsePlayVerdict(text: String): PlayVerdict? {
    val o = runCatching { LenientJson.parseToJsonElement(text) as? JsonObject }.getOrNull() ?: return null
    val consumed = (o["consumed"] as? JsonPrimitive)?.booleanOrNull == true
    return when ((o["state"] as? JsonPrimitive)?.content) {
        "granted" -> PlayVerdict.Counted((o["credits"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0, consumed)
        "counted" -> PlayVerdict.Counted(0, consumed)
        "pending" -> PlayVerdict.Pending
        "cancelled", "not_yours" -> PlayVerdict.Refused((o["state"] as JsonPrimitive).content)
        else -> null
    }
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
) : Web {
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
                    val prices = o["prices"] as? JsonObject
                    val unlockPrices = o["unlockPrices"] as? JsonObject
                    Quota(
                        used,
                        limit,
                        paid = o["paid"]?.jsonPrimitive?.intOrNull ?: 0,
                        memberLeft = o["memberLeft"]?.jsonPrimitive?.intOrNull ?: 0,
                        price = (prices?.get("question") as? JsonPrimitive)?.intOrNull ?: 1,
                        scripturePrice = (prices?.get("scripture") as? JsonPrimitive)?.intOrNull ?: 1,
                        searchPrice = (prices?.get("search") as? JsonPrimitive)?.intOrNull ?: 0,
                        perYuan = o["perYuan"]?.jsonPrimitive?.intOrNull ?: 0,
                        unlocks = (o["unlocks"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet(),
                        lotusPrice = (unlockPrices?.get("lotus") as? JsonPrimitive)?.intOrNull ?: 0,
                        lotusBibsPrice = (unlockPrices?.get("lotus_bibs") as? JsonPrimitive)?.intOrNull ?: 0,
                        pondPailPrice = (prices?.get("pondPail") as? JsonPrimitive)?.intOrNull ?: 0,
                        pondFoodPrice = (prices?.get("pondFood") as? JsonPrimitive)?.intOrNull ?: 0,
                    )
                }
            }.getOrNull()?.let { _quota.value = it }
        }
    }

    /**
     * Adds a redeem code's credits (or membership) to this install, then refreshes the
     * balance. A network failure is thrown as [AskFailure]; a refused code is a [Redeemed.Refused].
     */
    suspend fun redeem(code: String): Redeemed {
        val token = token()
        val result = withContext(io) {
            val body = buildJsonObject { put("code", code.trim()) }.toString()
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/redeem")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r ->
                val o = runCatching { LenientJson.parseToJsonElement(r.body.string()) as? JsonObject }.getOrNull()
                if (r.isSuccessful) {
                    Redeemed.Done(o?.get("credits")?.jsonPrimitive?.intOrNull ?: 0, o?.get("months")?.jsonPrimitive?.intOrNull ?: 0)
                } else {
                    val message = ((o?.get("error") as? JsonObject)?.get("message") as? JsonPrimitive)?.content
                    if (r.code == 400 || r.code == 429) Redeemed.Refused(message.orEmpty()) else throw failureFor(r)
                }
            }
        }
        refreshQuota()
        return result
    }

    /**
     * What the shop sells, and whether it is open; thrown as [AskFailure] when the service cannot be reached. [store]
     * names where this build pays ("play" in Google Play's build), so that the service lists what is sold there.
     */
    suspend fun shop(store: String? = null): Shop {
        val token = token()
        return withContext(io) {
            val url = baseUrl.trimEnd('/') + "/shop" + (store?.let { "?store=$it" } ?: "")
            val request = Request.Builder().url(url).header("Authorization", "Bearer $token").get().build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r ->
                // A service from before the shop has no such page: then it is simply not open.
                if (r.code == 404) return@use Shop(false, emptyList())
                if (!r.isSuccessful) throw failureFor(r)
                parseShop(r.body.string())
            }
        }
    }

    /**
     * A problem, a wish or a thought, to the project: [kind] is "bug", "idea", "wish" or "other"; [log] goes only with
     * a problem. The app's version, Android's and the phone's model go with it, as the page says. [open]: the writer
     * asks that the words alone stand in 蓮友園地 once the project has read them. Thrown as [AskFailure].
     */
    suspend fun feedback(kind: String, text: String, contact: String, log: String?, about: FeedbackAbout, open: Boolean = false) {
        val token = token()
        withContext(io) {
            val body = buildJsonObject {
                put("kind", kind)
                put("text", text.trim())
                put("contact", contact.trim())
                if (log != null) put("log", log)
                put("version", about.version)
                put("os", about.android)
                put("device", about.device)
                put("open", open)
            }.toString()
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/feedback")
                .header("Authorization", "Bearer $token")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r -> if (!r.isSuccessful) throw failureFor(r) }
        }
    }

    /** Where credits came from and went, the service's last fifty; thrown as [AskFailure] when it cannot be read. */
    suspend fun history(): List<CreditLine> {
        val token = token()
        return withContext(io) {
            val request = Request.Builder().url(baseUrl.trimEnd('/') + "/history").header("Authorization", "Bearer $token").get().build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r ->
                if (!r.isSuccessful) throw failureFor(r)
                val o = runCatching { LenientJson.parseToJsonElement(r.body.string()) as? JsonObject }.getOrNull()
                (o?.get("items") as? JsonArray).orEmpty().mapNotNull { e ->
                    val l = e as? JsonObject ?: return@mapNotNull null
                    CreditLine(
                        (l["at"] as? JsonPrimitive)?.content?.toLongOrNull() ?: return@mapNotNull null,
                        (l["delta"] as? JsonPrimitive)?.intOrNull ?: return@mapNotNull null,
                        (l["kind"] as? JsonPrimitive)?.content ?: return@mapNotNull null,
                    )
                }
            }
        }
    }

    /**
     * Tells the service of a payment made through Google Play: it asks Google itself whether [token] paid for
     * [product], and by whom, and adds the credits once, however often it is told. Thrown as [AskFailure] when it
     * cannot be reached or cannot reach Google, so the payment is told again later; nothing paid is lost meanwhile.
     */
    suspend fun playPurchase(product: String, token: String): PlayVerdict {
        val install = token()
        val verdict = withContext(io) {
            val body = buildJsonObject { put("product", product); put("token", token) }.toString()
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/play/purchase")
                .header("Authorization", "Bearer $install")
                .post(body.toRequestBody("application/json".toMediaType()))
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r ->
                // A refusal is an answer (403 another's, 409 cancelled); anything else unheard is asked again later.
                if (!r.isSuccessful && r.code != 403 && r.code != 409) throw failureFor(r)
                parsePlayVerdict(r.body.string()) ?: throw AskFailure(AskFailure.Kind.Protocol, "no verdict (${r.code})")
            }
        }
        if (verdict is PlayVerdict.Counted) refreshQuota()
        return verdict
    }

    /**
     * The payment page (Waffo's, or Stripe's) for [product], to open in the browser; the credits come once it says it is
     * paid. [languages] are the phone's languages for the app in order ("zh-Hans-CN,en-US"), from which the service gives
     * the page the first it has (docs/LANGUAGE.md).
     */
    suspend fun checkout(product: String, languages: String): String {
        val token = token()
        return withContext(io) {
            val body = buildJsonObject {
                put("product", product)
                if (languages.isNotBlank()) put("language", languages)
            }
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/shop/checkout")
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r ->
                if (!r.isSuccessful) throw failureFor(r)
                val o = runCatching { LenientJson.parseToJsonElement(r.body.string()) as? JsonObject }.getOrNull()
                (o?.get("url") as? JsonPrimitive)?.content?.takeIf { it.startsWith("https://") }
                    ?: throw AskFailure(AskFailure.Kind.Network, "no checkout url")
            }
        }
    }

    /**
     * Unlocks [feature] for this install or account, paid once from what was bought; asking again charges nothing.
     * A network failure or a service that cannot do it is thrown as [AskFailure]; then the balance is read again.
     */
    suspend fun unlock(feature: String): Unlocked {
        val token = token()
        val result = withContext(io) {
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/unlock")
                .header("Authorization", "Bearer $token")
                .post(buildJsonObject { put("feature", feature) }.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r ->
                when {
                    r.isSuccessful -> Unlocked.Done
                    r.code == 402 -> Unlocked.NotEnough
                    else -> throw failureFor(r)
                }
            }
        }
        refreshQuota()
        return result
    }

    /**
     * The 放生池 as the service keeps it for this install or account, after doing [ops] ("pail", "feed",
     * "buy_pail", "buy_food", "released"), each once by its id; an empty list only reads. Null from a service
     * that has no pond yet. Thrown as [AskFailure].
     */
    suspend fun pond(ops: List<org.foyue.lotus.feature.pond.PondOp>): org.foyue.lotus.feature.pond.PondReply? {
        val token = token()
        val result = withContext(io) {
            val body = buildJsonObject {
                put("ops", kotlinx.serialization.json.buildJsonArray {
                    for (op in ops) add(buildJsonObject { put("id", op.id); put("kind", op.kind); if (op.n > 0) put("n", op.n); if (op.look.isNotEmpty()) put("look", op.look) })
                })
            }
            val request = Request.Builder()
                .url(baseUrl.trimEnd('/') + "/pond")
                .header("Authorization", "Bearer $token")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val response = try {
                http.newCall(request).execute()
            } catch (e: IOException) {
                throw AskFailure(AskFailure.Kind.Network, e.message, e)
            }
            response.use { r ->
                if (r.code == 404) return@use null
                if (!r.isSuccessful) throw failureFor(r)
                org.foyue.lotus.feature.pond.parsePondReply(r.body.string())
            }
        }
        if (ops.any { it.kind.startsWith("buy_") }) refreshQuota()
        return result
    }

    override suspend fun search(query: String, freshness: String?): List<WebResult> {
        val o = post("/web/search", buildJsonObject {
            put("query", query)
            freshness?.let { put("freshness", it) }
        })
        refreshQuota()
        return (o["results"] as? JsonArray).orEmpty().mapNotNull { e ->
            val r = e as? JsonObject ?: return@mapNotNull null
            fun text(k: String) = (r[k] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()
            WebResult(text("title"), text("url").ifBlank { return@mapNotNull null }, text("snippet"), text("site"), text("date").ifBlank { null })
        }
    }

    override suspend fun read(url: String): WebPage {
        val o = post("/web/read", buildJsonObject { put("url", url) })
        fun text(k: String) = (o[k] as? JsonPrimitive)?.content.orEmpty()
        return WebPage(text("url").ifBlank { url }, text("title"), text("text"), (o["cut"] as? JsonPrimitive)?.booleanOrNull == true)
    }

    /**
     * The words in a recording ([wav], 16 kHz mono), for a phone with no recognizer of its own:
     * through the service, or straight to SiliconFlow with the user's own key there. Only the
     * words come back; nothing is kept.
     */
    suspend fun transcribe(wav: ByteArray, ownKey: String? = null): String {
        val form = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("model", LISTEN_MODEL)
            .addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
            .build()
        val o = if (ownKey != null) send(OpenAiCompatModel.SILICONFLOW + "/audio/transcriptions", ownKey, form)
        else post("/audio/transcriptions", form)
        return (o["text"] as? JsonPrimitive)?.content?.trim().orEmpty()
    }

    /** The times the service could not be reached, by day and network (`/v1/reach`, docs/PROMPTS.md). */
    suspend fun reach(days: Map<String, Map<String, Int>>) {
        post("/reach", buildJsonObject {
            put("days", buildJsonArray {
                days.forEach { (day, nets) ->
                    add(buildJsonObject {
                        put("day", day)
                        nets.forEach { (net, n) -> put(net, n) }
                    })
                }
            })
        })
    }

    /**
     * How the app was used on each kept day ([days]: names and counts, [recited]: each day's whole count), with the
     * phone's properties and settings ([props]); `/v1/usage`, docs/INSIGHT.md. The service keeps each day's latest.
     */
    suspend fun usage(days: Map<String, Map<String, Int>>, recited: Map<String, Int>, props: Map<String, String>) {
        post("/usage", buildJsonObject {
            put("days", buildJsonArray {
                (days.keys + recited.keys).toSortedSet().forEach { day ->
                    add(buildJsonObject {
                        put("day", day)
                        put("counts", buildJsonObject { days[day]?.forEach { (k, n) -> put(k, n) } })
                        put("recited", recited[day] ?: 0)
                    })
                }
            })
            put("props", buildJsonObject { props.forEach { (k, v) -> put(k, v) } })
        })
    }

    /** A crash, sent by itself on the next open (`/v1/crash`): where it happened and on what, nothing the user wrote. */
    suspend fun crash(trace: String, about: FeedbackAbout) {
        post("/crash", buildJsonObject {
            put("trace", trace)
            put("version", about.version)
            put("os", about.android)
            put("model", about.device)
        })
    }

    /** A POST to the service as this install; a refusal is thrown in the service's own words. */
    private suspend fun post(path: String, body: JsonObject): JsonObject =
        post(path, body.toString().toRequestBody("application/json".toMediaType()))

    private suspend fun post(path: String, body: RequestBody): JsonObject = send(baseUrl.trimEnd('/') + path, token(), body)

    private suspend fun send(url: String, token: String, body: RequestBody): JsonObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .post(body)
            .build()
        // Given up on, the request goes too, up to the reply's last byte: a take the user left is not still being sent.
        return suspendCancellableCoroutine { waiting ->
            val call = http.newCall(request)
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    waiting.resumeWithException(AskFailure(AskFailure.Kind.Network, e.message, e))
                }
                override fun onResponse(call: Call, response: Response) {
                    try {
                        waiting.resume(reply(response))
                    } catch (e: IOException) {
                        waiting.resumeWithException(AskFailure(AskFailure.Kind.Network, e.message, e))
                    } catch (e: AskFailure) {
                        waiting.resumeWithException(e)
                    }
                }
            })
        }
    }

    private fun reply(response: Response): JsonObject = response.use { r ->
        if (!r.isSuccessful) throw failureFor(r)
        val body = r.body.string()
        runCatching { LenientJson.parseToJsonElement(body) as? JsonObject }.getOrNull()
            ?: throw AskFailure(AskFailure.Kind.Protocol, "Malformed reply")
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
        /** Not a secret: the address of the proxy, which holds the key (a debug build may name a local one). */
        val BASE_URL: String = org.foyue.lotus.BuildConfig.SERVICE_URL

        /** SiliconFlow's speech recognizer, as `server/` names it. */
        const val LISTEN_MODEL = "FunAudioLLM/SenseVoiceSmall"
    }
}
