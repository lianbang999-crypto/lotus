package org.foyue.lotus.feature.journal

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

/*
 * The journal's material is paper and ink: what is written falls onto its day and takes the shape it has
 * there (a bar, a ring, a dot), and ink spreads a little where it lands. Nothing here decides anything: a
 * line only flies once it is stored, and a page left alone draws no frame.
 */

/** A line on its way to its day. Positions are in the window's root. */
internal class InkFlight(
    val id: String,
    val text: String,
    val kind: RecordType,
    val color: Color,
    val onColor: Color,
    val from: Rect,
    /** Where it lands; moved while it flies if the line comes up in its cell. */
    var to: Rect,
    /** The text's size when it sets out, in sp. */
    val startSp: Float,
    val lasts: Float = FLIGHT_MS,
) {
    var age = 0f
}

/** Ink spreading into the paper and drying. */
internal class InkHalo(val at: Offset, val color: Color, val reach: Float, val lasts: Float, val strength: Float) {
    var age = 0f
    val seed = (at.x * 13f + at.y * 7f) % 40f
}

internal class InkStage(private val landed: (InkFlight) -> Unit = {}) {
    /** The system's "remove animations": nothing flies or spreads, and what would land has simply landed. */
    var still = false

    /** Changes whenever there is something new to draw; only the drawing reads it. */
    var frame by mutableLongStateOf(0L)
        private set

    /** Whether anything is moving, so frames are wanted at all. */
    var awake by mutableStateOf(false)
        private set

    val halos = mutableListOf<InkHalo>()
    var flight: InkFlight? = null
        private set

    /** The record whose line waits unseen in its cell until its flight lands, then is uncovered. */
    var pendingId by mutableStateOf<String?>(null)
        private set

    /** How far the landed line has come through, 0 to 1. Only drawing reads it. */
    var uncovered by mutableFloatStateOf(1f)
        private set

    /** The sheet that was just closed, going down over a fading dim; where its top still is. */
    var sheetTop: Float? = null
        private set
    var sheetFloor = 0f
    var sheetAge = 0f
        private set
    private var sheetStart = 0f

    private var uncovering = false

    fun halo(at: Offset, color: Color, reach: Float, lasts: Float = HALO_MS, strength: Float = 0.3f) {
        if (still) return
        halos += InkHalo(at, color, reach, lasts, strength)
        wake()
    }

    fun fly(f: InkFlight) {
        if (still) {
            landed(f)
            return
        }
        // Only one line at a time: one still in the air lands at once.
        flight?.let(::land)
        flight = f
        pendingId = f.id
        uncovered = 0f
        uncovering = false
        wake()
    }

    /** The sheet goes down from [top] to [floor] while the dim behind it fades. */
    fun sheetLeaving(top: Float, floor: Float) {
        if (still) return
        sheetTop = top
        sheetStart = top
        sheetFloor = floor
        sheetAge = 0f
        wake()
    }

    /** Where the line lands now, once its cell has it. */
    fun retarget(id: String, to: Rect) {
        flight?.takeIf { it.id == id }?.to = to
    }

    /** Moves everything on by [dt] ms; everything comes to rest. */
    fun advance(dt: Float) {
        halos.forEach { it.age += dt }
        halos.removeAll { it.age >= it.lasts }

        flight?.let { f ->
            f.age += dt
            if (f.age >= f.lasts) land(f)
        }

        if (uncovering) {
            uncovered = (uncovered + dt / UNCOVER_MS).coerceAtMost(1f)
            if (uncovered >= 1f) {
                uncovering = false
                pendingId = null
            }
        }

        sheetTop?.let {
            sheetAge += dt
            val k = (sheetAge / SHEET_MS).coerceAtMost(1f)
            sheetTop = sheetStart + (sheetFloor - sheetStart) * settleCurve(k)
            if (k >= 1f) sheetTop = null
        }

        awake = flight != null || uncovering || halos.isNotEmpty() || sheetTop != null
        frame++
    }

    private fun land(f: InkFlight) {
        flight = null
        uncovering = true
        landed(f)
    }

    private fun wake() {
        awake = true
        frame++
    }
}

internal const val FLIGHT_MS = 280f
internal const val HALO_MS = 460f
internal const val UNCOVER_MS = 240f
internal const val SHEET_MS = 200f
internal const val INK_FILL_MS = 200
internal const val INK_STRIKE_MS = 220

/** The curve panels settle on: quick away, gentle into place. */
internal fun settleCurve(t: Float): Float {
    val u = t - 1f
    return u * u * u * u * u + 1f
}

internal fun flightCurve(t: Float): Float = if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).let { it * it } / 2f

/** The one stage, so that the journal's lines and rings can reach it; null where nothing draws it. */
internal val LocalJournalInk = staticCompositionLocalOf<InkStage?> { null }

/** The stage for the whole app: a line landing spreads a little ink and gives a light touch in the hand. */
@Composable
internal fun rememberInkStage(): InkStage {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val stage = remember(density) {
        lateinit var made: InkStage
        made = InkStage { f ->
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            val px = with(density) { 14.dp.toPx() }
            made.halo(Offset(f.to.left + min(px, f.to.width / 2f), f.to.center.y), f.color, with(density) { 26.dp.toPx() }, 520f)
        }
        made
    }
    stage.still = rememberAnimationsOff()
    return stage
}

