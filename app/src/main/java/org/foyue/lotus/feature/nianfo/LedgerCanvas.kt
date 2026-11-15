package org.foyue.lotus.feature.nianfo

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.PI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus

private const val PAGE_WIDTH = 340f
private const val PAGE_HEIGHT = 372f
private const val OPEN_PAGE_HEIGHT = 470f
private const val MAX_WIDTH_DP = 460f

/** How far above its place a carried bean must be let go to go in; less, and it goes back. */
private const val LET_GO_ROOM = 56f

/** A touch this short and this small is a tap, however it slid: a thumb does not come straight down. */
private const val TAP_MS = 220L
private const val TAP_REACH = 26f

/** Thrown upward this fast (per second), a bean goes in from wherever it is let go. */
private val FLICK = 700.dp

/** A finger drawn this far up or down the open jar sends it back. */
private const val JAR_DOWN = 70f

/** A finger held this long on the jar takes it up in the hand to play with; let go sooner, it asks for the month's record. */
private const val JAR_HOLD_MS = 420L

/** How far a touch goes before it is known which way it means. */
private const val WHICH_WAY = 12f

private const val CALM_FRAME_MS = 45L

/**
 * The bowl or the pond, and the two beans waiting at the foot of the page. A tap on a waiting bean
 * lets it fall; pressed, it lifts and can be carried and let go ([onPut] gets where). Everything is
 * the same for either colour. TalkBack finds the two beans as buttons; the picture itself says nothing,
 * as the list holds what the day holds.
 */
