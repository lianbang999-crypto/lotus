package org.foyue.lotus.feature.nianfo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import org.foyue.lotus.data.Record

/** What holds the day's beans. Saved in 設定 under [key], which never changes. */
enum class Vessel(val key: String) {
    Bowl("bowl"),
    Water("water"),
    ;

    companion object {
        fun of(key: String?): Vessel = entries.firstOrNull { it.key == key } ?: Bowl
    }
}

/** A bean being carried by the finger. */
internal class CarriedBean(val white: Boolean, val from: Offset) {
    var at: Offset = from
    var moved = false
}

/** A bean in the air on its way down. */
internal class Flight(
    val id: String,
    val white: Boolean,
    val from: Offset,
    val to: Offset,
    val u: Float,
    val v: Float,
    val started: Float,
    /** A bean let go short of the bowl, going back to wait: it writes nothing. */
    val returning: Boolean = false,
    /** How far it rises above the higher of its two ends. */
    arc: Float = 58f,
    val lasts: Float = LedgerStage.FLIGHT_SECONDS,
    /** How large it is when it sets off. */
    val fromSize: Float = LEDGER_SEED_SIZE,
) {
    val high = min(from.y, to.y) - arc
}

internal class Ripple(val at: Offset, val started: Float, val lasts: Float, val reach: Float, val strength: Float) {
    val touched = HashSet<Any>()
    fun radius(now: Float) = 8f + (now - started) / lasts * reach
}

internal class Sinking(val at: Offset, val white: Boolean, val rot: Float, val started: Float)
internal class Lifted(val at: Offset, val white: Boolean, val rot: Float, val started: Float)
internal class Droplet(val at: Offset, val vx: Float, val vy: Float, val started: Float)

/** A thing that rocks on the water when a ripple reaches it. */
internal class Rocking(val at: Offset) {
    var angle = 0f
    var speed = 0f
}

internal const val LEDGER_SEED_SIZE = 17f
internal const val CARRIED_SIZE = 20f

/**
 * Everything that moves on the 功過格's page, in the page's units. It knows nothing of what a bean
 * means: both colours fly, land and rest alike. [frame] changes whenever there is something new to
 * draw, and only the drawing reads it, so an animating page never recomposes.
 *
 * The beans are drawn from the records: [sync] brings the pile into line with the database, while a bean
 * just put down flies ahead of its write ([launch]), and [cancel] takes it away again if the write fails.
 */
internal class LedgerStage {
    var frame by mutableLongStateOf(0L)
        private set

    val pile = BeanPile()
    val flights = ArrayList<Flight>()
    val ripples = ArrayList<Ripple>()
    val sinking = ArrayList<Sinking>()
    val lifted = ArrayList<Lifted>()
    val droplets = ArrayList<Droplet>()
    val leaves = listOf(Rocking(Offset(82f, 194f)), Rocking(Offset(262f, 180f)), Rocking(Offset(258f, 90f)))
    val petalOnWater = Rocking(Offset(0f, 0f))

    var carried: CarriedBean? = null
    var vessel = Vessel.Bowl
        private set

    /** 0 is the bowl, 1 the water; between them the page is changing over. */
    var change = 0f
        private set

    /** The bowl's sway, in radians. */
    var sway = 0f
        private set
    private var swaySpeed = 0f

    /** Seconds since the page opened. */
    var clock = 0f
        private set

    var petalX = 136f
        private set
    var petalY = 96f
        private set
    private var petalVx = 0f
    private var petalVy = 0f
    private var nextQuiet = 5f

    /** Ticks owed under the finger since last asked. */
    private var ticks = 0

    private val pending = HashSet<String>()
    /** Whether the page has anything on it yet, or a finger has been down: the hop is then not needed. */
    private var greeted = false
    private var seen = false
    private var still = false

    fun drainTicks(): Int {
        val n = ticks + pile.drainLandings()
        ticks = 0
        return n
    }

    fun redraw() {
        frame++
    }

