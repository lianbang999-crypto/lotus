package org.foyue.lotus.feature.nianfo

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The bowl as the beans know it, in the units the 功過格's page is drawn in (340 wide). Seen from a little
 * above, its floor is a disc squashed by [SQUASH]: u runs across it, v from its back to its front,
 * and the floor dips [DEPTH] towards the middle.
 */
internal object BowlShape {
    const val CENTER_X = 170f
    const val RIM_Y = 124f
    const val RIM_RX = 122f
    const val RIM_RY = 52f
    const val HEIGHT = 124f
    const val DEPTH = 20f
    /** How far from the middle a bean's centre can roll across the bowl. */
    const val FLOOR = 100f
    /** Front to back the walls come sooner: a bean at the back lies inside the rim's line, not on it. */
    const val WALLS = 1.2f
    const val BEAN = 10.5f
    const val SQUASH = RIM_RY / RIM_RX

    /** Where on the page the floor lies under (u, v). */
    fun groundY(u: Float, v: Float): Float {
        val rho = hypot(u, v) / FLOOR
        return RIM_Y + v * SQUASH + DEPTH * (1f - rho * rho)
    }
}

/** A bean in the bowl. [lively] is how long more it may roll by itself; when it runs out it stays where it lies. */
internal class PiledBean(val id: String, val white: Boolean, val seed: Int) {
    var u = 0f
    var v = 0f
    var z = 0f
    var vu = 0f
    var vv = 0f
    var vz = 0f
    var rot = 0f
    var lively = 0f

    /** Where on the floor it gathers, across the bowl: the middle, unless poured to one side. */
    var home = 0f

    /** How hard it has just landed, for the moment it gives under its own weight; dies away at once. */
    var squash = 0f
}

/** Where a bean came to rest, kept while the app runs so that it is found there again. */
internal data class BeanRest(val u: Float, val v: Float, val rot: Float)

/**
 * The beans in the bowl: they fall, bounce a little, roll towards the middle and push each other
 * aside. Plain arithmetic on a fixed step, so that the same beans in the same order always come to
 * rest in the same places and a page opened again finds them where they were; no colour is treated
 * differently from the other. Past [ACTIVE] beans the oldest stop moving and lie under the rest,
 * so a full day is never a full bowl and never slows the page.
 */
internal class BeanPile {
    private val all = ArrayList<PiledBean>()
    private var carried = 0f

    val beans: List<PiledBean> get() = all

    /** Hard landings since last asked, for a tick under the finger. */
    var landings = 0
        private set

    /** The sideways kick those landings gave the bowl, for its little sway. */
    var kick = 0f
        private set

    fun drainLandings(): Int = landings.also { landings = 0 }

    fun drainKick(): Float = kick.also { kick = 0f }

    operator fun contains(id: String): Boolean = all.any { it.id == id }

    /** A bean falling into the bowl from [z] above the floor at (u, v). */
    fun drop(id: String, white: Boolean, u: Float, v: Float, z: Float, home: Float = 0f) {
        val seed = id.hashCode()
        all += PiledBean(id, white, seed).also {
            it.u = u
            it.v = v
            it.z = max(0f, z)
            it.vz = -80f
            it.vu = (mix(seed + 5) - 0.5f) * 40f
            it.vv = (mix(seed + 6) - 0.5f) * 30f
            it.rot = mix(seed + 2) * 6f
            it.lively = 1.1f
            it.home = home
        }
        stillTheOldest()
    }

    /** A bean that has already come to rest: where it lay before, or where falling would bring it. */
    fun settle(id: String, white: Boolean, rest: BeanRest? = null) {
        val seed = id.hashCode()
        val bean = PiledBean(id, white, seed)
        all += bean
        stillTheOldest()
        if (rest != null) {
            bean.u = rest.u
            bean.v = rest.v
            bean.rot = rest.rot
            return
        }
        val a = mix(seed) * 6.283f
        val d = 8f + mix(seed + 9) * 26f
        bean.u = cos(a) * d
        bean.v = sin(a) * d
        bean.z = 36f
        bean.rot = mix(seed + 2) * 6f
        bean.lively = 0.9f
        val landed = landings
        val swayed = kick
        repeat(SETTLING_STEPS) { tick() }
        landings = landed
        kick = swayed
        hush()
    }