@Composable
internal fun LedgerCanvas(
    stage: LedgerStage,
    animate: Boolean,
    onPut: (white: Boolean, from: Offset, to: Offset?, floor: Offset?) -> Unit,
    onTouched: (PiledBean?) -> Unit,
    /** The open jar is to go back. */
    onCloseJar: () -> Unit,
    /** The jar tapped: what the month holds is wanted, its record. */
    onJar: () -> Unit,
    /** The bowl or the water tapped where no bean is: what today holds is wanted, its list. */
    onLook: () -> Unit,
    modifier: Modifier = Modifier,
    /** Whether the jar is on the page: not on the water, nor on an earlier day's bowl. */
    jarShown: Boolean = true,
    /** Whether touching the page answers under the finger. */
    haptics: Boolean = true,
    /** A sound when a bean lands, for those who asked for one. */
    sound: org.foyue.lotus.core.TapSound? = null,
    /** What comes down now and then, the season's. */
    drift: Drift = Drift.Petal,
) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val feel = LocalHapticFeedback.current
    val feeling by rememberUpdatedState(haptics)
    val soundNow by rememberUpdatedState(sound)
    fun touchAnswer(type: androidx.compose.ui.hapticfeedback.HapticFeedbackType) {
        if (feeling) feel.performHapticFeedback(type)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val putNow by rememberUpdatedState(onPut)
    val touchedNow by rememberUpdatedState(onTouched)
    val closeJarNow by rememberUpdatedState(onCloseJar)
    val jarNow by rememberUpdatedState(onJar)
    val lookNow by rememberUpdatedState(onLook)
    val jarShownNow by rememberUpdatedState(jarShown)

    LaunchedEffect(stage, animate) {
        stage.holdStill(!animate)
        if (!animate) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = -1L
            var lastTick = 0L
            while (true) {
                withFrameMillis { now ->
                    // Only the petal moving: a frame in three or so is plenty, and spares the battery.
                    if (last < 0L || !stage.calm || now - last >= CALM_FRAME_MS) {
                        if (last >= 0L) stage.advance(min((now - last) / 1000f, 0.05f))
                        last = now
                    }
                    if (stage.drainTicks() > 0 && now - lastTick > 60L) {
                        lastTick = now
                        touchAnswer(HapticFeedbackType.SegmentFrequentTick)
                        soundNow?.play(TAP_VOLUME)
                    }
                }
            }
        }
    }
    if (animate) FeelTheTilt(stage)

    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()
        val artScale = min(widthPx, MAX_WIDTH_DP * density.density) / PAGE_WIDTH
        val restFit = PageFit.at(0f, widthPx, heightPx, artScale)
        // Spare height goes under the bowl, so that the beans wait nearer the thumb.
        stage.seedY = 322f + restFit.spare * 0.7f / restFit.shown * 0.7f

        // Kept from the last opening, or painted ahead while the 功課 page showed its tile, so that the page opens on
        // its picture rather than blank paper with the tile's bowl still fading over it.
        val key = LedgerArtKey(artScale, dark, drift)
        val art by produceState(LedgerArtCache.get(key), key) {
            if (value == null) value = LedgerArtCache.of(key)
            // The jar's beans are painted again on the art this page has, whatever the stage last painted.
            stage.jarDirty = true
            stage.redraw()
        }
        // Painting takes a moment; what comes then comes gently.
        val shownArt by animateFloatAsState(if (art != null) 1f else 0f, tween(if (animate) 180 else 0), label = "art")
        val pond = remember(artScale) {
            Path().apply {
                addOval(
                    androidx.compose.ui.geometry.Rect(
                        (POND_CENTER.x - POND_RX + 2f) * artScale,
                        (POND_CENTER.y - POND_RY + 2f) * artScale,
                        (POND_CENTER.x + POND_RX - 2f) * artScale,
                        (POND_CENTER.y + POND_RY - 2f) * artScale,
                    ),
                )
            }
        }
        val toUnits by rememberUpdatedState { p: Offset ->
            val fit = PageFit.at(stage.viewEase, widthPx, heightPx, artScale)
            Offset((p.x - fit.ox) / fit.shown, (p.y - fit.oy) / fit.shown)
        }

        Canvas(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = shownArt }
                .pointerInput(stage) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = toUnits(down.position)
                        // A bean taken up goes back down at the next touch, which then does only that, unless it lands
                        // on a waiting bean, which is taken up at once.
                        if (stage.holding) {
                            stage.putDown()
                            touchedNow(null)
                            if (listOf(true, false).none { (start - stage.seed(it)).getDistance() < 36f }) return@awaitEachGesture
                        }
                        if (stage.picked != null) {
                            stage.dropPick()
                            // On the jar, the next one comes out with the same touch.
                            if (!stage.overJar(start)) return@awaitEachGesture
                        }
                        val white = listOf(true, false).firstOrNull { (start - stage.seed(it)).getDistance() < 36f }
                        if (stage.viewing) {
                            when {
                                stage.viewT < 0.6f -> Unit
                                white != null -> {
                                    if (stage.hasLeft(white)) touchAnswer(HapticFeedbackType.SegmentTick)
                                    stage.startPour(white)
                                    follow(down.id) { }
                                    stage.stopPour()
                                }
                                stage.overJar(start) -> {
                                    var last = start.x
                                    var moved = 0f
                                    var fell = 0f
                                    follow(down.id) { at ->
                                        val now = toUnits(at)
                                        stage.shakeBy(now.x - last)
                                        moved += abs(now.x - last)
                                        last = now.x
                                        fell = maxOf(fell, abs(now.y - start.y))
                                    }
                                    when {
                                        fell > JAR_DOWN -> closeJarNow()
                                        moved < 8f && fell < 8f && stage.pickOne() != null -> touchAnswer(HapticFeedbackType.SegmentTick)
                                    }
                                }
                                stage.overBowl(start) -> stage.touch(start)
                                // Anywhere else on the page: enough of the jar.
                                else -> closeJarNow()
                            }
                            return@awaitEachGesture
                        }
                        if (white == null) {
                            if (jarShownNow && stage.overJar(start)) {
                                touchedNow(null)
                                // A tap asks what the month holds, so its record comes up. Held, the jar is taken up
                                // in the hand instead, over the bowl, to pour, stir and pick from.
                                var held = true
                                val up = withTimeoutOrNull(JAR_HOLD_MS) {
                                    waitForUpOrCancellation().also { held = false }
                                }
                                when {
                                    up != null -> {
                                        touchAnswer(HapticFeedbackType.SegmentTick)
                                        jarNow()
                                    }
                                    held -> {
                                        touchAnswer(HapticFeedbackType.LongPress)
                                        stage.openJar()
                                        follow(down.id) { }
                                    }
                                }
                                return@awaitEachGesture
                            }
                            val bean = stage.touch(start)
                            // Which way the finger then goes says what it means: down draws the bowl over into the
                            // jar, even from on a bean, as a full bowl has nowhere else; across means nothing, and
                            // the vessel is turned only by its button.
                            val canTip = jarShownNow && stage.overBowl(start)
                            var across = false
                            var along = false
                            follow(down.id) { at ->
                                val now = toUnits(at)
                                val dx = now.x - start.x
                                val dy = now.y - start.y
                                stage.drawThroughWater(now)
                                if (!across && !along && hypot(dx, dy) > WHICH_WAY) {
                                    if (abs(dx) > abs(dy)) across = true else along = true
                                }
                                if (along && canTip) {
                                    stage.handTip = (dy / 320f).coerceIn(0f, 0.2f)
                                    if (dy > 62f) stage.handPour()
                                }
                            }
                            stage.handTip = 0f
                            touchedNow(if (across || along) null else bean)
                            // A tap on the bowl or the water where no bean lies asks what today holds.
                            if (!across && !along && bean == null && (stage.overBowl(start) || (stage.vessel == Vessel.Water && stage.onWater(start, 1f)))) {
                                lookNow()
                            }
                            return@awaitEachGesture
                        }
                        val bean = CarriedBean(white, stage.seed(white), stage.clock)
                        bean.at = bean.from - Offset(0f, 5f)
                        stage.carried = bean
                        touchAnswer(HapticFeedbackType.SegmentTick)
                        down.consume()
                        var lifted = false
                        var reach = 0f
                        var heldFor = 0L
                        val speed = VelocityTracker()
                        speed.addPosition(down.uptimeMillis, down.position)
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                heldFor = change.uptimeMillis - down.uptimeMillis
                                speed.addPosition(change.uptimeMillis, change.position)
                                if (!change.pressed) {
                                    lifted = true
                                    change.consume()
                                    break
                                }
                                val now = toUnits(change.position)
                                bean.at = now - Offset(0f, 16f)
                                reach = maxOf(reach, (now - start).getDistance())
                                if (reach > 8f) bean.moved = true
                                change.consume()
                                stage.redraw()
                            }
                        } finally {
                            stage.carried = null
                        }
                        val thrown = speed.calculateVelocity().y < -FLICK.toPx()
                        when {
                            !lifted -> stage.goBack(bean)
                            !bean.moved || (heldFor < TAP_MS && reach < TAP_REACH && !thrown) -> putNow(white, bean.from, null, null)
                            bean.at.y <= stage.seedY - LET_GO_ROOM -> when (stage.vessel) {
                                Vessel.Water -> putNow(white, bean.at, bean.at.takeIf { stage.onWater(it, 0.9f) }, null)
                                Vessel.Bowl -> putNow(white, bean.at, null, floorUnder(bean.at))
                            }
                            thrown -> putNow(white, bean.at, null, null)
                            else -> stage.goBack(bean)
                        }
                    }
                },
        ) {
            stage.frame // Read so that this redraws, and only this, when anything moves.
            val a = art ?: return@Canvas
            val fit = PageFit.at(stage.viewEase, widthPx, heightPx, artScale)
            withTransform({
                translate(fit.ox, fit.oy)
                scale(fit.fit, fit.fit, Offset.Zero)
            }) {
                drawStage(stage, a, pond)
            }
        }

        // TalkBack's way to the beans and the jar: names with no picture and no hold on the finger.
        val half = with(density) { 36.dp.toPx() }
        val viewing = stage.viewing
        for (isWhite in listOf(true, false)) {
            val label = stringResource(
                when {
                    viewing && isWhite -> R.string.ledger_pour_white
                    viewing -> R.string.ledger_pour_black
                    isWhite -> R.string.ledger_add_white
                    else -> R.string.ledger_add_black
                },
            )
            Box(
                Modifier
                    .offset {
                        val q = if (viewing) 1f else 0f
                        val fit = PageFit.at(q, widthPx, heightPx, artScale)
                        val place = stage.seedAt(isWhite, q)
                        IntOffset((fit.ox + place.x * fit.shown - half).roundToInt(), (fit.oy + place.y * fit.shown - half).roundToInt())
                    }
                    .size(72.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = label
                        onClick {
                            if (stage.viewing) stage.startPour(isWhite, once = true) else putNow(isWhite, stage.seed(isWhite), null, null)
                            true
                        }
                    },
            )
        }
        if (jarShown) {
            val label = stringResource(if (viewing) R.string.ledger_pick else R.string.ledger_month_record)
            Box(
                Modifier
                    .offset {
                        val q = if (viewing) 1f else 0f
                        val fit = PageFit.at(q, widthPx, heightPx, artScale)
                        val y = stage.jarYAt(q)
                        IntOffset((fit.ox + stage.jarX() * fit.shown - half).roundToInt(), (fit.oy + y * fit.shown - half).roundToInt())
                    }
                    .size(72.dp)
                    .semantics {
                        role = Role.Button
                        contentDescription = label
                        onClick {
                            if (stage.viewing) stage.pickOne() else jarNow()
                            true
                        }
                    },
            )
        }
    }
}

