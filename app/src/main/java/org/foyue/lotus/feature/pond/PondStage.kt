package org.foyue.lotus.feature.pond

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/*
 * The 放生池: a pail of fish at the water's edge, and the water they are let go into. This is all that moves on
 * the page, in plain arithmetic at a fixed step with no clock read, so that it can be tested on the JVM; the
 * page only draws it (`PondCanvas`).
 *
 * Nothing here counts. The pond holds what swims in it, at most [PondStage.HOLDS]; let one more in and the one
 * that has been there longest goes out by the water gate at the top, to the river. So there is never a number of
 * fish let go, on the screen or kept, and no more is gained by letting go more.
 *
 * Everything is in dp, the page's own size.
 */

/** How a fish is coloured, in the mineral colours of the app's other pictures. Saved under [key], which never changes. */
enum class FishLook(val key: String) {
    Vermilion("r"),
    Kohaku("k"),
    Ink("i"),
    Gold("g"),
    Azure("a"),
    White("w"),
    Tricolour("t");

    companion object {
        fun of(key: String): FishLook? = entries.firstOrNull { it.key == key }
    }
}

/** Where a fish is. */
enum class Where { Pail, Carried, Air, Water, Leaving }

class Fish(val look: FishLook, val seed: Int, val size: Float) {
    var where = Where.Pail
    var x = 0f
    var y = 0f

    /** Which way it faces, in radians: 0 to the right, a quarter turn down the page. */
    var heading = -HALF_PI
    var speed = 0f

    /** How hard it is turning, -1 to 1: the body curves with it. */
    var bend = 0f

    /** Where the tail is in its beat. */
    var phase = 0f

    /** How high over the water, while it is in the air. */
    var lift = 0f

    /** 1, falling to nothing as it goes out by the gate. */
    var fade = 1f

    internal var t = 0f
    internal var fromX = 0f
    internal var fromY = 0f
    internal var toX = 0f
    internal var toY = 0f
    internal var turn = 0f
    internal var think = 0f
    internal var dart = 0f
    internal var cruise = CRUISE
    internal var entered = 0L

    /** How long it is, nose to the root of the tail. */
    val length: Float get() = FISH_LENGTH * size
}

/** A ring on the water. [age] below nothing is one still to come. */
class Ripple(val x: Float, val y: Float, val reach: Float, var age: Float) {
    val shown: Boolean get() = age >= 0f
    val progress: Float get() = (age / RIPPLE_SECONDS).coerceIn(0f, 1f)
}

/** A lotus leaf lying on the water; fish pass under it. */
class Leaf(val x: Float, val y: Float, val rx: Float, val ry: Float, val turned: Float, val seed: Float) {
    /** How far it is tipped by a touch, coming back to rest by itself. */
    var rock = 0f
    internal var rockSpeed = 0f

    fun holds(px: Float, py: Float): Boolean {
        val dx = (px - x) / rx
        val dy = (py - y) / ry
        return dx * dx + dy * dy <= 1f
    }
}

/** What a tap met. */
enum class Touched { Pail, Leaf, Water, Bank }

class PondStage(private val random: Random = Random.Default) {
    var width = 360f
        private set
    var height = 720f
        private set

    /** The earth at the foot of the page, where the pail stands. */
    var bank = BANK
        private set

    val fish = ArrayList<Fish>()
    val ripples = ArrayList<Ripple>()
    var leaves: List<Leaf> = emptyList()
        private set

    /** Seconds gone by on the stage, for what only sways. */
    var time = 0f
        private set

    /** Where the water ends and the bank begins. */
    val waterFoot: Float get() = height - bank
    val pailX: Float get() = width / 2f
    val pailY: Float get() = waterFoot + PAIL_DROP

    /** Fish still waiting in the pail. */
    val inPail: Int get() = fish.count { it.where == Where.Pail }

    /** Fish that live in the water now (one on its way out by the gate no longer does). */
    val inWater: Int get() = fish.count { it.where == Where.Water }

    private var still = false
    private var left = 0f
    private var entered = 0L
    private var splashes = 0
    private var changed = false
    private var holding = false
    private var holdX = 0f
    private var holdY = 0f
    private var holdBeat = 0f

