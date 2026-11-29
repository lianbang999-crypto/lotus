package org.foyue.lotus.feature.pond

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import org.foyue.lotus.feature.nianfo.Tones

/*
 * What the 候 brings onto the water, drawn as it is seen (`PondSigns`): duckweed floating, a spring's bubbles, the
 * reflection of geese passing high over, a rainbow lying on still water, swallows skimming with their shadows. All in
 * the stage's own units, called inside its scale; nothing is made new in a frame but what Compose keeps inline.
 */

/** Duckweed: each frond two or three little round leaves, fresh green, a paler heart, its shadow just under it. */
internal fun DrawScope.drawDuckweed(stage: PondStage, t: Tones) {
    val leaf = t.plant(0xFF8FB45C)
    val heart = t.plant(0xFFC9DE92)
    val edge = t.plant(0xFF5F8238)
    for (d in stage.duckweed) {
        for (k in 0 until d.lobes) {
            val a = d.rot + k * (2f * PI.toFloat() / d.lobes)
            val r = 3.1f * d.size
            val c = Offset(d.x + cos(a) * r * 0.75f, d.y + sin(a) * r * 0.75f)
            drawCircle(t.leafShadow, r, c + Offset(0.8f, 1.4f), alpha = 0.22f)
            drawCircle(leaf, r, c, alpha = 0.95f)
            drawCircle(edge, r, c, alpha = 0.3f, style = THIN_EDGE)
            drawCircle(heart, r * 0.38f, c + Offset(-r * 0.2f, -r * 0.2f), alpha = 0.6f)
        }
    }
}

/** Bubbles from the spring on the bed: small and dim as they leave it, clearer as they near the top, where they break. */
internal fun DrawScope.drawBubbles(stage: PondStage, t: Tones) {
    for (b in stage.bubbles) {
        if (b.t < 0f) continue
        val r = b.size * (0.6f + 0.6f * b.t)
        val c = Offset(b.x, b.y)
        drawCircle(t.waterLine, r, c, alpha = 0.18f + 0.3f * b.t, style = THIN_EDGE)
        drawCircle(t.shine, r * 0.35f, c + Offset(-r * 0.3f, -r * 0.3f), alpha = 0.3f + 0.5f * b.t)
    }
    // Where the spring is: the bed a little stirred, pale sand.
    if (stage.sign == Sign.Spring) {
        val c = Offset(stage.width * SPRING_X, stage.waterFoot * SPRING_Y)
        drawOval(t.water(0xFFD9DCC6), c - Offset(9f, 5f), Size(18f, 10f), alpha = 0.35f)
    }
}

/**
 * Wild geese passing high over, seen only as their reflection crossing the water: dark shapes in a V, their long
 * necks ahead, wings slowly beating, faint as a reflection is.
 */
internal fun DrawScope.drawGeese(stage: PondStage, t: Tones) {
    val k = stage.skein ?: return
    val c = t.water(0xFF4F6567)
    val alpha = if (t.dark) 0.16f else 0.22f
    val fx = cos(k.heading)
    val fy = sin(k.heading)
    // Across the line of flight.
    val px = -fy
    val py = fx
    clipRect(0f, 0f, stage.width, stage.waterFoot) {
        for (i in 0 until k.count) {
            val row = (i + 1) / 2
            val side = if (i % 2 == 1) -1f else 1f
            val x = k.x - fx * row * GEESE_GAP + px * side * row * GEESE_GAP * 0.85f
            val y = k.y - fy * row * GEESE_GAP + py * side * row * GEESE_GAP * 0.85f
            val beat = sin(k.wing + i * 0.7f)
            val span = 13f * (0.8f + 0.2f * abs(beat))
            val sweep = 2f + 2.5f * beat
            // Wings, then the body and the neck ahead of it.
            for (s in WINGS) {
                drawLine(c, Offset(x, y), Offset(x - fx * sweep + px * s * span, y - fy * sweep + py * s * span), 3.4f, StrokeCap.Round, alpha = alpha)
            }
            drawLine(c, Offset(x - fx * 6f, y - fy * 6f), Offset(x + fx * 5f, y + fy * 5f), 4.6f, StrokeCap.Round, alpha = alpha)
            drawLine(c, Offset(x + fx * 5f, y + fy * 5f), Offset(x + fx * 11f, y + fy * 11f), 1.8f, StrokeCap.Round, alpha = alpha)
        }
    }
}