/** How the page sits in the room there is. Open, the jar over the bowl needs more height than the page at rest. */
private class PageFit(val fit: Float, val shown: Float, val ox: Float, val oy: Float, val spare: Float) {
    companion object {
        fun at(q: Float, width: Float, height: Float, artScale: Float): PageFit {
            val page = PAGE_HEIGHT + (OPEN_PAGE_HEIGHT - PAGE_HEIGHT) * q
            val fit = min(1f, height / (page * artScale))
            val shown = artScale * fit
            val spare = max(0f, height - page * shown)
            // Little of the spare height over the bowl: the rest goes under it, nearer the thumb.
            return PageFit(fit, shown, (width - PAGE_WIDTH * shown) / 2f, spare * 0.15f, spare)
        }
    }
}

/** Waits for the finger to lift, telling [onMove] where it goes. */
private suspend fun androidx.compose.ui.input.pointer.AwaitPointerEventScope.follow(id: androidx.compose.ui.input.pointer.PointerId, onMove: (Offset) -> Unit) {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return
        change.consume()
        if (!change.pressed) return
        onMove(change.position)
    }
}

/** The point on the bowl's floor under a bean let go at [at]. */
private fun floorUnder(at: Offset): Offset {
    var u = at.x - BowlShape.CENTER_X
    var v = ((at.y - BowlShape.RIM_Y) / BowlShape.SQUASH * 0.5f).coerceIn(-40f, 40f)
    val rho = hypot(u, v)
    if (rho > BowlShape.FLOOR) {
        u *= BowlShape.FLOOR / rho
        v *= BowlShape.FLOOR / rho
    }
    return Offset(u, v)
}