/** Draws the stage over the whole window. It asks for frames only while something moves. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun InkCanvas(stage: InkStage) {
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer()
    val paper = MaterialTheme.colorScheme.background
    val ink = Lotus.colors.ink
    val scrim = BottomSheetDefaults.ScrimColor
    LaunchedEffect(stage, stage.awake) {
        if (!stage.awake) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (stage.awake) {
            val now = withFrameNanos { it }
            stage.advance((now - last) / 1_000_000f)
            last = now
        }
    }
    if (!stage.awake) return
    Canvas(Modifier.fillMaxSize()) {
        stage.frame // Read here, so a new frame redraws this and recomposes nothing.
        stage.sheetTop?.let { top ->
            val k = (stage.sheetAge / SHEET_MS).coerceAtMost(1f)
            drawRect(scrim.copy(alpha = scrim.alpha * (1f - k)))
            val corner = with(density) { 28.dp.toPx() }
            drawRoundRect(paper, Offset(0f, top), Size(size.width, size.height - top + corner), CornerRadius(corner))
        }
        stage.halos.forEach { drawHalo(it) }
        stage.flight?.let { f ->
            val style = TextStyle(fontSize = f.startSp.sp, fontWeight = if (f.kind == RecordType.Event) FontWeight.Bold else FontWeight.Medium)
            val layout = measurer.measure(f.text, style, maxLines = 1, softWrap = false)
            val k = flightCurve((f.age / f.lasts).coerceIn(0f, 1f))
            val arc = sin(PI.toFloat() * k) * with(density) { 22.dp.toPx() }
            val fromW = min(f.from.width, layout.size.width.toFloat())
            val w = fromW + (f.to.width - fromW) * k
            val h = f.from.height + (f.to.height - f.from.height) * k
            val x = f.from.left + (f.to.left - f.from.left) * k
            val y = f.from.top + (f.to.top - f.from.top) * k - arc
            val ringRoom = with(density) { 11.dp.toPx() }
            var inset = 0f
            var color = ink
            var alpha = 1f
            when (f.kind) {
                RecordType.Event -> {
                    val band = min(1f, k * 2.4f)
                    drawRoundRect(f.color.copy(alpha = band), Offset(x, y), Size(w, h), CornerRadius(with(density) { 2.dp.toPx() }))
                    color = lerp(ink, f.onColor, band)
                    inset = with(density) { 3.dp.toPx() } * k
                }
                RecordType.Todo -> {
                    inset = ringRoom * k
                    val r = with(density) { 3.3.dp.toPx() }
                    drawCircle(f.color.copy(alpha = k), r, Offset(x + with(density) { 5.dp.toPx() }, y + h / 2), style = Stroke(with(density) { 1.4.dp.toPx() }))
                }
                else -> alpha = 1f - k * k
            }
            val end = with(density) { 11.dp.toPx() } / with(density) { f.startSp.sp.toPx() }
            val s = 1f + (end - 1f) * k
            clipRect(x, y, x + w, y + h) {
                scale(s, s, Offset(x + inset, y + h / 2)) {
                    drawText(layout, color.copy(alpha = alpha), Offset(x + inset, y + h / 2 - layout.size.height / 2f))
                }
            }
        }
    }
}

/** A line drawn through [layout]'s text, [k] of the way along it, line after line, as a stroke of the pen. */
internal fun DrawScope.inkStrike(layout: TextLayoutResult?, k: Float, color: Color, width: Float) {
    if (layout == null || k <= 0f) return
    var left = (0 until layout.lineCount).sumOf { i -> min(layout.getLineRight(i), size.width).toDouble() }.toFloat() * k
    for (i in 0 until layout.lineCount) {
        if (left <= 0f) break
        val right = min(layout.getLineRight(i), size.width)
        val y = (layout.getLineTop(i) + layout.getLineBottom(i)) / 2f
        val to = min(right, left)
        drawLine(color, Offset(0f, y), Offset(to, y), width)
        left -= right
    }
}

private fun DrawScope.drawHalo(b: InkHalo) {
    val t = (b.age / b.lasts).coerceIn(0f, 1f)
    val spread = 1f - (1f - t) * (1f - t) * (1f - t)
    val dry = (1f - t) * kotlin.math.sqrt(1f - t)
    val reach = b.reach * spread
    listOf(1f, 0.74f, 0.48f).forEachIndexed { i, f ->
        val path = Path()
        for (n in 0..40) {
            val th = n / 40f * 2f * PI.toFloat()
            val r = reach * f * (1f + 0.09f * sin(3 * th + b.seed) + 0.055f * sin(7 * th + b.seed * 2) + 0.03f * sin(13 * th + b.seed * 3))
            val p = Offset(b.at.x + cos(th) * r, b.at.y + sin(th) * r)
            if (n == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        drawPath(path, b.color.copy(alpha = b.strength * dry * (if (i == 0) 0.5f else 0.75f)))
    }
}
