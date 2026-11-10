package org.foyue.lotus.ui.lotus

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/*
 * The flower lives in a world of 360 across; the child in the master's own 800-wide space,
 * set on it at RIG_SCALE with its seat at (WORLD_CX, BASE_Y).
 */
internal const val WORLD_CX = 180f
internal const val BASE_Y = 420f
internal const val RIG_SCALE = 0.24f
internal const val RIG_SEAT = 1139f
internal const val RIG_LEFT = WORLD_CX - 400f * RIG_SCALE
internal const val RIG_TOP = BASE_Y - RIG_SEAT * RIG_SCALE

/** The master's picture of the open flower, 800 across, to the world. */
private const val MASTER_SCALE = 0.5f
internal fun masterX(v: Float) = WORLD_CX + (v - 400f) * MASTER_SCALE
internal fun masterY(v: Float) = BASE_Y + (v - 565f) * MASTER_SCALE

internal val BUD_BOTTOM = masterY(644f)
internal val BUD_TOP = BUD_BOTTOM - 205f

/** Till here on the way from bud to flower nothing has opened: the child is knocking from inside. */
internal const val CRACK_AT = .22f

internal fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
internal fun clamp01(v: Float) = v.coerceIn(0f, 1f)
internal fun ease(v: Float) = v * v * (3f - 2f * v)

private class Blade(
    val rootX: Float, val rootY: Float, val tipX: Float, val tipY: Float,
    val width: Float, val bend: Float, val from: Float,
    /** Where it lies round the bud, -1 to 1; its width there; how far its tip stops short of the top. */
    val slot: Float, val budWidth: Float, val budDrop: Float,
)

/*
 * Each petal is placed by hand where the master has it. The sum of a 3D blade never looked like
 * the master, so the open flower is a drawing and the bud is that drawing wrapped up.
 */
private val FAR = listOf(
    Blade(400f, 565f, 400f, 420f, 46f, 0f, .26f, 0f, 30f, 0f),
    Blade(372f, 565f, 322f, 425f, 40f, -3f, .26f, -.28f, 30f, 0f),
    Blade(240f, 577f, 68f, 495f, 36f, -9f, 0f, -.95f, 24f, 6f),
    Blade(262f, 606f, 100f, 572f, 30f, -7f, 0f, -.88f, 24f, 10f),
    Blade(256f, 510f, 205f, 385f, 36f, -4f, .16f, -.60f, 28f, 2f),
    Blade(232f, 565f, 135f, 435f, 40f, -7f, .08f, -.75f, 26f, 6f),
    Blade(236f, 525f, 272f, 415f, 26f, -3f, .16f, -.42f, 28f, 3f),
)
private val NEAR = listOf(
    Blade(352f, 634f, 212f, 612f, 26f, -5f, 0f, -.85f, 22f, 8f),
    Blade(296f, 598f, 197f, 492f, 42f, -5f, .08f, -.62f, 26f, 10f),
    Blade(366f, 628f, 277f, 537f, 48f, -4f, .16f, -.34f, 30f, 14f),
    Blade(400f, 650f, 400f, 577f, 56f, 0f, .22f, 0f, 32f, 20f),
)

/** The 摩尼 between the outer petals, in the master's picture. */
internal val JEWELS = listOf(213f to 478f, 235f to 595f, 587f to 477f, 560f to 595f)

/** Points along one side of a petal. */
internal const val PETAL_STEPS = 22

private val SHAPE = FloatArray(PETAL_STEPS + 1) { k ->
    val u = k.toFloat() / PETAL_STEPS
    // Fullest a little below the middle, then an ogee drawn in to a true point.
    val c = clamp01((u - .42f) / .58f)
    max(0f, sin(PI.toFloat() * u.pow(.8f))).pow(lerp(.82f, 1.62f, ease(c)))
}

