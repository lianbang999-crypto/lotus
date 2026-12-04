package org.foyue.lotus.feature.pond

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.feature.nianfo.Sprite
import org.foyue.lotus.feature.nianfo.hourLight
import org.foyue.lotus.feature.nianfo.lightWash
import org.foyue.lotus.feature.nianfo.paintHourLight
import org.foyue.lotus.ui.theme.Lotus

/**
 * The pond, to be touched. A tap on the pail lets one fish go over its rim; a finger drawn from the pail carries
 * one to where it is let go; a finger held on the pail is [onHoldPail] (念佛 and the three refuges, to say over
 * them). A tap on the jar throws a pinch of food; a finger drawn from it lets the food go where it is lifted. A tap
 * on the water rings it and the fish near start away; a finger resting there brings them to it; a finger drawn
 * slowly through leads those at home in a line behind it (a ring drawn, and they go round it), and drawn quickly
 * leaves a wake. A leaf tapped rocks. [onSplash] is each fish meeting the water (for a sound), [onChanged]
 * the fish the water now holds, as they are to be kept.
 *
 * A day gives so many pails and handfuls ([pailsLeft], drawn as small pails under the pail, and [feedsLeft], as the food left in the jar): an
 * empty pail tapped is [onEmptyPail] (the next pail, or the market), and every pinch of food asks [onFeed] first,
 * which says whether there is one to throw.
 */
