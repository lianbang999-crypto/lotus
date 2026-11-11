package org.foyue.lotus.ui.lotus

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel

/** What 蓮寶 is doing, as the stage plays it. */
enum class LotusPose { Idle, Listening, Working, Waiting, Happy, Sorry, Writing, Greeting }

/** How the child holds itself: each is its own picture, the head shared. */
enum class LotusPosture { Seated, Palms, Still, Standing }

/** What a finger is on. */
enum class LotusPart { Bud, Tuft, Head, Bib, HandLeft, HandRight, FootLeft, FootRight, Body, Flower, Air }

/** A damped spring. Under "remove animations" it simply arrives. */
/** Longer than anything a small figure does on its own. */
private const val ARRIVE_STEPS = 600

internal class Spring(start: Float, private val k: Float, private val c: Float) {
    var x = start
    var v = 0f
    var t = start

    fun step(h: Float, still: Boolean) {
        if (still) {
            x = t
            v = 0f
            return
        }
        v += (k * (t - x) - c * v) * h
        x += v * h
        // Once what is left of the motion could not be seen at any size it is drawn (a hundredth of an eye's travel, of a
        // degree of the head), it comes to rest where it was going, and the figure asks for no more frames for it.
        if (abs(v) < SETTLED && abs(t - x) < SETTLED) {
            x = t
            v = 0f
        }
    }

    val busy: Boolean get() = v != 0f || x != t

    private companion object {
        const val SETTLED = .01f
    }
}

internal class Falling(var x: Float, var y: Float, var angle: Float, val spin: Float, val toCrown: Boolean) {
    var state = DOWN
    var life = 0f
    var vx = 0f
    var vy = 0f

    companion object {
        const val DOWN = 0
        const val CROWN = 1
        const val SLIDE = 2
        const val BIB = 3
        const val THROWN = 4
        const val GONE = 5
    }
}

/**
 * Everything that moves about 蓮寶, as plain arithmetic at a fixed step, the same on every phone:
 * the lotus opening round the child, how the child looks and what the fingers do to it. It draws
 * nothing and reads no clock. [frugal] is the small figure on a page about something else: it only
 * blinks and glances, and asks for no frame between.
 */