/**
 * The phone's movement, felt as a change: a slow average of the accelerometer is subtracted, so the
 * way it is usually held moves nothing, and a tilt or a shake moves the beans until it is the new usual.
 * No permission is needed, and it listens only while the page is on the screen.
 */
@Composable
private fun FeelTheTilt(stage: LedgerStage) {
    val context = LocalContext.current
    LifecycleResumeEffect(stage) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            private var baseX = 0f
            private var baseY = 0f
            private var lastAt = 0L

            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]
                val y = e.values[1]
                if (lastAt == 0L) {
                    baseX = x
                    baseY = y
                    lastAt = e.timestamp
                    return
                }
                val dt = ((e.timestamp - lastAt) / 1_000_000_000f).coerceIn(0f, 0.1f)
                lastAt = e.timestamp
                val keep = min(1f, dt / 1.2f)
                baseX += (x - baseX) * keep
                baseY += (y - baseY) * keep
                stage.feel(-(x - baseX) * TILT_FORCE, (y - baseY) * TILT_FORCE, dt, upright = tippedToPour(y, e.values[2]))
            }

            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { manager?.unregisterListener(listener) }
    }
}

private const val TILT_FORCE = 90f

/**
 * Whether the phone, from the accelerometer's [y] and [z] in m/s², is stood on its foot and tipped just past
 * upright, its face a little towards the floor, as a bowl is tipped to pour. Held to read, it leans back; set
 * in a stand or against anything, it leans back too; so neither pours.
 */