@Composable
internal fun PondCanvas(
    stage: PondStage,
    animate: Boolean,
    bank: Dp,
    label: String,
    releaseLabel: String,
    feedLabel: String,
    reciteLabel: String,
    mapLabel: String = "",
    /** Where the water is, and the month and hour it is there: the leaves, the season, dawn and night follow them. */
    place: Place,
    month: Int,
    hour: Int,
    /** The minute of the day, for the light the page lies in at this hour. */
    minute: Int = hour * 60,
    modifier: Modifier = Modifier,
    haptics: Boolean = true,
    onSplash: () -> Unit = {},
    onChanged: (String) -> Unit = {},
    onHoldPail: () -> Unit = {},
    /** A finger held on one that swims: only what kind it is is said. */
    onHoldFish: (FishLook) -> Unit = {},
    /** A sign of the 候 seen on the water for the first time since the page opened. */
    onHou: (Sign) -> Unit = {},
    pailsLeft: Int = 0,
    feedsLeft: Int = 0,
    /** How handled the pail's wood is, 0 new to 1 darkened with use, from how many it has let go in all. */
    worn: Float = 0f,
    onEmptyPail: () -> Unit = {},
    onFeed: () -> Boolean = { true },
    onBoat: () -> Unit = {},
    /** The market's stall on the bank: the market, at any time, walked to. */
    onStall: () -> Unit = {},
    marketLabel: String = "",
) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val feel = LocalHapticFeedback.current
    val feeling by rememberUpdatedState(haptics)
    val splashNow by rememberUpdatedState(onSplash)
    val changedNow by rememberUpdatedState(onChanged)
    val holdPailNow by rememberUpdatedState(onHoldPail)
    val holdFishNow by rememberUpdatedState(onHoldFish)
    val houNow by rememberUpdatedState(onHou)
    val emptyPailNow by rememberUpdatedState(onEmptyPail)
    val feedNow by rememberUpdatedState(onFeed)
    val boatNow by rememberUpdatedState(onBoat)
    val marketNow by rememberUpdatedState(onStall)
    // Today's pails all used, an emptied pail is set down to rest.
    androidx.compose.runtime.SideEffect { stage.daysPailsUsed = pailsLeft == 0 }
    val pailDots by rememberUpdatedState(pailsLeft)
    val wornNow by rememberUpdatedState(worn)
    val feedDots by rememberUpdatedState(feedsLeft)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var frame by remember { mutableLongStateOf(0L) }

    // What the stage has to tell since it was last asked: said after every frame, and after every touch when nothing moves.
    fun answer() {
        if (stage.drainSplashes() > 0) {
            if (feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
            splashNow()
        }
        if (stage.takeChanged()) changedNow(stage.kept())
        stage.drainSign()?.let { houNow(it) }
        // A fish nibbling at the finger resting on the water: the lightest touch under it.
        if (stage.drainNibbles() > 0 && feeling) feel.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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

    if (animate) FeelTheWater(stage)

    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val appContext = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { PondArtCache.letGoWhenAsked(appContext) }
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current.density
        // The water is laid out at the whole window's size, which the page comes to once open, and not at each size
        // it passes through on the way (the tabs sliding away under it as it opens, and back as it closes): at each one
        // the whole water was painted again, five or six full-screen pictures an opening (11-28). Until the page is
        // whole, what does not fit yet is simply under its edge.
        val width = max(maxWidth.value, window.width / density)
        val height = max(maxHeight.value, window.height / density)
        // The water must be the right size and in the right hour before this frame is drawn, so both
        // are set here in composition; each returns at once when nothing it reads has changed.
        stage.resize(width, height, bank.value)
        stage.setScene(place, month, hour)
        val season = Season.of(month)
        val key = ArtKey(width, height, bank.value, density, dark, place, season)
        // Painted ahead while the 功課 page showed the pond's tile (`PondArtCache.warm`), the water is there as the page
        // opens out of it; otherwise it is painted now, off the main thread.
        val art by produceState(PondArtCache.get(key), key) {
            val leaves = stage.leaves
            val reeds = stage.reeds
            value = PondArtCache.of(key) { PondArt(width, height, bank.value, density, dark, leaves, place, season, reeds) }
        }
        val shown by animateFloatAsState(if (art != null) 1f else 0f, tween(if (animate) 180 else 0), label = "pond")
        // The light the page lies in, as one shader: built when the hour or the page's size changes, so that a frame
        // with nothing new in it still allocates nothing.
        val hour = remember(minute, dark) { hourLight(minute, dark).let { it.copy(strength = it.strength * POND_LIGHT) } }
        val light = remember(hour, width, height, density) {
            hour.takeIf { it.strength > 0f }?.lightWash(width * density, height * density)
        }
        // The creatures are lit from where that light stands, so a fish is not lit from the left at dusk.
        val lightFrom = remember(hour) { lightOf(hour.x, hour.y) }
        val shapes = remember { ArrayList<FishShape>() }
        val pailWater = remember { Path() }
        // Where a pinch of food is being carried from the jar, while it is.
        var pinch by remember { mutableStateOf<Offset?>(null) }

        Canvas(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .size(width.dp, height.dp)
                .graphicsLayer { alpha = shown }
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    onClick(releaseLabel) {
                        if (stage.inPail == 0) emptyPailNow() else stage.release()
                        answer()
                        true
                    }
                    customActions = listOf(
                        CustomAccessibilityAction(feedLabel) {
                            if (feedNow()) stage.toss()
                            answer()
                            true
                        },
                        CustomAccessibilityAction(reciteLabel) {
                            holdPailNow()
                            true
                        },
                        CustomAccessibilityAction(mapLabel) {
                            boatNow()
                            true
                        },
                        CustomAccessibilityAction(marketLabel) {
                            marketNow()
                            true
                        },
                    )
                }
                .pointerInput(stage) {
                    val slop = SLOP * density
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        stage.touched()
                        val start = down.position / density
                        if (stage.onPail(start.x, start.y)) {
                            // From the pail: a tap lets one go, a finger drawn away carries one, a finger held says the words.
                            var carried: Fish? = null
                            var moved = false
                            val quick = withTimeoutOrNull(PAIL_HOLD_MS) {
                                follow(down.id) { at ->
                                    if ((at - down.position).getDistance() > slop) moved = true
                                    if (moved && carried == null) {
                                        val p = at / density
                                        carried = stage.carry(p.x, p.y - CARRY_ABOVE)
                                        if (carried != null && feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    }
                                    carried?.let { val p = at / density; stage.carryTo(it, p.x, p.y - CARRY_ABOVE) }
                                    if (!animate) frame++
                                }
                            }
                            if (quick == null && !moved) {
                                if (feeling) feel.performHapticFeedback(HapticFeedbackType.LongPress)
                                holdPailNow()
                                follow(down.id) {}
                                return@awaitEachGesture
                            }
                            val ended = quick ?: follow(down.id) { at ->
                                val p = at / density
                                if (carried == null) {
                                    carried = stage.carry(p.x, p.y - CARRY_ABOVE)
                                    if (carried != null && feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                }
                                carried?.let { stage.carryTo(it, p.x, p.y - CARRY_ABOVE) }
                                if (!animate) frame++
                            }
                            val f = carried
                            when {
                                f != null -> stage.carryEnd(f)
                                ended && !moved && stage.inPail == 0 -> emptyPailNow()
                                ended && !moved -> stage.tap(start.x, start.y)
                            }
                            answer()
                            return@awaitEachGesture
                        }
                        val toMarket = stage.onStall(start.x, start.y)
                        if (toMarket || stage.onBoat(start.x, start.y)) {
                            // The stall walks to the market, the boat opens the map of places: each gives a little
                            // under the finger, as a button does, and opens as it is let go.
                            stage.pressing = if (toMarket) OnBank.Stall else OnBank.Boat
                            if (!animate) frame++
                            var moved = false
                            val ended = follow(down.id) { at -> if ((at - down.position).getDistance() > slop) moved = true }
                            stage.pressing = null
                            if (!animate) frame++
                            if (ended && !moved) {
                                if (feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                if (toMarket) marketNow() else boatNow()
                            }
                            return@awaitEachGesture
                        }
                        if (stage.onJar(start.x, start.y)) {
                            // From the jar: a tap throws a pinch; drawn away, the pinch goes where the finger lifts;
                            // held still over the water a moment, it stays on the fingertip, and those bold enough come
                            // to eat from the hand (11-27). What is left in it is let go there as the finger lifts.
                            var moved = false
                            var inHand = false
                            var refused = false
                            var rest = down.position
                            var restSince = down.uptimeMillis
                            var ended: Boolean
                            while (true) {
                                val event = withTimeoutOrNull(HAND_REST_MS) { awaitPointerEvent() }
                                val change = event?.changes?.firstOrNull { it.id == down.id }
                                if (event != null && change == null) {
                                    ended = false
                                    break
                                }
                                if (change != null && !change.pressed) {
                                    ended = true
                                    break
                                }
                                var now = restSince + HAND_REST_MS
                                if (change != null) {
                                    val at = change.position
                                    now = change.uptimeMillis
                                    if ((at - down.position).getDistance() > slop) moved = true
                                    if ((at - rest).getDistance() > slop) {
                                        rest = at
                                        restSince = now
                                    }
                                    val p = at / density - Offset(0f, CARRY_ABOVE * 0.6f)
                                    if (inHand) stage.handTo(p.x, p.y) else if (moved && !refused) pinch = p
                                    change.consume()
                                }
                                val over = pinch
                                if (!inHand && !refused && animate && over != null && now - restSince >= HAND_REST_MS && over.y < stage.waterFoot - 8f) {
                                    if (feedNow() && stage.handOpen(over.x, over.y)) {
                                        inHand = true
                                        if (feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                                    } else {
                                        refused = true
                                    }
                                    pinch = null
                                }
                                if (!animate) frame++
                            }
                            val at = pinch
                            pinch = null
                            when {
                                inHand -> stage.handEnd()
                                refused -> Unit
                                at != null -> if (at.y < stage.waterFoot - 8f && feedNow()) stage.feed(at.x, at.y)
                                ended && !moved -> if (feedNow()) stage.toss()
                            }
                            answer()
                            return@awaitEachGesture
                        }
                        // On the water: resting there brings the fish; drawn slowly through, those at home follow it
                        // (and a ring drawn has them go round it); drawn quickly, it leaves a wake; a tap rings.
                        var moved = false
                        var held = false
                        val quick = withTimeoutOrNull(HOLD_MS) {
                            follow(down.id) { at ->
                                if ((at - down.position).getDistance() > slop) moved = true
                                if (moved) stage.stroke(at.x / density, at.y / density)
                            }
                        }
                        if (quick == null && !moved) {
                            // Held on one that swims: its kind is said, and the rest do not gather to the finger.
                            val on = stage.fishAt(start.x, start.y)
                            if (on != null) {
                                if (feeling) feel.performHapticFeedback(HapticFeedbackType.LongPress)
                                holdFishNow(on.look)
                                follow(down.id) {}
                                answer()
                                return@awaitEachGesture
                            }
                            held = true
                            stage.hold(start.x, start.y)
                            if (feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        val ended = quick ?: follow(down.id) { at ->
                            if (held) {
                                stage.hold(at.x / density, at.y / density)
                            } else {
                                if ((at - down.position).getDistance() > slop) moved = true
                                if (moved) stage.stroke(at.x / density, at.y / density)
                            }
                        }
                        stage.strokeEnd()
                        if (held) stage.holdEnd() else if (ended && !moved) {
                            val touched = stage.tap(start.x, start.y)
                            if ((touched == Touched.Leaf || touched == Touched.Reed || touched == Touched.Frog || touched == Touched.Stone) && feeling) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
                        }
                        answer()
                    }
                },
        ) {
            // Reading the frame here means only drawing is done again as the fish move, never the page laid out.
            frame
            val a = art ?: return@Canvas
            drawPond(stage, a, shapes, pailWater, pinch, wornNow, lightFrom, feedDots)
            if (stage.bank > 0f) {
                drawLeft(a, a.pail, PAIL_SMALL, stage.pailX, stage.pailY + PondStage.PAIL_RADIUS + 24f, pailDots)
            }
            // The whole page lies in the hour's light, as the 功過格's paper does: rose and gold from the left at
            // dawn, hardly anything at noon, amber low from the right at dusk, a cool pool of moonlight at night.
            // Softer here than on paper, as the water already has its own sky in it.
            light?.let { drawRect(it) }
        }
    }
}

/**
 * The phone's lean, felt as a change from how it is usually held (a slow average of the accelerometer is taken
 * away, as on the 功過格's page): tipped, the water runs a little downhill and what swims turns with it; a shake rings
 * it. No permission is needed, and it listens only while the page is on the screen.
 */
@Composable
private fun FeelTheWater(stage: PondStage) {
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.lifecycle.compose.LifecycleResumeEffect(stage) {
        val manager = context.getSystemService(android.content.Context.SENSOR_SERVICE) as? android.hardware.SensorManager
        val sensor = manager?.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)
        val listener = object : android.hardware.SensorEventListener {
            private var baseX = 0f
            private var baseY = 0f
            private var lastAt = 0L

            override fun onSensorChanged(e: android.hardware.SensorEvent) {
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
                val keep = min(1f, dt / TILT_SETTLES)
                baseX += (x - baseX) * keep
                baseY += (y - baseY) * keep
                stage.feel(-(x - baseX), y - baseY, dt)
            }

            override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) manager.registerListener(listener, sensor, android.hardware.SensorManager.SENSOR_DELAY_GAME)
        onPauseOrDispose { manager?.unregisterListener(listener) }
    }
}

/** How long a lean takes to become the usual way the phone is held, and so to be felt no more. */
private const val TILT_SETTLES = 2.5f

/**
 * What is left today, drawn as itself under the pail or the jar: a small pail for each pail still to come, a small
 * jar for each handful, at most [MAX_LEFT] (more simply stand as six).
 */
private fun DrawScope.drawLeft(art: PondArt, sprite: Sprite, small: Float, x: Float, y: Float, left: Int) {
    val n = left.coerceIn(0, MAX_LEFT)
    if (n == 0) return
    val unit = art.scale
    val gap = 21f
    val from = x - gap * (n - 1) / 2f
    for (k in 0 until n) piece(sprite, unit, from + k * gap, y, wide = small, tall = small)
}

private const val MAX_LEFT = 6
private const val PAIL_SMALL = 0.2f

/**
 * The pond as a small still picture of itself, for the shop: [place]'s water with [fish] under its leaves, as
 * [kept] writes them, laid where they always lie. Nothing to touch.
 */
@Composable
internal fun PondStill(modifier: Modifier = Modifier, place: Place = Place.Pond, fish: String = STILL_FISH, month: Int = 7, hour: Int = 12) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current.density
        val zoom = maxWidth.value / STILL_SIZE
        val stage = remember(place, fish, month, hour) {
            PondStage(Random(7)).also {
                it.resize(STILL_SIZE, STILL_SIZE, 0f)
                it.setScene(place, month = month, hour = hour)
                it.setGoods(PondGoods.FISH.toSet())
                it.holdStill(true)
                // Each as grown as its days have made it, and near the top, where a small picture shows it clearly.
                it.setToday(java.time.LocalDate.now().toEpochDay())
                it.restore(fish)
                STILL_PLACES.forEachIndexed { i, p ->
                    val f = it.fish.getOrNull(i) ?: return@forEachIndexed
                    f.x = p[0]
                    f.y = p[1]
                    f.heading = p[2]
                    f.bend = p[3]
                }
                for (f in it.fish) f.depth = STILL_DEPTH
            }
        }
        val key = StillKey(place, density * zoom, dark, stage.season)
        // Kept once painted, and painted ahead where a page knows it will show them (`warmStills`), so a small water
        // is there with what holds it instead of coming in after.
        val art by produceState(StillArtCache.get(key), key, stage) {
            val leaves = stage.leaves
            value = StillArtCache.of(key) { PondArt(STILL_SIZE, STILL_SIZE, 0f, key.scale, dark, leaves, place, stage.season) }
        }
        // A small water lies in the same hour's light as the whole page does, its creatures lit from where it stands.
        val at = remember(hour, dark) { hourLight(hour * 60, dark).let { it.copy(strength = it.strength * POND_LIGHT) } }
        val shapes = remember { ArrayList<FishShape>() }
        val pailWater = remember { Path() }
        Canvas(Modifier.fillMaxSize()) {
            val a = art ?: return@Canvas
            drawPond(stage, a, shapes, pailWater, null, lightFrom = lightOf(at.x, at.y))
            paintHourLight(at)
        }
    }
}

private const val STILL_DEPTH = 0.1f

internal const val STILL_FISH = "r:3:120,k:11:130,g:5:100,a:8:95"

/** What a small still water's painting is made from (its fish are drawn over it, so they are not in it). */
internal data class StillKey(val place: Place, val scale: Float, val dark: Boolean, val season: Season)

/** The small waters painted so far, the most recent kept: a page's handful of them, and the map's. */
internal object StillArtCache {
    fun clear() = synchronized(kept) { kept.clear() }

    private val kept = object : LinkedHashMap<StillKey, PondArt>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<StillKey, PondArt>?) = size > KEEP
    }

    fun get(key: StillKey): PondArt? = synchronized(kept) { kept[key] }

    suspend fun of(key: StillKey, paint: () -> PondArt): PondArt =
        get(key) ?: withContext(Dispatchers.Default) { paint() }.also { synchronized(kept) { kept[key] = it } }

    private const val KEEP = 24
}

