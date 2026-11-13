package org.foyue.lotus.feature.listen

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * The player's tonearm. Its base stands on the machine's shoulder, right of the slot, and at rest the arm
 * stands up beside the record; lowered, it reaches over the record's upper half and its needle rides the
 * grooves, from the outer edge at a recording's start to the label at its end, so where it lies says how far
 * the recording has got. Everything is in units of the machine's width, the record's middle at (0.5, 0.4),
 * its radius 0.4, as `Machine` lays them out. Angles are radians on the screen (y down): the arm points
 * straight up at rest, -π/2, and swings left over the record towards -5π/6.
 */
internal object Tonearm {
    const val PIVOT_X = 0.94f
    const val PIVOT_Y = 0.46f
    const val LENGTH = 0.40f
    const val MIDDLE_X = 0.5f
    const val MIDDLE_Y = 0.4f

    /** Where the grooves begin and end, as the record is drawn (`DiscArt`: 96.5 and 47 of 100), a little inside. */
    const val OUTER_R = 0.4f * 0.95f
    const val INNER_R = 0.4f * 0.5f

    const val REST = (-PI / 2).toFloat()

    /** The arm goes no further in than a little past the last groove, nor further out than its rest. */
    val FURTHEST: Float = angleAt(INNER_R) - 0.12f

    val OUTER: Float = angleAt(OUTER_R)
    val INNER: Float = angleAt(INNER_R)

    fun needleX(angle: Float) = PIVOT_X + LENGTH * cos(angle)
    fun needleY(angle: Float) = PIVOT_Y + LENGTH * sin(angle)

    /** How far from the record's middle the needle lies, with the arm at [angle]. */
    fun radiusAt(angle: Float) = hypot(needleX(angle) - MIDDLE_X, needleY(angle) - MIDDLE_Y)

    /** The arm's angle that puts the needle [radius] from the middle, swinging in from its rest. */
    fun angleAt(radius: Float): Float {
        // Swinging in from rest the needle only comes nearer the middle, so halving finds it.
        var out = REST
        var inside = (REST - 5 * PI / 12).toFloat()
        repeat(40) {
            val mid = (out + inside) / 2
            if (radiusAt(mid) > radius) out = mid else inside = mid
        }
        return (out + inside) / 2
    }

    /** The arm's angle for [progress] through a recording: the needle goes evenly from the outer groove in. */
    fun angleOf(progress: Float): Float = angleAt(OUTER_R + (INNER_R - OUTER_R) * progress.coerceIn(0f, 1f))

    /** How far through a recording the needle at [angle] stands, or null while it is not over the grooves. */
    fun progressOf(angle: Float): Float? {
        if (angle > OUTER + ON_EDGE) return null
        return ((OUTER_R - radiusAt(angle)) / (OUTER_R - INNER_R)).coerceIn(0f, 1f)
    }

    /** A finger at ([x], [y]) holding the arm: the angle it brings the arm to, kept within its swing. */
    fun angleToward(x: Float, y: Float): Float {
        var a = atan2(y - PIVOT_Y, x - PIVOT_X)
        // Below and left of the base reads as past the furthest in, below and right as past the rest.
        if (a > PI / 2) a -= (2 * PI).toFloat()
        return a.coerceIn(FURTHEST, REST)
    }

    /** How far ([x], [y]) is from the arm at [angle], from its base to the needle. */
    fun distanceTo(x: Float, y: Float, angle: Float): Float {
        val ex = needleX(angle) - PIVOT_X
        val ey = needleY(angle) - PIVOT_Y
        val t = (((x - PIVOT_X) * ex + (y - PIVOT_Y) * ey) / (ex * ex + ey * ey)).coerceIn(0f, 1f)
        return hypot(PIVOT_X + t * ex - x, PIVOT_Y + t * ey - y)
    }

    /** A needle let go this little outside the first groove still lands on the record. */
    private const val ON_EDGE = 0.04f
}

/**
 * How the tonearm moves, and all of it that does: plain arithmetic at a fixed step, reading no clock, so it can be
 * tested on the JVM. Playing, the arm swings over the record and is lowered onto it where the recording has got
 * to; stopped, it is lifted first and then swings back to its rest. Under a finger it is lifted and goes where the
 * finger takes it; let go over the grooves it is lowered there and waits a moment for the sound to begin.
 */
internal class TonearmStage {
    /** The arm's angle (see [Tonearm]). */
    var angle = Tonearm.REST
        private set

    /** How high it is lifted: 0 with the needle on the record or the arm down on its rest, 1 raised. */
    var lift = 0f
        private set

    /** Whether the record is playing, or about to. */
    var playing = false