class LotusStage(
    private val frugal: Boolean = false,
    private val random: Random = Random.Default,
) {
    /** Where the flower stands: 0 a shut bud, 1 wide open. */
    var t = 1f
        private set

    /** The eyes have opened: the birth is over. */
    var born = true
        private set

    var still = false
        set(value) {
            field = value
            if (value) {
                t = 1f
                born = true
                wokeAt = 0f
                asleep = false
                flowers.clear()
            }
        }

    var pose = LotusPose.Idle
        private set
    private var poseAt = 0f

    /** Which of the present mood's one-time beats have been given, so each comes once. */
    private var beatsGiven = 0

    var asleep = false
        private set
    private var asleepAt = 0f

    var now = 0f
        private set

    /** The phone's lean, -1 to 1, from the sensor. */
    var tilt = 0f
        private set

    internal val lookX = Spring(0f, 70f, 13f)
    internal val lookY = Spring(0f, 70f, 13f)
    internal val eye = Spring(0f, 220f, 26f)
    internal val smile = Spring(0f, 90f, 14f)
    internal val brow = Spring(0f, 80f, 14f)
    internal val mouth = Spring(0f, 90f, 14f)
    internal val blush = Spring(.15f, 50f, 12f)
    internal val yawn = Spring(0f, 34f, 9f)
    internal val oh = Spring(0f, 120f, 16f)
    internal val headR = Spring(0f, 55f, 8f)
    internal val headY = Spring(0f, 70f, 9f)
    internal val headS = Spring(1f, 70f, 10f)
    internal val tuft = Spring(0f, 95f, 5f)
    internal val bibX = Spring(0f, 60f, 4.2f)
    internal val bibLift = Spring(0f, 75f, 6f)
    internal val wave = Spring(0f, 40f, 5f)
    internal val jiggle = Spring(0f, 140f, 7f)
    internal val lean = Spring(0f, 24f, 6f)
    internal val close = Spring(0f, 3f, 3f)
    internal val glow = Spring(0f, 18f, 6f)
    internal val handL = Spring(0f, 150f, 11f)
    internal val handR = Spring(0f, 150f, 11f)
    internal val footL = Spring(0f, 120f, 7f)
    internal val footR = Spring(0f, 120f, 7f)

    /** A knock from inside the bud. */
    internal val knock = Spring(0f, 190f, 9f)

    /** The whole child's lean on its feet, in degrees; each leg's give at the hip. */
    internal val sway = Spring(0f, 60f, 8f)
    internal val legL = Spring(0f, 130f, 7f)
    internal val legR = Spring(0f, 130f, 7f)

    /** Up on its feet the head stands higher, by the height of the legs. */
    internal val headRise = Spring(0f, 70f, 13f)
    private val springs = listOf(
        sway, legL, legR, headRise,
        lookX, lookY, eye, smile, brow, mouth, blush, yawn, oh, headR, headY, headS, tuft, bibX, bibLift,
        wave, jiggle, lean, close, glow, handL, handR, footL, footR, knock,
    )

    internal val far = farPetals()
    internal val near = nearPetals()
    private val petals = far + near

    internal val flowers = mutableListOf<Falling>()

    /** Where the bib's tip has swung to, in world units across. */
    internal val bibOffsetWorld: Float get() = bibX.x * RIG_SCALE
    internal var ripple = 0f
        private set

    /** The breath, -1 to 1. */
    internal val breath: Float get() = if (still || (frugal && !moving(pose))) 0f else sin(breathPhase)

    /** How far the flower shows open: drawn in round the sleeping child, and by the hour of the day. */
    internal val openFlower: Float get() = t * (1f - max(close.x, nightClose) * .36f)

    /** 0 by day, 1 through the night; set by the page from the clock. */
    private var nightClose = 0f
    private var clearDawn = false

    /** The minute of the day, so the flower keeps the hours a lotus keeps. */
    fun setClock(minuteOfDay: Int) {
        val next = nightCloseOf(minuteOfDay)
        clearDawn = isClearDawn(minuteOfDay)
        if (abs(next - nightClose) > .001f) {
            nightClose = next
            wake()
        }
    }

    /** Comes to rest as it stands at this hour, with nothing to watch: the small figure is simply there, as it is, however it was made. */
    fun arriveAt(minuteOfDay: Int) {
        setClock(minuteOfDay)
        var steps = 0
        while (wantsFrames && steps < ARRIVE_STEPS) {
            advance(1f / 60f)
            steps += 1
        }
    }

    private var breathPhase = 0f
    private var acc = 0f
    private var wokeAt = 0f
    private var autoFrom = 0f
    private var openRate = OPEN_RATE
    private var lastTouch = 0f
    private var nextBlink = 2f
    private var blinkEnd = 0f
    private var nextGlance = 4f
    private var glanceEnd = 0f
    private var glanceX = 0f
    private var glanceY = 0f
    private var nextBeat = 7f
    private var beat = -1
    private var beatEnd = 0f
    private var nextPetal = 5f
    private var smileEnd = 0f
    private var ohEnd = 0f
    private var pressing = false
    private var patAt = 0f
    private var patLeft = false
    private var rub = 0f
    private var giggleEnd = 0f
    private var lookDownEnd = 0f
    private var ticks = 0

    private class Touch(val x0: Float, val y0: Float, var x: Float, var y: Float, val at: Float, val part: LotusPart) {
        var moved = 0f
        var stroke = 0f
    }

    private var touch: Touch? = null

    /** Told when something changes while the page is asking for no frames. */
    val wakes = Channel<Unit>(Channel.CONFLATED)

    private fun wake() {
        wakes.trySend(Unit)
    }

    private fun moving(p: LotusPose) = p == LotusPose.Working || p == LotusPose.Writing || p == LotusPose.Waiting || p == LotusPose.Listening

    /** From a shut bud, as on the first open of all. */
    fun beginBirth() {
        if (still) return
        t = 0f
        born = false
        wokeAt = 0f
        openRate = OPEN_RATE
        autoFrom = now + .4f
        nextKnock = 0
        replyAt = 0f
        seated = false
        eye.x = 1f
        eye.t = 1f
        asleep = false
        wake()
    }

    /** A quick opening round the child, as when its own page is opened. */
    fun beginOpening() {
        if (still) return
        t = .55f
        born = false
        wokeAt = 0f
        openRate = FAST_RATE
        autoFrom = now
        nextKnock = KNOCKS.size
        seated = false
        eye.x = 1f
        eye.t = 1f
        asleep = false
        wake()
    }

    /** Opened in the small hours: already asleep in the half-shut flower. */
    fun beginAsleep() {
        if (still) return
        t = 1f
        born = true
        wokeAt = 0f
        eye.x = 1f
        eye.t = 1f
        close.x = 1f
        close.t = 1f
        asleep = true
        asleepAt = now - YAWN_SECONDS - 2f
        wake()
    }

    fun show(next: LotusPose) {
        if (next == pose) return
        pose = next
        poseAt = now
        beatsGiven = 0
        if (next != LotusPose.Idle) asleep = false
        if (next == LotusPose.Happy && !still) {
            headY.v -= 40f
            tuft.v += 5f
            jiggle.v += 6f
            ripple = .7f
            kickFeet(26f)
        }
        if (next == LotusPose.Greeting && !still) pat(left = true)
        wake()
    }

    fun feelTilt(v: Float) {
        if (asleep) return
        val next = v.coerceIn(-1f, 1f)
        if (abs(next - tilt) > .015f) {
            tilt = next
            wake()
        }
    }

    /** What the finger is on, in world units. */
    fun partAt(wx: Float, wy: Float): LotusPart {
        if (!born || t < .98f) return LotusPart.Bud
        val a = (wx - RIG_LEFT) / RIG_SCALE
        val b = (wy - RIG_TOP) / RIG_SCALE
        fun inEllipse(cx: Float, cy: Float, rx: Float, ry: Float, y: Float = b): Boolean {
            val dx = (a - cx) / rx
            val dy = (y - cy) / ry
            return dx * dx + dy * dy < 1f
        }
        val tv = openFlower
        // Up on its feet, or with its palms or legs folded, its head, its bib and the petals in front are still
        // themselves to a finger (the head and chest stand higher on its feet); the rest of it is one thing.
        if (posture != LotusPosture.Seated) {
            val raised = b - headRise.x
            val chest = abs(a - 400f) < 175f && raised > 610f && raised < 830f
            return when {
                inEllipse(400f, 85f, 110f, 75f, raised) || inEllipse(280f, 110f, 80f, 40f, raised) -> LotusPart.Tuft
                inEllipse(400f, 345f, 290f, 250f, raised) -> LotusPart.Head
                near.any { it.contains(wx, wy, it.openness(tv), tilt) } -> LotusPart.Flower
                chest -> LotusPart.Bib
                abs(a - 400f) < 300f && b > (if (posture == LotusPosture.Standing) -240f else 20f) && b < RIG_SEAT -> LotusPart.Body
                far.any { it.contains(wx, wy, it.openness(tv), tilt) } -> LotusPart.Flower
                else -> LotusPart.Air
            }
        }
        return when {
            inEllipse(400f, 85f, 110f, 75f) || inEllipse(280f, 110f, 80f, 40f) -> LotusPart.Tuft
            inEllipse(400f, 345f, 290f, 250f) -> LotusPart.Head
            near.any { it.contains(wx, wy, it.openness(tv), tilt) } -> LotusPart.Flower
            // Between the shins the far petal shows through; there it is the flower, not a foot or the belly.
            abs(a - 400f) < 34f && b > 990f && far.any { it.contains(wx, wy, it.openness(tv), tilt) } -> LotusPart.Flower
            inEllipse(338f, 1072f, 70f, 72f) -> LotusPart.FootLeft
            inEllipse(462f, 1072f, 70f, 72f) -> LotusPart.FootRight
            inEllipse(210f, 868f, 82f, 64f) -> LotusPart.HandLeft
            inEllipse(590f, 868f, 82f, 64f) -> LotusPart.HandRight
            b > 610f && b < 965f && abs(a - 400f) < 175f * (if (b < 830f) 1f else (965f - b) / 135f) -> LotusPart.Bib
            inEllipse(400f, 860f, 305f, 300f) -> LotusPart.Body
            far.any { it.contains(wx, wy, it.openness(tv), tilt) } -> LotusPart.Flower
            else -> LotusPart.Air
        }
    }

    fun down(wx: Float, wy: Float) {
        lastTouch = now
        if (asleep) {
            asleep = false
            headY.v -= 20f
            tuft.v += 2.6f
            rubEnd = now + 1f
            pat(left = true)
        }
        acted = false
        val part = partAt(wx, wy)
        touch = Touch(wx, wy, wx, wy, now, part)
        when (part) {
            LotusPart.Bud -> {
                pressing = true
                ticks++
                // A knock from outside, and the child knocks back; it hurries things along a little.
                if (t < CRACK_AT) {
                    knock.v -= 7f
                    t = min(CRACK_AT, t + .03f)
                    replyAt = now + .22f
                } else {
                    jiggle.v += 5f
                }
            }
            LotusPart.Flower -> brush(wx, wy, 7f)
            else -> Unit
        }
        wake()
    }

    fun move(wx: Float, wy: Float) {
        val f = touch ?: return
        val dx = wx - f.x
        val dy = wy - f.y
        val dist = hypot(dx, dy)
        f.moved += dist
        f.x = wx
        f.y = wy
        // A finger's wind.
        flowers.forEach { p ->
            if (p.state == Falling.DOWN && hypot(p.x - wx, p.y - wy) < 36f) p.vx += dx * 3f
        }
        lastTouch = now
        // Drawn plainly up it stands, drawn plainly down it sits, and from sitting crosses its legs.
        if (!acted && born && t > .98f && !frugal && (f.part == LotusPart.Body || f.part == LotusPart.Bib || f.part == LotusPart.Head)) {
            val up = f.y0 - wy
            val along = abs(wx - f.x0)
            if (abs(up) > ACT_DRAW && abs(up) > along * 1.5f && f.moved < abs(up) * 1.6f) {
                acted = true
                when {
                    up > 0f && posture != LotusPosture.Standing -> standUp()
                    up < 0f && posture == LotusPosture.Seated -> crossLegs()
                    up < 0f -> sitDown()
                }
            }
        }
        when (f.part) {
            LotusPart.Flower -> brush(wx, wy, 2.2f + abs(dx) * .3f)
            LotusPart.Body, LotusPart.Bib -> {
                if (f.part == LotusPart.Body) brush(wx, wy, 2.2f + abs(dx) * .3f)
                // Rubbing the round belly, bib and all: a giggle, the whole child shaking with it.
                rub += dist
                if (rub > RUB_REACH && !still) {
                    rub = 0f
                    giggleEnd = now + 1.1f
                    jiggle.v += 6f
                    tuft.v += 2f
                    kickFeet(16f)
                }
            }
            LotusPart.Head -> f.stroke += dist
            else -> Unit
        }
    }

    fun up() {
        val f = touch ?: return
        touch = null
        pressing = false
        rub = 0f
        lastTouch = now
        val tap = now - f.at < TAP_SECONDS && f.moved < TAP_REACH
        // A tap on it while it stands, or has its palms or legs folded: back to sitting.
        if (tap && born && posture != LotusPosture.Seated) {
            sitDown()
            return
        }
        // Flicked across the bib or the flower: the next one, in any posture. Drawn slowly it is only played with,
        // the bib swinging back and the petals dipping, and nothing changes.
        if (born && t > .98f && !acted && now - f.at < FLICK_SECONDS) {
            val across = f.x - f.x0
            // One way only: rubbed back and forth, the bib stays as it is.
            val straight = f.moved < abs(across) * 1.6f
            if (f.part == LotusPart.Bib && abs(across) > BIB_SWIPE && straight) nextBib(if (across > 0f) 1 else -1)
            if (f.part == LotusPart.Flower && abs(across) > FLOWER_SWIPE) nextBloom(if (across > 0f) 1 else -1)
        }
        if (tap && born && t > .98f) {
            ticks++
            if (!still) {
                when (f.part) {
                    LotusPart.Tuft -> {
                        tuft.v += 9f
                        headY.v -= 22f
                    }
                    LotusPart.Head -> {
                        headY.v -= 34f
                        tuft.v += 4f
                        smileEnd = now + 1.1f
                    }
                    LotusPart.Bib -> {
                        ripple = 1f
                        wave.v += 4f
                        jiggle.v += 7f
                        bibLift.v += 18f
                        tuft.v += 1.6f
                        smileEnd = now + .8f
                    }
                    LotusPart.HandLeft -> pat(left = true)
                    LotusPart.HandRight -> pat(left = false)
                    LotusPart.FootLeft -> kickFoot(left = true)
                    LotusPart.FootRight -> kickFoot(left = false)
                    LotusPart.Body -> {
                        jiggle.v += 6f
                        tuft.v += 1.5f
                    }
                    LotusPart.Flower -> tuft.v += .6f
                    else -> Unit
                }
            } else {
                smileEnd = now + 1.1f
            }
        }
        wake()
    }

    /** What is on show. */
    internal var bloom = BLOOMS.first()
        private set
    internal var bloomFrom = BLOOMS.first()
        private set

    /** How far a new lotus colour has passed over the flower, 1 when done; the side it came from. */
    internal var bloomWave = 1f
        private set
    internal var bloomSide = 1
        private set
    internal var bib = BIBS.first()
        private set
    internal var bibFrom = BIBS.first()
        private set

    /** How far the bib has turned over, 1 when done. */
    internal var bibTurn = 1f
        private set
    private var bibs = BIBS.filter { it.kind != BibKind.Holy }
    private var holyWorn = false

    /** Told when a finger has changed what is worn. */
    var onLook: ((LotusLook) -> Unit)? = null

    /** What it wears, from the page; [holy] is today's own bib, if there is one. */
    fun wear(look: LotusLook, holy: String?) {
        bibs = bibsFor(holy)
        val nextBloom = bloomOf(look.bloom)
        // The day's own is on when the day first opens; after that a finger decides, as on any day.
        val first = holy != null && !holyWorn
        if (first) holyWorn = true
        val nextBib = bibs.firstOrNull { it.key == (if (first) holy else look.bib) } ?: bibs.first()
        if (nextBloom === bloom && nextBib === bib) return
        bloom = nextBloom
        bloomFrom = nextBloom
        bib = nextBib
        bibFrom = nextBib
        bloomWave = 1f
        bibTurn = 1f
        wake()
    }

    /** The next 肚兜, or with [dir] -1 the one before. */
    fun nextBib(dir: Int = 1) {
        val i = bibs.indexOf(bib)
        bibFrom = bib
        bib = bibs[(i + dir + bibs.size) % bibs.size]
        bibTurn = if (still) 1f else 0f
        ticks++
        wake()
        onLook?.invoke(LotusLook(bloom.key, bib.key))
    }

    /** The next lotus colour, or with [dir] -1 the one before. */
    fun nextBloom(dir: Int = 1) {
        val i = BLOOMS.indexOf(bloom)
        bloomFrom = bloom
        bloom = BLOOMS[(i + dir + BLOOMS.size) % BLOOMS.size]
        bloomSide = dir
        bloomWave = if (still) 1f else 0f
        ticks++
        wake()
        onLook?.invoke(LotusLook(bloom.key, bib.key))
    }

    private fun stepLook(h: Float) {
        if (bibTurn < 1f) bibTurn = min(1f, bibTurn + h / .38f)
        if (bloomWave < 1f) {
            val before = bloomWave
            bloomWave = min(1f, bloomWave + h / .8f)
            // Each petal bows as the colour reaches it.
            petals.forEach { p ->
                val at = waveAt(p)
                if (before < at && bloomWave >= at) p.pressV += 3.2f
            }
        }
    }

    /** When on the way across the new colour reaches this petal. */
    internal fun waveAt(p: Petal): Float = .55f * (.5f + .5f * (-bloomSide * p.across).coerceIn(-1f, 1f))

    /** Whether the present mood's one-time beat [bit] is due, [at] seconds in; true once only, and never when still. */
    private fun beat(bit: Int, at: Float = 0f): Boolean {
        if (still || beatsGiven and bit != 0 || now - poseAt < at) return false
        beatsGiven = beatsGiven or bit
        return true
    }

    private fun pat(left: Boolean) {
        val hand = if (left) handL else handR
        hand.v -= 105f
        patAt = now + .28f
        patLeft = left
    }

    private fun kickFoot(left: Boolean) {
        (if (left) footL else footR).v += if (left) -125f else 125f
        lookDownEnd = now + .9f
        smileEnd = now + .8f
    }

    private fun kickFeet(force: Float) {
        footL.v -= force
        footR.v += force
    }

    private fun brush(wx: Float, wy: Float, force: Float) {
        val at = FloatArray(2)
        val tv = openFlower
        petals.forEach { p ->
            p.touchPoint(p.openness(tv), tilt, at)
            val d = hypot(at[0] - wx, at[1] - wy)
            if (d < 34f) p.pressV += force * (1f - d / 34f)
        }
    }

    private fun aim() {
        var lx = 0f
        var ly = 0f
        var e = 0f
        var sm = 0f
        var br = 0f
        var mo = 0f
        var bl = .15f
        var hr = 0f
        var hy = 0f
        var hs = 1f
        var cl = 0f
        var gl = 0f
        var ya = 0f
        // Under "remove animations" a mood is shown as it rests, past its arc.
        val age = if (still) Float.MAX_VALUE else now - poseAt

        if (born && now > blinkEnd && now > nextBlink && !asleep) {
            blinkEnd = now + .13f
            // Small, on a page about something else, it is quiet: a blink now and then, and no double blink.
            nextBlink = now + if (frugal) SMALL_BLINK + random.nextFloat() * SMALL_BLINK else 2.4f + random.nextFloat() * 3f
            if (!frugal && random.nextFloat() < .2f) nextBlink = now + .32f
        }
        if (now < blinkEnd) e = 1f
        val f = touch
        val stroking = f != null && f.part == LotusPart.Head && f.stroke > 40f
        if (!born) e = 1f

        if (asleep) {
            val since = now - asleepAt
            // A yawn first, then the head goes down and the petals draw in.
            if (since < YAWN_SECONDS) {
                ya = if (since < 1.5f) 1f else 0f
                e = max(e, .78f)
                hy = -5f
                hr = -2f
                br = .3f
            } else {
                e = 1f
                hr = 5f
                hy = 12f
                cl = 1f
                br = -.1f
                bl = .3f
            }
        } else when (pose) {
            LotusPose.Idle -> {
                // It looks about only on its own page; small, its eyes rest.
                if (!frugal && now > nextGlance && now > glanceEnd) {
                    glanceEnd = now + .9f + random.nextFloat()
                    nextGlance = glanceEnd + 3f + random.nextFloat() * 5f
                    glanceX = (random.nextFloat() - .5f) * 1.6f
                    glanceY = (random.nextFloat() - .6f) * .7f
                }
                if (now < glanceEnd) {
                    lx = glanceX
                    ly = glanceY
                }
                if (!frugal && born) {
                    if (now > nextBeat) {
                        beat = random.nextInt(4)
                        beatEnd = now + 1.6f
                        nextBeat = now + 7f + random.nextFloat() * 9f
                        if (!still) when (beat) {
                            1 -> kickFeet(14f)
                            2 -> pat(left = random.nextBoolean())
                            3 -> tuft.v += 2f
                        }
                    }
                    if (now < beatEnd) when (beat) {
                        0 -> { // Looks down at its own toes.
                            ly = 1f
                            hy = 6f
                        }
                        1 -> ly = .8f
                        3 -> { // Wonders at something.
                            hr = 4.5f
                            lx = .7f
                            ly = -.5f
                            br = .5f
                        }
                    }
                }
            }
            // Each mood is a small act with a rise and fall, as Muse's clips are, then a quieter hold.
            LotusPose.Listening -> {
                hs = 1.035f
                br = .5f
                bl = .25f
                mo = .15f
                if (age < LEAN_IN) {
                    // It turns an ear to the voice first.
                    hr = 6f
                    hy = 4f
                    lx = -.35f
                    ly = .05f
                    if (beat(1)) tuft.v += 3f
                } else {
                    hy = 8f + 3.5f * max(0f, sin(now * 3.2f))
                    ly = .05f
                }
            }
            LotusPose.Working -> {
                if (age < THINK_FIRST) {
                    // A moment's thought, eyes up, before it reads.
                    lx = .5f
                    ly = -.7f
                    br = .6f
                    hy = -2f
                    hr = -2.5f
                } else {
                    ly = .85f
                    lx = sin(now * 1.6f) * .7f
                    // A small nod now and then, as at a line found.
                    val nod = (age - THINK_FIRST) % NOD_EVERY
                    hy = if (nod < .35f) 11f else 7f
                    mo = .35f
                    gl = .35f + .25f * sin(now * 2f)
                }
            }
            LotusPose.Writing -> {
                ly = 1f
                lx = ((now * 1.1f) % 1f) * 1.3f - .65f
                hy = 9f
                hr = sin(now * 2.8f) * 1.2f
                mo = .5f
            }
            LotusPose.Waiting -> {
                // Now and then it looks up at the one it is waiting for, then back to the card; nothing more.
                if (age % LOOK_UP_EVERY < LOOK_UP_FOR) {
                    ly = -.15f
                    sm = .35f
                    br = .4f
                    hs = 1.02f
                } else {
                    ly = 1f
                    hr = sin(now * .9f) * 3.2f
                    br = .25f
                    hy = 5f
                }
            }
            LotusPose.Happy -> {
                // Two little hops (the first comes with the mood), then a softer smile that stays.
                if (beat(1, at = .36f)) {
                    headY.v -= 28f
                    tuft.v += 3f
                    kickFeet(16f)
                }
                if (age < GLAD_FOR) {
                    sm = 1f
                    bl = 1f
                    br = .6f
                    hy = -3f
                } else {
                    sm = .6f
                    bl = .55f
                    br = .3f
                }
            }
            LotusPose.Sorry -> {
                br = -1f
                mo = .7f
                bl = .05f
                when {
                    // A small bow first, then it stays low; once it looks up, and down again.
                    age in .1f..1f -> {
                        hy = 22f
                        hs = .975f
                        ly = .9f
                        e = max(e, .28f)
                    }
                    age in SORRY_LOOK..SORRY_LOOK + .9f -> {
                        hy = 11f
                        hs = .985f
                        ly = -.1f
                        br = -.6f
                    }
                    else -> {
                        hy = 16f
                        hs = .985f
                        ly = .8f
                        e = max(e, .28f)
                    }
                }
            }
            LotusPose.Greeting -> {
                // A small bow, eyes smiling, and up again with the tuft flicking.
                sm = 1f
                bl = .8f
                br = .3f
                hy = if (age > .15f && age < 1.05f) 24f else 0f
                if (beat(1, at = 1.05f)) tuft.v += 4f
            }
        }

        if (!asleep && pose == LotusPose.Idle) when (posture) {
            LotusPosture.Still -> {
                e = 1f
                hy = 3f
                mo = .1f
                bl = .2f
                lx = 0f
                ly = 0f
                hr = 0f
            }
            LotusPosture.Palms -> {
                e = 1f
                hy = 9f
                bl = .3f
                lx = 0f
                ly = 0f
            }
            else -> Unit
        }
        if (hearing && !asleep && pose == LotusPose.Idle && posture == LotusPosture.Seated) {
            hr += sin(now * .9f) * 2.6f
            e = max(e, .22f)
            ly = -.1f
            mo = .15f
        }
        if (now < rubEnd) {
            // Woken: it rubs an eye, and looks about with nothing to say about it.
            e = .62f
            hy = 4f
            hr = sin(now * 7f) * 1.6f
        }
        if (now < smileEnd) {
            sm = 1f
            bl = max(bl, .8f)
        }
        if (now < giggleEnd) {
            sm = 1f
            bl = 1f
            hy = -2f + sin(now * 21f) * 3f
            jiggle.v += sin(now * 21f) * .9f
        }
        if (now < lookDownEnd) ly = 1f
        if (stroking) {
            e = 1f
            bl = .9f
            sm = 0f
        }
        if (f != null && born) {
            val a = (f.x - RIG_LEFT) / RIG_SCALE
            val b = (f.y - RIG_TOP) / RIG_SCALE
            lx = ((a - 400f) / 260f).coerceIn(-1f, 1f)
            ly = ((b - 385f) / 300f).coerceIn(-1f, 1f)
            if (f.part == LotusPart.Head) hr = ((f.x - f.x0) * .14f).coerceIn(-7f, 7f)
        }
        // The eyes go with whatever is coming down, and the bib is held out for it.
        val coming = flowers.firstOrNull { it.state == Falling.DOWN || it.state == Falling.THROWN }
        if (coming != null && f == null) {
            val a = (coming.x - RIG_LEFT) / RIG_SCALE
            val b = (coming.y - RIG_TOP) / RIG_SCALE
            lx = ((a - 400f) / 240f).coerceIn(-1f, 1f)
            ly = ((b - 385f) / 240f).coerceIn(-1f, 1f)
        }
        val holdingOut = flowers.any { it.state == Falling.DOWN && !it.toCrown }
        // On its feet it looks about the flower from up there.
        if (posture == LotusPosture.Standing && f == null && pose == LotusPose.Idle) {
            lx = sin(now * .7f) * .55f
            ly = .35f
            hy = 0f
            sm = max(sm, .0f)
        }

        hr += lx * 2.4f + tilt * 4f
        lookX.t = lx
        lookY.t = ly
        eye.t = e
        smile.t = sm
        brow.t = br
        mouth.t = mo
        blush.t = bl
        yawn.t = ya
        oh.t = if (now < ohEnd) 1f else 0f
        headR.t = hr
        headY.t = hy
        headS.t = hs
        close.t = cl
        lean.t = tilt * 1.6f
        glow.t = max(gl, if (t < .95f) sin(clamp01(t) * 3.1416f).let { it * it } else 0f)
        tuft.t = tilt * .6f + if (hearing && !asleep) sin(now * .9f + .5f) * .32f else 0f
        bibX.t = tilt * 12f + lean.x * 2f
        bibLift.t = if (holdingOut) -9f else 0f
        if (f != null && f.part == LotusPart.Tuft) tuft.t = ((f.x - f.x0) * .03f).coerceIn(-1.5f, 1.5f)
        if (f != null && f.part == LotusPart.Bib) {
            bibX.t = ((f.x - f.x0) / RIG_SCALE * .5f).coerceIn(-46f, 46f)
            bibLift.t = ((f.y - f.y0) / RIG_SCALE * .4f).coerceIn(-22f, 22f)
        }
        if (!still) {
            tuft.v += headR.v * .018f + headY.v * .0006f
            bibX.v -= lean.v * .6f
        }
    }

    private fun step(h: Float) {
        now += h
        aim()
        springs.forEach { it.step(h, still) }

        // A finger held on the flower folds it back up, the child with it; let go, it opens again.
        val f = touch
        val folding = f != null && f.part == LotusPart.Flower && f.moved < TAP_REACH && now - f.at > HOLD_SECONDS
        if (folding && !still) {
            if (!folded) {
                ticks++
                // The flower folds round a seated child; up on its feet or folded otherwise, it sits first.
                if (posture != LotusPosture.Seated) {
                    standEnd = 0f
                    crossed = false
                    palmsEnd = 0f
                }
            }
            folded = true
            t = clamp01(t - h * FOLD_RATE)
            if (t < .96f) {
                born = false
                wokeAt = 0f
            }
        } else {
            folded = false
            if (!still && t < 1f && now > autoFrom) {
                // Slowly while it knocks; the opening itself at its own pace, or quicker under a finger.
                val rate = if (pressing && t >= CRACK_AT) FAST_RATE else if (t < CRACK_AT && nextKnock < KNOCKS.size) KNOCK_RATE else openRate
                t = clamp01(t + h * rate)
            }
        }
        if (!still && !born) {
            if (!peeked && t >= CRACK_AT + .03f) {
                peeked = true
                tuft.v += 7f
                ticks++
            }
            if (!peeked2 && t >= CRACK_AT + .1f) {
                peeked2 = true
                tuft.v -= 5f
            }
        }
        if (t < CRACK_AT) {
            peeked = false
            peeked2 = false
        }
        if (!still && t < CRACK_AT) {
            if (nextKnock < KNOCKS.size && t >= KNOCKS[nextKnock]) {
                nextKnock++
                knockInside()
            }
            if (replyAt != 0f && now > replyAt) {
                replyAt = 0f
                knockInside()
            }
        }
        // Down it sits, and the new seat gives under it.
        if (!still && !seated && t >= .9f) {
            seated = true
            jiggle.v += 7f
            headY.v += 14f
            tuft.v += 3f
            ticks++
            petals.forEach { it.pressV += 2.4f }
        }
        if (t < .5f) seated = false
        if (!born && t >= .96f && wokeAt == 0f) wokeAt = now + .55f
        if (wokeAt != 0f && now > wokeAt && !born) {
            born = true
            wokeAt = 0f
            openRate = OPEN_RATE
            smileEnd = now + .9f
            tuft.v += 3.5f
            ticks++
            nextBlink = now + 1.5f
            lastTouch = now
            // The flower gives a little as the child wakes.
            if (!still) petals.forEachIndexed { i, p -> p.pressV += 1.1f + (i % 3) * .35f }
        }

        if (!still) petals.forEach { p ->
            p.pressV += (-90f * p.press - 7f * p.pressV) * h
            p.press += p.pressV * h
        }
        if (now > patAt && patAt != 0f) {
            (if (patLeft) handL else handR).v -= 80f
            patAt = 0f
        }
        breathPhase += h * (if (asleep || posture == LotusPosture.Still) 1.1f else if (pose == LotusPose.Working) 2.1f else 1.6f)
        ripple = max(0f, ripple - h * .9f)

        // Through the night it sleeps once left alone; the small figure is simply asleep already.
        if (born && pose == LotusPose.Idle && !asleep && f == null && nightClose >= .5f && (frugal && nightClose >= 1f || (!frugal && now - lastTouch > SLEEP_AFTER))) {
            asleep = true
            asleepAt = now - if (frugal) YAWN_SECONDS else 0f
        }
        stepSelf()
        stepPosture(h)
        if (!frugal) stepFlowers(h)
        stepLook(h)
    }

    /** How it holds itself now, and how far that has come over the one before. */
    internal var posture = LotusPosture.Seated
        private set
    internal var postureFrom = LotusPosture.Seated
        private set
    internal var postureMix = 1f
        private set
    private var palmsEnd = 0f
    private var rubEnd = 0f

    /** A while with the palms together, as when a two-finger pinch brings them there or after a dedication. */
    fun joinPalms(seconds: Float = PALMS_SECONDS) {
        if (!born) return
        asleep = false
        palmsEnd = now + seconds
        lastTouch = now
        touch = null
        pressing = false
        ticks++
        wake()
    }

    /** A recording is playing: it listens too. Nothing is counted. */
    var hearing = false
        set(value) {
            if (field != value) {
                field = value
                wake()
            }
        }

    private var standEnd = 0f
    private var crossed = false
    private var acted = false
    private var bumpDue = false
    private var selfRolled = false

    /** Up on its feet on the flower, for a while or until told. */
    fun standUp(seconds: Float = STAND_SECONDS) {
        if (!born) return
        asleep = false
        crossed = false
        palmsEnd = 0f
        standEnd = now + seconds
        lastTouch = now
        ticks++
        wake()
    }

    /** Down again on the seat, from whatever it was doing. */
    fun sitDown() {
        standEnd = 0f
        crossed = false
        palmsEnd = 0f
        lastTouch = now
        ticks++
        wake()
    }

    /** Legs crossed, hands in the lap, until touched. */
    fun crossLegs() {
        if (!born) return
        asleep = false
        standEnd = 0f
        palmsEnd = 0f
        crossed = true
        lastTouch = now
        ticks++
        wake()
    }

    /** Off the seat's posture, or asleep: what is in the lap slips away. */
    private fun letSlip() {
        val lapX = WORLD_CX + bibOffsetWorld
        val lapY = RIG_TOP + 880f * RIG_SCALE
        flowers.forEach { p ->
            if (p.state == Falling.BIB) {
                p.state = Falling.SLIDE
                p.life = 0f
                p.x += lapX
                p.y += lapY
            }
        }
    }

    /** Now and then, left alone by day, it gets up, looks about, and sits again. */
    private fun stepSelf() {
        val quiet = now - lastTouch
        if (quiet < 1f) selfRolled = false
        if (!frugal && !still && born && pose == LotusPose.Idle && !asleep && touch == null && nightClose < .5f && quiet > SELF_AFTER && !selfRolled && !hearing && posture == LotusPosture.Seated) {
            selfRolled = true
            if (random.nextFloat() < SELF_CHANCE) {
                val keep = lastTouch
                standUp(3.5f)
                lastTouch = keep
            }
        }
    }

    private fun stepPosture(h: Float) {
        val age = now - poseAt
        val wanted = when {
            asleep -> LotusPosture.Seated
            pose == LotusPose.Greeting && age < GREETING_SECONDS -> LotusPosture.Palms
            now < standEnd -> LotusPosture.Standing
            now < palmsEnd -> LotusPosture.Palms
            crossed || sittingStill -> LotusPosture.Still
            else -> LotusPosture.Seated
        }
        if (wanted != posture) {
            val onFeet = wanted == LotusPosture.Standing
            val wasOnFeet = posture == LotusPosture.Standing
            if (posture == LotusPosture.Seated) letSlip()
            postureFrom = posture
            posture = wanted
            postureMix = if (still) 1f else 0f
            if (!still) {
                when {
                    // Gathers itself, the flower giving under it, and up.
                    onFeet -> {
                        jiggle.v -= 5f
                        headY.v += 22f
                        tuft.v -= 2.4f
                        petals.forEach { it.pressV += 1.6f }
                        ticks++
                    }
                    wasOnFeet -> bumpDue = true
                    else -> {
                        headY.v += 12f
                        tuft.v += 1.2f
                    }
                }
            }
        }
        if (postureMix < 1f) {
            val span = if (posture == LotusPosture.Standing || postureFrom == LotusPosture.Standing) RISE_SECONDS else POSTURE_SECONDS
            postureMix = min(1f, postureMix + h / span)
        }
        // Coming down it lands with a bump, and the seat gives.
        if (bumpDue && postureMix > .72f) {
            bumpDue = false
            jiggle.v += 8f
            headY.v += 18f
            tuft.v += 3.5f
            ticks++
            petals.forEach { it.pressV += 3.2f }
        }
        headRise.t = if (posture == LotusPosture.Standing) STAND_HEAD else 0f
        sway.t = if (posture == LotusPosture.Standing) tilt * 2.6f + sin(now * .8f) * .5f else 0f
    }

    /** Left alone by day on its own page it comes to sit still. */
    private val sittingStill: Boolean
        get() = !frugal && born && pose == LotusPose.Idle && touch == null && !hearing && nightClose < .5f && flowers.none { !it.toCrown } && now - lastTouch > STILL_AFTER

    private var folded = false
    private var nextKnock = KNOCKS.size
    private var replyAt = 0f
    private var seated = true
    private var peeked = false
    private var peeked2 = false

    private fun knockInside() {
        knock.v += 13f
        ticks++
    }

    /**
     * 雨天曼陀羅華: flowers come down now and then, oftenest in the early morning (常以清旦). A lean of the phone or a
     * finger's wind carries them. One may rest on the bare crown until a shake of the head sends it on; those that
     * land in the held-out bib (各以衣裓，盛眾妙華) stay there, and three are tossed up and away. None is counted or kept.
     */
    private fun stepFlowers(h: Float) {
        if (still) return
        val resting = posture == LotusPosture.Still && now - lastTouch > STILL_REST
        // Coming up to sitting still, what falls goes by, and what is in the lap is let go in time.
        val settling = now - lastTouch > STILL_AFTER - LAP_MARGIN
        if (born && pose == LotusPose.Idle && !asleep && !resting && posture != LotusPosture.Standing && flowers.size < 5 && now > nextPetal) {
            flowers += Falling(
                WORLD_CX + (random.nextFloat() - .5f) * 170f, 90f, random.nextFloat() * 6f, (random.nextFloat() - .5f) * 1.4f,
                toCrown = settling || posture != LotusPosture.Seated || random.nextFloat() < .3f,
            )
            nextPetal = now + when {
                posture == LotusPosture.Still -> 20f + random.nextFloat() * 20f
                clearDawn -> 3f + random.nextFloat() * 3f
                else -> 7f + random.nextFloat() * 7f
            }
        }
        val restX = RIG_LEFT + 540f * RIG_SCALE
        val restY = RIG_TOP + 125f * RIG_SCALE
        val lapX = WORLD_CX + bibOffsetWorld
        val lapY = RIG_TOP + 880f * RIG_SCALE
        var inBib = 0
        flowers.forEach { p ->
            p.life += h
            when (p.state) {
                Falling.DOWN -> {
                    p.y += h * 46f
                    p.vx *= 1f - h * 1.6f
                    p.x += sin(p.life * 1.5f) * h * 22f + (if (p.toCrown) (restX - p.x) * h * .3f else 0f) + (tilt * 70f + p.vx) * h
                    p.angle += p.spin * h
                    if (p.toCrown && p.y >= restY && abs(p.x - restX) < 30f) {
                        p.state = Falling.CROWN
                        p.life = 0f
                        if (posture != LotusPosture.Still) {
                            headY.v += 6f
                            tuft.v += .8f
                            ohEnd = now + .55f
                        }
                    } else if (!p.toCrown && p.y >= lapY && abs(p.x - lapX) < 42f) {
                        p.state = Falling.BIB
                        p.life = 0f
                        p.x -= lapX
                        p.y = (random.nextFloat() - .5f) * 12f
                        bibLift.v += 5f
                        smileEnd = max(smileEnd, now + .5f)
                    } else if (p.y > BASE_Y + 60f) {
                        p.state = Falling.GONE
                    }
                }
                Falling.CROWN -> if (p.life > 3.2f) {
                    p.state = Falling.SLIDE
                    p.life = 0f
                    if (posture != LotusPosture.Still) {
                        headR.v -= 26f
                        tuft.v -= 2.2f
                    }
                }
                Falling.SLIDE -> if (p.toCrown) {
                    // Off the crown it goes round the head to the side it lies nearer, never across the face, and
                    // past the head's edge it drops.
                    val out = if (p.x >= WORLD_CX) 1f else -1f
                    p.x += out * h * 42f
                    p.y += h * (4f + p.life * 26f)
                    p.angle += out * h * 1.6f
                    if (abs(p.x - WORLD_CX) > HEAD_HALF) {
                        p.state = Falling.THROWN
                        p.life = 0f
                        p.vx = out * 18f
                        p.vy = 8f
                    }
                } else {
                    p.y += h * 34f
                    p.x += h * 34f
                    p.angle += h * 1.2f
                    if (p.life > 1.6f) p.state = Falling.GONE
                }
                Falling.BIB -> inBib++
                Falling.THROWN -> {
                    p.vy += h * 60f
                    p.y += p.vy * h
                    p.x += p.vx * h
                    p.angle += p.spin * 3f * h
                    if (p.life > 1.8f) p.state = Falling.GONE
                }
            }
        }
        if (asleep && inBib > 0) {
            // Asleep it does not toss them; they slip away by themselves.
            letSlip()
        } else if ((inBib >= 3 && flowers.any { it.state == Falling.BIB && it.life > .7f }) || flowers.any { it.state == Falling.BIB && it.life > (if (settling) .8f else IN_LAP_SECONDS) }) {
            // Up and away they go.
            bibLift.v -= 30f
            headY.v -= 22f
            tuft.v += 3f
            smileEnd = now + 1f
            ticks++
            flowers.forEach { p ->
                if (p.state == Falling.BIB) {
                    p.state = Falling.THROWN
                    p.life = 0f
                    p.x += lapX
                    p.y += lapY
                    p.vx = (random.nextFloat() - .5f) * 90f
                    p.vy = -120f - random.nextFloat() * 50f
                }
            }
        }
        flowers.removeAll { it.state == Falling.GONE }
    }

    /** Moves on by [dt] seconds. */
    fun advance(dt: Float) {
        if (still) {
            step(STEP)
            return
        }
        // A slow frame is made up in steps, so that a phone drawing ten frames a second still sees eight seconds
        // as eight; only a longer gap (the page was away) is let go, not caught up in a rush.
        acc += min(dt, MAX_FRAME)
        while (acc >= STEP) {
            step(STEP)
            acc -= STEP
        }
    }

    /** Time went by with nothing drawn, as nothing was to move. */
    fun skip(seconds: Float) {
        now += seconds
    }

    /** Whether the next frame would differ from this one. */
    val wantsFrames: Boolean
        get() {
            if (touch != null) return true
            val settling = springs.any { it.busy } || patAt != 0f
            if (still) return settling || now < smileEnd
            if (postureMix < 1f || now < standEnd || now < palmsEnd) return true
            if (t < 1f || !born || flowers.isNotEmpty() || bibTurn < 1f || bloomWave < 1f || ripple > 0f || now < blinkEnd || now < smileEnd || now < giggleEnd) return true
            if (petals.any { abs(it.press) > .002f || abs(it.pressV) > .01f }) return true
            if (moving(pose) || (pose != LotusPose.Idle && now - poseAt < MOOD_ARC)) return true
            if (settling) return true
            if (frugal) return false
            // Asleep it stops on the out-breath, not caught mid-rise. Awake on its own page it breathes.
            if (asleep) return !(now - asleepAt > YAWN_SECONDS + 1f && abs(sin(breathPhase)) < .05f)
            // Long still, it stops on the out-breath too, and asks for no frame.
            return !(posture == LotusPosture.Still && now - lastTouch > STILL_REST && abs(sin(breathPhase)) < .05f)
        }

    /** Seconds until something is next due, when nothing is moving. */
    val nextDue: Float
        get() {
            if (asleep || (posture == LotusPosture.Still && now - lastTouch > STILL_REST)) return 3600f
            val glance = if (pose != LotusPose.Idle || frugal) nextBlink else if (now < glanceEnd) glanceEnd else nextGlance
            return max(.05f, min(nextBlink, glance) - now)
        }

    /** How many times a finger should feel an answer since last asked. */
    fun drainTicks(): Int = ticks.also { ticks = 0 }

    /** Seconds since a finger last rested or the child woke. */
    val quietFor: Float get() = if (touch != null) 0f else now - lastTouch

    private companion object {
        const val STEP = 1f / 120f
        const val BIB_SWIPE = 26f
        const val FLOWER_SWIPE = 56f
        const val OPEN_RATE = .3f
        const val KNOCK_RATE = .085f
        val KNOCKS = floatArrayOf(.05f, .12f, .19f)
        const val FAST_RATE = .62f
        const val FOLD_RATE = .7f
        const val HOLD_SECONDS = .5f
        const val TAP_SECONDS = .26f
        const val TAP_REACH = 9f
        /** A finger across the bib or the flower changes it only when it is a flick, this quick. */
        const val FLICK_SECONDS = .45f
        /** Half the head's width in world units, past which a flower slipping off the crown drops. */
        const val HEAD_HALF = 76f
        const val RUB_REACH = 170f
        const val SLEEP_AFTER = 45f

        /** The small figure's blinks come between this and twice this many seconds apart. */
        const val SMALL_BLINK = 6f
        const val STAND_HEAD = -269f
        const val STILL_AFTER = 30f
        const val STILL_REST = 90f
        const val IN_LAP_SECONDS = 8f
        const val LAP_MARGIN = 9f
        const val PALMS_SECONDS = 4f
        /** The longest frame whose time is made up. */
        const val MAX_FRAME = .1f
        const val GREETING_SECONDS = 1.7f

        /** How long a mood's act runs before it holds, and so asks for frames. */
        const val MOOD_ARC = 3.4f
        const val LEAN_IN = .9f
        const val THINK_FIRST = 1.1f
        const val NOD_EVERY = 3.6f
        const val LOOK_UP_EVERY = 5.5f
        const val LOOK_UP_FOR = 1.2f
        const val GLAD_FOR = 2.4f
        const val SORRY_LOOK = 2f
        const val POSTURE_SECONDS = .24f
        const val RISE_SECONDS = .42f
        const val STAND_SECONDS = 8f
        const val ACT_DRAW = 30f
        const val SELF_AFTER = 12f
        const val SELF_CHANCE = .25f
        const val YAWN_SECONDS = 2.2f
    }
}