/** Paints, ahead, the small waters of [places] at [size] as `PondStill` will show them (no month or hour given). */
internal suspend fun warmStills(places: Collection<Place>, size: Float, density: Float, dark: Boolean) {
    for (place in places) {
        val stage = PondStage(Random(7)).also {
            it.resize(STILL_SIZE, STILL_SIZE, 0f)
            it.setScene(place, month = 7, hour = 12)
        }
        val key = StillKey(place, density * size / STILL_SIZE, dark, stage.season)
        StillArtCache.of(key) { PondArt(STILL_SIZE, STILL_SIZE, 0f, key.scale, dark, stage.leaves, place, stage.season) }
    }
}
private const val STILL_SIZE = 250f
private val STILL_PLACES = listOf(
    floatArrayOf(138f, 84f, -2.5f, 0.35f),
    floatArrayOf(112f, 136f, -0.5f, -0.3f),
    floatArrayOf(168f, 158f, -1.9f, 0.2f),
    floatArrayOf(122f, 206f, 0.4f, 0.25f),
)

private const val SLOP = 10f
private const val HOLD_MS = 320L
private const val PAIL_HOLD_MS = 520L
private const val CARRY_ABOVE = 46f

/** How long a pinch carried from the jar is held still over the water before it stays on the fingertip. */
private const val HAND_REST_MS = 450L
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

private val FOOD = Color(GRAIN)

/* Strokes drawn every frame, made once (a frame with nothing new in it allocates nothing). */
private val STROKE_05 = Stroke(0.5f)
private val STROKE_06 = Stroke(0.6f)
private val STROKE_09 = Stroke(0.9f)
private val STROKE_1 = Stroke(1f)
private val STROKE_16 = Stroke(1.6f)
private val STROKE_5 = Stroke(5f)
private val ROUND_08 = Stroke(0.8f, cap = StrokeCap.Round)
private val ROUND_12 = Stroke(1.2f, cap = StrokeCap.Round)
private val ROUND_22 = Stroke(2.2f, cap = StrokeCap.Round)
private val SIDES = floatArrayOf(-1f, 1f)

/** How much the stall or the boat gives under a finger. */
private const val PRESS_GIVE = 0.94f
private val FOOD_LIGHT = Color(GRAIN_LIGHT)

