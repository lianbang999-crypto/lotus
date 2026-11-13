package org.foyue.lotus.feature.pond

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import org.foyue.lotus.feature.nianfo.Sprite
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.curve
import org.foyue.lotus.feature.nianfo.inside
import org.foyue.lotus.feature.nianfo.oval
import org.foyue.lotus.feature.nianfo.paintBloom
import org.foyue.lotus.feature.nianfo.paintLeaf
import org.foyue.lotus.feature.nianfo.wash
import org.foyue.lotus.feature.nianfo.wobble

/*
 * The 放生池's picture, in the hand of the 功過格's bowl and water (`LedgerArt`): a brush's line in warm brown over
 * pale mineral washes. What stays still (the water, the bank, the pail, the leaves) is painted once into bitmaps
 * for a page of this size; the fish are drawn each frame, as their bodies bend as they swim.
 */

private const val TAU = 6.2831855f

/** The still pieces, painted for [scale] pixels to the dp. Heavy to make, so made off the main thread. */
internal class PondArt(val width: Float, val height: Float, val bank: Float, val scale: Float, dark: Boolean, leaves: List<Leaf>) {
    val tones = Tones(dark)
    val fishTones = FishTones(tones)
    private val foot = height - bank

    val backdrop: ImageBitmap = ImageBitmap(max(1, ceil(width * scale).toInt()), max(1, ceil(height * scale).toInt())).also { image ->
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            scale(scale, scale, Offset.Zero) {
                paintWater(tones, width, foot)
                for (l in leaves) wash(oval(l.x + 5f, l.y + 8f, l.rx, l.ry, n = 40, wob = 1f, p = l.seed), tones.leafShadow, 0.3f)
                if (bank > 0f) paintBank(tones, width, height, foot)
            }
        }
    }

    val leaves: List<Sprite> = leaves.map { l ->
        val r = max(l.rx, l.ry) + 6f
        sprite(Rect(-r, -r, r, r)) { paintLeaf(tones, 0f, 0f, l.rx, l.ry, l.turned, l.seed) }
    }

    /** One flower standing by the first leaf. */
    val bloom: Sprite = sprite(Rect(-38f, -40f, 38f, 12f)) { paintBloom(tones, 0f, 0f, BLOOM) }

    val pail: Sprite = sprite(PAIL_BOX) { paintPail(tones) }

    private fun sprite(box: Rect, paint: DrawScope.() -> Unit): Sprite {
        val image = ImageBitmap(max(1, ceil(box.width * scale).toInt()), max(1, ceil(box.height * scale).toInt()))
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(image.width.toFloat(), image.height.toFloat())) {
            withTransform({
                scale(scale, scale, Offset.Zero)
                translate(-box.left, -box.top)
            }) { paint() }
        }
        return Sprite(image, box)
    }

    companion object {
        const val BLOOM = 0.86f
        private const val R = PondStage.PAIL_RADIUS
        val PAIL_BOX = Rect(-R - 10f, -R - 10f, R + 10f, R * 1.42f + 10f)

        /** The water inside the pail's rim, where its fish show. */
        const val PAIL_WATER = R - 8f
    }
}

/** Earth, dimmed far more than a bowl is at night: there is a whole band of it. */
private fun Tones.earth(c: Long): Color = if (dark) lerp(Color(c), Color(0xFF191613), 0.78f) else Color(c)

