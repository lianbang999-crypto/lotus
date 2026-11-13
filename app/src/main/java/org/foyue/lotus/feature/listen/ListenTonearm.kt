package org.foyue.lotus.feature.listen

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.cos
import kotlin.math.sin

/** The tonearm's colours, in the light and the dark. */
internal class ArmColors(val base: Color, val ring: Color, val tube: Color, val shine: Color, val head: Color, val headEdge: Color, val weight: Color)

internal val ARM_LIGHT = ArmColors(
    base = Color(0xFFF7F5F1),
    ring = Color(0xFFDCD6CC),
    tube = Color(0xFFC8C2B8),
    shine = Color(0xFFFAF8F4),
    // Pale as the machine, so it reads on the black of the record.
    head = Color(0xFFF1EEE8),
    headEdge = Color(0xFF8E887F),
    weight = Color(0xFF77716A),
)

internal val ARM_DARK = ArmColors(
    base = Color(0xFF3B3936),
    ring = Color(0xFF4C4945),
    tube = Color(0xFFA9A398),
    shine = Color(0xFFD9D4CB),
    head = Color(0xFFCFC9BF),
    headEdge = Color(0xFF6F6A63),
    weight = Color(0xFF5A5650),
)

/** The headshell turns in from the arm by this much, so the needle meets the grooves along them, as a real one does. */
private const val HEAD_TURN = 0.38f
private const val HEAD_LONG = 0.075f

/**
 * The tonearm at [angle], lifted by [lift] (0 down, 1 raised), on a machine [w] across: its base, a counterweight
 * behind it, the tube, and the headshell with its needle. Lifted, it stands a little larger and its shadow falls
 * further off, so the eye reads it as raised; lowered, the shadow comes in under it.
 */
internal fun DrawScope.paintTonearm(angle: Float, lift: Float, w: Float, colors: ArmColors, dark: Boolean) {
    val pivot = Offset(Tonearm.PIVOT_X * w, Tonearm.PIVOT_Y * w)
    val needle = Offset(Tonearm.needleX(angle) * w, Tonearm.needleY(angle) * w)
    val headAngle = angle + HEAD_TURN
    val elbow = needle - Offset(cos(headAngle), sin(headAngle)) * (HEAD_LONG * w)
    val back = Offset(-cos(angle), -sin(angle))

    // The shadow first, falling down and right of whatever is raised.
    val fall = Offset(0.006f + 0.02f * lift, 0.01f + 0.03f * lift) * w
    val shade = Color.Black.copy(alpha = if (dark) 0.32f else 0.16f)
    drawLine(shade, pivot + fall, elbow + fall, strokeWidth = 0.014f * w, cap = StrokeCap.Round)
    drawLine(shade, elbow + fall, needle + fall, strokeWidth = 0.034f * w, cap = StrokeCap.Round)

    // The base it turns on, standing on the machine.
    drawCircle(Color.Black.copy(alpha = if (dark) 0.3f else 0.1f), 0.052f * w, pivot + Offset(0f, 0.006f * w))
    drawCircle(colors.base, 0.05f * w, pivot)
    drawCircle(colors.ring, 0.05f * w, pivot, style = androidx.compose.ui.graphics.drawscope.Stroke(0.004f * w))
    drawCircle(colors.tube, 0.027f * w, pivot)

    scale(1f + 0.03f * lift, pivot) {
        // The counterweight behind the pivot.
        drawLine(colors.weight, pivot + back * (0.02f * w), pivot + back * (0.042f * w), strokeWidth = 0.032f * w, cap = StrokeCap.Round)
        // The tube, with one line of light along it.
        drawLine(colors.tube, pivot, elbow, strokeWidth = 0.013f * w, cap = StrokeCap.Round)
        val side = Offset(sin(angle), -cos(angle)) * (0.0025f * w)
        drawLine(colors.shine, pivot + side, elbow + side, strokeWidth = 0.0035f * w, cap = StrokeCap.Round)
        // The headshell, and a small lift for a finger at its side.
        val finger = Offset(-sin(headAngle), cos(headAngle))
        val mid = (elbow + needle) / 2f
        drawLine(colors.headEdge, mid, mid + finger * (0.032f * w), strokeWidth = 0.009f * w, cap = StrokeCap.Round)
        drawLine(colors.headEdge, elbow, needle, strokeWidth = 0.035f * w, cap = StrokeCap.Round)
        drawLine(colors.head, elbow, needle, strokeWidth = 0.029f * w, cap = StrokeCap.Round)
        drawCircle(Color(0xFFB8925A), 0.0055f * w, needle)
    }
    drawCircle(Color(0xFF3A3632), 0.008f * w, pivot)
}