/** A rainbow after a shower, its reflection lying across the still water: red outside to violet in, faint. */
internal fun DrawScope.drawRainbow(stage: PondStage, t: Tones) {
    val r = stage.rainbow
    if (r <= 0f) return
    val cx = stage.width * 0.5f
    val cy = stage.waterFoot * 1.06f
    val outer = stage.waterFoot * 0.64f
    val alpha = r * if (t.dark) 0.07f else 0.17f
    clipRect(0f, 0f, stage.width, stage.waterFoot) {
        for ((i, band) in BANDS.withIndex()) {
            val radius = outer - i * 5f
            drawArc(
                band, 180f, 180f, false,
                topLeft = Offset(cx - radius, cy - radius), size = Size(radius * 2f, radius * 2f),
                alpha = alpha, style = BAND,
            )
        }
    }
}

/**
 * Swallows over the water, seen from above: long pointed wings swept back and beating, a forked tail, blue-black; each
 * with its shadow on the water, apart from it as high as it flies and under it as it comes down to drink.
 */
internal fun DrawScope.drawSwallows(stage: PondStage, t: Tones) {
    if (stage.swallows.isEmpty()) return
    val ink = t.clay(0xFF26314A)
    val sheen = t.clay(0xFF4A5E86)
    for (b in stage.swallows) {
        val s = 1f + 0.18f * b.height
        val beat = sin(b.wing)
        if (b.y < stage.waterFoot) swallow(b, b.x + 6f + 16f * b.height, b.y + 10f + 24f * b.height, s * 0.92f, beat, t.leafShadow, t.leafShadow, if (t.dark) 0.3f else 0.28f)
        swallow(b, b.x, b.y, s, beat, ink, sheen, 1f)
    }
}

private fun DrawScope.swallow(b: Swallow, x: Float, y: Float, s: Float, beat: Float, body: Color, sheen: Color, alpha: Float) {
    val fx = cos(b.heading)
    val fy = sin(b.heading)
    val px = -fy
    val py = fx
    // Wings: from the shoulders out to a point, swept back, their span and sweep changing with the beat.
    val span = 15f * s * (0.78f + 0.22f * beat)
    val back = (6f + 3f * beat) * s
    val path = SWALLOW
    for (side in WINGS) {
        path.rewind()
        path.moveTo(x + fx * 3f * s, y + fy * 3f * s)
        path.quadraticTo(x + px * side * span * 0.55f + fx * 2f * s, y + py * side * span * 0.55f + fy * 2f * s, x + px * side * span - fx * back, y + py * side * span - fy * back)
        path.quadraticTo(x + px * side * span * 0.45f - fx * 3f * s, y + py * side * span * 0.45f - fy * 3f * s, x - fx * 2f * s, y - fy * 2f * s)
        path.close()
        drawPath(path, body, alpha)
    }
    // The body, the head a little darker, and the forked tail's two streamers.
    drawLine(body, Offset(x - fx * 6f * s, y - fy * 6f * s), Offset(x + fx * 5f * s, y + fy * 5f * s), 4.2f * s, StrokeCap.Round, alpha = alpha)
    drawLine(sheen, Offset(x - fx * 3f * s, y - fy * 3f * s), Offset(x + fx * 2f * s, y + fy * 2f * s), 1.4f * s, StrokeCap.Round, alpha = alpha * 0.6f)
    for (side in WINGS) {
        val a = b.heading + PI.toFloat() + side * 0.32f
        drawLine(body, Offset(x - fx * 6f * s, y - fy * 6f * s), Offset(x - fx * 6f * s + cos(a) * 9f * s, y - fy * 6f * s + sin(a) * 9f * s), 1.3f * s, StrokeCap.Round, alpha = alpha)
    }
}

private val WINGS = floatArrayOf(-1f, 1f)
private val SWALLOW = Path()
private val THIN_EDGE = Stroke(0.6f)
private val BAND = Stroke(5.5f)
private val BANDS = listOf(
    Color(0xFFE0716A), Color(0xFFEDA25C), Color(0xFFE8D36C), Color(0xFF8CC283), Color(0xFF6FA6D4), Color(0xFF9A88C8),
)
