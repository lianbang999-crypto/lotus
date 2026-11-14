package org.foyue.lotus.feature.nianfo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random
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
internal class CarriedBean(val white: Boolean, val from: Offset, val since: Float = 0f) {
    var at: Offset = from
    var moved = false
}

/** A bean between the jar and the bowl: [into] the bowl it falls freely; out of it, it goes over the lip. */
internal class Stream(
    val id: String,
    val white: Boolean,
    val into: Boolean,
    val from: Offset,
    val to: Offset,
    val u: Float,
    val v: Float,
    val home: Float,
    val started: Float,
    val lasts: Float,
    val fromSize: Float,
    val toSize: Float,
    val rot: Float,
    val high: Float,
)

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
    private var lastDrawn = Offset.Zero


    private var drewNothingNew = false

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
    var seedY = 340f
    private var whiteBorn = -1f
    private var blackBorn = -1f

    fun seed(white: Boolean): Offset = seedAt(white, viewEase)

    /** Where a waiting bean lies, the jar shut (0) or open (1). */
    fun seedAt(white: Boolean, q: Float) =
        Offset(if (white) 84f - 22f * q else 256f + 22f * q, seedY + (maxOf(seedY, VIEW_SEED_Y) - seedY) * q)

    /** How grown a waiting bean is: the one that takes the place of a bean just put down comes up gently. */
    fun seedGrown(white: Boolean): Float {
        val p = ((clock - if (white) whiteBorn else blackBorn) / 0.24f).coerceIn(0f, 1f)
        return if (still) 1f else p * p * (3f - 2f * p)
    }

    /** A bean in the hand: it swells a little past its size and settles, not all at once. */
    fun carriedSize(bean: CarriedBean): Float {
        val p = ((clock - bean.since) / 0.16f).coerceIn(0f, 1f) - 1f
        return LEDGER_SEED_SIZE + (CARRIED_SIZE - LEDGER_SEED_SIZE) * (1f + 2.7f * p * p * p + 1.7f * p * p)
    }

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
        finishPours()
        viewT = if (viewing) 1f else 0f
        jarAlpha = 1f
        jarTilt = 0f
        jarWob = 0f
        jarWobSpeed = 0f
        bowlTip = 0f
        petalState = 0
        petalAlpha = 0f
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
        petalUntil = clock
        if (still) change = if (v == Vessel.Water) 1f else 0f
        nextQuiet = clock + 3f
        redraw()
    }

    /** Brings the pile into line with the day's records, oldest first; beans still in the air wait for their landing. */
    fun sync(records: List<Record>, rests: Map<String, BeanRest>) {
        val ids = records.mapTo(HashSet()) { it.id }
        if (ids.isNotEmpty()) greeted = true
        pending.removeAll(ids)
        records.forEach {
            known[it.id] = it.toJarBean()
            pile.turnOver(it.id, it.white, hop = !still)
        }
        val gone = pile.beans.filter { !fromJar(it.id) && it.id !in ids && it.id !in pending }
        gone.forEach { pile.remove(it.id) }
        flights.removeAll { !it.returning && it.id !in ids && it.id !in pending }
        val back = ArrayList<PiledBean>()
        records.sortedBy { it.createdAt }.forEach { r ->
            if (r.id !in pile && r.id !in outgoing && flights.none { it.id == r.id } && streams.none { it.id == r.id }) {
                pile.settle(r.id, r.white, rests[r.id])
                if (comingBack.remove(r.id) && !still) back += pile.beans.last()
            }
        }
        // After all have settled, as settling lays everything down.
        back.forEach {
            it.z = 26f
            it.lively = 0.25f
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
        if (white) whiteBorn = clock else blackBorn = clock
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

    /** Another day's bowl is turned to: nothing of this day's stays, not even what is in the air. */
    fun clearDay() {
        pending.clear()
        flights.clear()
        sinking.clear()
        lifted.clear()
        pile.clear()
        streams.clear()
        pourQueue.clear()
        outgoing.clear()
        pouredThen = null
        bowlFadeAt = clock
        redraw()
    }

    /** The write failed: the bean was never put down. */
    fun cancel(id: String) {
        pending -= id
        flights.removeAll { it.id == id }
        // Landed before the write gave up: it rises out again, as one taken back does, rather than blinking away.
        pile.beans.firstOrNull { it.id == id }?.let { bean ->
            if (vessel == Vessel.Bowl && !still) {
                lifted += Lifted(Offset(BowlShape.CENTER_X + bean.u, BowlShape.groundY(bean.u, bean.v)), bean.white, bean.rot, clock)
            }
        }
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
        // It may have gone over the lip already: it is taken out of the jar as well.
        leaveJar(listOf(id))
        redraw()
    }

    private fun leaveJar(ids: Collection<String>) {
        outgoing.removeAll(ids.toSet())
        if (jarBeans.none { it.id in ids }) return
        jarBeans = jarBeans.filter { it.id !in ids }
        fillJar()
        recount()
    }

    /** The day's beans poured by hand are wanted back: they come out of the jar and fall into the bowl again. */
    fun takeBackPour(ids: Collection<String>) {
        leaveJar(ids)
        comingBack += ids
        redraw()
    }

    /** A finger set down on the page, away from the waiting beans. Returns the bean it touched, if any. */
    fun touch(page: Offset): PiledBean? {
        val at = page - Offset(0f, bowlDrop)
        if (viewing) {
            pile.at(at.x, at.y, BowlShape.BEAN + 8f)?.let { if (!still) pile.hop(it.id) }
            redraw()
            return null
        }
        return touchShut(at)
    }

    /** Whether a finger on the page is on the bowl, which it can then draw down towards the jar. */
    fun overBowl(page: Offset): Boolean {
        val at = page - Offset(0f, bowlDrop)
        val x = (at.x - BowlShape.CENTER_X) / (BowlShape.RIM_RX + 8f)
        val y = (at.y - BowlShape.RIM_Y - 30f) / (BowlShape.RIM_RY + 60f)
        return vessel == Vessel.Bowl && hypot(x, y) < 1f
    }

    private fun touchShut(at: Offset): PiledBean? {
        if (vessel == Vessel.Bowl) {
            val bean = pile.at(at.x, at.y, BowlShape.BEAN + 8f)
            if (bean != null) {
                if (!still) pile.hop(bean.id)
                redraw()
                return bean
            }
            if (overBowl(at) && !still) {
                swaySpeed += if (at.x < BowlShape.CENTER_X) -0.7f else 0.7f
                pile.jolt()
                ticks++
            }
        } else if (onWater(at, 1f) && !still) {
            ripples += Ripple(at, clock, 1.5f, 58f, 0.75f)
            lastDrawn = at
            ticks++
        }
        redraw()
        return null
    }

    /** A finger drawn through the water leaves its own small rings. */
    fun drawThroughWater(page: Offset) {
        val at = page - Offset(0f, bowlDrop)
        if (still || vessel != Vessel.Water || !onWater(at, 1f)) return
        if (hypot(at.x - lastDrawn.x, at.y - lastDrawn.y) < WATER_TRAIL_APART) return
        lastDrawn = at
        ripples += Ripple(at, clock, 1.1f, 34f, 0.4f)
        if (ripples.size > 14) ripples.removeAt(0)
        redraw()
    }

    fun onWater(at: Offset, within: Float): Boolean {
        val x = (at.x - POND_CENTER.x) / POND_RX
        val y = (at.y - POND_CENTER.y) / POND_RY
        return x * x + y * y < within
    }

    /**
     * The phone tilted or moved, in the page's units per second squared; [upright] is whether it is stood on its
     * foot and tipped just past straight up ([tippedToPour]), which neither reading it nor setting it in a stand
     * does. The bowl leans as long as it is held so and goes over only then; lowered in time, the bowl comes back
     * and nothing has happened.
     */
    fun feel(forceU: Float, forceV: Float, dt: Float, upright: Boolean = false) {
        if (still) return
        pile.tilt(forceU, forceV, dt)
        if (viewing) {
            if (hypot(forceU, forceV) > SHAKE) {
                stir(3)
                jarWobSpeed += forceU * 0.0004f
            }
        } else {
            if (upright && clock > 2f && canPourByHand) {
                tiltHeld += dt
                if (tiltHeld >= TILT_HOLD) {
                    tiltHeld = 0f
                    handPour()
                }
            } else {
                tiltHeld = 0f
            }
        }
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

        advanceJar(dt)
        advancePetal(dt)
        advanceHeld(dt)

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
        // Now and then the pond stirs by itself.
        if (vessel == Vessel.Water && clock > nextQuiet) {
            nextQuiet = clock + 7f + mix((clock * 1000f).toInt()) * 5f
            val at = Offset(POND_CENTER.x + (mix((clock * 700f).toInt()) - 0.5f) * 170f, POND_CENTER.y + (mix((clock * 900f).toInt()) - 0.5f) * 100f)
            ripples += Ripple(at, clock, 2.6f, 60f, 0.45f)
        }
        // At rest with no petal out there is nothing new to draw, though the clock goes on.
        val nothingNew = calm && petalAlpha == 0f
        if (!nothingNew || !drewNothingNew) redraw()
        drewNothingNew = nothingNew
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
        get() = jarAtRest && carried == null && flights.isEmpty() && ripples.isEmpty() && sinking.isEmpty() && lifted.isEmpty() && heldAtRest &&
            droplets.isEmpty() && !pile.moving && (change == 0f || change == 1f) && abs(sway) < 0.001f && abs(swaySpeed) < 0.01f &&
            leaves.all { abs(it.speed) < 0.01f } && abs(petalVx) + abs(petalVy) < 0.5f && !greeting

    /**
     * How far a waiting bean is off the ground as the page opens on an empty day: each gives one small
     * hop, once, which says that they can be picked up. Nothing is said, and it does not come again.
     */
    fun seedHop(white: Boolean): Float {
        if (still) return 0f
        val since = when {
            // The jar has just come up: they say the same again, that they are what brings its beans out.
            viewing -> if (hasLeft(white)) clock - openedAt - OPEN_HOP_AT else return 0f
            greeted -> return 0f
            else -> clock - HOP_AT
        }
        val p = (since - if (white) 0f else HOP_APART) / HOP_SECONDS
        return if (p <= 0f || p >= 1f) 0f else sin(p * Math.PI.toFloat()) * HOP_HIGH
    }

    /** Whether the waiting beans still have their hop to give. */
    private val greeting: Boolean
        get() = !still && (
            (!greeted && clock < HOP_AT + HOP_APART + HOP_SECONDS) ||
                (viewing && clock - openedAt < OPEN_HOP_AT + HOP_APART + HOP_SECONDS)
            )

    // ---- The jar ----

    /** Whether the jar stands on this page at all: not on an earlier day's, which is being added to. */
    var showJar = true

    /** The jar shown is of a month gone by, and wears its seal. */
    var sealed = false

    /** The jar is open over the bowl. */
    var viewing by mutableStateOf(false)
        private set

    /** The bean just picked out of the jar, on show until the next touch. */
    var picked by mutableStateOf<JarBean?>(null)
        private set
    var pickedAt = 0f
        private set
    var pickedRot = 0f
        private set
    var pickedFrom = Offset.Zero
        private set

    /** 0 is the jar at the foot of the page, 1 over the bowl. */
    var viewT = 0f
        private set
    val viewEase: Float get() = viewT * viewT * (3f - 2f * viewT)

    /** How far down the bowl has moved, to make room for the jar. */
    val bowlDrop: Float get() = viewEase * 130f

    var jarTilt = 0f
        private set
    var jarWob = 0f
        private set
    private var jarWobSpeed = 0f
    var jarAlpha = 1f
        private set

    /** The bowl's forward lean as it pours, or as a finger draws it down. */
    var bowlTip = 0f
        private set
    var handTip = 0f

    var slots: List<JarSlot> = emptyList()
        private set

    /** The jar's picture is out of date. */
    var jarDirty = true

    val streams = ArrayList<Stream>()
    private val pourQueue = ArrayDeque<String>()
    private var nextOut = 0f
    private var pouredThen: (() -> Unit)? = null
    private var closingAt: Float? = null
    private var jarBeans: List<JarBean> = emptyList()
    private val known = HashMap<String, JarBean>()
    private val comingBack = HashSet<String>()

    /** Beans of the day that have gone over the lip, and so do not lie in the bowl whatever the records say. */
    private val outgoing = HashSet<String>()
    private var stirred = false
    private var leftWhite = 0
    private var leftBlack = 0
    private var pouring: Boolean? = null
    private var burst = 0
    private var burstWhite = true
    private var nextEmit = 0f
    private var fromJarCount = 0
    private var tiltHeld = 0f
    private var openedAt = -10f
    private var bowlFadeAt = -10f

    /** Set by whoever saves when the bowl was poured: the user's hand has tipped it. */
    var onHandPour: (() -> Unit)? = null

    private fun fromJar(id: String) = id.startsWith(FROM_JAR)

    /** How clear the bowl's beans are: another day's fade in. */
    val bowlBeansAlpha: Float get() = if (still) 1f else ((clock - bowlFadeAt) / 0.28f).coerceIn(0f, 1f)

    private val jarAtRest: Boolean
        get() = (viewT == 0f || viewT == 1f) && streams.isEmpty() && pourQueue.isEmpty() && closingAt == null && pouring == null && burst == 0 &&
            abs(jarTilt) < 0.01f && abs(jarWob) < 0.001f && abs(jarWobSpeed) < 0.01f && bowlTip < 0.002f && handTip == 0f && tiltHeld == 0f && jarAlpha == 1f &&
            (picked == null || clock - pickedAt > 0.6f) && clock - bowlFadeAt > 0.3f &&
            clock - whiteBorn > 0.3f && clock - blackBorn > 0.3f

    fun hasLeft(white: Boolean) = if (white) leftWhite > 0 else leftBlack > 0

    /** Where the jar stands and how it leans. */
    fun jarX() = 170f
    fun jarY() = jarYAt(viewEase)
    fun jarYAt(q: Float) = (seedY - 10f) + (84f - (seedY - 10f)) * q
    /** Large enough at the foot that a few beans in it are seen; larger still over the bowl. */
    fun jarScale() = 0.95f + (1.22f - 0.95f) * viewEase

    fun mouth(): Offset {
        val a = jarTilt + jarWob
        val s = jarScale()
        return Offset(jarX() + sin(a) * 52f * s, jarY() - kotlin.math.cos(a) * 52f * s)
    }

    fun overJar(at: Offset): Boolean {
        if (!showJar || vessel != Vessel.Bowl) return false
        val s = jarScale()
        return abs(at.x - jarX()) < 50f * s && abs(at.y - jarY()) < 58f * s
    }

    /** The month's beans for the jar. Nothing changes if they are the same ones. */
    fun setJar(beans: List<JarBean>) {
        val known = beans.mapTo(HashSet()) { it.id }
        val whole = beans + jarBeans.filter { it.id in outgoing && it.id !in known }
        if (whole.size == jarBeans.size && whole.mapTo(HashSet()) { Triple(it.id, it.white, it.words) } == jarBeans.mapTo(HashSet()) { Triple(it.id, it.white, it.words) }) return
        jarBeans = whole
        fillJar()
        recount()
        redraw()
    }

    /** Another month's jar stands in this one's place. */
    fun anotherJar(beans: List<JarBean>) {
        pile.beans.filter { fromJar(it.id) }.forEach { pile.lift(it.id) }
        streams.removeAll { fromJar(it.id) }
        pourQueue.removeAll { fromJar(it) }
        stirred = false
        jarBeans = beans
        fillJar()
        recount()
        picked = null
        if (!still) jarAlpha = 0f
        redraw()
    }

    /** What the jar has still to give the bowl, in what it is showing: its true proportion, less what is out already. */
    private fun recount() {
        val (white, black) = JarShape.shares(jarBeans)
        val out = pile.beans.filter { fromJar(it.id) } + streams.filter { fromJar(it.id) && it.into }
        var outWhite = 0
        var outBlack = 0
        for (o in out) {
            val isWhite = if (o is PiledBean) o.white else (o as Stream).white
            if (isWhite) outWhite++ else outBlack++
        }
        leftWhite = maxOf(0, white - outWhite)
        leftBlack = maxOf(0, black - outBlack)
    }

    /** The jar goes off to its place at the same time as its picture is out of date, whatever it was doing. */
    private fun finishPours() {
        streams.filter { !it.into }.forEach { arrive(it.id) }
        streams.clear()
        pourQueue.forEach {
            pile.lift(it)
            arrive(it)
        }
        pourQueue.clear()
        pouredThen?.let {
            pouredThen = null
            it()
        }
    }

    private fun fillJar() {
        slots = JarShape.slots(jarBeans)
        if (stirred) shuffle(Random(7), slots.size)
        jarDirty = true
    }

    private fun shuffle(random: Random, times: Int) {
        if (slots.size < 2) return
        repeat(times) {
            val a = slots[random.nextInt(slots.size)]
            val b = slots[random.nextInt(slots.size)]
            val kept = a.bean
            a.bean = b.bean
            b.bean = kept
        }
    }

    /** The jar goes up over the bowl, and the waiting beans now pour instead of being put down. */
    fun openJar() {
        if (!showJar || vessel != Vessel.Bowl || viewing || pourQueue.isNotEmpty()) return
        viewing = true
        closingAt = null
        recount()
        openedAt = clock
        if (still) viewT = 1f else jarWobSpeed += 0.9f
        redraw()
    }

    /** What was poured goes back, the jar comes down, and all is as it was. */
    fun closeJar(then: () -> Unit = {}) {
        if (!viewing) {
            then()
            return
        }
        viewing = false
        picked = null
        pouring = null
        burst = 0
        closingThen = then
        streams.removeAll { it.into }
        if (still) {
            viewT = 0f
            jarTilt = 0f
            pourBack()
        } else {
            closingAt = clock + 0.5f
        }
        redraw()
    }

    private var closingThen: () -> Unit = {}

    /** Another day's bowl is turned to with the jar open: no pouring back, as that day's page has no jar. */
    fun shutJarAtOnce() {
        if (!viewing) return
        viewing = false
        picked = null
        pouring = null
        burst = 0
        closingAt = null
        closingThen = {}
        pile.beans.filter { fromJar(it.id) }.forEach { pile.lift(it.id) }
        streams.removeAll { fromJar(it.id) }
        pourQueue.removeAll { fromJar(it) }
        slots.forEach { it.gone = false }
        jarDirty = true
        redraw()
    }

    private fun pourBack() {
        pourBowl(viewOnly = true) {
            slots.forEach { it.gone = false }
            jarDirty = true
            recount()
            closingThen()
            closingThen = {}
        }
    }

    /** A finger on a waiting bean: the jar leans that way and that colour comes out, until the finger lifts. */
    fun startPour(white: Boolean, once: Boolean = false) {
        if (!viewing || !hasLeft(white)) return
        if (still) {
            while (hasLeft(white)) emit(white)
            pile.rest()
            redraw()
            return
        }
        pouring = if (once) null else white
        burst = maxOf(burst, 8)
        burstWhite = white
    }

    fun stopPour() {
        pouring = null
    }

    /** One bean of that colour out of the jar. The places it leaves are its share of what the jar shows. */
    private fun emit(white: Boolean) {
        val n = ++fromJarCount
        val side = if (white) -1f else 1f
        val u = side * (26f + mix(n + 3) * 44f)
        val v = (mix(n + 4) - 0.5f) * 50f
        val home = side * 48f
        val left = if (white) --leftWhite else --leftBlack
        val pool = slots.filterTo(ArrayList()) { it.bean.white == white && !it.gone }
        val take = maxOf(1, (pool.size.toFloat() / (left + 1)).let { kotlin.math.round(it).toInt() })
        repeat(min(take, pool.size)) { pool.removeAt((mix(n + it * 3) * pool.size).toInt().coerceAtMost(pool.size - 1)).gone = true }
        jarDirty = true
        val id = "$FROM_JAR$n"
        if (still) {
            pile.drop(id, white, u, v, 0f, home)
            return
        }
        val m = mouth()
        val ground = BowlShape.groundY(u, v) + bowlDrop
        streams += Stream(id, white, true, m, Offset(BowlShape.CENTER_X + u, ground - 20f), u, v, home, clock, 0.43f + mix(n) * 0.07f, 5f, BowlShape.BEAN, mix(n + 8) * 6f, 0f)
        ticks++
    }

    /** The bowl leans and its beans go over the lip into the jar: today's, or only what the jar lent it. */
    fun pourBowl(viewOnly: Boolean = false, done: () -> Unit = {}) {
        val list = pile.beans.filter { fromJar(it.id) == viewOnly }.sortedBy { abs(it.v) }.map { it.id }
        if (!viewOnly) outgoing += list
        if (still || vessel == Vessel.Water || list.isEmpty()) {
            list.forEach {
                pile.lift(it)
                arrive(it)
            }
            if (pourQueue.isEmpty() && pouredThen == null) {
                done()
            } else {
                val earlier = pouredThen
                pouredThen = {
                    earlier?.invoke()
                    done()
                }
            }
            redraw()
            return
        }
        pourQueue.addAll(list)
        nextOut = clock
        val earlier = pouredThen
        pouredThen = {
            earlier?.invoke()
            done()
        }
        redraw()
    }

    /** The user's own hand has tipped the bowl. */
    fun handPour() {
        if (canPourByHand) onHandPour?.invoke()
    }

    private val canPourByHand: Boolean
        get() = !viewing && showJar && vessel == Vessel.Bowl && pourQueue.isEmpty() && pouredThen == null && flights.isEmpty() && pile.beans.isNotEmpty()

    private fun arrive(id: String) {
        if (fromJar(id)) return
        val bean = known[id] ?: return
        if (jarBeans.none { it.id == id }) {
            jarBeans = jarBeans + bean
            fillJar()
        }
    }

    /** A bean out of the jar at random: when it was put down, and what was said of it. */
    fun pickOne(): JarBean? {
        if (!viewing) return null
        val pool = slots.filter { !it.gone }
        if (pool.isEmpty()) return null
        val slot = pool[Random.nextInt(pool.size)]
        picked = slot.bean
        pickedFrom = mouth()
        pickedAt = clock
        pickedRot = slot.rot
        jarWobSpeed += 0.6f
        ticks++
        redraw()
        return slot.bean
    }

    fun dropPick() {
        picked = null
        redraw()
    }

    // ---- A bean taken up out of the bowl to be looked at: it rises over the bowl, turning in the light, and goes back
    // down where it lies. The pile keeps it meanwhile; it is only not drawn there. ----

    /** The bean taken up, while it is up or on its way back down. */
    var heldId by mutableStateOf<String?>(null)
        private set
    private var heldUp = false

    /** How far it has risen, from 0 (in the bowl) to 1 (over it). */
    var heldT = 0f
        private set

    private val heldAtRest: Boolean get() = heldId == null || (heldUp && heldT >= 1f)

    /** The bean taken up, as it lies in the pile now, if it is up or coming down. */
    fun held(): PiledBean? = heldId?.let { id -> pile.beans.firstOrNull { it.id == id } }

    /** Takes [id] up out of the bowl; another one up goes back first. */
    fun takeUp(id: String) {
        if (pile.beans.none { it.id == id }) return
        if (heldId != id) heldT = 0f
        heldId = id
        heldUp = true
        if (still) heldT = 1f
        redraw()
    }

    /** Puts the bean taken up back down where it lies. */
    fun putDown() {
        if (heldId == null) return
        heldUp = false
        if (still) {
            heldT = 0f
            heldId = null
        }
        redraw()
    }

    /** Whether a bean is up, or on its way. */
    val holding: Boolean get() = heldId != null && heldUp

    private fun advanceHeld(dt: Float) {
        val id = heldId ?: return
        // Taken out of the day meanwhile: nothing is left to put back.
        if (pile.beans.none { it.id == id }) {
            heldId = null
            heldT = 0f
            return
        }
        val target = if (heldUp) 1f else 0f
        heldT += sign(target - heldT) * min(abs(target - heldT), dt / (if (heldUp) HELD_UP_SECONDS else HELD_DOWN_SECONDS))
        if (!heldUp && heldT <= 0f) heldId = null
    }

    /** The jar shaken: the days lose their order, as much as it is shaken. */
    fun stir(times: Int) {
        if (!viewing) return
        stirred = true
        shuffle(Random, times)
        jarDirty = true
        redraw()
    }

    fun shakeBy(dx: Float) {
        jarWobSpeed += dx * 0.012f
        if (abs(dx) > 2f) stir(2)
    }

    /** A bean taken away and brought back by 撤銷 drops back to where it lay. */
    fun comeBack(id: String) {
        comingBack += id
    }

    private fun advanceJar(dt: Float) {
        val goalView = if (viewing) 1f else 0f
        viewT += sign(goalView - viewT) * min(abs(goalView - viewT), dt / 0.5f)
        if (jarAlpha < 1f) jarAlpha = min(1f, jarAlpha + dt / 0.3f)

        closingAt?.let {
            if (clock >= it) {
                closingAt = null
                pourBack()
            }
        }

        val col = pouring ?: if (burst > 0) burstWhite else null
        val goalTilt = if (col == null) 0f else if (col) -1.32f else 1.32f
        jarTilt += (goalTilt - jarTilt) * min(1f, dt * if (col == null) 9f else 7f)
        if (col != null && abs(jarTilt) > 0.95f && clock >= nextEmit) {
            if (hasLeft(col)) {
                emit(col)
                nextEmit = clock + 0.062f
                if (burst > 0) burst--
            } else {
                pouring = null
                burst = 0
            }
        }
        jarWobSpeed += (-jarWob * 90f - jarWobSpeed * 6f) * dt
        jarWob = (jarWob + jarWobSpeed * dt).coerceIn(-0.3f, 0.3f)
        val goalTip = if (pourQueue.isNotEmpty()) 0.17f else maxOf(handTip, tiltHeld / TILT_HOLD * 0.17f)
        bowlTip += (goalTip - bowlTip) * min(1f, dt * 9f)

        if (pourQueue.isNotEmpty() && clock >= nextOut) {
            val id = pourQueue.removeFirst()
            nextOut = clock + if (pourQueue.size > 40) 0.022f else 0.042f
            pile.beans.firstOrNull { it.id == id }?.let { b ->
                pile.lift(id)
                val n = id.hashCode()
                val ground = BowlShape.groundY(b.u, b.v) + bowlDrop
                val m = mouth()
                streams += Stream(
                    id, b.white, false, Offset(BowlShape.CENTER_X + b.u, ground - b.z), Offset(m.x + (mix(n) - 0.5f) * 8f, m.y + 4f),
                    0f, 0f, 0f, clock, 0.43f + mix(n + 1) * 0.09f, BowlShape.BEAN, 3.4f, b.rot,
                    min(ground, BowlShape.RIM_Y + bowlDrop - 6f) - 34f,
                )
            }
        }
        val arrived = streams.filter { clock - it.started >= it.lasts }
        streams.removeAll(arrived)
        for (f in arrived) {
            if (f.into) {
                pile.drop(f.id, f.white, f.u, f.v, 12f, f.home)
            } else {
                jarWobSpeed += (mix(f.id.hashCode()) - 0.5f) * 0.5f
                if (fromJar(f.id)) {
                    slots.firstOrNull { it.gone && it.bean.white == f.white }?.let {
                        it.gone = false
                        jarDirty = true
                    }
                }
                arrive(f.id)
                ticks++
            }
        }
        if (pourQueue.isEmpty() && streams.none { !it.into }) {
            pouredThen?.let {
                pouredThen = null
                it()
            }
        }
    }

    // ---- The petal: 雨天曼陀羅華. Now and then one comes down, rests, and is gone. ----

    private var petalState = 0
    private var petalLand = 0f
    private var petalUntil = 0f
    private var nextPetal = 3f
    private var petalCount = 0

    var petalAlpha = 0f
        private set
    var petalRot = 0.9f
        private set

    private fun advancePetal(dt: Float) {
        petalVx *= 1f - 1.4f * dt
        petalVy *= 1f - 1.4f * dt
        when (petalState) {
            0 -> if (clock >= nextPetal) {
                val n = ++petalCount
                petalX = 40f + mix(n * 7 + 1) * 260f
                petalY = -14f
                petalAlpha = 0f
                petalVx = 0f
                petalVy = 0f
                petalLand = when {
                    vessel == Vessel.Water -> POND_CENTER.y - 40f + mix(n * 7 + 2) * 90f
                    abs(petalX - BowlShape.CENTER_X) < 92f -> BowlShape.RIM_Y + 16f + mix(n * 7 + 3) * 22f + bowlDrop
                    else -> 250f + bowlDrop
                }
                petalState = 1
            }
            1 -> {
                petalAlpha = min(1f, petalAlpha + dt)
                petalY += (16f + petalVy) * dt
                petalX += (sin(clock / 1.3f) * 14f + petalVx) * dt
                petalRot = 0.9f + sin(clock / 1.3f) * 0.5f
                if (petalY >= petalLand) {
                    petalState = 2
                    petalUntil = clock + if (vessel == Vessel.Water) 9f else 2.5f
                    if (vessel == Vessel.Water) ripples += Ripple(Offset(petalX, petalY), clock, 1.4f, 26f, 0.35f)
                }
            }
            else -> {
                if (vessel == Vessel.Water) {
                    petalRot += sin(clock / 4.1f) * 0.05f * dt
                    petalX += (petalVx + sin(clock / 5.2f) * 2.2f) * dt
                    petalY += (petalVy + sin(clock / 6.1f + 1.5f) * 1.1f) * dt
                    val ox = (petalX - POND_CENTER.x) / (POND_RX - 22f)
                    val oy = (petalY - POND_CENTER.y) / (POND_RY - 16f)
                    if (ox * ox + oy * oy > 1f) {
                        petalVx += (POND_CENTER.x - petalX) * 0.04f
                        petalVy += (POND_CENTER.y - petalY) * 0.05f
                    }
                }
                if (clock > petalUntil) {
                    petalAlpha -= dt / 1.2f
                    if (petalAlpha <= 0f) {
                        petalAlpha = 0f
                        petalState = 0
                        nextPetal = clock + 18f + mix(petalCount * 7 + 4) * 22f
                    }
                }
            }
        }
    }

    companion object {
        private const val FROM_JAR = "jar:"
        private const val SHAKE = 900f
        /** How long the phone is held tipped before the bowl goes over. */
        private const val TILT_HOLD = 0.7f
        private const val WATER_TRAIL_APART = 24f
        private const val OPEN_HOP_AT = 0.55f
        private const val VIEW_SEED_Y = 432f

        const val FLIGHT_SECONDS = 0.4f
        const val HELD_UP_SECONDS = 0.36f
        const val HELD_DOWN_SECONDS = 0.24f

        const val LET_FALL_SECONDS = 0.14f
        private const val HOP_AT = 0.7f
        private const val HOP_APART = 0.22f
        private const val HOP_SECONDS = 0.36f
        private const val HOP_HIGH = 7f

        /** Where each bean came to rest, kept while the app runs: reopening the page finds them there. */
        val rests = HashMap<String, BeanRest>()
    }
}