    /** The page's size. Leaves lie where they always lie on a page of that size, and nothing is left outside it. */
    fun resize(width: Float, height: Float, bank: Float = BANK) {
        if (width <= 0f || height <= 0f) return
        if (width == this.width && height == this.height && bank == this.bank && leaves.isNotEmpty()) return
        // Fish put in before the page's size was known keep their place in the water, in proportion.
        val wide = width / this.width
        val deep = (height - bank) / waterFoot
        for (f in fish) if (f.where == Where.Water) {
            f.x *= wide
            f.y *= deep
        }
        this.width = width
        this.height = height
        this.bank = bank
        val foot = waterFoot
        leaves = listOf(
            Leaf(width * 0.17f, foot * 0.27f, 46f, 40f, 0.5f, 1f),
            Leaf(width * 0.85f, foot * 0.4f, 38f, 33f, 2.5f, 2f),
            Leaf(width * 0.2f, foot * 0.66f, 34f, 29f, 4.1f, 3f),
            Leaf(width * 0.8f, foot * 0.79f, 42f, 36f, 5.4f, 4f),
        )
        for (f in fish) if (f.where == Where.Water) keepInside(f)
    }

    /** Under "remove animations" nothing swims or flies: a fish let go is simply in the water. */
    fun holdStill(on: Boolean) {
        still = on
        if (on) {
            ripples.clear()
            for (f in fish.toList()) {
                when (f.where) {
                    Where.Air -> land(f, f.toX, f.toY)
                    Where.Leaving -> fish.remove(f)
                    else -> Unit
                }
            }
        }
    }

    /** A pail of [n] fish, each its own colour and size. What was in the pail before is no longer there. */
    fun fillPail(n: Int = PAIL_HOLDS) {
        fish.removeAll { it.where == Where.Pail }
        repeat(n) {
            fish += Fish(FishLook.entries[random.nextInt(FishLook.entries.size)], random.nextInt(1000), 0.8f + random.nextFloat() * 0.45f)
        }
    }

    /** The fish the pond was keeping, as [kept] wrote them; anything unreadable is left out. */
    fun restore(saved: String) {
        fish.removeAll { it.where != Where.Pail }
        for (part in saved.split(',')) {
            if (inWater >= HOLDS) break
            val bits = part.split(':')
            if (bits.size != 3) continue
            val look = FishLook.of(bits[0]) ?: continue
            val seed = bits[1].toIntOrNull() ?: continue
            val size = bits[2].toIntOrNull()?.takeIf { it in 50..160 } ?: continue
            val f = Fish(look, seed, size / 100f)
            f.where = Where.Water
            f.x = MARGIN + random.nextFloat() * max(1f, width - 2 * MARGIN)
            f.y = TOP + random.nextFloat() * max(1f, waterFoot - FOOT_MARGIN - TOP)
            f.heading = random.nextFloat() * TAU
            f.cruise = CRUISE * (0.7f + random.nextFloat() * 0.6f)
            f.speed = f.cruise
            f.phase = random.nextFloat() * TAU
            f.entered = ++entered
            fish += f
        }
        changed = false
    }

    /** The fish living in the water, oldest first, to be kept; never how many were ever let go. */
    fun kept(): String = fish
        .filter { it.where == Where.Water || it.where == Where.Air }
        .sortedBy { if (it.where == Where.Air) Long.MAX_VALUE else it.entered }
        .joinToString(",") { "${it.look.key}:${it.seed}:${(it.size * 100).toInt()}" }

    /** Whether the water's fish have changed since this was last asked. */
    fun takeChanged(): Boolean = changed.also { changed = false }

    /** How many fish have met the water since this was last asked, for a sound and a touch under the finger. */
    fun drainSplashes(): Int = splashes.also { splashes = 0 }

    fun onPail(x: Float, y: Float): Boolean = hypot(x - pailX, y - pailY) <= PAIL_RADIUS + 10f

    /** A tap at ([x], [y]): the pail lets one fish go, a leaf rocks, the water rings and the fish near start away. */
    fun tap(x: Float, y: Float): Touched {
        if (onPail(x, y)) {
            release()
            return Touched.Pail
        }
        if (y >= waterFoot) return Touched.Bank
        val leaf = leaves.lastOrNull { it.holds(x, y) }
        if (leaf != null) {
            leaf.rockSpeed += ROCK_KICK
            ring(x, y, 34f)
            return Touched.Leaf
        }
        ring(x, y, 46f)
        startle(x, y, FRIGHT_REACH, 1f)
        return Touched.Water
    }