private fun DrawScope.paintWater(t: Tones, w: Float, foot: Float) {
    drawRect(t.water(0xFFD6E7E6), size = Size(w, foot + 16f))
    wash(oval(w * 0.3f, foot * 0.2f, w * 0.44f, foot * 0.12f, n = 80, wob = 9f, p = 3f), t.water(0xFFE3EFED), 0.8f)
    wash(oval(w * 0.24f, foot * 0.16f, w * 0.26f, foot * 0.06f, n = 60, wob = 6f, p = 8f), t.water(0xFFEEF5F3), 0.8f)
    wash(oval(w * 0.7f, foot * 0.55f, w * 0.48f, foot * 0.19f, n = 80, wob = 10f, p = 5f), t.water(0xFFCCE1E1), 0.7f)
    wash(oval(w * 0.76f, foot * 0.61f, w * 0.3f, foot * 0.11f, n = 60, wob = 8f, p = 6f), t.water(0xFFC2DADB), 0.6f)
    wash(oval(w * 0.28f, foot * 0.9f, w * 0.42f, foot * 0.08f, n = 60, wob = 7f, p = 2f), t.water(0xFFE3EFED), 0.6f)
    fun ripple(x: Float, y: Float, len: Float, lines: Int, amp: Float) {
        for (k in 0 until lines) {
            val points = List(27) { i ->
                val u = i / 26f
                Offset(x + len * u + k * 5f, y + k * 7f + sin(u * TAU * 1.1f + k) * amp)
            }
            brush(points, 1.5f, t.waterLine, alpha = 0.5f - 0.1f * k, phase = x + k, taper = 4f)
        }
    }
    ripple(w * 0.5f, foot * 0.11f, 62f, 3, 2.6f)
    ripple(w * 0.08f, foot * 0.43f, 56f, 2, 2.2f)
    ripple(w * 0.42f, foot * 0.36f, 70f, 3, 2.8f)
    ripple(w * 0.62f, foot * 0.2f, 50f, 2, 2.2f)
    ripple(w * 0.56f, foot * 0.64f, 66f, 3, 2.6f)
    ripple(w * 0.3f, foot * 0.52f, 46f, 2, 2.4f)
    ripple(w * 0.4f, foot * 0.84f, 62f, 3, 2.4f)
    ripple(w * 0.74f, foot * 0.92f, 40f, 2, 2f)
}

private fun DrawScope.paintBank(t: Tones, w: Float, h: Float, foot: Float) {
    val edge = List(49) { i ->
        val u = i / 48f
        Offset(-8f + (w + 16f) * u, foot + wobble(u * TAU, 2f, 1.3f) * 3.2f)
    }
    val shape = edge + Offset(w + 8f, h + 8f) + Offset(-8f, h + 8f)
    wash(shape, t.earth(0xFFF2E8D7))
    inside(shape) {
        // Wet earth where the water laps.
        wash(edge + edge.asReversed().map { Offset(it.x, it.y + 13f) }, t.earth(0xFFE0D1B9), 0.75f)
        wash(oval(w * 0.24f, foot + 84f, w * 0.34f, 34f, n = 50, wob = 6f, p = 4f), t.earth(0xFFF8F1E4), 0.7f)
        wash(oval(w * 0.8f, foot + 110f, w * 0.3f, 30f, n = 50, wob = 6f, p = 7f), t.earth(0xFFEADFCB), 0.6f)
    }
    brush(edge, 2.4f, t.line, phase = 2f, taper = 6f)
    fun pebble(x: Float, y: Float, rx: Float, ry: Float, seed: Float) {
        val stone = oval(x, y, rx, ry, n = 30, wob = 0.9f, p = seed)
        wash(oval(x + 1.5f, y + 2.5f, rx, ry, n = 20), t.footShadow, 0.35f)
        wash(stone, t.earth(0xFFDAD3C8))
        brush(stone, 1.5f, t.line, closed = true, alpha = 0.8f, phase = seed, breath = 5f)
    }
    pebble(w * 0.11f, foot + 36f, 13f, 8f, 1f)
    pebble(w * 0.18f, foot + 52f, 7f, 5f, 2f)
    pebble(w * 0.87f, foot + 42f, 11f, 7f, 3f)
    pebble(w * 0.92f, foot + 24f, 6f, 4f, 4f)
    // The pail's shadow on the earth.
    val r = PondStage.PAIL_RADIUS
    wash(oval(w / 2f + 5f, foot + PondStage.PAIL_DROP + 8f, r + 3f, r + 1f, n = 50), t.footShadowNear, 0.38f * t.footShadowStrength.coerceAtMost(1.6f))
}

