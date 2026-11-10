package org.foyue.lotus.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay
import org.foyue.lotus.ui.components.LotusIcons.TabInk
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.nav.Tab

/*
 * A tab's mark moves only because it was chosen, never because of anything done: ink comes up from its foot, and each
 * thing does what it does (a bead passes along the string, a leaf turns, the book opens, the ear cups close). The page
 * itself has already changed by then. It asks for frames only while it moves; under "remove animations" it simply is.
 */

private const val CHOOSE_MS = 160
private const val LEAVE_MS = 100

/** How far a bead has swollen, 0 to 1 of the way, as the choosing passes along the string; [k] is its place, 1 to 11. */
internal fun beadRadius(chosen: Float, k: Int): Float {
    val at = (chosen * 1.5f - (k - 1) / 11f * 0.5f).coerceIn(0f, 1f)
    val settled = 1f - (1f - at) * (1f - at) * (1f - at)
    // It passes its rest a little as the bead goes by, except at rest.
    val pass = if (chosen < 1f) 0.32f * sin(PI.toFloat() * at) else 0f
    return 1.3f + 0.35f * settled + pass
}

/** The guru bead comes last, once the others have gone by. */
internal fun guruRadius(chosen: Float): Float {
    val at = (chosen * 2f - 1f).coerceIn(0f, 1f)
    return 1.8f + 0.5f * (1f - (1f - at) * (1f - at) * (1f - at))
}

private class TabPaths {
    val bubbleLine = path(TabInk.BUBBLE_LINE)
    val bubbleEdge = path(TabInk.BUBBLE_EDGE)
    val bubbleFill = path(TabInk.BUBBLE_FILL)
    val tassel = path(TabInk.TASSEL_LINE)
    val pageLine = path(TabInk.PAGE_LINE)
    val pageEdge = path(TabInk.PAGE_EDGE)
    val pageFill = path(TabInk.PAGE_FILL)
    val foldLine = path(TabInk.FOLD_LINE)
    val foldCut = path(TabInk.FOLD_CUT)
    val coverLine = path(TabInk.COVER_LINE)
    val coverEdge = path(TabInk.COVER_EDGE)
    val coverFill = path(TabInk.COVER_FILL)
    val spineLine = path(TabInk.SPINE_LINE)
    val spineCut = path(TabInk.SPINE_CUT)
    val slipLine = path(TabInk.SLIP_LINE)
    val slipFill = path(TabInk.SLIP_FILL)
    val band = path(TabInk.BAND_LINE)
    val earLeftLine = path(TabInk.EAR_L_LINE)
    val earLeftFill = path(TabInk.EAR_L_FILL)
    val earRightLine = path(TabInk.EAR_R_LINE)
    val earRightFill = path(TabInk.EAR_R_FILL)
    private fun path(d: String): Path = PathParser().parsePathString(d).toPath()
}

/** Today's day of the month, kept right across midnight and on coming back to the app. */
@Composable
private fun rememberDayOfMonth(): Int {
    var day by remember { mutableIntStateOf(LocalDate.now().dayOfMonth) }
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = LocalDateTime.now()
                day = now.dayOfMonth
                delay(Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay()).toMillis() + 500)
            }
        }
    }
    return day
}