internal class Petal(
    private val openRootX: Float, private val openRootY: Float, private val openAngle: Float, private val openLength: Float,
    private val openWidth: Float, private val openBend: Float,
    private val budRootX: Float, private val budAngle: Float, private val budLength: Float,
    private val budWidth: Float, private val budBend: Float,
    val from: Float,
    /** Its place in the flower, for what differs from petal to petal. */
    val index: Int,
    /** Across the flower, -1 to 1, for a change of colour that passes over it. */
    val across: Float,
) {
    /** How far a finger has pressed it down; it springs back. */
    var press = 0f
    var pressV = 0f

    fun openness(t: Float) = ease(clamp01((clamp01((t - CRACK_AT) / (1f - CRACK_AT - .08f)) - from) / .66f))

    /** Both edges at [op] open, x then y, world units, root to tip. */
    fun edges(op: Float, tilt: Float, left: FloatArray, right: FloatArray) {
        val bx = lerp(budRootX, openRootX, op)
        val by = lerp(BUD_BOTTOM, openRootY, op)
        val angle = lerp(budAngle, openAngle, op)
        val length = lerp(budLength, openLength, op) * (1f - press * .05f)
        val w = lerp(budWidth, openWidth, op)
        val bend = lerp(budBend, openBend, op)
        // Its point turns back the other way, as a petal's does.
        val flick = -openBend * 1.5f * op
        val tx = bx + cos(angle) * length + tilt * 2.4f * op
        val ty = by + sin(angle) * length + press * 3.4f * op
        val dx = tx - bx
        val dy = ty - by
        val l = hypot(dx, dy).coerceAtLeast(.001f)
        val qx = (bx + tx) / 2f - dy / l * bend
        val qy = (by + ty) / 2f + dx / l * bend
        for (k in 0..PETAL_STEPS) {
            val u = k.toFloat() / PETAL_STEPS
            val v = 1f - u
            val turn = clamp01((u - .55f) / .45f).let { it * it } * flick
            val mx = v * v * bx + 2f * u * v * qx + u * u * tx - dy / l * turn
            val my = v * v * by + 2f * u * v * qy + u * u * ty + dx / l * turn
            val ddx = 2f * v * (qx - bx) + 2f * u * (tx - qx)
            val ddy = 2f * v * (qy - by) + 2f * u * (ty - qy)
            val dl = hypot(ddx, ddy).coerceAtLeast(.001f)
            val h = w * SHAPE[k]
            val nx = -ddy / dl * h
            val ny = ddx / dl * h
            left[k * 2] = mx - nx
            left[k * 2 + 1] = my - ny
            right[k * 2] = mx + nx
            right[k * 2 + 1] = my + ny
        }
    }

    fun contains(wx: Float, wy: Float, op: Float, tilt: Float): Boolean {
        val left = FloatArray((PETAL_STEPS + 1) * 2)
        val right = FloatArray((PETAL_STEPS + 1) * 2)
        edges(op, tilt, left, right)
        val n = (PETAL_STEPS + 1) * 2
        fun px(i: Int) = if (i <= PETAL_STEPS) left[i * 2] else right[(n - 1 - i) * 2]
        fun py(i: Int) = if (i <= PETAL_STEPS) left[i * 2 + 1] else right[(n - 1 - i) * 2 + 1]
        var hit = false
        var j = n - 1
        for (i in 0 until n) {
            if ((py(i) > wy) != (py(j) > wy) && wx < (px(j) - px(i)) * (wy - py(i)) / (py(j) - py(i)) + px(i)) hit = !hit
            j = i
        }
        return hit
    }

    /** Where a finger finds the petal: its fuller part, toward the tip. */
    fun touchPoint(op: Float, tilt: Float, into: FloatArray) {
        val left = FloatArray((PETAL_STEPS + 1) * 2)
        val right = FloatArray((PETAL_STEPS + 1) * 2)
        edges(op, tilt, left, right)
        val k = PETAL_STEPS * 9 / 14
        into[0] = (left[k * 2] + right[k * 2]) / 2f
        into[1] = (left[k * 2 + 1] + right[k * 2 + 1]) / 2f
    }
}

private fun petalOf(b: Blade, mirror: Boolean, index: Int): Petal {
    fun side(v: Float) = if (mirror) 800f - v else v
    val sign = if (mirror) -1f else 1f
    val rx = masterX(side(b.rootX))
    val ry = masterY(b.rootY)
    val tx = masterX(side(b.tipX))
    val ty = masterY(b.tipY)
    val slot = b.slot * sign
    val budRoot = WORLD_CX + slot * 8f
    val budTipX = WORLD_CX + slot * 3f
    val budTipY = BUD_TOP + b.budDrop
    return Petal(
        openRootX = rx, openRootY = ry,
        openAngle = atan2(ty - ry, tx - rx), openLength = hypot(tx - rx, ty - ry),
        openWidth = b.width * MASTER_SCALE * .9f, openBend = b.bend * MASTER_SCALE * sign,
        budRootX = budRoot,
        budAngle = atan2(budTipY - BUD_BOTTOM, budTipX - budRoot), budLength = hypot(budTipX - budRoot, budTipY - BUD_BOTTOM),
        budWidth = b.budWidth * 1.2f, budBend = slot * 74f,
        from = b.from, index = index, across = ((rx + tx) / 2f - WORLD_CX) / 170f,
    )
}

private fun flowerOf(list: List<Blade>, firstIndex: Int): List<Petal> = buildList {
    var i = firstIndex
    list.forEach { b ->
        add(petalOf(b, false, i++))
        if (b.rootX != 400f) add(petalOf(b, true, i++))
    }
}

/** A fresh flower: behind the child, and in front of it. */
internal fun farPetals(): List<Petal> = flowerOf(FAR, 0)
internal fun nearPetals(): List<Petal> = flowerOf(NEAR, 13)