    /** One fish out of the pail, over its rim and into the water just beyond. Null from an empty pail. */
    fun release(): Fish? {
        val f = fish.firstOrNull { it.where == Where.Pail } ?: return null
        val toX = (pailX + (random.nextFloat() * 2f - 1f) * LEAP_SPREAD).coerceIn(MARGIN, width - MARGIN)
        val toY = waterFoot - 44f - random.nextFloat() * 56f
        if (still) {
            land(f, toX, toY)
            return f
        }
        f.where = Where.Air
        f.fromX = pailX
        f.fromY = pailY - PAIL_RADIUS * 0.5f
        f.toX = toX
        f.toY = toY
        f.x = f.fromX
        f.y = f.fromY
        f.t = 0f
        f.heading = atan2(toY - f.fromY, toX - f.fromX)
        return f
    }

    /** A fish lifted out of the pail to be carried to where the finger lets it go. Null from an empty pail. */
    fun carry(x: Float, y: Float): Fish? {
        val f = fish.firstOrNull { it.where == Where.Pail } ?: return null
        f.where = Where.Carried
        f.x = x
        f.y = y
        f.heading = -HALF_PI
        return f
    }

    fun carryTo(f: Fish, x: Float, y: Float) {
        if (f.where != Where.Carried) return
        val dx = x - f.x
        val dy = y - f.y
        if (hypot(dx, dy) > 1.5f) f.heading = turnToward(f.heading, atan2(dy, dx), 0.35f)
        f.x = x
        f.y = y
    }

    /** The finger lets go: over the water the fish is in it; over the bank it is back in the pail. Whether it went in. */
    fun carryEnd(f: Fish): Boolean {
        if (f.where != Where.Carried) return false
        if (f.y < waterFoot - 12f) {
            land(f, f.x.coerceIn(MARGIN, width - MARGIN), max(f.y, TOP))
            return true
        }
        f.where = Where.Pail
        return false
    }

    /** A finger resting on the water: the fish come to it, as carp come to a hand. */
    fun hold(x: Float, y: Float) {
        if (y >= waterFoot) return
        if (!holding) {
            holdBeat = 0f
            ring(x, y, 30f)
        }
        holding = true
        holdX = x
        holdY = y
    }

    fun holdEnd() {
        holding = false
    }

    /** A finger drawn through the water leaves small rings, and the fish it passes close to move off. */
    fun stir(x: Float, y: Float) {
        if (y >= waterFoot) return
        ring(x, y, 22f)
        startle(x, y, FRIGHT_REACH * 0.5f, 0.5f)
    }

    fun advance(seconds: Float) {
        if (still) return
        left += min(seconds, 0.1f)
        while (left >= STEP) {
            step(STEP)
            left -= STEP
        }
    }

    private fun step(h: Float) {
        time += h
        if (ripples.isNotEmpty()) {
            for (r in ripples) r.age += h
            ripples.removeAll { it.age >= RIPPLE_SECONDS }
        }
        for (l in leaves) {
            if (l.rock == 0f && l.rockSpeed == 0f) continue
            l.rockSpeed += (-ROCK_STIFF * l.rock - ROCK_DAMP * l.rockSpeed) * h
            l.rock += l.rockSpeed * h
            if (kotlin.math.abs(l.rock) < 0.001f && kotlin.math.abs(l.rockSpeed) < 0.01f) {
                l.rock = 0f
                l.rockSpeed = 0f
            }
        }
        if (holding) {
            holdBeat += h
            if (holdBeat >= HOLD_RING_EVERY) {
                holdBeat = 0f
                ring(holdX, holdY, 26f)
            }
        }
        var i = 0
        while (i < fish.size) {
            val f = fish[i]
            when (f.where) {
                Where.Pail -> Unit
                Where.Carried -> f.phase += 14f * h
                Where.Air -> fly(f, h)
                Where.Water -> swim(f, h)
                Where.Leaving -> if (leave(f, h)) {
                    fish.removeAt(i)
                    continue
                }
            }
            i++
        }
    }