/** A wooden pail seen from above: staves round a ring of water, its rope handle laid down toward us. */
private fun DrawScope.paintPail(t: Tones) {
    val r = PondStage.PAIL_RADIUS
    val inner = PondArt.PAIL_WATER
    // The handle first, so the rim lies over its ends.
    val rope = curve(Offset(-r + 1f, 4f), Offset(-r * 0.92f, r * 1.5f), Offset(r * 0.92f, r * 1.5f), Offset(r - 1f, 4f), 30)
    brush(rope, 4.4f, t.clay(0xFFE7D2AE), taper = 30f, breath = 3f)
    brush(rope, 1.5f, t.line, taper = 12f, phase = 3f)
    val rim = oval(0f, 0f, r, r, n = 90, wob = 0.7f, p = 2f)
    wash(rim, t.clay(0xFFDDBB8C))
    inside(rim) {
        wash(oval(-r * 0.3f, -r * 0.34f, r * 0.9f, r * 0.8f, n = 40, wob = 2f, p = 5f), t.clay(0xFFE9CFA6), 0.7f)
    }
    for (i in 0 until 16) {
        val a = TAU * i / 16f + 0.2f
        brush(listOf(Offset(cos(a) * (inner + 0.5f), sin(a) * (inner + 0.5f)), Offset(cos(a) * (r - 0.6f), sin(a) * (r - 0.6f))), 1.1f, t.line, alpha = 0.55f, taper = 30f)
    }
    val water = oval(0f, 0f, inner, inner, n = 80, wob = 0.5f, p = 4f)
    wash(water, t.water(0xFFDCEBE9))
    inside(water) {
        wash(oval(inner * 0.2f, inner * 0.3f, inner * 0.9f, inner * 0.7f, n = 40, wob = 2f, p = 1f), t.water(0xFFCCE1E1), 0.7f)
        // The rim's shade on the water, on the far side from the light.
        brush(oval(0f, 0f, inner - 1.5f, inner - 1.5f, 3.4f, 5.6f, 30), 3.2f, t.leafShadow, alpha = 0.4f, taper = 5f)
    }
    brush(water, 1.7f, t.line, closed = true, phase = 1f, breath = 6f)
    brush(rim, 2.3f, t.line, closed = true, phase = 3f, breath = 7f)
    // The ears the rope is tied through.
    for (side in listOf(-1f, 1f)) wash(oval(side * (r - 3.5f), 3f, 2.6f, 2.6f, n = 16), t.line, 0.9f)
}

/** A fish's colours, dimmed with everything else on a dark page. */
internal class FishTones(private val t: Tones) {
    val line = t.line
    val inkLine = t.blackRing
    val eye = if (t.dark) Color(0xFF1B1613) else Color(0xFF2A221D)
    val shadow = t.leafShadow
    val red = t.clay(0xFFD86A4A)
    val ink = t.clay(0xFF4A423C)
    val white = t.clay(0xFFFAF4EA)

    fun body(look: FishLook): Color = when (look) {
        FishLook.Vermilion -> red
        FishLook.Kohaku, FishLook.White, FishLook.Tricolour -> white
        FishLook.Ink -> ink
        FishLook.Gold -> t.clay(0xFFE2B24C)
        FishLook.Azure -> t.clay(0xFF7397B0)
    }

    fun fin(look: FishLook): Color = when (look) {
        FishLook.Vermilion -> t.clay(0xFFE99C7F)
        FishLook.Kohaku, FishLook.White, FishLook.Tricolour -> t.clay(0xFFF3E7D6)
        FishLook.Ink -> t.clay(0xFF6E655D)
        FishLook.Gold -> t.clay(0xFFEFD08A)
        FishLook.Azure -> t.clay(0xFFA9C2D2)
    }
}

/**
 * One fish as it is this frame, seen from above: its outline round a spine that curves with its turning and
 * beats at the tail. Kept and filled in again each frame, so that drawing a pond of fish makes nothing new.
 */
internal class FishShape {
    val body = Path()
    val tail = Path()
    val fins = Path()
    val back = Path()
    private val sx = FloatArray(JOINTS + 1)
    private val sy = FloatArray(JOINTS + 1)
    private val nx = FloatArray(JOINTS + 1)
    private val ny = FloatArray(JOINTS + 1)
    private val lx = FloatArray(JOINTS + 1)
    private val ly = FloatArray(JOINTS + 1)
    private val rx = FloatArray(JOINTS + 1)
    private val ry = FloatArray(JOINTS + 1)
    var eyeAX = 0f
    var eyeAY = 0f
    var eyeBX = 0f
    var eyeBY = 0f
    var eyeR = 0f
    var half = 0f