/** One tab's mark, 24dp. [give] is how far the finger has pressed it in. */
@Composable
internal fun TabIcon(tab: Tab, chosen: Boolean, on: Color, off: Color, give: () -> Float) {
    val still = rememberAnimationsOff()
    val paths = remember { TabPaths() }
    val t = remember { Animatable(if (chosen) 1f else 0f) }
    LaunchedEffect(chosen, still) {
        val to = if (chosen) 1f else 0f
        if (still) t.snapTo(to) else t.animateTo(to, tween(if (chosen) CHOOSE_MS else LEAVE_MS, easing = LinearEasing))
    }
    val day = if (tab == Tab.Journal) rememberDayOfMonth() else 0
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    // Set in dp and turned to sp against the font scale: this is part of a drawing, and must fit its page at any scale.
    val digits = remember(day, density) {
        if (tab != Tab.Journal) {
            null
        } else {
            val size = with(density) { (if (day > 9) 8.6f else 9.6f).dp.toSp() }
            measurer.measure(day.toString(), TextStyle(fontSize = size, fontWeight = FontWeight.SemiBold, lineHeight = size))
        }
    }
    Canvas(
        Modifier
            .size(24.dp)
            .graphicsLayer {
                scaleX = give()
                scaleY = give()
                // Cutting a line out of the ink needs a layer of its own.
                compositingStrategy = CompositingStrategy.Offscreen
            },
    ) {
        val p = t.value
        val line = lerp(off, on, p)
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            when (tab) {
                Tab.Home -> {
                    drawPath(paths.bubbleLine, line)
                    rise(p) {
                        drawPath(paths.bubbleFill, on)
                        drawPath(paths.bubbleEdge, on)
                    }
                }
                Tab.Nianfo -> {
                    for (k in 1 until 12) {
                        val a = ((90.0 + 30.0 * k) * PI / 180.0).toFloat()
                        drawCircle(line, beadRadius(p, k), Offset(12f + 6.6f * cos(a), 9.6f + 6.6f * sin(a)))
                    }
                    drawCircle(line, guruRadius(p), Offset(12f, 16.2f))
                    drawPath(paths.tassel, line)
                }
                Tab.Journal -> {
                    // A leaf turns up and away as it is chosen.
                    val lift = sin(PI.toFloat() * p)
                    if (lift > 0.02f) translate(top = -3.2f * lift) { drawPath(paths.pageLine, line, alpha = lift * 0.55f) }
                    drawPath(paths.pageLine, line)
                    drawPath(paths.foldLine, line)
                    val number = digits
                    fun place(color: Color, blend: BlendMode) {
                        if (number == null) return
                        // Measured in real pixels, so the grid's scale is taken off for it.
                        val unit = size.width / 24f
                        scale(1f / unit, 1f / unit, pivot = Offset.Zero) {
                            drawText(
                                number,
                                color = color,
                                topLeft = Offset(12f * unit - number.size.width / 2f, 15f * unit - number.size.height / 2f),
                                blendMode = blend,
                            )
                        }
                    }
                    place(line, BlendMode.SrcOver)
                    rise(p) {
                        drawPath(paths.pageFill, on)
                        drawPath(paths.pageEdge, on)
                        drawPath(paths.foldCut, Color.Black, blendMode = BlendMode.Clear)
                        place(Color.Black, BlendMode.Clear)
                    }
                }
                Tab.Read -> {
                    // The book opens as it is chosen: its cover swings on the spine, and lies back.
                    val open = 1f - 0.3f * sin(PI.toFloat() * p)
                    scale(open, 1f, pivot = Offset(8.5f, 12f)) {
                        drawPath(paths.coverLine, line)
                        drawPath(paths.spineLine, line)
                        drawPath(paths.slipLine, line)
                        rise(p) {
                            drawPath(paths.coverFill, on)
                            drawPath(paths.coverEdge, on)
                            drawPath(paths.spineCut, Color.Black, blendMode = BlendMode.Clear)
                            drawPath(paths.slipFill, Color.Black, blendMode = BlendMode.Clear)
                        }
                    }
                }
                Tab.Listen -> {
                    // The ear cups close in and settle.
                    val inward = 1.1f * sin(PI.toFloat() * p)
                    drawPath(paths.band, line)
                    translate(left = inward) {
                        drawPath(paths.earLeftLine, line)
                        rise(p) { drawPath(paths.earLeftFill, on) }
                    }
                    translate(left = -inward) {
                        drawPath(paths.earRightLine, line)
                        rise(p) { drawPath(paths.earRightFill, on) }
                    }
                }
            }
        }
    }
}

/** Ink come up to [p] of the grid from its foot, its surface a little bowed; whole at 1. */
private inline fun DrawScope.rise(p: Float, block: DrawScope.() -> Unit) {
    if (p <= 0f) return
    if (p >= 1f) {
        block()
        return
    }
    val top = 24.5f - 25f * p
    val surface = Path().apply {
        moveTo(0f, top + 0.6f)
        quadraticTo(12f, top - 1.1f, 24f, top + 0.6f)
        lineTo(24f, 25f)
        lineTo(0f, 25f)
        close()
    }
    clipPath(surface) { block() }
}