private fun DrawScope.drawPond(
    stage: PondStage,
    art: PondArt,
    shapes: ArrayList<FishShape>,
    pailWater: Path,
    pinch: Offset?,
    worn: Float = 0f,
    /** Which way the page's light comes from this hour: the creatures' shaded sides follow it. */
    lightFrom: Float = -2.36f,
    /** The handfuls left today, which the jar shows by how much food is in it. */
    feeds: Int = PondDay.FREE,
) {
    val unit = art.scale
    val t = art.fishTones
    t.lightFrom = lightFrom
    drawImage(art.backdrop)
    if (stage.place == Place.Sea) drawSea(stage, art, unit)
    if (!stage.night && stage.rain < 0.95f) drawDapple(stage, art, unit)
    // The stone out of the water, which what swims goes round and a turtle climbs onto.
    stage.stone?.let { st -> art.stone?.let { piece(it, unit, st.x, st.y) } }

    val fish = stage.fish
    val blend = stage.blend
    scale(unit, unit, Offset.Zero) {
        // Where a snail has crept, a faint shining way over the bed, fading.
        for (m in stage.marks) {
            val a = 1f - m.age / MARK_SECONDS
            drawCircle(art.tones.shine, 1.5f, Offset(m.x, m.y), alpha = 0.55f * a)
            drawCircle(art.tones.waterLine, 1.6f, Offset(m.x, m.y), alpha = 0.12f * a)
        }
        // What keeps to the bed first, under everything that swims: snails, and whatever lies still.
        for (i in fish.indices) {
            val f = fish[i]
            if (f.where != Where.Water || f.kind != Kind.Snail || !seen(f, stage.width)) continue
            drawCreature(f, shapeAt(shapes, i), t, f.length, f.x, f.y, f.fade, 0f, blend = blend)
        }
        // A spring's bubbles rising from the bed, under what swims.
        if (stage.bubbles.isNotEmpty() || stage.sign == Sign.Spring) drawBubbles(stage, art.tones)
        // Then what swims, the deep ones first, so that one coming up passes over one below. Those out past the screen's
        // sides, in the rest of the water, are not drawn; with very many in sight, the deeper are drawn plainly.
        // (The [FULL_MOST] nearest the top are drawn whole, and any not far down; the rest plainly.)
        var inSight = 0
        for (f in fish) {
            if ((f.where != Where.Water && f.where != Where.Leaving) || !f.kind.finned || !seen(f, stage.width)) continue
            if (inSight < depths.size) depths[inSight] = f.depth
            inSight++
        }
        val plainFrom = if (inSight <= FULL_MOST) PLAIN_DEPTH else {
            val n = min(inSight, depths.size)
            java.util.Arrays.sort(depths, 0, n)
            min(PLAIN_DEPTH, depths[FULL_MOST - 1] + 0.0001f)
        }
        for (pass in 0..1) for (i in fish.indices) {
            val f = fish[i]
            if ((f.where != Where.Water && f.where != Where.Leaving) || f.kind == Kind.Snail) continue
            if ((f.depth >= DEEP_FIRST) != (pass == 0)) continue
            if (!seen(f, stage.width)) continue
            drawCreature(f, shapeAt(shapes, i), t, f.length, f.x, f.y, f.fade, 0.34f, blend = blend, plain = f.kind.finned && f.depth >= plainFrom)
        }
        // Duckweed floating on the top, over what swims.
        if (stage.duckweed.isNotEmpty()) drawDuckweed(stage, art.tones)
        // Once ever, the fingertip showing what a finger can do on the water: a soft pale round, resting, then drawn.
        if (stage.guideShown > 0f) {
            val g = Offset(stage.guideX, stage.guideY)
            drawCircle(art.tones.shine, 12f, g, alpha = 0.5f * stage.guideShown)
            drawCircle(art.tones.line, 12f, g, alpha = 0.22f * stage.guideShown, style = STROKE_1)
        }
        // Food floating, soaking away at the last.
        for (p in stage.pellets) {
            if (!p.shown) continue
            val fade = ((40f - p.age) / 6f).coerceIn(0f, 1f)
            drawCircle(FOOD, 2.3f, Offset(p.x, p.y), alpha = 0.95f * fade)
            drawCircle(FOOD_LIGHT, 0.85f, Offset(p.x - 0.75f, p.y - 0.8f), alpha = 0.9f * fade)
            drawCircle(art.tones.line, 2.3f, Offset(p.x, p.y), alpha = 0.4f * fade, style = STROKE_06)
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
                size = Size((radius - 2f) * 2f, (radius - 2f) * 2f),
                alpha = 0.8f * fade, style = ROUND_12,
            )
        }
        // The sky in the water: clouds drifting over by day (rose at dawn, amber at evening), stars at night.
        drawSky(stage, art)
        // Geese passing high over, seen in the water; a rainbow after a shower lying on it.
        drawGeese(stage, art.tones)
        drawRainbow(stage, art.tones)
        // A shower passing: the water a little greyer under it.
        if (stage.rain > 0f) drawRect(RAIN_GREY, size = Size(stage.width, stage.waterFoot), alpha = RAIN_DIMS * stage.rain * (if (art.dark) 0.5f else 1f))
        if (stage.ice > 0f) drawIce(stage, art)
    }

    // What lies on the water, over the fish.
    val leaves = stage.leaves
    for (i in leaves.indices) {
        val l = leaves[i]
        val sprite = art.leaves.getOrNull(i) ?: continue
        piece(sprite, unit, l.x, l.y, turn = l.rock * 5f, wide = 1f + l.rock * 0.05f, tall = 1f - l.rock * 0.05f)
    }
    for (l in leaves) {
        val bloom = art.blooms[l.bloom] ?: continue
        piece(bloom, unit, l.x + l.rx * 0.72f, l.y - l.ry * 0.2f, turn = l.rock * 3f)
    }
    scale(unit, unit, Offset.Zero) {
        // A drop of water in a leaf's cup, rolling as it is tipped.
        for (l in leaves) {
            if (!l.hasDrop) continue
            val c = Offset(l.x + l.dropX, l.y + l.dropY)
            drawCircle(art.tones.leafShadow, 3.6f, c + Offset(0.9f, 1.4f), alpha = 0.45f)
            drawCircle(art.tones.water(0xFFE9F4F2), 3.3f, c, alpha = 0.9f)
            drawCircle(art.tones.waterLine, 3.3f, c, alpha = 0.75f, style = STROKE_06)
            drawCircle(art.tones.shine, 1.1f, c + Offset(-1.1f, -1.1f), alpha = 0.95f)
        }
        // The frog: on its leaf, in the air with its shadow on the water below it, or coming up onto a leaf.
        stage.frog?.let { f ->
            if (f.doing == FrogDoing.Under) return@let
            val leaping = f.doing == FrogDoing.Leaping
            if (leaping) drawOval(art.tones.leafShadow, Offset(f.x - 9f, f.y - 5f), Size(18f, 10f), alpha = 0.35f)
            drawFrog(f.x, f.y - f.lift, f.heading, 1f + f.lift / 90f, sin(stage.time * 3.1f), leaping, art.fishTones, f.shown, f.croak)
        }
    }
    for (f in stage.floaters) {
        val sprite = if (f.autumn) art.fallenLeaf else art.petal
        // Coming down from above it is a little larger, and its shadow lies apart from it.
        val grown = 1f + f.fall * 0.8f
        piece(sprite, unit, f.x, f.y - f.fall * 60f, turn = f.rot * 57.3f, wide = grown, tall = grown, alpha = f.fade)
    }
    // The boat moored at the edge, riding the water and leaning with the phone, under the hour's light as the water is;
    // it gives a little under a finger.
    if (stage.bank > 0f) {
        val give = if (stage.pressing == OnBank.Boat) PRESS_GIVE else 1f
        piece(art.boat, unit, stage.boatX, stage.boatY + stage.boatBob, turn = stage.boatTurn, wide = give, tall = give)
    }
    // The reeds at the water's edge, each swaying from its foot at its own pace, and further when shaken.
    val reeds = stage.reeds
    for (i in reeds.indices) {
        val r = reeds[i]
        val sprite = art.reeds.getOrNull(i) ?: continue
        val sway = sin(stage.time * (0.7f + 0.13f * r.seed) + r.seed * 2.1f) * 1.3f + sin(stage.time * 1.9f + r.seed) * 0.4f
        piece(sprite, unit, r.x, r.y, turn = sway + r.rock * 9f)
    }
    // The dragonfly, only where its reeds are drawn (not in a still picture of the place).
    if (art.reeds.isNotEmpty()) stage.dragonfly?.let { drawDragonfly(stage, it, art, unit) }
    // Swallows over everything, their shadows on the water.
    if (stage.swallows.isNotEmpty()) scale(unit, unit, Offset.Zero) { drawSwallows(stage, art.tones) }

    // The hour: mist at dawn, and at night the dark on the water with the moon in it.
    if (stage.dawn) drawMist(stage, art, unit)
    if (stage.night) drawMoon(stage, art, unit)
    if (stage.fireflies.isNotEmpty()) drawFireflies(stage, unit)
    if (stage.place == Place.Jewel) drawGlints(stage, art, unit)

    if (stage.bank <= 0f) return
    // The market's stall, swaying a moment on its feet on the first opening of all and once as today's given pails
    // are done; it gives a little under a finger.
    val stallTurn = if (stage.stallNudge > 0f) sin(stage.time * 7.5f) * 4f * stage.stallNudge * stage.stallNudge else 0f
    val stallGive = if (stage.pressing == OnBank.Stall) PRESS_GIVE else 1f
    piece(if (stage.night) art.stallNight else art.stall, unit, stage.stallX, stage.stallY, turn = stallTurn, wide = stallGive, tall = stallGive)
    // Set down at rest once today's given pails are used and it is empty: turned over on the bank, as a pail is left
    // when the day's work is done, lifted a little and flipped as it goes; turned back up as the next comes.
    val lean = stage.pailLean
    val nod = if (stage.pailNudge > 0f) sin(stage.time * 14f) * 7f * stage.pailNudge else 0f
    if (lean > 0f) {
        val flat = abs(cos(lean * PI.toFloat())).coerceAtLeast(0.06f)
        val sprite = if (lean < 0.5f) art.pail else art.pailOver
        piece(sprite, unit, stage.pailX, stage.pailY - sin(lean * PI.toFloat()) * 6f, turn = nod, tall = flat)
    } else {
        piece(art.pail, unit, stage.pailX, stage.pailY, turn = nod)
    }
    // Its wood darkened and smoothed where hands have held it, the more it has let go (gone as it is turned over).
    val handled = worn * (1f - lean * 4f).coerceAtLeast(0f)
    if (handled > 0f) scale(unit, unit, Offset.Zero) {
        val c = Offset(stage.pailX, stage.pailY)
        val r = (PondArt.PAIL_WATER + PondStage.PAIL_RADIUS) / 2f
        drawCircle(HANDLED_WOOD, r, c, alpha = handled * (if (art.dark) 0.18f else 0.3f), style = Stroke(PondStage.PAIL_RADIUS - PondArt.PAIL_WATER - 1.5f))
        drawArc(
            art.tones.shine, 200f, 80f, false,
            topLeft = c - Offset(r, r), size = Size(r * 2f, r * 2f),
            alpha = handled * 0.35f, style = ROUND_22,
        )
    }
    // Rocking a moment when it is first shown, to say it can be touched.
    piece(art.jarHolding(feeds), unit, stage.jarX, stage.jarY, turn = if (stage.jarNudge > 0f) sin(stage.time * 19f) * 10f * stage.jarNudge else 0f)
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
                    val x = stage.pailX + cos(round) * reach
                    val y = stage.pailY + sin(round) * reach
                    val heading = round + PI.toFloat() / 2f
                    val shape = shapeAt(shapes, i)
                    val length = f.length * PAIL_FISH
                    when (f.kind) {
                        Kind.Turtle, Kind.SeaTurtle -> drawTurtle(x, y, heading, length, stage.time * 4f + k, true, t, 1f, 0.3f, sea = f.kind == Kind.SeaTurtle)
                        Kind.Snail -> drawSnail(x, y, heading, length, stage.time, true, t, 1f)
                        else -> {
                            shape.set(x, y, heading, length, stage.time * 5f + k * 1.7f, 0.6f, f.look)
                            drawFishShadow(shape, t, 2f, 0.3f)
                            drawFish(shape, f.look, f.seed, length, t, 1f)
                        }
                    }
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
                    withTransform({ translate(f.lift * 0.3f, f.lift) }) {
                        if (f.kind.finned) {
                            shape.set(f.x, f.y - f.lift, f.heading, f.length * grown, f.phase, f.bend, f.look)
                            drawFishShadow(shape, t, 4f, 0.22f)
                        }
                    }
                    drawCreature(f, shape, t, f.length * grown, f.x, f.y - f.lift, 1f, 0f, deep = false)
                }
                Where.Carried -> {
                    val shape = shapeAt(shapes, i)
                    val centre = Offset(f.x, f.y)
                    drawCircle(art.tones.shadow, HANDFUL + 1f, Offset(f.x + 3f, f.y + 9f), alpha = 0.12f)
                    drawCircle(art.tones.water(0xFFDCEBE9), HANDFUL, centre, alpha = 0.94f)
                    drawCircle(art.tones.waterLine, HANDFUL, centre, alpha = 0.9f, style = STROKE_16)
                    drawCreature(f, shape, t, f.length * 0.82f, f.x, f.y, 1f, 0f, deep = false)
                }
                else -> Unit
            }
        }
        // Food held on the fingertip over the water, a pellet fewer each time one is taken from it.
        if (stage.handLeft > 0) {
            for (k in 0 until stage.handLeft) {
                val a = TAU * k / stage.handLeft + 0.4f
                val r = if (stage.handLeft == 1) 0f else 3.6f
                paintGrain(art.tones, stage.handX + cos(a) * r, stage.handY + sin(a) * r, 2.4f)
            }
        }
        // A pinch of food between the fingers, on its way to the water.
        if (pinch != null) {
            for (k in 0 until 6) {
                val a = TAU * k / 6f
                // The same pellets as in the jar: lit from the upper left.
                paintGrain(art.tones, pinch.x + cos(a) * 4f, pinch.y + sin(a) * 4f, 2.5f)
            }
        }
    }
}

