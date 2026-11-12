package org.foyue.lotus.feature.nianfo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.ui.theme.Lotus

private const val PAGE_WIDTH = 340f
private const val MAX_WIDTH_DP = 460f

/** The part of the art's units each picture needs, and so the room it asks for. */
private fun CounterMode.top() = when (this) {
    CounterMode.Mala -> 4f
    CounterMode.Lotus -> 126f
    CounterMode.Fish -> 62f
}

/**
 * How wide a room each picture asks for, in the art's units: the fish keeps a margin of white round it, so that its
 * weight sits on the page as lightly as the string of beads does.
 */
private fun CounterMode.width() = when (this) {
    CounterMode.Fish -> 410f
    else -> PAGE_WIDTH
}

private fun CounterMode.height() = when (this) {
    CounterMode.Mala -> 432f
    CounterMode.Lotus -> 276f
    CounterMode.Fish -> 318f
}

/** How the picture sits in the room there is: pixels to the unit, and where unit (0, 0) falls. */
internal class CounterFit(val scale: Float, val ox: Float, val oy: Float) {
    companion object {
        fun of(mode: CounterMode, width: Float, height: Float, density: Float): CounterFit {
            val scale = min(min(width, MAX_WIDTH_DP * density) / mode.width(), height / mode.height())
            val spare = max(0f, height - mode.height() * scale)
            return CounterFit(scale, (width - PAGE_WIDTH * scale) / 2f, spare * 0.4f - mode.top() * scale)
        }
    }
}

/**
 * The string of beads, the lotus or the wooden fish. It takes no touch: the whole page around it counts, as
 * it always has. It asks for frames only while something is moving, so a long sitting costs next to nothing.
 */
@Composable
internal fun CounterCanvas(stage: CounterStage, mode: CounterMode, animate: Boolean, modifier: Modifier = Modifier) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    LaunchedEffect(stage, animate) { stage.holdStill(!animate) }
    val awake = stage.awake
    LaunchedEffect(stage, animate, awake) {
        if (!animate || !awake) return@LaunchedEffect
        var last = -1L
        while (true) {
            withFrameMillis { now ->
                if (last >= 0L) stage.advance(min((now - last) / 1000f, 0.05f))
                last = now
            }
            if (stage.atRest) {
                stage.sleep()
                break
            }
        }
    }
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current.density
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val fit = remember(mode, width, height, density) { CounterFit.of(mode, width, height, density) }
        val art by produceState<CounterArt?>(null, mode, fit.scale, dark) {
            value = null
            value = withContext(Dispatchers.Default) { CounterArt(mode, fit.scale, dark) }
        }
        val shownArt by animateFloatAsState(if (art != null) 1f else 0f, tween(if (animate) 180 else 0), label = "art")
        val pond = remember(fit.scale) {
            Path().apply {
                val s = fit.scale
                addOval(
                    Rect(
                        (COUNTER_POND.x - COUNTER_POND_RX + 2f) * s,
                        (COUNTER_POND.y - COUNTER_POND_RY + 2f) * s,
                        (COUNTER_POND.x + COUNTER_POND_RX - 2f) * s,
                        (COUNTER_POND.y + COUNTER_POND_RY - 2f) * s,
                    ),
                )
            }
        }
        val thread = remember { Path() }
        Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = shownArt }) {
            stage.frame // Read so that this redraws, and only this, when anything moves.
            val a = art ?: return@Canvas
            withTransform({ translate(fit.ox, fit.oy) }) {
                when (a.mode) {
                    CounterMode.Mala -> drawMala(stage, a, thread)
                    CounterMode.Lotus -> drawLotus(stage, a, pond)
                    CounterMode.Fish -> drawFish(stage, a)
                }
            }
        }
    }
}

private fun DrawScope.piece(sprite: Sprite, scale: Float) {
    drawImage(sprite.image, Offset(sprite.box.left * scale, sprite.box.top * scale))
}