    /** How far down the page the two waiting beans lie, set from the room there is. */
    var seedY = 322f

    fun seed(white: Boolean) = Offset(if (white) 112f else 228f, seedY)

    /** A carried bean let go where nothing receives it. */
    fun goBack(bean: CarriedBean) {
        if (!still) flights += Flight("back", bean.white, bean.at, seed(bean.white), 0f, 0f, clock, returning = true, fromSize = CARRIED_SIZE)
        redraw()
    }

    /** Animations off: whatever is on its way arrives, and nothing moves by itself. */
    fun holdStill(on: Boolean) {
        still = on
        if (!on) return
        while (flights.isNotEmpty()) land(flights.removeAt(flights.size - 1))
        pile.rest()
        ripples.clear()
        sinking.clear()
        lifted.clear()
        droplets.clear()
        sway = 0f
        swaySpeed = 0f
        change = if (vessel == Vessel.Water) 1f else 0f
        redraw()
    }

    fun setVessel(v: Vessel) {
        if (!seen) change = if (v == Vessel.Water) 1f else 0f
        seen = true
        if (v == vessel) return
        vessel = v
        if (still) change = if (v == Vessel.Water) 1f else 0f
        nextQuiet = clock + 3f
        redraw()
    }

    /** Brings the pile into line with the day's records, oldest first; beans still in the air wait for their landing. */
    fun sync(records: List<Record>, rests: Map<String, BeanRest>) {
        val ids = records.mapTo(HashSet()) { it.id }
        if (ids.isNotEmpty()) greeted = true
        pending.removeAll(ids)
        val gone = pile.beans.filter { it.id !in ids && it.id !in pending }
        gone.forEach { pile.remove(it.id) }
        flights.removeAll { !it.returning && it.id !in ids && it.id !in pending }
        records.sortedBy { it.createdAt }.forEach { r ->
            if (r.id !in pile && flights.none { it.id == r.id }) pile.settle(r.id, r.white, rests[r.id])
        }
        redraw()
    }

    /**
     * A bean let go at [from]: on its way to [to] on the water or the floor (u, v) of the bowl, or to
     * where its id says. From a waiting place it flies in an arc; carried over its place and let go, it
     * just falls from the finger; carried only as far as the bowl's side, it goes over the lip.
     */
    fun launch(id: String, white: Boolean, from: Offset, to: Offset?, u: Float, v: Float) {
        pending += id
        greeted = true
        val carried = from != seed(white)
        val size = if (carried) CARRIED_SIZE else LEDGER_SEED_SIZE
        val ground = BowlShape.groundY(u, v)
        val f = when {
            to != null -> Flight(id, white, from, to + Offset(0f, 5f), u, v, clock, arc = 0f, lasts = LET_FALL_SECONDS, fromSize = size)
            vessel == Vessel.Water -> {
                val s = id.hashCode()
                val target = Offset(POND_CENTER.x - 30f + (mix(s) - 0.5f) * 150f, POND_CENTER.y - 8f + (mix(s + 7) - 0.5f) * 70f)
                Flight(id, white, from, target, u, v, clock, fromSize = size)
            }
            carried && from.y < ground ->
                Flight(id, white, from, Offset(BowlShape.CENTER_X + u, from.y + (ground - from.y) * 0.45f), u, v, clock, arc = 0f, lasts = LET_FALL_SECONDS, fromSize = size)
            else -> {
                val target = Offset(BowlShape.CENTER_X + u, min(ground - 66f, BowlShape.RIM_Y - 16f))
                Flight(id, white, from, target, u, v, clock, arc = if (carried) 18f else 58f, fromSize = size)
            }
        }
        if (still) land(f) else flights += f
        redraw()
    }

    /** Where a bean with this id falls if the finger does not say. */
    fun landingOf(id: String): Offset {
        val s = id.hashCode()
        val a = mix(s) * 6.283f
        val d = 6f + mix(s + 9) * 30f
        return Offset(kotlin.math.cos(a) * d, sin(a) * d)
    }

