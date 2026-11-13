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

/** One thing done at the pond, as the service is told of it: done once by its [id], however often it is sent. */
data class PondOp(val id: String, val kind: String, val n: Int = 0)

/** The pond as the service keeps it, how each op went ("ok", "none", "not_enough", "bad"), and what a pail and a handful cost. */
data class PondReply(val state: PondDay, val results: Map<String, String>, val pailPrice: Int, val foodPrice: Int)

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
    )
    val results = (o["results"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }.orEmpty()
    val prices = o["prices"] as? JsonObject
    return PondReply(state, results, prices?.let { int("pail", it) } ?: 0, prices?.let { int("food", it) } ?: 0)
}

/** The pond's day, as the service reckons it (China's day, UTC+8), so that the phone and the service agree. */
fun pondDayOf(at: Instant): String = at.atOffset(ZoneOffset.ofHours(8)).toLocalDate().toString()

/** The pending ops as kept in settings, and back. */
internal fun encodeOps(ops: List<PondOp>): String = ops.joinToString(",") { "${it.id}:${it.kind}:${it.n}" }

internal fun decodeOps(text: String): List<PondOp> = text.split(',').mapNotNull { part ->
    val bits = part.split(':')
    if (bits.size != 3 || bits[0].isBlank()) null else PondOp(bits[0], bits[1], bits[2].toIntOrNull() ?: 0)
}

/** What [ops] still waiting do to [state], as the service will do them: what the phone shows until it hears back. */
internal fun applyPending(state: PondDay, ops: List<PondOp>): PondDay = ops.fold(state) { s, op ->
    when (op.kind) {
        "pail" -> s.takePail() ?: s
        "feed" -> s.takeFeed() ?: s
        "released" -> s.copy(released = s.released + op.n)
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

    private val _prices = MutableStateFlow(0 to 0)

    /** A pail's price and a handful's, once the service has said; 0 before. */
    val prices: StateFlow<Pair<Int, Int>> = _prices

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

    /** [n] creatures let go, toward the places further off. */
    suspend fun released(n: Int) {
        if (n <= 0) return
        val op = PondOp(UUID.randomUUID().toString(), "released", n)
        c.settings.changePondDay({ it.copy(released = it.released + n) }, add = op)
        c.appScope.launch { runCatching { push() } }
    }

    /**
     * One more pail ("buy_pail") or handful ("buy_food"), paid from credits: "ok", "not_enough", or "failed" when the
     * service could not be reached (the purchase then waits, and goes when it can, never twice).
     */
    suspend fun buy(kind: String): String {
        // One of the same kind still waiting to be heard of is that purchase: asked again, it is sent again, not made twice.
        val op = c.settings.pondPending().firstOrNull { it.kind == kind } ?: PondOp(UUID.randomUUID().toString(), kind).also {
            c.settings.changePondDay({ d -> d }, add = it)
        }
        return try {
            push()?.results?.get(op.id) ?: "failed"
        } catch (e: AskFailure) {
            "failed"
        }
    }

    /** Sends what waits and takes the service's word for the pond; null from a service with no pond yet. */
    suspend fun push(): PondReply? = lock.withLock {
        val pending = c.settings.pondPending()
        val reply = c.service.pond(pending) ?: return@withLock null
        _prices.value = reply.pailPrice to reply.foodPrice
        c.settings.settlePond(reply.state, reply.results.keys)
        reply
    }
}