internal fun tippedToPour(y: Float, z: Float): Boolean = y > POUR_Y && z < -POUR_PAST && z > -POUR_Z

private const val POUR_Y = 8.5f
private const val POUR_PAST = 0.8f
private const val POUR_Z = 5f

/** The whole page, in art pixels ([LedgerArt.scale] to the unit). */
private fun DrawScope.drawStage(stage: LedgerStage, art: LedgerArt, pond: Path) {
    val s = art.scale
    val e = stage.change * stage.change * (3f - 2f * stage.change)
    val pivot = Offset(PAGE_WIDTH / 2f * s, 150f * s)
    if (e < 1f) {
        withTransform({ scale(1f - e * 0.04f, 1f - e * 0.04f, pivot) }) {
            // Behind the bowl: on its way up it passes at the back.
            if (stage.showJar) drawJar(stage, art, (1f - e) * stage.jarAlpha)
            drawBowl(stage, art, 1f - e)
        }
    }
    if (e > 0f) {
        withTransform({ scale(1.04f - e * 0.04f, 1.04f - e * 0.04f, pivot) }) { drawPond(stage, art, pond, e) }
    }
    if (stage.petalAlpha > 0f) floatingPetal(art, stage.petalX, stage.petalY, stage.petalRot, stage.petalAlpha)
    stage.held()?.let { b ->
        // Taken up out of the bowl to be looked at: it rises over the rim, grows as it comes nearer, and turns once in
        // the light, which stays where it is; let go, it goes back down the same way to where it lies.
        val e = 1f - (1f - stage.heldT) * (1f - stage.heldT) * (1f - stage.heldT)
        val from = Offset(BowlShape.CENTER_X + b.u, BowlShape.groundY(b.u, b.v) - b.z + stage.bowlDrop)
        val to = Offset(BowlShape.CENTER_X, BowlShape.RIM_Y - HELD_ABOVE + stage.bowlDrop)
        val x = from.x + (to.x - from.x) * e
        val y = from.y + (to.y - from.y) * e - sin(e * PI.toFloat()) * 18f
        shadow(art, x, y + 14f + 26f * e, BowlShape.BEAN * (1f + 0.9f * e), 0.18f * (1f - 0.5f * e))
        bean(art, b.white, x, y, BowlShape.BEAN * (1f + 1.5f * e), b.rot + e * 2.4f)
    }
    for (l in stage.lifted) {
        val p = (stage.clock - l.started) / 0.38f
        bean(art, l.white, l.at.x, l.at.y - p * 34f, BowlShape.BEAN, l.rot, (1f - p).coerceIn(0f, 1f))
    }
    for (f in stage.flights) {
        val p = ((stage.clock - f.started) / f.lasts).coerceIn(0f, 1f)
        val q = 1f - (1f - p) * (1f - p)
        val u = 1f - q
        val midX = (f.from.x + f.to.x) / 2f
        val x = u * u * f.from.x + 2f * u * q * midX + q * q * f.to.x
        val y = u * u * f.from.y + 2f * u * q * (if (f.returning) (f.from.y + f.to.y) / 2f else f.high) + q * q * f.to.y
        val size = f.fromSize + ((if (f.returning) LEDGER_SEED_SIZE else BowlShape.BEAN) - f.fromSize) * q
        bean(art, f.white, x, y, size, if (f.returning) LedgerArt.SEED_TILT else LedgerArt.SEED_TILT + p * 2.6f)
    }
    for (f in stage.streams) {
        val p = ((stage.clock - f.started) / f.lasts).coerceIn(0f, 1f)
        val x: Float
        val y: Float
        if (f.into) {
            x = f.from.x + (f.to.x - f.from.x) * p
            y = f.from.y + (f.to.y - f.from.y) * p * p
        } else {
            val u = 1f - p
            x = u * u * f.from.x + 2f * u * p * (f.from.x + f.to.x) / 2f + p * p * f.to.x
            y = u * u * f.from.y + 2f * u * p * f.high + p * p * f.to.y
        }
        bean(art, f.white, x, y, f.fromSize + (f.toSize - f.fromSize) * p, f.rot + p * 3f)
    }
    for (white in listOf(true, false)) {
        val hop = stage.seedHop(white)
        // As the jar opens, the hop leans towards the bowl: these are what pour into it.
        val toward = if (stage.viewing) hop * 1.6f * (if (white) 1f else -1f) else 0f
        val at = stage.seed(white) + Offset(toward, 0f)
        val away = stage.carried?.white == white || stage.flights.any { it.returning && it.white == white }
        val grown = stage.seedGrown(white)
        // Open, a colour the jar has no more of fades where it lay.
        val faint = if (stage.viewing && !stage.hasLeft(white)) 0.28f else 1f
        shadow(art, at.x, at.y + 13f, if (away) 10f else (LEDGER_SEED_SIZE - hop * 0.5f) * grown, (if (away) 0.1f else 0.2f) * faint)
        if (!away) bean(art, white, at.x, at.y - hop, LEDGER_SEED_SIZE * (0.6f + 0.4f * grown), LedgerArt.SEED_TILT, grown * faint)
    }
    stage.carried?.let { bean(art, it.white, it.at.x, it.at.y, stage.carriedSize(it), LedgerArt.SEED_TILT) }
    stage.picked?.let { one ->
        val p = ((stage.clock - stage.pickedAt) / 0.52f).coerceIn(0f, 1f)
        val q = 1f - (1f - p) * (1f - p)
        val u = 1f - q
        val from = stage.pickedFrom
        val x = u * u * from.x + 2f * u * q * (from.x + PICKED_X) / 2f + q * q * PICKED_X
        val y = u * u * from.y + 2f * u * q * (min(from.y, PICKED_Y) - 30f) + q * q * PICKED_Y
        shadow(art, x, y + 26f * q, 26f * q, 0.14f * q)
        bean(art, one.white, x, y, 4f + 26f * q, LedgerArt.SEED_TILT + (p - 1f) * 3.4f)
    }
}

