package org.foyue.lotus.feature.listen

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min

/**
 * How the disc turns, and all of it that moves: plain arithmetic at a fixed step, reading no clock, so it
 * can be tested on the JVM. Playing, it comes up to speed; stopped, it runs down and lies still; under a
 * finger it goes only where the finger takes it. One stage serves the whole app, so the small disc in the
 * bar and the large one in the player are the same disc.
 */
internal class DiscStage {
    /** Where the disc is, in radians, kept within one turn. */
    var angle = 0f
        private set

    /** Radians a second. */
    var speed = 0f
        private set

    /** How fast [speed] is changing: the speed itself eases, so the disc never starts or stops with a jolt. */
    private var pull = 0f

    /** Whether it should be turning. */
    var playing = false

    /** A finger is on it. */
    var held = false
        private set

    private var last = 0L
    private var owed = 0f

    /** Nothing left to move: no frame need be asked for. */
    val atRest: Boolean get() = !playing && !held && speed == 0f && pull == 0f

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

    private fun tick() {
        val target = if (playing && !held) SPIN else 0f
        // Taken up as a breath is drawn, let go as it goes out, longer: a spring on the speed, never past it.
        val w = if (target > speed) INHALE else EXHALE
        pull += (w * w * (target - speed) - 2 * w * pull) * STEP
        speed += pull * STEP
        if (target == 0f && abs(speed) < STILL && abs(pull) < STILL) {
            speed = 0f
            pull = 0f
        }
        if (!held) turn(speed * STEP)
    }

    /** A finger on the record stops it where it is; let go, it is taken up again from still. */
    fun hold() {
        held = true
        speed = 0f
        pull = 0f
    }

    /** Turned [by] radians, as a finger does. */
    fun turn(by: Float) {
        angle = (angle + by) % TURN
        if (angle < 0) angle += TURN
    }

    fun release() {
        held = false
    }

    companion object {
        const val TURN = (2 * PI).toFloat()

        /** A turn in about nine seconds, unhurried: the label's painting can be followed as it goes round. */
        const val SPIN = 0.7f

        /** Up to speed in about three seconds, run down in about five. */
        private const val INHALE = 1.6f
        private const val EXHALE = 1.1f
        private const val STILL = 0.004f
        private const val STEP = 1f / 120
        private const val LONGEST_FRAME = 0.1f
    }
}

/** How far a finger going from [from] to [to], both angles about the disc's middle, has turned it: the short way round. */
internal fun turned(from: Float, to: Float): Float {
    var d = (to - from) % DiscStage.TURN
    if (d > DiscStage.TURN / 2) d -= DiscStage.TURN
    if (d < -DiscStage.TURN / 2) d += DiscStage.TURN
    return d
}

/** A whole turn of the disc under a finger winds the recording a minute on, or back. */
internal const val TURN_MS = 60_000L

internal fun woundBy(radians: Float): Long = (radians / DiscStage.TURN * TURN_MS).toLong()
