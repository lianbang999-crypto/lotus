package org.foyue.lotus.feature.nianfo

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/*
 * What moves on the counter's page. It only ever follows the count the database holds, and a tap's own
 * small answer: a write that failed moves no bead, and nothing here can add to a count or hold one up.
 * All of it comes to rest: a page left alone draws nothing, however long the sitting.
 */

/** Where a bead of the string lies, and how large it looks. */
internal class BeadAt(val x: Float, val y: Float, val r: Float)

/**
 * A string of 108 beads leaning away: large where the thumb is, at its foot, small far off. Neighbours touch
 * all the way round, so they are spaced by their sizes, and [at] finds a bead by its place along the string.
 */
internal object MalaRing {
    const val BEADS = 108
    const val CX = 170f
    const val CY = 196f
    const val RX = 130f
    const val RY = 176f
    const val NEAR = 14.5f
    private const val POWER = 2.3f
    private const val STEPS = 1500

    private val xs = FloatArray(STEPS + 1)
    private val ys = FloatArray(STEPS + 1)
    private val lengths = FloatArray(STEPS + 1)
    private val places = FloatArray(STEPS + 1)
    private val total: Float

    /** The size of the furthest bead, found so that exactly [BEADS] go round. */
    val far: Float

    init {
        var length = 0f
        for (i in 0..STEPS) {
            val a = 6.283185f * i / STEPS
            xs[i] = CX + RX * sin(a)
            ys[i] = CY + RY * cos(a)
            if (i > 0) length += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
            lengths[i] = length
        }
        total = length
        var low = 0.5f
        var high = 8f
        repeat(40) {
            val middle = (low + high) / 2f
            if (fitted(middle) > BEADS) low = middle else high = middle
        }
        far = (low + high) / 2f
        var so = 0f
        for (i in 1..STEPS) {
            so += (lengths[i] - lengths[i - 1]) / (2f * size(lengths[i], far))
            places[i] = so
        }
        for (i in 0..STEPS) places[i] /= so
    }

    private fun size(length: Float, furthest: Float): Float {
        val d = min(length, total - length) / (total / 2f)
        return furthest + (NEAR - furthest) * (1f - d).pow(POWER)
    }

    private fun fitted(furthest: Float): Float {
        var n = 0f
        for (i in 1..STEPS) n += (lengths[i] - lengths[i - 1]) / (2f * size(lengths[i], furthest))
        return n
    }

    /** The place [u] along the string, 0 at its foot, going round to 1. */
    fun at(u: Double): BeadAt {
        val place = (u - floor(u)).toFloat()
        var a = 0
        var b = STEPS
        while (b - a > 1) {
            val m = (a + b) ushr 1
            if (places[m] <= place) a = m else b = m
        }
        // Between two steps of the table: a bead creeping along must not move by jerks.
        val k = (place - places[a]) / max(places[b] - places[a], 1e-7f)
        return BeadAt(xs[a] + (xs[b] - xs[a]) * k, ys[a] + (ys[b] - ys[a]) * k, size(lengths[a] + (lengths[b] - lengths[a]) * k, far))
    }
}

internal class Ring(val x: Float, val y: Float, val started: Float)
internal class Leaving(val round: Int, val started: Float)

internal class CounterStage {
    /** Changes whenever there is something new to draw; only the drawing reads it. */
    var frame by mutableLongStateOf(0L)
        private set

    /** Whether anything is moving, so frames are wanted at all. */
    var awake by mutableStateOf(false)
        private set

    var count = 0
        private set

    /** The count as the picture shows it, on its way to [count]. */
    var shown = 0.0
        private set

    var clock = 0f
        private set

    /** The bead under the thumb giving a little. */
    var press = 0f
        private set

    /** The string's swing, in radians. */
    var swing = 0f
        private set
    private var swingSpeed = 0f

    /** The flower's breath at each 聲. */
    var bump = 0f
        private set
    private var bumpSpeed = 0f

    /** How far through its 108 the flower has grown, 0 to 1, and where it is going. */
    var growth = 0f
        private set
    val growthGoal: Float get() = Math.floorMod(count, MalaRing.BEADS) / MalaRing.BEADS.toFloat()

    /** Flowers finished earlier today lie about the pond, as many as have been opened. */
    val rounds: Int get() = Math.floorDiv(count, MalaRing.BEADS)
    val leaving = ArrayList<Leaving>()
    val rings = ArrayList<Ring>()

    /** The mallet's angle, and the wooden fish giving under it. */
    var mallet = MALLET_REST
        private set
    var give = 0f
        private set
    private var fallingFor = 0f
    val arcs = ArrayList<Float>()

    private var known = false
    private var handAt = NEVER
    private var still = false

    fun redraw() {
        frame++
    }

    private fun wake() {
        if (!still) awake = true
        redraw()
    }

    fun sleep() {
        awake = false
    }