    /**
     * A bean turned over to the other colour where it lies, keeping its place among the others; [hop] lifts it a
     * little as it turns, so that the change is seen.
     */
    fun turnOver(id: String, white: Boolean, hop: Boolean) {
        val i = all.indexOfFirst { it.id == id }
        if (i < 0 || all[i].white == white) return
        val was = all[i]
        all[i] = PiledBean(id, white, was.seed).also {
            it.u = was.u
            it.v = was.v
            it.z = was.z
            it.rot = was.rot
            it.home = was.home
            if (hop && i >= firstActive()) {
                it.vz = 200f
                it.lively = 0.3f
            }
        }
    }

    fun remove(id: String) {
        all.removeAll { it.id == id }
        all.forEach { it.lively = max(it.lively, 0.5f) }
    }

    /** Takes a bean out with no stir among the others, as when many go at once. */
    fun lift(id: String) {
        all.removeAll { it.id == id }
    }

    fun clear() = all.clear()

    /** Everything at once, as when animations are off: what is moving lies still where it would have come to rest. */
    fun rest() {
        repeat(SETTLING_STEPS) { tick() }
        hush()
        landings = 0
        kick = 0f
    }

    fun restOf(bean: PiledBean) = BeanRest(bean.u, bean.v, bean.rot)

    /** A tap on the bowl: everything in it hops. */
    fun jolt() {
        for (i in firstActive() until all.size) {
            val it = all[i]
            it.vz += 120f + mix(it.seed) * 170f
            it.vu += (mix(it.seed + 3) - 0.5f) * 70f
            it.vv += (mix(it.seed + 4) - 0.5f) * 50f
            it.lively = 0.7f
        }
    }

    /** A tap on one bean. */
    fun hop(id: String) {
        for (i in firstActive() until all.size) {
            if (all[i].id == id) {
                all[i].vz += 240f
                all[i].lively = 0.5f
                return
            }
        }
    }

    /** The phone tilted or moved: every bean feels it across the floor. */
    fun tilt(forceU: Float, forceV: Float, dt: Float) {
        val hard = hypot(forceU, forceV)
        if (hard < TILT_WAKES) return
        val from = firstActive()
        for (i in from until all.size) {
            val b = all[i]
            b.vu += forceU * dt
            b.vv += forceV * dt
            b.lively = max(b.lively, 0.3f)
        }
    }

    /** Whether anything is moving still. */
    val moving: Boolean
        get() {
            for (i in firstActive() until all.size) {
                val it = all[i]
                if (it.z > 0f || it.vz != 0f || it.lively > 0f || it.squash > 0f) return true
            }
            return false
        }

    /** The bean nearest (x, y) on the page, within reach of a finger. */
    fun at(x: Float, y: Float, reach: Float): PiledBean? {
        var best: PiledBean? = null
        var bestD = reach
        for (b in all) {
            val d = hypot(x - (BowlShape.CENTER_X + b.u), y - (BowlShape.groundY(b.u, b.v) - b.z))
            if (d <= bestD) {
                bestD = d
                best = b
            }
        }
        return best
    }

    fun advance(dt: Float) {
        // A pile that has stopped is left alone: nothing to work out, and nothing to creep.
        if (!moving) {
            carried = 0f
            return
        }
        carried = min(carried + dt, STEP * 8)
        while (carried >= STEP) {
            tick()
            carried -= STEP
        }
    }

    private fun firstActive() = max(0, all.size - ACTIVE)

    /** The bean that has just fallen out of those that move lies down where it is: nothing would ever bring it to rest. */
    private fun stillTheOldest() {
        val i = all.size - ACTIVE - 1
        if (i < 0) return
        all[i].apply {
            z = 0f
            vz = 0f
            vu = 0f
            vv = 0f
            lively = 0f
            squash = 0f
        }
    }