    /** Where along the spine, 0 at the nose to 1 at the tail's root, and how far to one side: for a patch of colour. */
    fun at(s: Float, side: Float): Offset {
        val i = (s * JOINTS).toInt().coerceIn(0, JOINTS)
        val w = halfWidth(i / JOINTS.toFloat(), half)
        return Offset(sx[i] + nx[i] * w * side, sy[i] + ny[i] * w * side)
    }

    fun set(x: Float, y: Float, heading: Float, length: Float, phase: Float, bend: Float) {
        val c = cos(heading)
        val s = sin(heading)
        half = length * 0.15f
        for (i in 0..JOINTS) {
            val u = i / JOINTS.toFloat()
            val along = length * (0.5f - u)
            val side = length * (0.085f * u.pow(1.6f) * sin(phase - 5.2f * u) + bend * 0.3f * u * u)
            sx[i] = x + along * c - side * s
            sy[i] = y + along * s + side * c
        }
        for (i in 0..JOINTS) {
            val a = max(0, i - 1)
            val b = minOf(JOINTS, i + 1)
            // From the tail toward the nose; its normal is the fish's own right.
            val dx = sx[a] - sx[b]
            val dy = sy[a] - sy[b]
            val d = hypot(dx, dy).let { if (it == 0f) 1f else it }
            nx[i] = -dy / d
            ny[i] = dx / d
            val w = halfWidth(i / JOINTS.toFloat(), half)
            lx[i] = sx[i] - nx[i] * w
            ly[i] = sy[i] - ny[i] * w
            rx[i] = sx[i] + nx[i] * w
            ry[i] = sy[i] + ny[i] * w
        }

        body.rewind()
        body.moveTo(sx[0], sy[0])
        for (i in 1 until JOINTS) body.quadraticTo(lx[i], ly[i], (lx[i] + lx[i + 1]) / 2f, (ly[i] + ly[i + 1]) / 2f)
        body.lineTo(lx[JOINTS], ly[JOINTS])
        body.lineTo(rx[JOINTS], ry[JOINTS])
        for (i in JOINTS - 1 downTo 1) body.quadraticTo(rx[i], ry[i], (rx[i] + rx[i - 1]) / 2f, (ry[i] + ry[i - 1]) / 2f)
        body.close()

        back.rewind()
        val from = JOINTS / 4
        back.moveTo(sx[from], sy[from])
        for (i in from + 1..JOINTS * 3 / 4) back.lineTo(sx[i], sy[i])

        // The tail fin: forked, swinging a little behind the body's own beat.
        val tx = sx[JOINTS]
        val ty = sy[JOINTS]
        val backward = kotlin.math.atan2(sy[JOINTS] - sy[JOINTS - 1], sx[JOINTS] - sx[JOINTS - 1])
        val swing = backward + 0.5f * sin(phase - 6.1f) + bend * 0.45f
        val fx = cos(swing)
        val fy = sin(swing)
        val reach = length * 0.36f
        val spread = length * 0.21f
        // Across the fin, toward the fish's right.
        val px = fy
        val py = -fx
        tail.rewind()
        tail.moveTo(lx[JOINTS], ly[JOINTS])
        tail.quadraticTo(tx + fx * reach * 0.5f - px * spread * 0.9f, ty + fy * reach * 0.5f - py * spread * 0.9f, tx + fx * reach - px * spread, ty + fy * reach - py * spread)
        tail.quadraticTo(tx + fx * reach * 0.8f - px * spread * 0.3f, ty + fy * reach * 0.8f - py * spread * 0.3f, tx + fx * reach * 0.6f, ty + fy * reach * 0.6f)
        tail.quadraticTo(tx + fx * reach * 0.8f + px * spread * 0.3f, ty + fy * reach * 0.8f + py * spread * 0.3f, tx + fx * reach + px * spread, ty + fy * reach + py * spread)
        tail.quadraticTo(tx + fx * reach * 0.5f + px * spread * 0.9f, ty + fy * reach * 0.5f + py * spread * 0.9f, rx[JOINTS], ry[JOINTS])
        tail.close()

        // The two fins at its shoulders, rowing gently.
        fins.rewind()
        val j = JOINTS * 3 / 10
        val row = 0.22f * sin(phase * 0.5f)
        for (side in SIDES) {
            val bx = sx[j] + nx[j] * half * 0.8f * side
            val by = sy[j] + ny[j] * half * 0.8f * side
            // Out and back from the body.
            val out = heading + PI.toFloat() - side * (0.95f + row)
            val ox = cos(out)
            val oy = sin(out)
            val len = length * 0.24f
            val wide = length * 0.07f
            fins.moveTo(bx, by)
            fins.quadraticTo(bx + ox * len * 0.5f - oy * wide, by + oy * len * 0.5f + ox * wide, bx + ox * len, by + oy * len)
            fins.quadraticTo(bx + ox * len * 0.5f + oy * wide, by + oy * len * 0.5f - ox * wide, bx, by)
            fins.close()
        }

        val e = 1
        val ew = halfWidth(e / JOINTS.toFloat(), half) * 0.72f
        eyeAX = sx[e] + nx[e] * ew
        eyeAY = sy[e] + ny[e] * ew
        eyeBX = sx[e] - nx[e] * ew
        eyeBY = sy[e] - ny[e] * ew
        eyeR = length * 0.024f
    }

