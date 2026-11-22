package org.foyue.lotus.feature.pond

import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.AppContainer
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.ask.LenientJson

/** One thing done at the pond, as the service is told of it: done once by its [id], however often it is sent. [look] is a creature's. */
data class PondOp(val id: String, val kind: String, val n: Int = 0, val look: String = "")

/** What things cost at the pond, once the service has said: a handful of food, and each creature by its look's key. */
data class PondPrices(val pail: Int = 0, val food: Int = 0, val fish: Map<String, Int> = emptyMap())

/** The pond as the service keeps it, how each op went ("ok", "none", "not_enough", "full", "enough", "bad"), and what things cost. */
data class PondReply(val state: PondDay, val results: Map<String, String>, val prices: PondPrices)

internal fun parsePondReply(text: String): PondReply? {
    val o = LenientJson.parseToJsonElement(text) as? JsonObject ?: return null
    fun int(key: String, from: JsonObject = o) = from[key]?.jsonPrimitive?.intOrNull ?: 0
    val state = PondDay(
        day = o["day"]?.jsonPrimitive?.content ?: return null,
        pails = int("pails"),
        feeds = int("feeds"),
        boughtPails = int("boughtPails"),
        boughtFood = int("boughtFood"),
        released = int("released"),
        waiting = (o["waiting"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }.orEmpty(),
        countedToday = int("countedToday"),
        fishToday = int("fishToday"),
        foodToday = int("foodToday"),
        // A service from before 11-21 counts no days: 0, and this phone's own count stands (`PondDay.heard`).
        days = int("days"),
        opened = int("opened").coerceAtLeast(1),
    )
    val results = (o["results"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }.orEmpty()
    val prices = o["prices"] as? JsonObject
    val fish = (prices?.get("fish") as? JsonObject)?.mapNotNull { (k, v) -> v.jsonPrimitive.intOrNull?.let { k to it } }?.toMap().orEmpty()
    return PondReply(state, results, PondPrices(prices?.let { int("pail", it) } ?: 0, prices?.let { int("food", it) } ?: 0, fish))
}

/** The pond's day, as the service reckons it (China's day, UTC+8), so that the phone and the service agree. */
fun pondDayOf(at: Instant): String = at.atOffset(ZoneOffset.ofHours(8)).toLocalDate().toString()

/**
 * The prices as kept on the phone between runs ("pail:0,food:1,r:2,…"), so that the market shows what things cost
 * before the service has answered, and offline. Only the service's word is ever paid against: these are for reading.
 */
internal fun encodePrices(p: PondPrices): String =
    (listOf("pail" to p.pail, "food" to p.food) + p.fish.toList()).joinToString(",") { (k, v) -> "$k:$v" }

internal fun decodePrices(text: String): PondPrices {
    val all = text.split(',').mapNotNull { part ->
        val bits = part.split(':')
        val n = bits.getOrNull(1)?.toIntOrNull()
        if (bits.size != 2 || bits[0].isBlank() || n == null) null else bits[0] to n
    }.toMap()
    return PondPrices(all["pail"] ?: 0, all["food"] ?: 0, all.filterKeys { it != "pail" && it != "food" })
}

/** The pending ops as kept in settings, and back. */
internal fun encodeOps(ops: List<PondOp>): String = ops.joinToString(",") { "${it.id}:${it.kind}:${it.n}" + if (it.look.isNotEmpty()) ":${it.look}" else "" }

internal fun decodeOps(text: String): List<PondOp> = text.split(',').mapNotNull { part ->
    val bits = part.split(':')
    if (bits.size !in 3..4 || bits[0].isBlank()) null else PondOp(bits[0], bits[1], bits[2].toIntOrNull() ?: 0, bits.getOrNull(3).orEmpty())
}

/** What [ops] still waiting do to [state], as the service will do them: what the phone shows until it hears back. */
internal fun applyPending(state: PondDay, ops: List<PondOp>): PondDay = ops.fold(state) { s, op ->
    when (op.kind) {
        "pail" -> s.takePail() ?: s
        "feed" -> s.takeFeed() ?: s
        "released" -> s.letGo(op.n)
        "take_fish" -> s.takeFish(op.look) ?: s
        else -> s
    }
}

/**
 * The 放生池 kept with the service (`/v1/pond`), so that what was bought and how far the places have opened follow
 * the person, and the day is the service's. Every op is written on the phone before it is sent and sent again until
 * the service has answered it; the service does each once by its id, so nothing is lost and nothing paid twice.
 * Taking a pail or a handful happens at once on the phone, and the service's answer then stands; a purchase waits
 * for the service.
 */
class PondSync(private val c: AppContainer) {
    private val lock = Mutex()

    private val _prices = MutableStateFlow(PondPrices())

    /** How each purchase went, as the service answered it, until [buy] reads it. */
    private val answered = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** The purchases this run of the app made; anything else bought is from a run that was killed (see [sweep]). */
    private val mine = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /** Whether the purchases left behind by an earlier run have been dropped; done once, before the first push. */
    private val swept = java.util.concurrent.atomic.AtomicBoolean(false)

    /** What things cost, once the service has said; nothing before. */
    val prices: StateFlow<PondPrices> = _prices

    init {
        // The last prices the service said, so that the market shows them even before it is reached again.
        c.appScope.launch {
            val kept = decodePrices(c.settings.pondPrices())
            if (_prices.value == PondPrices()) _prices.value = kept
        }
    }

    fun today(): String = pondDayOf(c.time.now().toInstant())

    /** One of today's pails ("pail") or handfuls ("feed"): whether there was one. */
    suspend fun take(kind: String): Boolean {
        val today = today()
        val op = PondOp(UUID.randomUUID().toString(), kind)
        val taken = c.settings.changePondDay({ d ->
            val on = d.on(today)
            if (kind == "pail") on.takePail() else on.takeFeed()
        }, add = op) != null
        if (taken) c.appScope.launch { runCatching { push() } }
        return taken
    }

    /** A creature bought at the market, of [look], taken from those waiting into the pail: whether it was waiting. */
    suspend fun takeFish(look: String): Boolean {
        val op = PondOp(UUID.randomUUID().toString(), "take_fish", look = look)
        val taken = c.settings.changePondDay({ d -> d.takeFish(look) }, add = op) != null
        if (taken) c.appScope.launch { runCatching { push() } }
        return taken
    }

    /** [n] creatures let go, toward the places further off. */
    suspend fun released(n: Int) {
        if (n <= 0) return
        val op = PondOp(UUID.randomUUID().toString(), "released", n)
        c.settings.changePondDay({ it.on(today()).letGo(n) }, add = op)
        c.appScope.launch { runCatching { push() } }
    }

    /**
     * One more pail ("buy_pail") or handful ("buy_food"), paid from credits, under [id]: "ok", "not_enough", or
     * "failed" when the service could not be reached. A failed purchase is not kept to be sent later, so nothing is
     * ever paid for that the user saw fail; asked again with the same [id] (再試一次), the service answers it as it did
     * if it had in fact heard it, so it is never paid twice.
     */
    suspend fun buy(kind: String, id: String, look: String = ""): String {
        val op = PondOp(id, kind, look = look)
        sweep()
        mine += id
        c.settings.changePondDay({ d -> d }, add = op)
        val went = try {
            push()
            // Answered by this push, or by another that went out meanwhile and took it along.
            answered.remove(op.id) ?: "failed"
        } catch (e: AskFailure) {
            answered.remove(op.id) ?: "failed"
        }
        if (went == "failed") c.settings.dropPondOp(op.id)
        return went
    }

    /**
     * Several purchases sent together in one request, each [Pick] under its own id: what the service answered each
     * ("ok", "not_enough", "full", "enough"), or "failed" for those it could not be reached for, which are not kept to be
     * sent later and keep their ids so that asking again never pays twice.
     */
    suspend fun buyAll(picks: List<Pick>): Map<String, String> {
        sweep()
        for (p in picks) {
            val op = if (p.food) PondOp(p.id, "buy_food") else PondOp(p.id, "buy_fish", look = p.item)
            mine += p.id
            c.settings.changePondDay({ d -> d }, add = op)
        }
        try {
            push()
        } catch (_: AskFailure) {
        }
        val went = picks.associate { it.id to (answered.remove(it.id) ?: "failed") }
        for ((id, result) in went) if (result == "failed") c.settings.dropPondOp(id)
        return went
    }

    /** What is picked into the pail at the market and not yet paid for; kept while the app runs, never charged. */
    val cart = kotlinx.coroutines.flow.MutableStateFlow<List<Pick>>(emptyList())

    /** A new purchase's id. */
    fun newId(): String = UUID.randomUUID().toString()

    /**
     * Purchases left behind by a run of the app that was killed between writing the op and hearing back: dropped,
     * never sent. The user saw that purchase fail, or never saw it at all, so it is never paid for afterwards; what
     * only takes or counts ("pail", "feed", "released", "take_fish") still waits and is sent, as it costs nothing.
     * Done once a run, before anything is bought or pushed.
     */
    private suspend fun sweep() {
        if (!swept.compareAndSet(false, true)) return
        for (op in c.settings.pondPending()) if (op.kind.startsWith("buy_") && op.id !in mine) c.settings.dropPondOp(op.id)
    }

    /** Sends what waits and takes the service's word for the pond; null from a service with no pond yet. */
    suspend fun push(): PondReply? = lock.withLock {
        sweep()
        val pending = c.settings.pondPending()
        val reply = c.service.pond(pending) ?: return@withLock null
        _prices.value = reply.prices
        c.settings.setPondPrices(encodePrices(reply.prices))
        for ((id, result) in reply.results) if (pending.any { it.id == id && it.kind.startsWith("buy_") }) answered[id] = result
        c.settings.settlePond(reply.state, reply.results.keys)
        reply
    }
}
