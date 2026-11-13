package org.foyue.lotus.feature.pond

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.feature.nianfo.Sprite
import org.foyue.lotus.ui.theme.Lotus

/**
 * The pond, to be touched. A tap on the pail lets one fish go over its rim; a finger drawn from the pail carries
 * one to where it is let go. A tap on the water rings it and the fish near start away; a finger resting there
 * brings them to it; a finger drawn through leaves a wake. A leaf tapped rocks. [onSplash] is each fish meeting
 * the water (for a sound), [onChanged] the fish the water now holds, as they are to be kept.
 */
@Composable
internal fun PondCanvas(
    stage: PondStage,
    animate: Boolean,
    bank: Dp,
    label: String,
    releaseLabel: String,
    modifier: Modifier = Modifier,
    haptics: Boolean = true,
    onSplash: () -> Unit = {},
    onChanged: (String) -> Unit = {},
) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val feel = LocalHapticFeedback.current
    val feeling by rememberUpdatedState(haptics)
    val splashNow by rememberUpdatedState(onSplash)
    val changedNow by rememberUpdatedState(onChanged)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var frame by remember { mutableLongStateOf(0L) }

    // What the stage has to tell since it was last asked: said after every frame, and after every touch when nothing moves.
    fun answer() {
        if (stage.drainSplashes() > 0) {
            if (feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
            splashNow()
        }
        if (stage.takeChanged()) changedNow(stage.kept())
        frame++
    }

    LaunchedEffect(stage, animate) {
        stage.holdStill(!animate)
        answer()
        if (!animate) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = -1L
            while (true) {
                withFrameNanos { now ->
                    if (last >= 0L) stage.advance(min((now - last) / 1e9f, 0.05f))
                    last = now
                    answer()
                }
            }
        }
    }

    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current.density
        val width = maxWidth.value
        val height = maxHeight.value
        remember(width, height, bank) { stage.resize(width, height, bank.value) }
        val art by produceState<PondArt?>(null, width, height, bank, density, dark) {
            val leaves = stage.leaves
            value = withContext(Dispatchers.Default) { PondArt(width, height, bank.value, density, dark, leaves) }
        }
        val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(if (animate) 180 else 0), label = "pond")
        val shapes = remember { ArrayList<FishShape>() }
        val pailWater = remember { Path() }

        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = shown }
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    onClick(releaseLabel) {
                        stage.release()
                        answer()
                        true
                    }
                }
                .pointerInput(stage) {
                    val slop = SLOP * density
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = down.position / density
                        if (stage.onPail(start.x, start.y)) {
                            // From the pail: a tap lets one go, a finger drawn away carries one.
                            var carried: Fish? = null
                            val ended = follow(down.id) { at ->
                                val p = at / density
                                if (carried == null && (at - down.position).getDistance() > slop) {
                                    carried = stage.carry(p.x, p.y - CARRY_ABOVE)
                                    if (carried != null && feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                                carried?.let { stage.carryTo(it, p.x, p.y - CARRY_ABOVE) }
                                if (!animate) frame++
                            }
                            val f = carried
                            when {
                                f != null -> stage.carryEnd(f)
                                ended -> stage.tap(start.x, start.y)
                            }
                            answer()
                            return@awaitEachGesture
                        }
                        // On the water: resting there brings the fish; drawn through, it leaves a wake; a tap rings.
                        var moved = false
                        var held = false
                        var wake = down.position
                        val quick = withTimeoutOrNull(HOLD_MS) {
                            follow(down.id) { at -> if ((at - down.position).getDistance() > slop) moved = true }
                        }
                        if (quick == null && !moved) {
                            held = true
                            stage.hold(start.x, start.y)
                            if (feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        val ended = quick ?: follow(down.id) { at ->
                            if (held) {
                                stage.hold(at.x / density, at.y / density)
                            } else {
                                if ((at - down.position).getDistance() > slop) moved = true
                                if (moved && (at - wake).getDistance() > WAKE_EVERY * density) {
                                    wake = at
                                    stage.stir(at.x / density, at.y / density)
                                }
                            }
                        }
                        if (held) stage.holdEnd() else if (ended && !moved) {
                            if (stage.tap(start.x, start.y) == Touched.Leaf && feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        answer()
                    }
                },
        ) {
            // Reading the frame here means only drawing is done again as the fish move, never the page laid out.
            frame
            val a = art ?: return@Canvas
            drawPond(stage, a, shapes, pailWater)
        }
    }
}

/** The pond as a small still picture of itself, for the shop: a few fish under the leaves, nothing to touch. */
@Composable
internal fun PondStill(modifier: Modifier = Modifier) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current.density
        val zoom = maxWidth.value / STILL_SIZE
        val stage = remember {
            PondStage(Random(7)).also {
                it.resize(STILL_SIZE, STILL_SIZE, 0f)
                it.holdStill(true)
                it.restore(STILL_FISH)
                STILL_PLACES.forEachIndexed { i, p ->
                    val f = it.fish.getOrNull(i) ?: return@forEachIndexed
                    f.x = p[0]
                    f.y = p[1]
                    f.heading = p[2]
                    f.bend = p[3]
                }
            }
        }
        val art by produceState<PondArt?>(null, zoom, density, dark) {
            val leaves = stage.leaves
            value = withContext(Dispatchers.Default) { PondArt(STILL_SIZE, STILL_SIZE, 0f, density * zoom, dark, leaves) }
        }
        val shapes = remember { ArrayList<FishShape>() }
        val pailWater = remember { Path() }
        Canvas(Modifier.fillMaxSize()) {
            val a = art ?: return@Canvas
            drawPond(stage, a, shapes, pailWater)
        }
    }
}