/** Two bands of mist going slowly across the water at dawn. */
private fun DrawScope.drawMist(stage: PondStage, art: PondArt, unit: Float) {
    scale(unit, unit, Offset.Zero) {
        val foot = stage.waterFoot
        val w = stage.width
        for (k in 0..1) {
            val x = ((stage.time * (4f + k * 2f) + k * w * 0.5f) % (w * 1.6f)) - w * 0.3f
            val y = foot * (0.3f + k * 0.35f)
            drawOval(art.tones.shine, Offset(x - w * 0.5f, y - 26f), Size(w, 52f), alpha = if (art.tones.dark) 0.06f else 0.32f)
            drawOval(art.tones.shine, Offset(x - w * 0.3f, y - 14f), Size(w * 0.6f, 28f), alpha = if (art.tones.dark) 0.05f else 0.28f)
        }
    }
}

/** Night on the water: a little dark over it, and the moon's light broken on its surface. */
private fun DrawScope.drawMoon(stage: PondStage, art: PondArt, unit: Float) {
    scale(unit, unit, Offset.Zero) {
        val foot = stage.waterFoot
        val w = stage.width
        if (!art.tones.dark) drawRect(Color(0xFF203040), size = Size(w, foot), alpha = 0.16f)
        val cx = w * 0.7f
        val cy = foot * 0.22f
        val moon = Color(0xFFF6EFD6)
        // A ring reaching it breaks the reflection into pieces that sway apart, and it comes together again as the
        // water stills.
        var stir = 0f
        for (r in stage.ripples) {
            if (!r.shown) continue
            val reach = MOON_REACH + r.reach
            val d = kotlin.math.hypot(r.x - cx, r.y - cy)
            if (d < reach) stir = max(stir, (1f - r.progress) * (1f - d / reach))
        }
        stir = stir.coerceIn(0f, 1f)
        drawCircle(moon, 30f, Offset(cx, cy), alpha = 0.18f * (1f - 0.5f * stir))
        drawCircle(moon, 18f, Offset(cx, cy), alpha = 0.55f * (1f - 0.75f * stir))
        // The reflection trembles a little, in thin bands; broken, more and quicker, each its own way.
        for (k in -4..4) {
            val y = cy + k * 6f + sin(stage.time * 5f + k * 2f) * 3f * stir
            val sway = sin(stage.time * (1.3f + 6f * stir) + k * 1.7f) * (3f + 16f * stir)
            val half = (22f - kotlin.math.abs(k) * 4f).coerceAtLeast(4f) * (1f - 0.35f * stir)
            drawLine(moon, Offset(cx - half + sway, y), Offset(cx + half + sway, y), 1.4f + 0.6f * stir, StrokeCap.Round, alpha = 0.35f + 0.15f * stir)
        }
    }
}

