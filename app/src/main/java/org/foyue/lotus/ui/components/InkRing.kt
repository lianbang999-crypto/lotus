package org.foyue.lotus.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Something under way, as one turn of the brush (圓相) rather than Material's spinner: a ring pressed
 * at its start and lifting as it closes, left a little open (氣口), as the app's icons are written
 * (`tools/icons/pen.py`). It turns slowly while the work goes on; under "remove animations" it stands still.
 */
@Composable
fun InkRing(color: Color, modifier: Modifier = Modifier, size: Dp = 14.dp, label: String? = null, progress: Float? = null) {
    val still = rememberAnimationsOff() || progress != null
    // Where the work has a measure (a book coming down), the ring is written as far as it has got and does not turn.
    val sweep = SWEEP * (progress?.coerceIn(0.02f, 1f) ?: 1f)
    val turn = if (still) 0f else {
        val t = rememberInfiniteTransition(label = "ink ring")
        val a by t.animateFloat(0f, 360f, infiniteRepeatable(tween(TURN_MS, easing = LinearEasing), RepeatMode.Restart), label = "turn")
        a
    }
    // One path, reused: the ribbon of the stroke, built again only when the ring's size changes.
    val path = remember { Path() }
    val built = remember { arrayOf(Size.Zero) }
    val builtSweep = remember { floatArrayOf(-1f) }
    Canvas(modifier.size(size).semantics { label?.let { contentDescription = it } }) {
        val heavy = this.size.minDimension * 0.14f
        val r = this.size.minDimension / 2f - heavy / 2f
        if (built[0] != this.size || builtSweep[0] != sweep) {
            built[0] = this.size
            builtSweep[0] = sweep
            path.reset()
            // The outer edge round, then the inner edge back: one filled ribbon in one tone, so nothing overlaps into beads.
            for (i in 0..POINTS) path.edge(i, r, heavy, sweep, outer = true, first = i == 0)
            for (i in POINTS downTo 0) path.edge(i, r, heavy, sweep, outer = false, first = false)
            path.close()
        }
        rotate(turn) {
            translate(center.x, center.y) {
                drawPath(path, color)
                // Where the brush lands and where it leaves, round as its tip.
                for (f in floatArrayOf(0f, 1f)) {
                    val a = Math.toRadians((-90f + sweep * f).toDouble())
                    drawCircle(color, heavy * pressAt(f) / 2f, Offset((r * cos(a)).toFloat(), (r * sin(a)).toFloat()))
                }
            }
        }
    }
}

/** How full the brush is at [f] along the stroke: it lands thin, presses full by a third, then lifts dry towards the gap. */
internal fun pressAt(f: Float): Float =
    if (f < 0.3f) 0.45f + 0.55f * sin(PI / 2 * f / 0.3f).toFloat()
    else 1f - 0.65f * ((f - 0.3f) / 0.7f).toDouble().pow(1.4).toFloat()

private fun Path.edge(i: Int, r: Float, heavy: Float, sweep: Float, outer: Boolean, first: Boolean) {
    val f = i / POINTS.toFloat()
    val w = heavy * pressAt(f) / 2f
    val a = Math.toRadians((-90f + sweep * f).toDouble())
    val at = if (outer) r + w else r - w
    val x = (at * cos(a)).toFloat()
    val y = (at * sin(a)).toFloat()
    if (first) moveTo(x, y) else lineTo(x, y)
}

private const val POINTS = 60

/** How far round the ring goes before its opening. */
private const val SWEEP = 300f

/** One turn, slow enough to read as work going on rather than hurry. */
private const val TURN_MS = 1_600