    private fun hush() {
        all.forEach {
            it.z = 0f
            it.vz = 0f
            it.vu = 0f
            it.vv = 0f
            it.lively = 0f
            it.squash = 0f
        }
    }

    private fun tick() {
        val from = firstActive()
        val n = all.size
        for (i in from until n) {
            val b = all[i]
            b.squash = max(0f, b.squash - STEP * 7f)
            b.vz -= GRAVITY * STEP
            b.z += b.vz * STEP
            if (b.z <= 0f) {
                if (b.vz < -70f) {
                    landings++
                    kick += (if (b.u < 0f) -1f else 1f) * (0.05f + min(-b.vz, 520f) * 0.00022f)
                    b.squash = min(1f, -b.vz / 420f)
                }
                b.z = 0f
                b.vz = if (b.vz < -26f) -b.vz * 0.36f else 0f
                if (b.lively > 0f) {
                    b.vu -= (b.u - b.home) * 3.2f * STEP
                    b.vv -= b.v * 3.2f * STEP
                    b.vu *= 1f - 1.5f * STEP
                    b.vv *= 1f - 1.5f * STEP
                    b.lively = max(0f, b.lively - STEP)
                } else {
                    b.vu = 0f
                    b.vv = 0f
                }
            }
            b.u += b.vu * STEP
            b.v += b.vv * STEP
            b.rot += (b.vu * 0.9f + b.vv * 0.3f) * STEP / BowlShape.BEAN
        }
        repeat(2) {
            for (i in from until n) for (j in i + 1 until n) {
                val a = all[i]
                val b = all[j]
                if (abs(a.z - b.z) > 18f) continue
                // Across the floor beans meet at full width; front to back the view squashes them, so they keep more room.
                val du = b.u - a.u
                val dv = (b.v - a.v) * DEPTH_ROOM
                val d = max(hypot(du, dv), 0.01f)
                val m = BowlShape.BEAN * 2.14f
                if (d >= m) continue
                val nu = du / d
                val nv = dv / d
                val p = (m - d) / 2f
                a.u -= nu * p
                a.v -= nv * p / DEPTH_ROOM
                b.u += nu * p
                b.v += nv * p / DEPTH_ROOM
                val rv = (b.vu - a.vu) * nu + (b.vv - a.vv) * nv
                if (rv < -14f) {
                    val q = -rv * 0.62f
                    a.vu -= q * nu
                    a.vv -= q * nv
                    b.vu += q * nu
                    b.vv += q * nv
                    // Only a real knock wakes a neighbour: beans merely leaning together must be let come to rest.
                    if (rv < -40f) {
                        a.lively = max(a.lively, 0.45f)
                        b.lively = max(b.lively, 0.45f)
                    }
                    if (rv < -60f) {
                        landings++
                        a.vz += -rv * 0.12f
                    }
                }
            }
            for (i in from until n) {
                val b = all[i]
                val d = hypot(b.u, b.v * BowlShape.WALLS)
                if (d <= BowlShape.FLOOR) continue
                b.u *= BowlShape.FLOOR / d
                b.v *= BowlShape.FLOOR / d
                val w = max(hypot(b.u, b.v * BowlShape.WALLS * BowlShape.WALLS), 0.01f)
                val nu = b.u / w
                val nv = b.v * BowlShape.WALLS * BowlShape.WALLS / w
                val vn = b.vu * nu + b.vv * nv
                if (vn > 0f) {
                    b.vu -= 1.42f * vn * nu
                    b.vv -= 1.42f * vn * nv
                    if (vn > 70f) {
                        landings++
                        kick += nu * 0.07f
                    }
                }
            }
        }
    }

    private companion object {
        const val STEP = 1f / 120f
        const val GRAVITY = 1500f
        const val DEPTH_ROOM = 0.58f
        const val ACTIVE = 70
        const val SETTLING_STEPS = 140
        const val TILT_WAKES = 45f
    }
}

/** A steady pseudo-random number in 0..1 from [n]. */
internal fun mix(n: Int): Float {
    var h = n * -1640531535
    h = h xor (h ushr 13)
    h *= 1540483477
    return ((h ushr 4) % 1000) / 1000f
}