    /** The write failed: the bean was never put down. */
    fun cancel(id: String) {
        pending -= id
        flights.removeAll { it.id == id }
        pile.remove(id)
        redraw()
    }

    /** The user took a bean back: it rises out of the bowl. */
    fun takeOut(id: String) {
        val bean = pile.beans.firstOrNull { it.id == id }
        if (bean != null && vessel == Vessel.Bowl && !still) {
            lifted += Lifted(Offset(BowlShape.CENTER_X + bean.u, BowlShape.groundY(bean.u, bean.v)), bean.white, bean.rot, clock)
        }
        pile.remove(id)
        redraw()
    }

    /** A finger set down on the page, away from the waiting beans. Returns the bean it touched, if any. */
    fun touch(at: Offset): PiledBean? {
        if (vessel == Vessel.Bowl) {
            val bean = pile.at(at.x, at.y, BowlShape.BEAN + 8f)
            if (bean != null) {
                if (!still) pile.hop(bean.id)
                redraw()
                return bean
            }
            val nx = (at.x - BowlShape.CENTER_X) / (BowlShape.RIM_RX + 8f)
            val ny = (at.y - BowlShape.RIM_Y - 30f) / (BowlShape.RIM_RY + 60f)
            if (hypot(nx, ny) < 1f && !still) {
                swaySpeed += if (at.x < BowlShape.CENTER_X) -0.7f else 0.7f
                pile.jolt()
                ticks++
            }
        } else if (onWater(at, 1f) && !still) {
            ripples += Ripple(at, clock, 1.5f, 58f, 0.75f)
            ticks++
        }
        redraw()
        return null
    }

    fun onWater(at: Offset, within: Float): Boolean {
        val x = (at.x - POND_CENTER.x) / POND_RX
        val y = (at.y - POND_CENTER.y) / POND_RY
        return x * x + y * y < within
    }

    /** The phone tilted or moved, in the page's units per second squared. */
    fun feel(forceU: Float, forceV: Float, dt: Float) {
        if (still) return
        pile.tilt(forceU, forceV, dt)
        petalVx += forceU * dt * 0.04f
        petalVy += forceV * dt * 0.03f
    }

    fun advance(dt: Float) {
        clock += dt
        pile.advance(dt)
        swaySpeed += pile.drainKick()
        swaySpeed += (-sway * 120f - swaySpeed * 7f) * dt
        sway = (sway + swaySpeed * dt).coerceIn(-0.075f, 0.075f)

        val target = if (vessel == Vessel.Water) 1f else 0f
        change += sign(target - change) * min(abs(target - change), dt / 0.3f)

        val landing = flights.filter { clock - it.started >= it.lasts }
        flights.removeAll(landing)
        landing.forEach(::land)

        lifted.removeAll { clock - it.started > 0.38f }
        sinking.removeAll { clock - it.started > 1.4f }
        droplets.removeAll { clock - it.started > 0.42f }
        ripples.removeAll { clock - it.started > it.lasts + 0.5f }

        for (l in leaves + petalOnWater) {
            l.speed += (-l.angle * 34f - l.speed * 2.4f) * dt
            l.angle += l.speed * dt
        }
        for (r in ripples) {
            for (l in leaves) {
                if (l !in r.touched && hypot(l.at.x - r.at.x, (l.at.y - r.at.y) / 0.56f) < r.radius(clock)) {
                    r.touched += l
                    l.speed += (if (l.at.x < r.at.x) -1f else 1f) * 0.42f * r.strength
                }
            }
            if (petalOnWater !in r.touched && hypot(petalX - r.at.x, (petalY - r.at.y) / 0.56f) < r.radius(clock)) {
                r.touched += petalOnWater
                val d = hypot(petalX - r.at.x, petalY - r.at.y).let { if (it == 0f) 1f else it }
                petalVx += (petalX - r.at.x) / d * 16f * r.strength
                petalVy += (petalY - r.at.y) / d * 9f * r.strength
            }
        }
        petalVx *= 1f - 1.4f * dt
        petalVy *= 1f - 1.4f * dt
        petalX += (petalVx + sin(clock / 5.2f) * 2.2f) * dt
        petalY += (petalVy + sin(clock / 6.1f + 1.5f) * 1.1f) * dt
        val ox = (petalX - POND_CENTER.x) / (POND_RX - 22f)
        val oy = (petalY - POND_CENTER.y) / (POND_RY - 16f)
        if (ox * ox + oy * oy > 1f) {
            petalVx += (POND_CENTER.x - petalX) * 0.04f
            petalVy += (POND_CENTER.y - petalY) * 0.05f
        }
        // Now and then the pond stirs by itself.
        if (vessel == Vessel.Water && clock > nextQuiet) {
            nextQuiet = clock + 7f + mix((clock * 1000f).toInt()) * 5f
            val at = Offset(POND_CENTER.x + (mix((clock * 700f).toInt()) - 0.5f) * 170f, POND_CENTER.y + (mix((clock * 900f).toInt()) - 0.5f) * 100f)
            ripples += Ripple(at, clock, 2.6f, 60f, 0.45f)
        }
        redraw()
    }