private const val PICKED_X = 170f

/** How far over the rim a bean taken up out of the bowl is held. */
private const val HELD_ABOVE = 58f
private const val PICKED_Y = 204f

private fun DrawScope.drawJar(stage: LedgerStage, art: LedgerArt, alpha: Float) {
    if (stage.jarDirty) {
        art.paintJarBeans(stage.slots)
        stage.jarDirty = false
    }
    val s = art.scale
    val size = stage.jarScale()
    val y = stage.jarY()
    shadow(art, stage.jarX(), y + 52f * size, 25f * size, 0.16f * (1f - stage.viewEase) * alpha)
    val to = size / LedgerArt.JAR_SHARP
    withTransform({
        translate(stage.jarX() * s, y * s)
        rotate((stage.jarTilt + stage.jarWob) * 57.2958f, Offset.Zero)
        scale(to, to, Offset.Zero)
    }) {
        val w = art.jarBack.image.width / 2f
        val h = art.jarBack.image.height / 2f
        drawImage(art.jarBack.image, Offset(-w, -h), alpha = alpha)
        drawImage(art.jarBeans, Offset(-w, -h), alpha = alpha)
        drawImage(art.jarFront.image, Offset(-w, -h), alpha = alpha)
        if (stage.sealed) drawImage(art.seal.image, Offset(-w, -h), alpha = alpha)
    }
}

private fun DrawScope.piece(sprite: Sprite, scale: Float, alpha: Float) {
    drawImage(sprite.image, Offset(sprite.box.left * scale, sprite.box.top * scale), alpha = alpha)
}