/** A sprite placed at (x, y) in units and drawn [by] times the size it was painted. */
private fun DrawScope.placed(sprite: Sprite, art: CounterArt, x: Float, y: Float, by: Float = 1f, alpha: Float = 1f) {
    withTransform({
        translate(x * art.scale, y * art.scale)
        scale(by, by, Offset.Zero)
    }) {
        drawImage(sprite.image, Offset(sprite.box.left * art.scale, sprite.box.top * art.scale), alpha = alpha)
    }
}

private fun DrawScope.softShadow(art: CounterArt, x: Float, y: Float, rx: Float, alpha: Float) {
    val s = art.scale
    drawOval(art.shadow, Offset((x + 1.5f - rx) * s, (y - rx * 0.36f) * s), Size(rx * 2f * s, rx * 0.72f * s), alpha = alpha)
}

private class BeadOnString(val i: Int, val at: BeadAt)

private fun DrawScope.drawMala(stage: CounterStage, art: CounterArt, thread: Path) {
    val s = art.scale
    val hung = Offset(MalaRing.CX * s, (MalaRing.CY - MalaRing.RY) * s)
    withTransform({ rotate(stage.swing * 57.2958f, hung) }) {
        val offset = stage.shown % MalaRing.BEADS
        val list = List(MalaRing.BEADS) { i -> BeadOnString(i, MalaRing.at((i - offset) / MalaRing.BEADS)) }
        thread.reset()
        list.forEachIndexed { k, b ->
            if (k == 0) thread.moveTo(b.at.x * s, b.at.y * s) else thread.lineTo(b.at.x * s, b.at.y * s)
        }
        thread.close()
        drawPath(thread, art.line, alpha = 0.55f, style = Stroke(1.1f * s))
        val thumb = Offset(MalaRing.CX, MalaRing.CY + MalaRing.RY)
        val handled = handledOf(stage.shown)
        // The guru bead is the largest whatever its place, so that the string's start reads even at its far side.
        for (b in list.sortedBy { if (it.i == 0) Float.MAX_VALUE else it.at.r }) {
            val isGuru = b.i == 0
            val near = max(0f, 1f - hypot(b.at.x - thumb.x, b.at.y - thumb.y) / 24f)
            val sized = if (isGuru) max(b.at.r * 1.32f, GURU_LEAST) else b.at.r
            val r = sized * (1f - 0.07f * stage.press * near)
            if (b.at.r > 6f) softShadow(art, b.at.x, b.at.y + r * 0.9f, r * 0.92f, 0.16f * min(1f, (b.at.r - 6f) / 5f))
            // The tassel hangs from it at a size that still reads as cords, never a scratch of red.
            if (isGuru) art.tassel?.let { placed(it, art, b.at.x, b.at.y + r * 0.7f, max(r / MalaRing.NEAR, TASSEL_LEAST)) }
            // The nearest size painted that is not smaller; the far beads fade a little, as far things do.
            val index = CounterArt.BEAD_SIZES.indexOfFirst { it >= r }.let { if (it < 0) CounterArt.BEAD_SIZES.size - 1 else it }
            val by = r / CounterArt.BEAD_SIZES[index]
            val fade = 0.74f + 0.26f * min(1f, (sized - 2f) / 8f)
            if (isGuru) {
                placed(art.guru[index], art, b.at.x, b.at.y, by, fade)
                continue
            }
            // A bead the thumb has passed this string is darker and brighter, as beads grow with handling.
            val worn = (handled - b.i + 1).coerceIn(0.0, 1.0).toFloat()
            if (worn < 1f) placed(art.beads[index], art, b.at.x, b.at.y, by, fade)
            if (worn > 0f) placed(art.worn[index], art, b.at.x, b.at.y, by, fade * worn)
        }
    }
}

/** The guru bead's least size in the string's units: about half its size at the thumb. */
private const val GURU_LEAST = 7f

/** The tassel's least size, against the size it was painted. */
private const val TASSEL_LEAST = 0.5f

/**
 * How many beads of the string in hand the thumb has passed, as the picture shows the count: all of
 * them once a string is complete, until the next 聲 begins another.
 */
internal fun handledOf(shown: Double): Double {
    if (shown <= 0.0) return 0.0
    val p = shown % MalaRing.BEADS
    return if (p < 1e-6) MalaRing.BEADS.toDouble() else p
}

