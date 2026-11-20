package org.foyue.lotus.feature.pond

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.abs
import kotlin.math.sin
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.curve
import org.foyue.lotus.feature.nianfo.inside
import org.foyue.lotus.feature.nianfo.oval
import org.foyue.lotus.feature.nianfo.wash
import org.foyue.lotus.feature.nianfo.wobble

/*
 * The market and the map in the pond's own hand: washes laid down and one brush line round them, as `PondArt`
 * paints the water. Everything is in dp, drawn where the caller has put the origin.
 */

private const val TAU = (2 * PI).toFloat()

/** A stall's awning across the top, [w] wide and [h] deep: stripes of red and cream, its edge cut in scallops. */
internal fun DrawScope.paintAwning(t: Tones, w: Float, h: Float) {
    val n = 7
    val step = w / n
    // The cloth itself, then every other stripe in red, each with its scallop below.
    wash(listOf(Offset(-4f, -2f), Offset(w + 4f, -2f), Offset(w + 4f, h), Offset(-4f, h)), t.clay(0xFFF3E6CF))
    for (k in 0 until n) {
        val x0 = k * step
        val stripe = listOf(Offset(x0, -2f), Offset(x0 + step, -2f)) + oval(x0 + step / 2f, h, step / 2f, step * 0.32f, 0f, PI.toFloat(), 16)
        if (k % 2 == 0) wash(stripe, t.clay(0xFFC9725A)) else wash(stripe, t.clay(0xFFF3E6CF))
        brush(oval(x0 + step / 2f, h, step / 2f, step * 0.32f, 0f, PI.toFloat(), 16), 1.6f, t.line, phase = k.toFloat(), taper = 9f)
    }
    // A fold of shade under the top, and the rod it hangs from.
    wash(listOf(Offset(-4f, 0f), Offset(w + 4f, 0f), Offset(w + 4f, 7f), Offset(-4f, 7f)), t.shadow, 0.12f)
    brush(listOf(Offset(-4f, 1f), Offset(w + 4f, 1f)), 3.2f, t.line, taper = 40f)
}

/**
 * The beaten earth the stall stands on, from [top] down [h]: one wash with its near edge wobbled as a path's is, the
 * stall's shadow lying across it and a few pebbles, so that the counter is not floating on bare paper.
 */
internal fun DrawScope.paintEarth(t: Tones, w: Float, top: Float, h: Float) {
    val edge = List(25) { i -> Offset(-6f + (w + 12f) * i / 24f, top + h + wobble(i / 24f * TAU, 2.2f, 1f) * 2.4f) }
    val ground = listOf(Offset(-6f, top)) + List(25) { i -> Offset(-6f + (w + 12f) * i / 24f, top) } + edge.reversed()
    wash(ground, t.clay(0xFFCDB394))
    inside(ground) {
        // The shade the counter throws just under it, and a wash of darker earth towards the near edge.
        wash(listOf(Offset(-6f, top), Offset(w + 6f, top), Offset(w + 6f, top + h * 0.3f), Offset(-6f, top + h * 0.3f)), t.shadow, 0.14f)
        wash(listOf(Offset(-6f, top + h * 0.7f), Offset(w + 6f, top + h * 0.7f), Offset(w + 6f, top + h), Offset(-6f, top + h)), t.clay(0xFFBDA183), 0.7f)
        val r = kotlin.random.Random(11)
        repeat(7) {
            val x = r.nextFloat() * w
            val y = top + h * (0.35f + r.nextFloat() * 0.6f)
            val s = 1.4f + r.nextFloat() * 1.6f
            wash(oval(x, y, s, s * 0.7f, n = 12, wob = 1.5f), t.clay(0xFFA98C6E), 0.55f)
        }
    }
    brush(edge, 1.2f, t.line, taper = 36f)
}

/** Two poles from the awning down to the counter, at either side. */
internal fun DrawScope.paintPoles(t: Tones, w: Float, top: Float, bottom: Float) {
    for (x in listOf(14f, w - 14f)) {
        wash(listOf(Offset(x - 4f, top), Offset(x + 4f, top), Offset(x + 4f, bottom), Offset(x - 4f, bottom)), t.clay(0xFFB98D5E))
        brush(listOf(Offset(x - 4f, top), Offset(x - 4f, bottom)), 1.3f, t.line, taper = 30f)
        brush(listOf(Offset(x + 4f, top), Offset(x + 4f, bottom)), 1.3f, t.line, phase = 2f, taper = 30f)
    }
}

