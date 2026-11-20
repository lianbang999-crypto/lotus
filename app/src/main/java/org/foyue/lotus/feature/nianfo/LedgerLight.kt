package org.foyue.lotus.feature.nianfo

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import kotlin.math.max

/**
 * The light the 功過格's page lies in at this hour, as paper by a window does: rose and gold from the left at dawn,
 * hardly anything at noon, amber low from the right at dusk, a cool pool of moonlight at night. It is only light on
 * the paper: nothing is said of the hour, and the bowl, the beans and the jar keep their own.
 */
internal data class HourLight(val color: Color, val strength: Float, val x: Float, val y: Float)

private class Key(val hour: Float, val color: Long, val light: Float, val dark: Float, val x: Float, val y: Float)

private val KEYS = listOf(
    Key(0f, 0xFFB8C8DA, 0.24f, 0.10f, 0.82f, 0.06f),
    Key(4.5f, 0xFFB8C8DA, 0.24f, 0.10f, 0.82f, 0.06f),
    Key(6f, 0xFFF2CFA0, 0.30f, 0.10f, 0.12f, 0.10f),
    Key(9f, 0xFFF6E3B8, 0.16f, 0.06f, 0.25f, 0f),
    Key(12f, 0xFFF7EBCF, 0.08f, 0.04f, 0.5f, 0f),
    Key(15.5f, 0xFFF4DDB0, 0.14f, 0.05f, 0.7f, 0.02f),
    Key(18f, 0xFFEBB57A, 0.30f, 0.10f, 0.9f, 0.14f),
    Key(19.5f, 0xFFC9B6C8, 0.22f, 0.08f, 0.85f, 0.10f),
    Key(21f, 0xFFB8C8DA, 0.24f, 0.10f, 0.82f, 0.06f),
    Key(24f, 0xFFB8C8DA, 0.24f, 0.10f, 0.82f, 0.06f),
)

/** The light at [minuteOfDay] (0 to 1439), between the hours above. */
internal fun hourLight(minuteOfDay: Int, dark: Boolean): HourLight {
    val h = (minuteOfDay.coerceIn(0, 1439)) / 60f
    val b = KEYS.indexOfFirst { it.hour > h }.coerceAtLeast(1)
    val from = KEYS[b - 1]
    val to = KEYS[b]
    val f = ((h - from.hour) / (to.hour - from.hour)).coerceIn(0f, 1f)
    fun mix(a: Float, z: Float) = a + (z - a) * f
    return HourLight(
        color = lerp(Color(from.color), Color(to.color), f),
        strength = if (dark) mix(from.dark, to.dark) else mix(from.light, to.light),
        x = mix(from.x, to.x),
        y = mix(from.y, to.y),
    )
}

/**
 * The light as one shader for a page [width] by [height] pixels: a pool fading out long before its edges, so that it
 * shows no edge of its own. A page that draws every frame (the 放生池) keeps this and draws it, rather than building
 * it again each time.
 */
internal fun HourLight.lightWash(width: Float, height: Float): Brush = Brush.radialGradient(
    0f to color.copy(alpha = strength),
    0.45f to color.copy(alpha = strength * 0.45f),
    1f to color.copy(alpha = 0f),
    center = Offset(width * x, height * y),
    radius = max(width, height) * 0.8f,
)

/** The light as a pool on the page, for a page that is drawn only when something has changed. */
internal fun DrawScope.paintHourLight(light: HourLight) {
    if (light.strength <= 0f) return
    drawRect(light.lightWash(size.width, size.height))
}