private const val STILL_SIZE = 250f
private const val STILL_FISH = "r:3:120,k:11:130,g:5:100,a:8:95"
private val STILL_PLACES = listOf(
    floatArrayOf(138f, 84f, -2.5f, 0.35f),
    floatArrayOf(112f, 136f, -0.5f, -0.3f),
    floatArrayOf(168f, 158f, -1.9f, 0.2f),
    floatArrayOf(122f, 206f, 0.4f, 0.25f),
)

private const val SLOP = 10f
private const val HOLD_MS = 320L
private const val WAKE_EVERY = 26f
private const val CARRY_ABOVE = 46f
private const val TAU = (2 * PI).toFloat()

/**
 * Follows the finger [id] until it lifts, telling [onMove] where it is. Whether it lifted (true), or the touch
 * was taken away, as by a system gesture (false).
 */
private suspend fun AwaitPointerEventScope.follow(id: PointerId, onMove: (Offset) -> Unit): Boolean {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == id } ?: return false
        if (!change.pressed) return true
        onMove(change.position)
        change.consume()
    }
}

private fun DrawScope.piece(sprite: Sprite, unit: Float, x: Float, y: Float, turn: Float = 0f, wide: Float = 1f, tall: Float = 1f, alpha: Float = 1f) {
    withTransform({
        translate(x * unit, y * unit)
        if (turn != 0f) rotate(turn, Offset.Zero)
        if (wide != 1f || tall != 1f) scale(wide, tall, Offset.Zero)
    }) {
        drawImage(sprite.image, Offset(sprite.box.left * unit, sprite.box.top * unit), alpha = alpha)
    }
}

private fun shapeAt(shapes: ArrayList<FishShape>, i: Int): FishShape {
    while (shapes.size <= i) shapes += FishShape()
    return shapes[i]
}