/** The counter's plank, from [top] down [h], its grain drawn in a few long strokes. */
internal fun DrawScope.paintCounter(t: Tones, w: Float, top: Float, h: Float) {
    val plank = List(31) { i -> Offset(-6f + (w + 12f) * i / 30f, top + wobble(i / 30f * TAU, 2f, 1f) * 1.2f) } +
        Offset(w + 6f, top + h) + Offset(-6f, top + h)
    wash(plank, t.clay(0xFFD8B485))
    inside(plank) {
        wash(listOf(Offset(-6f, top + h * 0.62f), Offset(w + 6f, top + h * 0.62f), Offset(w + 6f, top + h), Offset(-6f, top + h)), t.clay(0xFFC29A6A), 0.8f)
        val r = kotlin.random.Random(3)
        repeat(5) { k ->
            val y = top + 5f + k * (h - 8f) / 5f
            val x = r.nextFloat() * w * 0.3f
            brush(List(21) { i -> Offset(x + w * 0.6f * i / 20f, y + sin(i / 20f * TAU + k) * 1.2f) }, 0.9f, t.line, alpha = 0.35f, phase = k.toFloat(), taper = 5f)
        }
    }
    brush(plank.take(31), 2.2f, t.line, taper = 20f)
}

/** A cloth sack of food, open at the mouth, its neck rolled down; [s] its size, the sack's base at the origin. */
internal fun DrawScope.paintSack(t: Tones, s: Float) {
    val body = curve(Offset(-s * 0.42f, -s * 0.78f), Offset(-s * 0.62f, -s * 0.3f), Offset(-s * 0.6f, 0f), Offset(-s * 0.3f, 0f), 14) +
        curve(Offset(s * 0.3f, 0f), Offset(s * 0.6f, 0f), Offset(s * 0.62f, -s * 0.3f), Offset(s * 0.42f, -s * 0.78f), 14)
    wash(oval(4f, 2f, s * 0.6f, s * 0.12f, n = 30), t.shadow, 0.18f)
    wash(body, t.clay(0xFFE7D4AF))
    inside(body) {
        wash(oval(-s * 0.2f, -s * 0.45f, s * 0.3f, s * 0.35f, n = 30, wob = 2f, p = 1f), t.clay(0xFFF2E5CA), 0.8f)
        for (k in 0..2) brush(listOf(Offset(-s * 0.35f + k * s * 0.3f, -s * 0.7f), Offset(-s * 0.28f + k * s * 0.3f, -s * 0.06f)), 0.9f, t.line, alpha = 0.3f, phase = k.toFloat())
    }
    brush(body, 2f, t.line, closed = true, phase = 2f, breath = 6f)
    // The mouth, rolled, with the food heaped in it.
    val mouth = oval(0f, -s * 0.8f, s * 0.44f, s * 0.14f, n = 40, wob = 0.4f, p = 2f)
    wash(mouth, t.clay(0xFFD9C29A))
    val food = oval(0f, -s * 0.84f, s * 0.36f, s * 0.1f, n = 30)
    wash(food, t.clay(0xFF7A6A52))
    val r = kotlin.random.Random(9)
    inside(food) {
        repeat(18) {
            val a = r.nextFloat() * TAU
            val d = r.nextFloat()
            wash(oval(cos(a) * d * s * 0.34f, -s * 0.84f + sin(a) * d * s * 0.09f, 2.2f, 2f, n = 10), t.clay(0xFFC9925A))
        }
    }
    brush(mouth, 1.6f, t.line, closed = true, phase = 1f, breath = 5f)
}