    /** Animations off: everything arrives at once and nothing moves by itself. */
    fun holdStill(on: Boolean) {
        still = on
        if (on) {
            rest()
            awake = false
            redraw()
        }
    }

    private fun rest() {
        shown = count.toDouble()
        growth = growthGoal
        press = 0f
        swing = 0f
        swingSpeed = 0f
        bump = 0f
        bumpSpeed = 0f
        mallet = MALLET_REST
        give = 0f
        fallingFor = 0f
        leaving.clear()
        rings.clear()
        arcs.clear()
    }

    /** The user's hand is on the count: what comes next from the database is to be seen moving. */
    fun expectChange() {
        handAt = System.nanoTime()
    }

    /** Another 功課 is on the page, or the page has just been opened: what comes next simply is. */
    fun forget() {
        known = false
        handAt = NEVER
    }

    /** The count the database holds now. */
    fun setCount(n: Int) {
        if (n == count && known) return
        val before = rounds
        val jump = abs(n - count)
        // What the day turning over or anything else brings is simply there; only the hand's own moves.
        val byHand = handAt != NEVER && System.nanoTime() - handAt < HAND_NANOS
        val moves = known && byHand && !still && jump <= FURTHEST_MOVED
        count = n
        known = true
        if (!moves) {
            rest()
            awake = false
            redraw()
            return
        }
        if (rounds != before) {
            // A new flower starts; the old one is not stretched to get there.
            growth = growthGoal
            if (rounds > before) {
                for (r in before until rounds) leaving += Leaving(r, clock)
            } else {
                leaving.clear()
            }
        }
        wake()
    }

    /** A finger or a volume key, before the write: the hand's own answer, which does not wait. */
    fun tap() {
        if (still) return
        press = 1f
        swingSpeed += (mix(count) - 0.5f) * 0.05f + 0.012f
        bumpSpeed += 1.8f
        fallingFor = MALLET_FALL
        rings += Ring(MalaRing.CX, LOTUS_Y, clock)
        if (rings.size > 12) rings.removeAt(0)
        wake()
    }

    fun advance(dt: Float) {
        clock += dt
        val gap = count - shown
        shown += gap * (1f - exp(-dt * if (abs(gap) > 3.0) 9f else 19f))
        growth += (growthGoal - growth) * (1f - exp(-dt * 12f))
        press = maxOf(0f, press - dt * 5f)
        swingSpeed += (-swing * 70f - swingSpeed * 7f) * dt
        swing += swingSpeed * dt
        bumpSpeed += (-bump * 170f - bumpSpeed * 13f) * dt
        bump += bumpSpeed * dt
        if (fallingFor > 0f) {
            mallet += (MALLET_DOWN - mallet) * min(1f, dt / fallingFor)
            fallingFor -= dt
            if (fallingFor <= 0f) {
                mallet = MALLET_DOWN
                give = 1f
                arcs += clock
                if (arcs.size > 6) arcs.removeAt(0)
            }
        } else {
            mallet += (MALLET_REST - mallet) * (1f - exp(-dt * 11f))
        }
        give *= exp(-dt * 20f)
        rings.removeAll { clock - it.started > RING_SECONDS }
        arcs.removeAll { clock - it > ARC_SECONDS }
        leaving.removeAll { clock - it.started > LEAVING_SECONDS }
        if (settled) rest()
        redraw()
    }

    private val settled: Boolean
        get() = abs(count - shown) < 0.002 && abs(growthGoal - growth) < 0.002f && press < 0.01f && abs(swing) < 0.0005f && abs(swingSpeed) < 0.002f &&
            abs(bump) < 0.002f && abs(bumpSpeed) < 0.01f && fallingFor <= 0f && abs(mallet - MALLET_REST) < 0.002f && give < 0.003f &&
            rings.isEmpty() && arcs.isEmpty() && leaving.isEmpty()

    /** Nothing is moving: the page wants no more frames until the next 聲. */
    val atRest: Boolean get() = settled

    companion object {
        private const val NEVER = Long.MIN_VALUE
        private const val HAND_NANOS = 2_000_000_000L
        const val MALLET_REST = 0.27f
        const val MALLET_DOWN = -0.265f
        private const val MALLET_FALL = 0.05f
        const val LOTUS_Y = 292f
        const val RING_SECONDS = 1.1f
        const val ARC_SECONDS = 0.5f
        const val LEAVING_SECONDS = 0.95f

        /** More than this at once (a number set right, say) is simply there: no spinning through it. */
        private const val FURTHEST_MOVED = MalaRing.BEADS * 3

        /** The flower's size and how open it is, [g] through its 108. */
        fun flowerSize(g: Float) = 0.62f + 1.75f * g.pow(0.85f)
        fun flowerOpen(g: Float) = min(1f, g.pow(0.85f) * 1.05f)
    }
}