    private fun fly(f: Fish, h: Float) {
        f.t += h / LEAP_SECONDS
        val t = min(f.t, 1f)
        f.x = f.fromX + (f.toX - f.fromX) * t
        f.y = f.fromY + (f.toY - f.fromY) * t
        f.lift = 4f * LEAP_HEIGHT * t * (1f - t)
        f.phase += 18f * h
        f.bend = sin(f.phase) * 0.5f
        if (f.t >= 1f) land(f, f.toX, f.toY)
    }

    private fun land(f: Fish, x: Float, y: Float) {
        f.where = Where.Water
        f.x = x
        f.y = y
        f.lift = 0f
        f.fade = 1f
        f.heading = -HALF_PI + (random.nextFloat() * 2f - 1f) * 0.7f
        f.cruise = CRUISE * (0.7f + random.nextFloat() * 0.6f)
        f.speed = if (still) f.cruise else ENTER_SPEED
        f.think = 0.6f
        f.turn = 0f
        f.entered = ++entered
        splashes++
        changed = true
        if (!still) {
            ring(x, y, 52f)
            ripples += Ripple(x, y, 34f, -0.16f)
        }
        // The pond holds so many; the one longest there goes out to the river.
        while (inWater > HOLDS) {
            val eldest = fish.filter { it.where == Where.Water }.minByOrNull { it.entered } ?: break
            if (still) fish.remove(eldest) else eldest.where = Where.Leaving
        }
    }

    private fun swim(f: Fish, h: Float) {
        f.think -= h
        if (f.think <= 0f) {
            f.turn = (random.nextFloat() * 2f - 1f) * WANDER
            f.think = 0.8f + random.nextFloat() * 2.2f
            f.cruise = CRUISE * (0.7f + random.nextFloat() * 0.6f)
        }
        var want = f.turn
        var pace = f.cruise
        var limit = MAX_TURN

        // The pond's edges: what lies ahead is looked at, and it turns back toward the middle in good time.
        val aheadX = f.x + cos(f.heading) * LOOK_AHEAD
        val aheadY = f.y + sin(f.heading) * LOOK_AHEAD
        val bottom = waterFoot - FOOT_MARGIN
        if (aheadX < MARGIN || aheadX > width - MARGIN || aheadY < TOP || aheadY > bottom) {
            want = angleTo(f.heading, atan2((TOP + bottom) / 2f - f.y, width / 2f - f.x)) * 2.4f
        }

        // A finger resting on the water: come near, then slow and face it.
        if (holding && f.dart <= 0f) {
            val d = hypot(holdX - f.x, holdY - f.y)
            if (d < GATHER_REACH) {
                val to = angleTo(f.heading, atan2(holdY - f.y, holdX - f.x))
                if (d > GATHER_RING) {
                    want = to * 2.2f
                    pace = f.cruise * 1.5f
                } else {
                    want = to * 1.2f
                    pace = 1.5f
                }
            }
        }

        // Room between one and the next: it turns away, and where they have come too close it is eased aside,
        // so that fish gathered at a finger lie round it and not on one another.
        var asideX = 0f
        var asideY = 0f
        for (o in fish) {
            if (o === f || o.where != Where.Water) continue
            val dx = f.x - o.x
            val dy = f.y - o.y
            val d = hypot(dx, dy)
            if (d < APART && d > 0.01f) {
                val near = 1f - d / APART
                want += angleTo(f.heading, atan2(dy, dx)) * near * 1.6f
                asideX += dx / d * near
                asideY += dy / d * near
            }
        }

        if (f.dart > 0f) {
            f.dart -= h
            pace = max(pace, DART_SPEED * (f.dart / DART_SECONDS).coerceIn(0f, 1f))
            limit = MAX_TURN * 2.5f
        }

        val turning = want.coerceIn(-limit, limit)
        f.heading = wrap(f.heading + turning * h)
        f.bend += (turning / MAX_TURN - f.bend).coerceIn(-1f, 1f) * min(1f, 6f * h)
        f.bend = f.bend.coerceIn(-1f, 1f)
        f.speed += (pace - f.speed) * min(1f, (if (pace > f.speed) 5f else 1.6f) * h)
        f.x += (cos(f.heading) * f.speed + asideX * ASIDE) * h
        f.y += (sin(f.heading) * f.speed + asideY * ASIDE) * h
        f.phase += (2.4f + f.speed * 0.13f) * h
        keepInside(f)
    }