/**
 * The sea moving: the swell rolling in toward the shore in long low lines, fading as it comes, and the last of each
 * wave running up over the sand, foam at its edge, and drawing back. One wave every [WAVE_SECONDS]; still under
 * "remove animations", as the stage's time then stands.
 */
private fun DrawScope.drawSea(stage: PondStage, art: PondArt, unit: Float) {
    val t = art.tones
    val foot = stage.waterFoot
    val w = stage.width
    val time = stage.time
    scale(unit, unit, Offset.Zero) {
        // The swell: three lines coming in, each born far out and gone at the shore.
        for (k in 0 until 3) {
            val u = ((time / SWELL_SECONDS + k / 3f) % 1f)
            val y = foot - 190f + u * 175f
            val fade = sin(u * PI.toFloat())
            val x0 = w * (0.08f + 0.27f * k)
            val len = w * 0.55f
            art.swell.rewind()
            for (i in 0..24) {
                val v = i / 24f
                val x = x0 + len * v
                val yy = y - sin(v * PI.toFloat()) * (2f + u * 3f)
                if (i == 0) art.swell.moveTo(x, yy) else art.swell.lineTo(x, yy)
            }
            drawPath(art.swell, t.waterLine, alpha = 0.5f * fade, style = Stroke(1.3f + u * 0.6f, cap = StrokeCap.Round))
        }
        // The wash: quick up the sand, slow back.
        val p = (time / WAVE_SECONDS) % 1f
        val reach = if (p < 0.3f) 1f - (1f - p / 0.3f).let { it * it } else (1f - (p - 0.3f) / 0.7f).let { it * it * (3f - 2f * it) }
        val run = 4f + reach * 30f
        art.swash.rewind()
        art.swash.moveTo(-10f, foot - 6f)
        art.swash.lineTo(w + 10f, foot - 6f)
        for (i in 24 downTo 0) {
            val v = i / 24f
            val x = -10f + (w + 20f) * v
            art.swash.lineTo(x, foot + run + sin(v * 9f + p * 2f) * 3f + sin(v * 23f) * 1.2f)
        }
        art.swash.close()
        drawPath(art.swash, t.water(0xFFD7E6DF), alpha = 0.7f)
        // Its foam edge, brightest as it runs up.
        art.swell.rewind()
        for (i in 0..24) {
            val v = i / 24f
            val x = -10f + (w + 20f) * v
            val y = foot + run + sin(v * 9f + p * 2f) * 3f + sin(v * 23f) * 1.2f
            if (i == 0) art.swell.moveTo(x, y) else art.swell.lineTo(x, y)
        }
        drawPath(art.swell, t.shine, alpha = 0.55f + 0.35f * reach, style = ROUND_22)
        drawPath(art.swell, t.line, alpha = 0.18f, style = ROUND_08)
    }
}

/**
 * Sunlight through the water by day: a few soft pale patches on the bed, drifting slowly and brightening and dimming
 * as the surface moves, under the fish. Drawn as two ovals each, one inside the other, so that it has no hard edge.
 */
private fun DrawScope.drawDapple(stage: PondStage, art: PondArt, unit: Float) {
    val foot = stage.waterFoot
    val light = if (art.dark) 0.5f else 1f
    scale(unit, unit, Offset.Zero) {
        for (i in 0 until DAPPLES) {
            val bx = stage.width * (0.12f + 0.76f * ((i * 0.618f) % 1f))
            val by = foot * (0.12f + 0.7f * ((i * 0.382f + 0.21f) % 1f))
            val x = bx + sin(stage.time * 0.11f + i) * 26f
            val y = by + cos(stage.time * 0.08f + i * 1.7f) * 16f
            if (y > foot - 30f) continue
            val a = light * (1f - stage.rain) * (0.5f + 0.5f * sin(stage.time * 0.33f + i * 2.3f))
            val w = 58f + (i % 3) * 14f
            val h = w * 0.42f
            drawOval(DAPPLE, Offset(x - w / 2f, y - h / 2f), Size(w, h), alpha = 0.08f * a)
            drawOval(DAPPLE, Offset(x - w * 0.3f, y - h * 0.28f), Size(w * 0.6f, h * 0.56f), alpha = 0.1f * a)
        }
    }
}