/** A copper coin with its square hole, [r] across half; a credit, as the market reckons. */
internal fun DrawScope.paintCoin(t: Tones, r: Float) {
    val coin = oval(0f, 0f, r, r, n = 40, wob = 0.2f, p = 1f)
    wash(coin, t.clay(0xFFD0A55C))
    inside(coin) { wash(oval(-r * 0.3f, -r * 0.35f, r * 0.7f, r * 0.5f, n = 20), t.clay(0xFFE6C47F), 0.8f) }
    val h = r * 0.34f
    wash(listOf(Offset(-h, -h), Offset(h, -h), Offset(h, h), Offset(-h, h)), t.clay(0xFF6E5435))
    brush(coin, r * 0.16f, t.line, closed = true, phase = 3f, breath = 4f)
    brush(oval(0f, 0f, r * 0.72f, r * 0.72f, n = 30), r * 0.07f, t.line, closed = true, alpha = 0.5f)
}

/** A wooden tag [w] by [h], hung by a string from above its middle; its hole and grain. Origin at its top left. */
internal fun DrawScope.paintTag(t: Tones, w: Float, h: Float) {
    brush(listOf(Offset(w / 2f, -10f), Offset(w / 2f - 1f, 4f)), 1.2f, t.line, taper = 30f)
    val r = h * 0.3f
    val tag = curve(Offset(r, 0f), Offset(w * 0.4f, -1f), Offset(w * 0.6f, 1f), Offset(w - r, 0f), 10) +
        oval(w - r, r, r, r, -PI.toFloat() / 2f, 0f, 6) +
        curve(Offset(w, r), Offset(w + 1f, h * 0.5f), Offset(w, h * 0.6f), Offset(w, h - r), 6) +
        oval(w - r, h - r, r, r, 0f, PI.toFloat() / 2f, 6) +
        curve(Offset(w - r, h), Offset(w * 0.6f, h + 1f), Offset(w * 0.4f, h), Offset(r, h), 10) +
        oval(r, h - r, r, r, PI.toFloat() / 2f, PI.toFloat(), 6) +
        oval(r, r, r, r, PI.toFloat(), PI.toFloat() * 1.5f, 6)
    wash(tag, t.clay(0xFFEBD6AE))
    brush(tag, 1.5f, t.line, closed = true, phase = 4f, breath = 5f)
    wash(oval(w / 2f, 5f, 2f, 2f, n = 12), t.line, 0.8f)
}

/** A round basin of glazed clay from above, [r] across half, holding water: what a creature is shown in. */
internal fun DrawScope.paintBasin(t: Tones, r: Float) {
    wash(oval(3f, 4f, r, r, n = 50), t.shadow, 0.14f)
    val rim = oval(0f, 0f, r, r, n = 70, wob = 0.5f, p = 3f)
    wash(rim, t.clay(0xFFC9D6CE))
    inside(rim) { wash(oval(-r * 0.3f, -r * 0.4f, r * 0.8f, r * 0.6f, n = 30), t.clay(0xFFDDE7E0), 0.8f) }
    val water = oval(0f, 0f, r * 0.84f, r * 0.84f, n = 60, wob = 0.4f, p = 1f)
    wash(water, t.water(0xFFDCEBE9))
    inside(water) { brush(oval(0f, 0f, r * 0.82f, r * 0.82f, 3.4f, 5.6f, 30), r * 0.08f, t.leafShadow, alpha = 0.4f, taper = 5f) }
    brush(water, 1.3f, t.line, closed = true, alpha = 0.7f, phase = 1f)
    brush(rim, 1.8f, t.line, closed = true, phase = 3f, breath = 7f)
}

/** Mist over a round place [r] across half, as thick as [a]: what has not yet opened lies under it. */
internal fun DrawScope.paintMist(t: Tones, r: Float, a: Float) {
    if (a <= 0f) return
    val mist = if (t.dark) t.water(0xFF9FB3B5) else t.shine
    wash(oval(0f, 0f, r, r, n = 60), mist, 0.62f * a)
    for (k in 0..4) {
        val y = -r * 0.6f + k * r * 0.3f
        wash(oval((k % 2 - 0.5f) * r * 0.3f, y, r * (0.7f + 0.1f * (k % 3)), r * 0.12f, n = 30, wob = 2f, p = k.toFloat()), mist, 0.55f * a)
    }
}

/**
 * A wooden pail seen from the side, as it stands on the counter: staves wider at the mouth, two hoops, a rope handle,
 * the water at the mouth and a fish's tail flicked up out of it; [s] its height, its foot at the origin.
 */