private fun DrawScope.shadow(art: LedgerArt, x: Float, y: Float, rx: Float, alpha: Float) {
    val s = art.scale
    drawOval(
        art.shadow,
        Offset((x + 1.5f - rx) * s, (y - rx * 0.36f) * s),
        Size(rx * 2f * s, rx * 0.72f * s),
        alpha = alpha,
    )
}

/** A bean at (x, y) with the body radius [size], lying turned by [rot] radians; [squash] is how hard it has just landed. */
private fun DrawScope.bean(
    art: LedgerArt,
    white: Boolean,
    x: Float,
    y: Float,
    size: Float,
    rot: Float,
    alpha: Float = 1f,
    squash: Float = 0f,
    /** A colour laid over the bean, as much as [tinted] says. */
    tint: Color = Color.Transparent,
    tinted: Float = 0f,
) {
    val sprite: Sprite
    val left: Float
    if (size > 14f) {
        sprite = if (white) art.whiteLarge else art.blackLarge
        left = rot - LedgerArt.SEED_TILT
    } else {
        // The nearest of its pictures, and the small rest turned: the light on it stays above and to the left.
        val near = (rot / LedgerArt.TURN).roundToInt()
        sprite = (if (white) art.whiteSmall else art.blackSmall)[Math.floorMod(near, LedgerArt.TURNS)]
        left = rot - near * LedgerArt.TURN
    }
    val to = size / LedgerArt.BEAN_BODY * (LedgerArt.BEAN_BOX * 2f * art.scale) / sprite.image.width
    withTransform({
        translate(x * art.scale, y * art.scale)
        if (squash > 0f) scale(1f + 0.12f * squash, 1f - 0.16f * squash, Offset.Zero)
        rotate(left * 57.2958f, Offset.Zero)
        scale(to, to, Offset.Zero)
    }) {
        val at = Offset(-sprite.image.width / 2f, -sprite.image.height / 2f)
        drawImage(sprite.image, at, alpha = alpha)
        if (tinted > 0f) drawImage(sprite.image, at, alpha = alpha * tinted, colorFilter = ColorFilter.tint(tint, BlendMode.SrcIn))
    }
}

private fun DrawScope.drawBowl(stage: LedgerStage, art: LedgerArt, alpha: Float) {
    val s = art.scale
    val foot = Offset(BowlShape.CENTER_X * s, (BowlShape.RIM_Y + BowlShape.HEIGHT) * s)
    withTransform({
        translate(0f, stage.bowlDrop * s)
        rotate((stage.sway + stage.bowlTip) * 57.2958f, foot)
    }) {
        piece(art.bowl, s, alpha)
        val beans = stage.pile.beans
        val clear = alpha * stage.bowlBeansAlpha
        // What is higher goes over what is lower, and the nearer over the further; the oldest lie beneath them all.
        val order = beans.indices.sortedWith(
            compareBy({ it >= beans.size - 70 }, { BowlShape.groundY(beans[it].u, beans[it].v) + beans[it].z * 2f }),
        )
        val held = stage.heldId
        for (i in order) {
            val b = beans[i]
            // A bean taken up is drawn over the bowl, not in it.
            if (b.id == held) continue
            val ground = BowlShape.groundY(b.u, b.v)
            val up = min(1f, b.z / 90f)
            shadow(art, BowlShape.CENTER_X + b.u, ground + BowlShape.BEAN * 0.62f, BowlShape.BEAN * (1f - 0.35f * up), 0.2f * (1f - 0.6f * up) * clear)
            bean(art, b.white, BowlShape.CENTER_X + b.u, ground - b.z, BowlShape.BEAN * (1f + b.z / 380f), b.rot, clear, b.squash)
        }
        // What lies in front of the beans goes over them: the near lip hides the ones beneath it.
        piece(art.bowlLip, s, alpha)
    }
}

private fun DrawScope.floatingPetal(art: LedgerArt, x: Float, y: Float, rot: Float, alpha: Float) {
    withTransform({
        translate(x * art.scale, y * art.scale)
        rotate(rot * 57.2958f, Offset.Zero)
    }) { piece(art.petal, art.scale, alpha) }
}