/**
 * The dragonfly: resting it turns with its reed's sway at the reed's tip, its wings held flat; aloft its wings are a
 * blur and its shadow lies on the water below it. Seen from above, as the fish are.
 */
private fun DrawScope.drawDragonfly(stage: PondStage, d: Dragonfly, art: PondArt, unit: Float) {
    var x = d.x
    var y = d.y
    val resting = d.perch >= 0
    if (resting) {
        val r = stage.reeds.getOrNull(d.perch) ?: return
        val turn = (sin(stage.time * (0.7f + 0.13f * r.seed) + r.seed * 2.1f) * 1.3f + sin(stage.time * 1.9f + r.seed) * 0.4f + r.rock * 9f) * (PI.toFloat() / 180f)
        val dx = stage.reedTipX(d.perch) - r.x
        val dy = stage.reedTipY(d.perch) - r.y
        x = r.x + dx * cos(turn) - dy * sin(turn)
        y = r.y + dx * sin(turn) + dy * cos(turn)
    }
    val line = art.tones.line
    scale(unit, unit, Offset.Zero) {
        if (!resting) drawOval(line, Offset(x + 6f - 9f, y + 16f - 2.5f), Size(18f, 5f), alpha = 0.1f)
        withTransform({
            translate(x, y)
            rotate(d.heading * 180f / PI.toFloat(), Offset.Zero)
        }) {
            // Wings, two pairs from the thorax, flat at rest and a blur aloft.
            val beat = if (resting) 1f else 0.45f + 0.3f * sin(stage.time * 70f)
            for (side in SIDES) {
                for (w in 0..1) {
                    val at = if (w == 0) 3f else -1f
                    val long = if (w == 0) 13f else 12f
                    val tl = Offset(at - 2.6f, if (side < 0) -long else 0.5f)
                    val sz = Size(5.2f, long - 0.5f)
                    drawOval(WING, tl, sz, alpha = 0.6f * beat)
                    drawOval(line, tl, sz, alpha = 0.35f * beat, style = STROKE_05)
                }
            }
            // Its long body, thorax and the round head with its great eyes.
            drawLine(DRAGONFLY, Offset(-14f, 0f), Offset(1f, 0f), 2.2f, StrokeCap.Round)
            drawOval(DRAGONFLY, Offset(-1f, -2.2f), Size(6.5f, 4.4f))
            drawCircle(DRAGONFLY_EYE, 2.1f, Offset(6.6f, 0f))
            drawLine(line, Offset(-14f, 0f), Offset(1f, 0f), 0.4f, StrokeCap.Round, alpha = 0.5f)
        }
    }
}

/**
 * The thin ice of a winter's morning at the water's edges, left, right and along the bank: pale, its inner edge a
 * clear line, thinning as it melts; and where a finger tapped it, the cracks spreading out from the tap.
 */
private fun DrawScope.drawIce(stage: PondStage, art: PondArt) {
    val foot = stage.waterFoot
    val w = stage.width
    val path = art.icePath
    path.rewind()
    // Left edge, then right, then along the bank, each closed on its own side.
    path.moveTo(0f, 0f)
    var y = 0f
    while (y <= foot) {
        path.lineTo(stage.iceReach(y, 0), y)
        y += ICE_STEP
    }
    path.lineTo(0f, foot)
    path.close()
    path.moveTo(w, 0f)
    y = 0f
    while (y <= foot) {
        path.lineTo(w - stage.iceReach(y, 1), y)
        y += ICE_STEP
    }
    path.lineTo(w, foot)
    path.close()
    path.moveTo(0f, foot)
    var x = 0f
    while (x <= w) {
        path.lineTo(x, foot - stage.iceReach(x, 2))
        x += ICE_STEP
    }
    path.lineTo(w, foot)
    path.close()
    val a = min(1f, stage.ice * 1.6f)
    drawPath(path, ICE, alpha = (if (art.dark) 0.22f else 0.5f) * a)
    drawPath(path, art.tones.shine, alpha = (if (art.dark) 0.06f else 0.25f) * a, style = STROKE_5)
    drawPath(path, art.tones.waterLine, alpha = 0.7f * a, style = STROKE_09)
    for (c in stage.cracks) {
        for (k in 0 until 5) {
            val turn = k * 1.26f + chance(c.seed, k) * 0.8f
            val len = (10f + 14f * chance(c.seed, 10 + k)) * c.age
            val bx = c.x + cos(turn) * len * 0.55f
            val by = c.y + sin(turn) * len * 0.55f
            val kink = turn + (chance(c.seed, 20 + k) - 0.5f) * 0.9f
            drawLine(art.tones.line, Offset(c.x, c.y), Offset(bx, by), 0.8f, StrokeCap.Round, alpha = 0.55f * a)
            drawLine(art.tones.line, Offset(bx, by), Offset(bx + cos(kink) * len * 0.45f, by + sin(kink) * len * 0.45f), 0.6f, StrokeCap.Round, alpha = 0.45f * a)
            drawLine(art.tones.shine, Offset(c.x + 0.8f, c.y + 0.8f), Offset(bx + 0.8f, by + 0.8f), 0.8f, StrokeCap.Round, alpha = 0.5f * a)
        }
    }
}

/** Fireflies of a summer night, each a small light coming and going in its own time, with a soft glow round it. */
private fun DrawScope.drawFireflies(stage: PondStage, unit: Float) {
    scale(unit, unit, Offset.Zero) {
        for (f in stage.fireflies) {
            // Never quite out: a low glow, brightening now and then in its own time.
            val on = 0.5f + 0.5f * sin(stage.time * (1.1f + f.seed * 0.9f) + f.seed * 9f)
            val glow = 0.25f + 0.75f * on * on
            drawCircle(FIREFLY, 13f, Offset(f.x, f.y), alpha = 0.22f * glow)
            drawCircle(FIREFLY, 5.5f, Offset(f.x, f.y), alpha = 0.5f * glow)
            drawCircle(FIREFLY_CORE, 1.8f, Offset(f.x, f.y), alpha = glow)
        }
    }
}

/**
 * The sky seen in the water: by day a few soft clouds drifting slowly over, rose at dawn and amber in the evening,
 * fewer and greyer in rain; at night a few stars, twinkling, with the moon. Pale, so that it lies on the water and
 * not over it.
 */
private fun DrawScope.drawSky(stage: PondStage, art: PondArt) {
    val w = stage.width
    val foot = stage.waterFoot
    if (stage.night) {
        if (stage.rain > 0.3f) return
        for (i in 0 until STARS) {
            val x = w * ((i * 0.618f + 0.11f) % 1f)
            val y = foot * (0.06f + 0.8f * ((i * 0.381f + 0.27f) % 1f))
            val tw = 0.5f + 0.5f * sin(stage.time * (0.8f + (i % 4) * 0.35f) + i * 2.1f)
            drawCircle(STAR, 0.8f + (i % 3) * 0.3f, Offset(x, y), alpha = 0.45f * tw * (1f - stage.rain))
        }
        return
    }
    if (stage.place == Place.Jewel) return
    val tint = when {
        stage.dawn -> DAWN_CLOUD
        stage.dusk -> DUSK_CLOUD
        stage.rain > 0.2f -> RAIN_GREY
        else -> art.tones.shine
    }
    val a = (if (art.dark) 0.04f else 0.14f) * (1f - 0.5f * stage.rain)
    for (k in 0 until 3) {
        val cw = w * (0.42f + 0.1f * k)
        val x = ((stage.time * (2.6f + k * 1.1f) + k * w * 0.62f) % (w + cw * 2f)) - cw
        val y = foot * (0.2f + 0.28f * k)
        drawOval(tint, Offset(x - cw / 2f, y - 13f), Size(cw, 26f), alpha = a)
        drawOval(tint, Offset(x - cw * 0.3f, y - 22f), Size(cw * 0.5f, 26f), alpha = a * 0.8f)
        drawOval(tint, Offset(x + cw * 0.05f, y - 6f), Size(cw * 0.4f, 18f), alpha = a * 0.7f)
    }
}