    private fun land(f: Flight) {
        if (f.returning) return
        if (vessel == Vessel.Bowl) {
            val floor = BowlShape.groundY(f.u, f.v)
            pile.drop(f.id, f.white, f.u, f.v, floor - f.to.y)
            if (still) pile.rest()
        } else {
            // It sinks out of sight; in the bowl, should the user turn there, it is lying with the others.
            pile.settle(f.id, f.white)
            ticks++
            if (!still) {
                ripples += Ripple(f.to, clock, 1.9f, 84f, 1f)
                val s = f.id.hashCode()
                repeat(6) { i ->
                    val a = -Math.PI.toFloat() * (0.15f + 0.7f * i / 5f)
                    droplets += Droplet(f.to, kotlin.math.cos(a) * (60f + mix(s + i) * 50f), sin(a) * (110f + mix(s + i + 9) * 70f), clock)
                }
                sinking += Sinking(f.to, f.white, mix(s + 2) * 6f, clock)
            }
        }
    }

    /**
     * Whether nothing is happening but the petal's slow drift, which needs far fewer frames.
     */
    val calm: Boolean
        get() = carried == null && flights.isEmpty() && ripples.isEmpty() && sinking.isEmpty() && lifted.isEmpty() &&
            droplets.isEmpty() && !pile.moving && (change == 0f || change == 1f) && abs(sway) < 0.001f && abs(swaySpeed) < 0.01f &&
            leaves.all { abs(it.speed) < 0.01f } && abs(petalVx) + abs(petalVy) < 0.5f && !greeting

    /**
     * How far a waiting bean is off the ground as the page opens on an empty day: each gives one small
     * hop, once, which says that they can be picked up. Nothing is said, and it does not come again.
     */
    fun seedHop(white: Boolean): Float {
        if (still || greeted) return 0f
        val p = (clock - (if (white) HOP_AT else HOP_AT + HOP_APART)) / HOP_SECONDS
        return if (p <= 0f || p >= 1f) 0f else sin(p * Math.PI.toFloat()) * HOP_HIGH
    }

    /** Whether the waiting beans still have their hop to give. */
    private val greeting: Boolean get() = !still && !greeted && clock < HOP_AT + HOP_APART + HOP_SECONDS

    companion object {
        const val FLIGHT_SECONDS = 0.4f
        const val LET_FALL_SECONDS = 0.14f
        private const val HOP_AT = 0.7f
        private const val HOP_APART = 0.22f
        private const val HOP_SECONDS = 0.36f
        private const val HOP_HIGH = 7f

        /** Where each bean came to rest, kept while the app runs: reopening the page finds them there. */
        val rests = HashMap<String, BeanRest>()
    }
}