    /** How far through the recording it is, 0 to 1. */
    var progress = 0f

    /** A finger holds it. */
    var held = false
        private set

    /** Times the needle has come down onto the record (not onto its rest), so a touch can answer each. */
    var landings = 0
        private set

    private var speed = 0f
    private var heldAt = Tonearm.REST

    /** Let go, it waits this many steps for what it was let go for (to play, or to stop) before going back. */
    private var waiting = 0
    private var expecting = false
    private var droppedAt = Tonearm.REST

    private var last = 0L
    private var owed = 0f

    private val wants: Boolean get() = if (waiting > 0) expecting else playing

    /** Where it is bound for. */
    private val destination: Float
        get() = when {
            held -> heldAt
            wants && waiting > 0 -> droppedAt
            wants -> Tonearm.angleOf(progress)
            else -> Tonearm.REST
        }

    /** Where it goes now: nowhere until it is lifted clear, whether it is going out over the record or back. */
    private val target: Float
        get() {
            val to = destination
            return if (!held && lift < LIFTED && abs(to - angle) >= LOWER_WITHIN) angle else to
        }

    /** At its rest, where it lies down again. */
    private val home: Boolean get() = abs(angle - Tonearm.REST) < LOWER_WITHIN

    /** Down once it is where it is bound, on the record while it plays or on its rest; raised otherwise. */
    private val liftTarget: Float
        get() = if (!held && abs(destination - angle) < LOWER_WITHIN && (wants || home)) 0f else 1f

    /** Nothing left to move: no frame need be asked for. */
    val atRest: Boolean get() = !held && speed == 0f && angle == target && lift == liftTarget && waiting == 0

    /** Brought to the frame at [nanos]. Asked twice for the same frame, the second does nothing. */
    fun advanceTo(nanos: Long) {
        if (last == 0L || nanos <= last) {
            if (last == 0L) last = nanos
            return
        }
        val dt = min((nanos - last) / 1e9f, LONGEST_FRAME)
        last = nanos
        step(dt)
    }

    /** The frames stopped for a while: the next one starts the time again, and nothing jumps. */
    fun wake() {
        last = 0L
    }

    fun step(seconds: Float) {
        owed += seconds
        while (owed >= STEP) {
            owed -= STEP
            tick()
        }
    }

    /** Everything where it is going at once, as under "remove animations". */
    fun settle() {
        if (waiting > 0 && playing == expecting) waiting = 0
        // Lifted, swung, set down: a few rounds bring it all the way.
        repeat(3) {
            angle = target
            speed = 0f
            val was = lift
            lift = liftTarget
            if (was > 0f && lift == 0f && !home) landings++
        }
    }

    private fun tick() {
        if (waiting > 0) {
            if (playing == expecting) waiting = 0 else waiting--
        }
        val to = target
        if (held) {
            angle = to
            speed = 0f
        } else {
            speed += (SPRING * (to - angle) - DAMPING * speed) * STEP
            angle += speed * STEP
            if (abs(to - angle) < STILL && abs(speed) < STILL) {
                angle = to
                speed = 0f
            }
        }
        val up = liftTarget
        val was = lift
        lift = if (up > lift) min(up, lift + RAISE * STEP) else maxOf(up, lift - LOWER * STEP)
        if (was > 0f && lift == 0f && !home) landings++
    }

    fun hold() {
        held = true
        heldAt = angle
        waiting = 0
    }

    /** The finger has brought it to [angle]. */
    fun drag(angle: Float) {
        heldAt = angle.coerceIn(Tonearm.FURTHEST, Tonearm.REST)
    }

    /**
     * Let go. Over the grooves it is lowered where it is and waits for the sound ([play] true); off the record it
     * goes back to rest and waits for the sound to stop. Either way, if nothing happens it does as the record does.
     */
    fun release(play: Boolean) {
        held = false
        angle = heldAt
        speed = 0f
        droppedAt = heldAt
        expecting = play
        waiting = if (play == playing) 0 else WAIT_STEPS
    }

    companion object {
        private const val STEP = 1f / 120
        private const val LONGEST_FRAME = 0.1f

        // A swing of about half a second, settling without going past.
        private const val SPRING = 60f
        private val DAMPING = 2 * sqrt(SPRING)
        private const val STILL = 0.0005f

        /** Raised in a fifth of a second, lowered in a third, as a cueing lever lets it down. */
        private const val RAISE = 5f
        private const val LOWER = 3f
        private const val LIFTED = 0.95f
        private const val LOWER_WITHIN = 0.02f

        /** Three seconds for the sound to begin or end after the arm is let go. */
        private const val WAIT_STEPS = 360
    }
}