internal fun DrawScope.paintPailSide(t: Tones, s: Float) {
    val top = -s * 0.8f
    val mouth = s * 0.46f
    val foot = s * 0.36f
    wash(oval(3f, 1f, foot * 1.3f, s * 0.07f, n = 30), t.shadow, 0.18f)
    // The rope first, so the rim lies over its ends.
    val rope = curve(Offset(-mouth + 2f, top + 2f), Offset(-mouth * 0.8f, top - s * 0.62f), Offset(mouth * 0.8f, top - s * 0.62f), Offset(mouth - 2f, top + 2f), 30)
    brush(rope, 3.6f, t.clay(0xFFE7D2AE), taper = 30f, breath = 3f)
    brush(rope, 1.3f, t.line, taper = 12f, phase = 3f)
    val side = listOf(Offset(-mouth, top), Offset(-foot, 0f)) + oval(0f, 0f, foot, s * 0.07f, PI.toFloat(), 0f, 24) + listOf(Offset(foot, 0f), Offset(mouth, top))
    wash(side, t.clay(0xFFDDBB8C))
    inside(side) {
        // The light on its left side, the staves' seams, and the two hoops.
        wash(listOf(Offset(-mouth, top), Offset(-mouth * 0.35f, top), Offset(-foot * 0.3f, 0f), Offset(-foot, 0f)), t.clay(0xFFE9CFA6), 0.7f)
        for (k in -3..3) {
            val u = k / 3.6f
            brush(listOf(Offset(mouth * u, top), Offset(foot * u, 0f)), 0.9f, t.line, alpha = 0.4f, taper = 30f, phase = k.toFloat())
        }
        for (y in listOf(top + s * 0.16f, -s * 0.16f)) {
            val half = foot + (mouth - foot) * (-y / -top)
            val hoop = oval(0f, y, half + 1f, s * 0.07f, 0f, PI.toFloat(), 24)
            brush(hoop, 4.2f, t.clay(0xFF7A5536), taper = 40f)
            brush(hoop, 0.9f, t.line, alpha = 0.6f, taper = 30f)
        }
    }
    brush(side, 2f, t.line, closed = true, phase = 2f, breath = 6f)
    // The mouth and the water in it, and a tail flicked up out of the water.
    val rim = oval(0f, top, mouth, s * 0.1f, n = 50, wob = 0.3f, p = 1f)
    wash(rim, t.clay(0xFFC29A6A))
    val water = oval(0f, top + 0.5f, mouth - 3.5f, s * 0.075f, n = 50, wob = 0.3f, p = 2f)
    wash(water, t.water(0xFFDCEBE9))
    inside(water) { wash(oval(mouth * 0.25f, top + 2f, mouth * 0.5f, s * 0.05f, n = 30), t.water(0xFFCCE1E1), 0.8f) }
    brush(water, 1.2f, t.line, closed = true, phase = 4f, alpha = 0.8f)
    brush(rim, 1.8f, t.line, closed = true, phase = 3f, breath = 5f)
    val tail = curve(Offset(mouth * 0.18f, top), Offset(mouth * 0.28f, top - s * 0.16f), Offset(mouth * 0.5f, top - s * 0.22f), Offset(mouth * 0.62f, top - s * 0.3f), 12) +
        curve(Offset(mouth * 0.62f, top - s * 0.3f), Offset(mouth * 0.52f, top - s * 0.18f), Offset(mouth * 0.62f, top - s * 0.08f), Offset(mouth * 0.42f, top - s * 0.02f), 12)
    wash(tail, t.clay(0xFFE0703F))
    brush(tail, 1.2f, t.line, closed = true, phase = 1f)
    // Drops thrown up by it.
    for ((dx, dy) in listOf(-0.05f to 0.2f, 0.78f to 0.26f, 0.7f to 0.4f)) {
        wash(oval(mouth * dx, top - s * dy, 1.6f, 2f, n = 10), t.water(0xFF9CC3C6))
    }
}

/**
 * A wooden signpost standing on the bank, its foot at the origin: two boards pointing away, one with a wave and one
 * with a hill on it, to the other waters. A tap on it opens the map.
 */