private fun DrawScope.drawLotus(stage: CounterStage, art: CounterArt, pond: Path) {
    val s = art.scale
    art.pond?.let { piece(it, s) }
    val rounds = stage.rounds
    val from = max(0, rounds - FLOWER_PLACES.size)
    for (r in from until rounds) {
        if (stage.leaving.any { it.round == r }) continue
        val place = FLOWER_PLACES[r % FLOWER_PLACES.size]
        placed(art.finished[r % art.finished.size], art, place.x, place.y)
    }
    clipPath(pond) {
        for (ring in stage.rings) {
            for (i in 0 until 2) {
                val p = (stage.clock - ring.started - i * 0.2f) / CounterStage.RING_SECONDS
                if (p < 0f || p > 1f) continue
                val rr = 34f + p * 54f
                drawOval(
                    art.waterLine,
                    Offset((ring.x - rr) * s, (ring.y + 6f - rr * 0.5f) * s),
                    Size(rr * 2f * s, rr * s),
                    alpha = (1f - p) * 0.5f,
                    style = Stroke((1.9f - p * 1.1f) * s),
                )
            }
        }
    }
    val cx = MalaRing.CX
    val cy = CounterStage.LOTUS_Y
    // The flower that has just opened goes aside and lies with the others; a new bud comes up where it was.
    var appear = 1f
    for (l in stage.leaving) {
        val p = min(1f, (stage.clock - l.started) / CounterStage.LEAVING_SECONDS)
        appear = min(appear, min(1f, p / 0.6f))
        val t = p * p * (3f - 2f * p)
        val place = FLOWER_PLACES[l.round % FLOWER_PLACES.size]
        val x = cx + (place.x - cx) * t
        val y = cy + (place.y - cy) * t
        val by = (CounterArt.FULL_FLOWER + (CounterArt.FINISHED_FLOWER - CounterArt.FULL_FLOWER) * t) / CounterArt.FULL_FLOWER
        art.pad?.let { placed(it, art, x, y + 14f * by, by) }
        art.bloom?.let { placed(it, art, x, y, by) }
    }
    val goal = stage.growthGoal
    art.growTo(goal)
    val e = stage.growth.pow(0.85f)
    art.pad?.let { placed(it, art, cx + 2f, cy + 8f + 6f * e, (30f + 36f * e) / 66f, appear) }
    val by = CounterStage.flowerSize(stage.growth) / art.growingSize * (1f + 0.05f * stage.bump)
    art.growing?.let { picture ->
        withTransform({
            translate(cx * s, cy * s)
            scale(by, by, Offset.Zero)
        }) { drawImage(picture, Offset(CounterArt.FLOWER_BOX.left * s, CounterArt.FLOWER_BOX.top * s), alpha = appear) }
    }
}

private fun DrawScope.drawFish(stage: CounterStage, art: CounterArt) {
    val s = art.scale
    val e = stage.give
    val foot = Offset(170f * s, 334f * s)
    withTransform({ scale(1f + 0.018f * e, 1f - 0.03f * e, foot) }) { art.fish?.let { piece(it, s) } }
    for (at in stage.arcs) {
        val p = (stage.clock - at) / CounterStage.ARC_SECONDS
        if (p < 0f || p > 1f) continue
        val rr = 30f + p * 44f
        for (side in listOf(-1f, 1f)) {
            val sweep = 50f
            val start = if (side < 0f) 180f + 8f else 360f - 8f - sweep
            drawArc(
                art.line,
                start,
                sweep,
                false,
                Offset((170f - rr * 1.5f) * s, (160f - rr * 0.72f) * s),
                Size(rr * 3f * s, rr * 1.44f * s),
                alpha = (1f - p) * 0.55f,
                style = Stroke((1.7f - p * 0.7f) * s),
            )
        }
    }
    art.malletArt?.let { hand ->
        withTransform({
            translate(MALLET_PIVOT.x * s, MALLET_PIVOT.y * s)
            rotate(stage.mallet * 57.2958f, Offset.Zero)
        }) { piece(hand, s) }
    }
}

private val MALLET_PIVOT = Offset(296f, 112f)