private fun DrawScope.drawPond(stage: PondStage, art: PondArt, shapes: ArrayList<FishShape>, pailWater: Path) {
    val unit = art.scale
    val t = art.fishTones
    drawImage(art.backdrop)

    val fish = stage.fish
    scale(unit, unit, Offset.Zero) {
        // The fish in the water: every shadow first, so that none falls on another's back.
        for (i in fish.indices) {
            val f = fish[i]
            if (f.where != Where.Water && f.where != Where.Leaving) continue
            val shape = shapeAt(shapes, i)
            shape.set(f.x, f.y, f.heading, f.length, f.phase, f.bend)
            drawFishShadow(shape, t, 5f, 0.34f * f.fade)
        }
        for (i in fish.indices) {
            val f = fish[i]
            if (f.where != Where.Water && f.where != Where.Leaving) continue
            drawFish(shapes[i], f.look, f.seed, f.length, t, f.fade)
        }
        for (r in stage.ripples) {
            if (!r.shown) continue
            val p = r.progress
            val out = 1f - (1f - p) * (1f - p)
            val radius = 5f + r.reach * out
            val fade = (1f - p) * (1f - p)
            drawCircle(art.tones.ripple, radius, Offset(r.x, r.y), alpha = 0.7f * fade, style = Stroke(0.6f + 1.4f * (1f - p)))
            drawArc(
                art.tones.rippleShine, 200f, 70f, false,
                topLeft = Offset(r.x - radius + 2f, r.y - radius + 2f),
                size = androidx.compose.ui.geometry.Size((radius - 2f) * 2f, (radius - 2f) * 2f),
                alpha = 0.8f * fade, style = Stroke(1.2f, cap = StrokeCap.Round),
            )
        }
    }

    // What lies on the water, over the fish.
    val leaves = stage.leaves
    for (i in leaves.indices) {
        val l = leaves[i]
        val sprite = art.leaves.getOrNull(i) ?: continue
        piece(sprite, unit, l.x, l.y, turn = l.rock * 5f, wide = 1f + l.rock * 0.05f, tall = 1f - l.rock * 0.05f)
    }
    leaves.firstOrNull()?.let { l -> piece(art.bloom, unit, l.x + l.rx * 0.72f, l.y - l.ry * 0.2f) }

    if (stage.bank <= 0f) return
    piece(art.pail, unit, stage.pailX, stage.pailY)
    scale(unit, unit, Offset.Zero) {
        // The fish still in the pail, going round in what room they have.
        val waiting = stage.inPail
        if (waiting > 0) {
            pailWater.rewind()
            pailWater.addOval(
                androidx.compose.ui.geometry.Rect(
                    stage.pailX - PondArt.PAIL_WATER + 1f, stage.pailY - PondArt.PAIL_WATER + 1f,
                    stage.pailX + PondArt.PAIL_WATER - 1f, stage.pailY + PondArt.PAIL_WATER - 1f,
                ),
            )
            clipPath(pailWater) {
                var k = 0
                for (i in fish.indices) {
                    val f = fish[i]
                    if (f.where != Where.Pail) continue
                    val round = stage.time * 0.45f + TAU * k / waiting
                    val reach = if (waiting == 1) 9f else 19f
                    val shape = shapeAt(shapes, i)
                    shape.set(
                        stage.pailX + cos(round) * reach, stage.pailY + sin(round) * reach,
                        round + PI.toFloat() / 2f, f.length * PAIL_FISH, stage.time * 5f + k * 1.7f, 0.6f,
                    )
                    drawFishShadow(shape, t, 2f, 0.3f)
                    drawFish(shape, f.look, f.seed, f.length * PAIL_FISH, t, 1f)
                    k++
                }
            }
        }
        // One in the air, or carried in a handful of water, over everything.
        for (i in fish.indices) {
            val f = fish[i]
            when (f.where) {
                Where.Air -> {
                    val shape = shapeAt(shapes, i)
                    val grown = 1f + 0.16f * (f.lift / 46f)
                    shape.set(f.x, f.y - f.lift, f.heading, f.length * grown, f.phase, f.bend)
                    withTransform({ translate(f.lift * 0.3f, f.lift) }) { drawFishShadow(shape, t, 4f, 0.22f) }
                    drawFish(shape, f.look, f.seed, f.length * grown, t, 1f)
                }
                Where.Carried -> {
                    val shape = shapeAt(shapes, i)
                    val centre = Offset(f.x, f.y)
                    drawCircle(art.tones.shadow, HANDFUL + 1f, Offset(f.x + 3f, f.y + 9f), alpha = 0.12f)
                    drawCircle(art.tones.water(0xFFDCEBE9), HANDFUL, centre, alpha = 0.94f)
                    drawCircle(art.tones.waterLine, HANDFUL, centre, alpha = 0.9f, style = Stroke(1.6f))
                    shape.set(f.x, f.y, f.heading, f.length * 0.82f, f.phase, 0.5f * sin(f.phase * 0.5f))
                    drawFish(shape, f.look, f.seed, f.length * 0.82f, t, 1f)
                }
                else -> Unit
            }
        }
    }
}

private const val PAIL_FISH = 0.62f
private const val HANDFUL = 30f