internal fun DrawScope.paintSignpost(t: Tones) {
    wash(oval(3f, 1f, 13f, 3.2f, n = 24), t.shadow, 0.2f)
    val post = listOf(Offset(-2.6f, -64f), Offset(2.6f, -64f), Offset(2.8f, 0f), Offset(-2.8f, 0f))
    wash(post, t.clay(0xFFB98D5E))
    brush(post, 1.4f, t.line, closed = true, breath = 4f)
    fun board(points: List<Offset>, mark: DrawScope.() -> Unit) {
        wash(points, t.clay(0xFFDDBB8C))
        inside(points) { wash(points.map { Offset(it.x, it.y - 3f) }, t.clay(0xFFE9CFA6), 0.6f) }
        brush(points, 1.5f, t.line, closed = true, breath = 4f)
        mark()
    }
    // The upper board points right, to the waters further on: a wave on it.
    board(listOf(Offset(-14f, -60f), Offset(17f, -60f), Offset(24f, -53f), Offset(17f, -46f), Offset(-14f, -46f))) {
        brush(List(13) { i -> Offset(-8f + i * 1.8f, -53f + sin(i * 0.9f) * 1.6f) }, 1.3f, t.waterLine, taper = 4f)
    }
    // The lower points left, to the market: its striped awning, scalloped at the foot.
    board(listOf(Offset(14f, -40f), Offset(-17f, -40f), Offset(-24f, -33f), Offset(-17f, -26f), Offset(14f, -26f))) {
        for (k in 0 until 5) {
            val x = -12f + k * 4.4f
            val stripe = listOf(Offset(x, -37f), Offset(x + 4.4f, -37f), Offset(x + 4.4f, -31.5f)) +
                List(7) { i -> val u = i / 6f; Offset(x + 4.4f - 4.4f * u, -31.5f + sin(u * PI.toFloat()) * 1.8f) }
            wash(stripe, if (k % 2 == 0) t.clay(0xFFC9604A) else t.clay(0xFFF6EEDF))
        }
        brush(List(23) { i -> val u = i / 22f; Offset(-12f + 22f * u, -31.5f + abs(sin(u * PI.toFloat() * 5f)) * 1.8f) }, 1f, t.line, alpha = 0.75f, taper = 6f)
        brush(listOf(Offset(-12f, -37f), Offset(10f, -37f)), 1f, t.line, alpha = 0.75f, taper = 6f)
    }
}

/**
 * A paper lantern hung from the awning at night, its string from [top], centred on [cx]: a warm round glow about it,
 * a red body lit from inside, dark caps and a short tassel.
 */
internal fun DrawScope.paintLantern(t: Tones, cx: Float, top: Float) {
    val cy = top + 34f
    wash(oval(cx, cy, 52f, 46f, n = 40), t.clay(0xFFF2C46A), 0.14f)
    wash(oval(cx, cy, 30f, 28f, n = 30), t.clay(0xFFF2C46A), 0.2f)
    brush(listOf(Offset(cx, top), Offset(cx, top + 18f)), 1.1f, t.line, taper = 10f)
    val body = oval(cx, cy, 13f, 15.5f, n = 36, wob = 0.3f)
    wash(body, t.clay(0xFFD9583A))
    inside(body) { wash(oval(cx - 2.5f, cy - 3f, 7f, 10f, n = 24), t.clay(0xFFF8C77E), 0.75f) }
    for (k in listOf(-0.55f, 0f, 0.55f)) {
        brush(List(13) { i -> val v = i / 12f; Offset(cx + k * 13f * sin(v * PI.toFloat()), cy - 15f + 30f * v) }, 0.7f, t.line, alpha = 0.45f, taper = 20f)
    }
    brush(body, 1.2f, t.line, closed = true, breath = 4f)
    for (y in listOf(cy - 16.5f, cy + 15f)) {
        val cap = listOf(Offset(cx - 6f, y), Offset(cx + 6f, y), Offset(cx + 5f, y + 2.5f), Offset(cx - 5f, y + 2.5f))
        wash(cap, t.clay(0xFF3F2E22))
    }
    brush(listOf(Offset(cx, cy + 17.5f), Offset(cx + 0.6f, cy + 28f)), 2f, t.clay(0xFFC24E3A), taper = 30f)
}