    /** Out by the gate at the top. Whether it has gone. */
    private fun leave(f: Fish, h: Float): Boolean {
        val gateX = width * GATE
        val to = angleTo(f.heading, atan2(-GATE_BEYOND - f.y, gateX - f.x))
        val turning = (to * 2.4f).coerceIn(-MAX_TURN, MAX_TURN)
        f.heading = wrap(f.heading + turning * h)
        f.bend += (turning / MAX_TURN - f.bend) * min(1f, 6f * h)
        f.speed += (f.cruise * 2f - f.speed) * min(1f, 2f * h)
        f.x += cos(f.heading) * f.speed * h
        f.y += sin(f.heading) * f.speed * h
        f.phase += (2.4f + f.speed * 0.13f) * h
        f.fade = (f.y / FADE_OVER).coerceIn(0f, 1f)
        return f.y < -f.length
    }

    private fun keepInside(f: Fish) {
        f.x = f.x.coerceIn(EDGE, max(EDGE, width - EDGE))
        f.y = f.y.coerceIn(EDGE, max(EDGE, waterFoot - FOOT_MARGIN * 0.6f))
    }

    private fun startle(x: Float, y: Float, reach: Float, strength: Float) {
        for (f in fish) {
            if (f.where != Where.Water) continue
            val d = hypot(f.x - x, f.y - y)
            if (d >= reach) continue
            f.dart = DART_SECONDS * strength
            f.heading = turnToward(f.heading, atan2(f.y - y, f.x - x), 0.8f)
            f.speed = max(f.speed, (DART_SPEED * (1f - d / reach) + 40f) * strength)
            f.think = 0.5f
        }
    }

    private fun ring(x: Float, y: Float, reach: Float) {
        if (still) return
        if (ripples.size >= MAX_RIPPLES) ripples.removeAt(0)
        ripples += Ripple(x, y, reach, 0f)
    }

    companion object {
        /** What the pond holds; one more, and the one longest there goes out to the river. */
        const val HOLDS = 16

        /** What a pail brings. */
        const val PAIL_HOLDS = 5

        const val BANK = 150f
        const val PAIL_RADIUS = 44f
        const val PAIL_DROP = 66f

        /** Where along the top the water gate is. */
        const val GATE = 0.7f
    }
}

internal const val FISH_LENGTH = 50f
internal const val RIPPLE_SECONDS = 1.5f
private const val STEP = 1f / 120f
private const val TAU = (2 * PI).toFloat()
private const val HALF_PI = (PI / 2).toFloat()
private const val CRUISE = 17f
private const val ENTER_SPEED = 120f
private const val DART_SPEED = 170f
private const val DART_SECONDS = 0.9f
private const val MAX_TURN = 2.2f
private const val WANDER = 0.7f
private const val LOOK_AHEAD = 46f
private const val MARGIN = 30f
private const val EDGE = 14f
private const val TOP = 34f
private const val FOOT_MARGIN = 30f
private const val APART = 34f
private const val ASIDE = 26f
private const val FRIGHT_REACH = 120f
private const val GATHER_REACH = 280f
private const val GATHER_RING = 44f
private const val HOLD_RING_EVERY = 1.4f
private const val LEAP_SECONDS = 0.55f
private const val LEAP_HEIGHT = 46f
private const val LEAP_SPREAD = 84f
private const val GATE_BEYOND = 80f
private const val FADE_OVER = 70f
private const val ROCK_KICK = 5f
private const val ROCK_STIFF = 60f
private const val ROCK_DAMP = 5f
private const val MAX_RIPPLES = 24

/** The shortest way round from [from] to [to], between a half turn left and a half turn right. */
internal fun angleTo(from: Float, to: Float): Float = wrap(to - from)

private fun wrap(a: Float): Float {
    var r = a % TAU
    if (r > PI) r -= TAU
    if (r < -PI) r += TAU
    return r
}

private fun turnToward(from: Float, to: Float, share: Float): Float = wrap(from + angleTo(from, to) * share)