    companion object {
        const val JOINTS = 12
        private val SIDES = floatArrayOf(-1f, 1f)

        /** Half the body's width at [u] along it: a round head, broadest at the shoulders, narrowing to the tail. */
        fun halfWidth(u: Float, half: Float): Float =
            if (u < 0.24f) half * sin(PI.toFloat() / 2f * u / 0.24f).pow(0.62f)
            else half * (1f - 0.86f * ((u - 0.24f) / 0.76f).pow(1.25f))
    }
}

private val THIN = Stroke(width = 1.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val BACK = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)

/** A number from 0 to 1 that is always the same for the same fish and [k]. */
private fun chance(seed: Int, k: Int): Float {
    var h = seed * 374761393 + k * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
}

/** The shadow a fish casts on the bed of the pond, [depth] below it. */
internal fun DrawScope.drawFishShadow(shape: FishShape, t: FishTones, depth: Float, alpha: Float) {
    translate(depth * 0.55f, depth) {
        drawPath(shape.body, t.shadow, alpha)
        drawPath(shape.tail, t.shadow, alpha * 0.7f)
    }
}

/** The fish itself: fins under the body, its markings kept inside its outline, one thin line round it. */
internal fun DrawScope.drawFish(shape: FishShape, look: FishLook, seed: Int, length: Float, t: FishTones, alpha: Float) {
    val fin = t.fin(look)
    val line = if (look == FishLook.Ink) t.inkLine else t.line
    drawPath(shape.fins, fin, alpha * 0.82f)
    drawPath(shape.tail, fin, alpha * 0.86f)
    drawPath(shape.tail, line, alpha * 0.5f, style = THIN)
    drawPath(shape.body, t.body(look), alpha)
    if (look == FishLook.Kohaku || look == FishLook.Tricolour) {
        clipPath(shape.body) {
            val patches = 2 + (chance(seed, 0) * 2f).toInt()
            for (k in 0 until patches) {
                val at = shape.at(0.1f + 0.68f * (k + chance(seed, 10 + k) * 0.7f) / patches, (chance(seed, 20 + k) - 0.5f) * 0.9f)
                drawCircle(t.red, length * (0.09f + 0.07f * chance(seed, 30 + k)), at, alpha)
            }
            if (look == FishLook.Tricolour) {
                for (k in 0 until 3) {
                    val at = shape.at(0.2f + 0.6f * chance(seed, 40 + k), (chance(seed, 50 + k) - 0.5f) * 1.5f)
                    drawCircle(t.ink, length * (0.035f + 0.03f * chance(seed, 60 + k)), at, alpha * 0.9f)
                }
            }
        }
    }
    // The ridge of its back, a shade darker, which gives it a body.
    drawPath(shape.back, line, alpha * 0.11f, style = BACK)
    drawPath(shape.body, line, alpha * 0.72f, style = THIN)
    drawCircle(t.eye, shape.eyeR, Offset(shape.eyeAX, shape.eyeAY), alpha)
    drawCircle(t.eye, shape.eyeR, Offset(shape.eyeBX, shape.eyeBY), alpha)
}