private fun DrawScope.drawPond(stage: LedgerStage, art: LedgerArt, pond: Path, alpha: Float) {
    val s = art.scale
    val now = stage.clock
    piece(art.pond, s, alpha)
    clipPath(pond) {
        for (r in stage.ripples) {
            for (i in 0 until 3) {
                val p = (now - r.started - i * 0.24f) / r.lasts
                if (p < 0f || p > 1f) continue
                val rr = 8f + p * r.reach
                drawOval(
                    art.ripple,
                    Offset((r.at.x - rr) * s, (r.at.y - rr * 0.56f) * s),
                    Size(rr * 2f * s, rr * 1.12f * s),
                    alpha = (1f - p) * 0.8f * r.strength * alpha,
                    style = Stroke((2.1f - p * 1.3f) * s),
                )
                if (i == 0 && p < 0.6f) {
                    val inner = rr - 1f
                    drawArc(
                        art.rippleShine, 17f, 143f, false,
                        Offset((r.at.x - inner) * s, (r.at.y + 1.5f - inner * 0.56f) * s),
                        Size(inner * 2f * s, inner * 1.12f * s),
                        alpha = (0.6f - p) * 1.1f * r.strength * alpha,
                        style = Stroke(1f * s),
                    )
                }
            }
        }
        for (b in stage.sinking) {
            val p = (now - b.started) / 1.4f
            // As it goes down it takes on the water's colour, and is gone into it rather than out.
            bean(
                art, b.white, b.at.x, b.at.y + p * 10f, BowlShape.BEAN * (1f - p * 0.3f), b.rot + p * 0.5f,
                ((1f - p) * (1f - p) * 0.95f * alpha).coerceIn(0f, 1f), tint = art.underWater, tinted = (p * 1.6f).coerceIn(0f, 0.85f),
            )
        }
    }
    val rocking = listOf(art.leafLarge, art.leafSmall, art.bloom)
    stage.leaves.forEachIndexed { i, l ->
        withTransform({
            translate(0f, l.angle * 12f * s)
            rotate(l.angle * 0.12f * 57.2958f, Offset(l.at.x * s, l.at.y * s))
        }) { piece(rocking[i], s, alpha) }
    }
    for (d in stage.droplets) {
        val t = now - d.started
        val a = (1f - t / 0.42f).coerceIn(0f, 1f) * alpha
        drawOval(
            art.droplet,
            Offset((d.at.x + d.vx * t - 1.9f) * s, (d.at.y + d.vy * t + 600f * t * t - 2.5f) * s),
            Size(3.8f * s, 5f * s),
            alpha = a,
        )
    }
}

/** How loud a bean is: not more than a bean. */
private const val TAP_VOLUME = 0.6f

/** What a page's art is painted for. */
internal data class LedgerArtKey(val scale: Float, val dark: Boolean, val drift: Drift)

/** The 功過格's art, kept between openings: it takes a moment to paint, and opening the page should not wait for it. */
internal object LedgerArtCache {
    @Volatile private var kept: Pair<LedgerArtKey, LedgerArt>? = null

    fun get(key: LedgerArtKey): LedgerArt? = kept?.takeIf { it.first == key }?.second

    suspend fun of(key: LedgerArtKey): LedgerArt =
        get(key) ?: withContext(Dispatchers.Default) { LedgerArt(key.scale, key.dark, key.drift) }.also { kept = key to it }
}

/** Paints the 功過格 ahead at its page's size, a little after the page asking for it has settled. */
@Composable
internal fun WarmLedger() {
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    val dark = Lotus.colors.paper.luminance() < 0.5f
    LaunchedEffect(window, density, dark) {
        if (window.width <= 0) return@LaunchedEffect
        kotlinx.coroutines.delay(400)
        val scale = min(window.width.toFloat(), MAX_WIDTH_DP * density) / PAGE_WIDTH
        LedgerArtCache.of(LedgerArtKey(scale, dark, Drift.of(java.time.LocalDate.now().monthValue)))
    }
}