private const val STARS = 14
private val STAR = Color(0xFFF6EFD6)
private val DAWN_CLOUD = Color(0xFFF6D6CC)
private val DUSK_CLOUD = Color(0xFFF2D3A2)
private val HANDLED_WOOD = Color(0xFF5A3B22)
private const val DEEP_FIRST = 0.5f
private const val MOON_REACH = 70f
private const val ICE_STEP = 12f
private const val RAIN_DIMS = 0.1f
private val RAIN_GREY = Color(0xFF5E7480)
private val ICE = Color(0xFFEFF5F6)
private val FIREFLY = Color(0xFFD9F27A)
private val FIREFLY_CORE = Color(0xFFF7FFD6)

private const val DAPPLES = 6
private val DAPPLE = Color(0xFFFFFBEA)
private val WING = Color(0xFFF2F6F4)
private val DRAGONFLY = Color(0xFFC0482F)
private val DRAGONFLY_EYE = Color(0xFF8E2F22)

/** The 七寶池's gold sand glinting, a grain here and there for a moment, by day and night alike. */
private fun DrawScope.drawGlints(stage: PondStage, art: PondArt, unit: Float) {
    val g = art.glints
    scale(unit, unit, Offset.Zero) {
        for (i in 0 until PondArt.GLINTS) {
            val x = g[i * 3]
            val y = g[i * 3 + 1]
            if (y >= stage.waterFoot - 10f) continue
            val s = sin(stage.time * 0.9f + g[i * 3 + 2] * 3f)
            if (s <= 0.6f) continue
            val a = ((s - 0.6f) / 0.4f)
            val r = 1.5f + 3.5f * a
            drawLine(GLINT, Offset(x - r, y), Offset(x + r, y), 1f, StrokeCap.Round, alpha = a)
            drawLine(GLINT, Offset(x, y - r), Offset(x, y + r), 1f, StrokeCap.Round, alpha = a)
            drawCircle(GLINT, 1.3f, Offset(x, y), alpha = a)
        }
    }
}

private val GLINT = Color(0xFFFFF4CF)
private const val WAVE_SECONDS = 7f
private const val SWELL_SECONDS = 11f

private const val PAIL_FISH = 0.62f
private const val HANDFUL = 30f


/** What the pond's large painting is made from: the same key gives the same painting. */
internal data class ArtKey(
    val width: Float,
    val height: Float,
    val bank: Float,
    val density: Float,
    val dark: Boolean,
    val place: Place,
    val season: Season,
)

/**
 * The pond's last large painting, kept so that opening the pond again, or opening it out of its tile on the 功課 page,
 * finds its water ready instead of a moment of bare paper. One painting only, as one pond is open at a time.
 */
internal object PondArtCache {
    @Volatile private var kept: Pair<ArtKey, PondArt>? = null

    fun clear() {
        kept = null
    }

    /**
     * Once, the first time the pond is painted: when the app goes out of sight or the phone runs short, the pond's kept
     * pictures (the whole water, some 10 MB, and the small waters of the map and the cards) are let go; the next opening
     * paints them again, in a few tens of milliseconds.
     */
    private var listening = false

    fun letGoWhenAsked(context: android.content.Context) {
        if (listening) return
        listening = true
        context.applicationContext.registerComponentCallbacks(object : android.content.ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                @Suppress("DEPRECATION")
                if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
                    clear()
                    StillArtCache.clear()
                }
            }

            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                clear()
                StillArtCache.clear()
            }
        })
    }

    fun get(key: ArtKey): PondArt? = kept?.takeIf { it.first == key }?.second

    suspend fun of(key: ArtKey, paint: () -> PondArt): PondArt =
        get(key) ?: withContext(Dispatchers.Default) { paint() }.also { kept = key to it }

    /** Paints [key]'s water ahead, as the page will lay it out, unless it is kept already. */
    suspend fun warm(key: ArtKey, month: Int, hour: Int) {
        if (get(key) != null) return
        val stage = PondStage(kotlin.random.Random(1))
        stage.resize(key.width, key.height, key.bank)
        stage.setScene(key.place, month, hour)
        of(key) { PondArt(key.width, key.height, key.bank, key.density, key.dark, stage.leaves, key.place, key.season, stage.reeds) }
    }
}

/**
 * Paints the pond's water at [place] ahead, at the size its page will have (the whole window, its bank over the
 * navigation bar), a little after the page asking for it has settled, so that nothing it shows waits for it.
 */
@Composable
internal fun WarmPond(place: Place) {
    val warm = rememberPondWarmer()
    LaunchedEffect(place, warm) {
        kotlinx.coroutines.delay(WARM_AFTER_MS)
        warm(place)
    }
}

/** Paints a place's water ahead at the pond page's size, as the map does before it folds back into the boat. */
@Composable
internal fun rememberPondWarmer(): suspend (Place) -> Unit {
    val window = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
    val density = LocalDensity.current.density
    val foot = androidx.compose.foundation.layout.WindowInsets.Companion.navigationBars.asPaddingValues().calculateBottomPadding()
    val dark = Lotus.colors.paper.luminance() < 0.5f
    return remember(window, density, foot, dark) {
        { place: Place ->
            if (window.width > 0 && window.height > 0) {
                val now = java.time.LocalDateTime.now()
                val key = ArtKey(window.width / density, window.height / density, PondStage.BANK + foot.value, density, dark, place, Season.of(now.monthValue))
                PondArtCache.warm(key, now.monthValue, now.hour)
            }
        }
    }
}

private const val WARM_AFTER_MS = 400L

/** How strong the hour's light is over the water, beside the 功過格's paper: softer, as the water has its own sky. */
private const val POND_LIGHT = 0.62f

/** How far an emptied pail leans over when it is set down at rest, in degrees. */

/** Whether any of [f] is over the screen, and not out in the water past its sides. */
private fun seen(f: Fish, width: Float): Boolean {
    val reach = f.length * 1.3f + 12f
    return f.x > -reach && f.x < width + reach
}

/** Drawn plainly from this deep; and, with more in sight, all but the [FULL_MOST] nearest the top. */
private const val PLAIN_DEPTH = 0.72f
private const val FULL_MOST = 14

/** The depths of those in sight, sorted to find the [FULL_MOST]th; drawing is on the main thread alone. */
private val depths = FloatArray(PondStage.ACTIVE_MOST + 32)
