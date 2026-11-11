package org.foyue.lotus.ui.lotus

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.LocalTime
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

/** The stage's pose for what the conversation is doing. */
internal fun poseOf(mood: LotusMood): LotusPose = when (mood) {
    LotusMood.Idle -> LotusPose.Idle
    LotusMood.Listening -> LotusPose.Listening
    LotusMood.Working -> LotusPose.Working
    LotusMood.Waiting -> LotusPose.Waiting
    LotusMood.Happy -> LotusPose.Happy
    LotusMood.Sorry -> LotusPose.Sorry
    LotusMood.Writing -> LotusPose.Writing
    LotusMood.Greeting -> LotusPose.Greeting
}

/**
 * Moves [stage] on while the page is on the screen, asking for frames only while something moves.
 * Under "remove animations", or where infinite animation is refused (a UI test), it arrives at once.
 */
private suspend fun driveStage(stage: LotusStage, animate: Boolean, lifecycle: Lifecycle, onTicks: () -> Unit, onFrame: () -> Unit) {
    stage.still = !animate || coroutineContext[InfiniteAnimationPolicy] != null
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
        var last = -1L
        while (isActive) {
            when {
                stage.still -> {
                    stage.advance(0f)
                    onFrame()
                    if (stage.wantsFrames) {
                        delay(16)
                        stage.skip(.016f)
                    } else {
                        stage.wakes.receive()
                    }
                }
                stage.wantsFrames -> withInfiniteAnimationFrameNanos { nanos ->
                    if (last >= 0L) stage.advance((nanos - last) / 1_000_000_000f)
                    last = nanos
                    onTicks()
                    onFrame()
                }
                else -> {
                    last = -1L
                    val from = System.nanoTime()
                    withTimeoutOrNull((stage.nextDue * 1000f).toLong()) { stage.wakes.receive() }
                    stage.skip((System.nanoTime() - from) / 1_000_000_000f)
                    stage.advance(1f / 60f)
                    onFrame()
                }
            }
        }
    }
}

/**
 * The small 蓮寶 of the bars, the side panel and the day's page: one child, kept for as long as the app runs, so that
 * changing tabs builds nothing and it is simply there, as it was. Only the main thread touches these.
 */
private val smallOne: LotusStage by lazy(LazyThreadSafetyMode.NONE) { LotusStage(frugal = true).also { it.arriveAt(minuteNow()) } }
private var smallDrawer: LotusPainter? = null

private fun smallPainter(art: LotusArt): LotusPainter = smallDrawer ?: LotusPainter(art).also { smallDrawer = it }

/** The stage drawn: the whole flower; with [small] the child on a flower drawn in, for a bar; or with [headOnly] the face alone. */
@Composable
internal fun LotusCanvas(
    stage: LotusStage,
    modifier: Modifier = Modifier,
    headOnly: Boolean = false,
    small: Boolean = false,
    onTicks: () -> Unit = {},
    place: ((Float, Float) -> LotusPlaced?)? = null,
) {
    val context = LocalContext.current
    val art by produceState(LotusArt.loaded) { value = LotusArt.load(context) }
    val animate = !rememberAnimationsOff()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val frame = remember { mutableLongStateOf(0L) }
    val ticksNow by rememberUpdatedState(onTicks)
    LaunchedEffect(stage, animate) {
        driveStage(stage, animate, lifecycle, onTicks = { ticksNow() }, onFrame = { frame.longValue++ })
    }
    val loadedArt = art
    val painter = remember(loadedArt) { loadedArt?.let { if (stage === smallOne) smallPainter(it) else LotusPainter(it) } }
    val fade = remember { BustFade() }
    Canvas(modifier) {
        // Read only here, so that a new frame redraws and recomposes nothing.
        frame.longValue
        val p = painter ?: return@Canvas
        drawContext.canvas.nativeCanvas.let { c ->
            when {
                place != null -> place(size.width, size.height)?.let { at ->
                    fade.draw(c, size.width, at.fadeFrom, at.fadeTo) { p.drawWhole(c, stage, at.frame, at.flower) }
                }
                headOnly -> p.drawHeadOnly(c, stage, size.width, size.height)
                small -> {
                    val side = minOf(size.width, size.height)
                    val top = (size.height - side) / 2f
                    fade.draw(c, size.width, top + side * BUST_FADE_FROM, top + side * BUST_FADE_TO) {
                        p.drawWhole(c, stage, LotusFrame.bust(size.width, size.height), SMALL_FLOWER)
                    }
                }
                else -> p.drawWhole(c, stage, LotusFrame.whole(size.width, size.height))
            }
        }
    }
}

/**
 * The small child's foot fading into the page, as a bust does: drawn in a layer as far down as [to] (below it
 * nothing), and from [from] to [to] faded out. Its paint and gradient are kept while the fade stands still.
 */
private class BustFade {
    private val paint = android.graphics.Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN) }
    private var from = Float.NaN
    private var to = Float.NaN

    fun draw(c: android.graphics.Canvas, width: Float, from: Float, to: Float, body: () -> Unit) {
        if (from == Float.MAX_VALUE) {
            body()
            return
        }
        val n = c.saveLayer(0f, 0f, width, to, null)
        body()
        if (from != this.from || to != this.to) {
            paint.shader = android.graphics.LinearGradient(0f, from, 0f, to, android.graphics.Color.BLACK, android.graphics.Color.TRANSPARENT, android.graphics.Shader.TileMode.CLAMP)
            this.from = from
            this.to = to
        }
        c.drawRect(0f, from, width, to, paint)
        c.restoreToCount(n)
    }
}

/** A window of its own over the whole app, on the page's own ground. */
@Composable
internal fun LotusWindow(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val dark = Lotus.colors.paper.luminance() < .5f
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = false),
    ) {
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                window.setDimAmount(0f)
                // A dialog's own bars are black unless told otherwise, and it is not edge to edge by itself.
                @Suppress("DEPRECATION")
                run {
                    window.statusBarColor = android.graphics.Color.TRANSPARENT
                    window.navigationBarColor = android.graphics.Color.TRANSPARENT
                }
                window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
                // Under the status bar and into the camera's corner too, so no band is left at the top.
                window.addFlags(
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) window.attributes = window.attributes.apply { fitInsetsTypes = 0 }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Lotus.colors.paper), content = { content() })
    }
}

/** Fingers on the page go to the stage, each answered by a small tick. Two drawn together bring the palms together. */
private fun Modifier.fingersOn(stage: LotusStage, tick: () -> Unit): Modifier = pointerInput(stage) {
    fun frame() = LotusFrame.whole(size.width.toFloat(), size.height.toFloat())
    awaitEachGesture {
        val first = awaitFirstDown()
        first.consume()
        val f = frame()
        stage.down(f.worldX(first.position.x), f.worldY(first.position.y))
        tick()
        var apart = 0f
        while (true) {
            val e = awaitPointerEvent()
            val c = e.changes.firstOrNull { it.id == first.id } ?: break
            c.consume()
            // Where the finger left the glass counts too: a quick flick has few moves.
            stage.move(f.worldX(c.position.x), f.worldY(c.position.y))
            if (!c.pressed) break
            val held = e.changes.filter { it.pressed }
            if (held.size >= 2) {
                val d = (held[0].position - held[1].position).getDistance()
                if (apart == 0f) apart = d
                if (d < apart * .72f) {
                    stage.joinPalms()
                    tick()
                    do {
                        val rest = awaitPointerEvent()
                        rest.changes.forEach { it.consume() }
                    } while (rest.changes.any { it.pressed })
                    break
                }
            } else {
                apart = 0f
            }
        }
        stage.up()
        tick()
    }
}

/** The lean of the phone goes to the stage, only while the page is on the screen. No permission is needed. */
@Composable
private fun FeelTheLean(stage: LotusStage) {
    val context = LocalContext.current
    LifecycleResumeEffect(stage) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val listener = object : SensorEventListener {
            private var smooth = 0f

            override fun onSensorChanged(e: SensorEvent) {
                smooth += (-e.values[0] / 5f - smooth) * .18f
                stage.feelTilt(smooth)
            }

            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onPauseOrDispose { manager?.unregisterListener(listener) }
    }
}

/**
 * 蓮寶's first appearance, once, on the first open of all, over the whole screen: the bud opens, the
 * child grows in the light of it, opens its eyes, and the page goes. A finger on the bud hurries it;
 * Back or, for TalkBack, the page's one action ends it. Later opens go straight to the app.
 */
@Composable
fun LotusBirth(onDone: () -> Unit) {
    val done by rememberUpdatedState(onDone)
    val stage = remember { LotusStage().also { it.beginBirth() } }
    val feel = LocalHapticFeedback.current
    LaunchedEffect(stage) {
        while (true) {
            delay(100)
            if (stage.still) {
                delay(900)
                break
            }
            if (stage.born && stage.quietFor > LEAVE_AFTER) break
        }
        done()
    }
    val description = stringResource(R.string.lotus_birth)
    val skip = stringResource(R.string.lotus_birth_skip)
    LotusWindow(onDismiss = { done() }) {
        val tick = {
            if (stage.drainTicks() > 0) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        LotusCanvas(
            stage,
            Modifier
                .fillMaxSize()
                .fingersOn(stage, tick)
                .semantics {
                    contentDescription = description
                    onClick(label = skip) {
                        done()
                        true
                    }
                },
            onTicks = tick,
        )
    }
}

/** What 蓮寶 wears, kept in settings. */
internal class LotusLookModel(private val c: AppContainer) : ViewModel() {
    /** Null until read. */
    val saved: StateFlow<LotusLook?> = c.settings.lotusLook.map { (bloom, bib) ->
        LotusLook(bloom ?: BLOOMS.first().key, bib ?: BIBS.first().key)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun keep(look: LotusLook) {
        c.appScope.launch { c.settings.setLotusLook(look.bloom, look.bib) }
    }
}

private fun minuteNow(): Int = LocalTime.now().let { it.hour * 60 + it.minute }

/** Today's own bib, if the lunar calendar says today has one. */
private fun holyBibToday(): String? = Lunar.of(LocalDate.now())?.takeUnless { it.leap }?.let { holyBibOf(it.month, it.day) }

/** The hour of the day and what is worn go to the stage. */
@Composable
private fun LotusDay(stage: LotusStage, look: LotusLook?) {
    val holy = remember { holyBibToday() }
    LaunchedEffect(stage) {
        while (true) {
            stage.setClock(minuteNow())
            delay(60_000)
        }
    }
    LaunchedEffect(stage, look) { look?.let { stage.wear(it, holy) } }
}

/**
 * 蓮寶 itself, over the whole screen: the flower opens round the child and everything answers a
 * finger or the phone's lean. There is nothing to read here. Only what it wears is kept: a finger across the
 * bib or the flower changes them.
 */
@Composable
fun LotusPage(mood: LotusMood, onPanel: () -> Unit, onClose: () -> Unit) {
    val vm = lotusViewModel(key = "lotus_look") { LotusLookModel(it) }
    val stage = remember {
        LotusStage().also { if (nightCloseOf(minuteNow()) >= 1f) it.beginAsleep() else it.beginOpening() }
    }
    val feel = LocalHapticFeedback.current
    SideEffect { stage.show(poseOf(mood)) }
    val label = stringResource(mood.label)
    val saved by vm.saved.collectAsState()
    val listening by LocalAppContainer.current.listenPlayer.state.collectAsState()
    SideEffect { stage.hearing = listening.playing }
    LotusDay(stage, saved)
    DisposableEffect(stage) {
        stage.onLook = { look -> vm.keep(look) }
        onDispose { stage.onLook = null }
    }
    val nextBibLabel = stringResource(R.string.lotus_action_next_bib)
    val nextBloomLabel = stringResource(R.string.lotus_action_next_bloom)
    val palmsLabel = stringResource(R.string.lotus_action_palms)
    val standLabel = stringResource(R.string.lotus_action_stand)
    val crossLabel = stringResource(R.string.lotus_action_cross)
    val sitLabel = stringResource(R.string.lotus_action_sit)
    LotusWindow(onDismiss = onClose) {
        BackHandler(onBack = onClose)
        FeelTheLean(stage)
        val tick = {
            if (stage.drainTicks() > 0) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
        LotusCanvas(
            stage,
            Modifier
                .fillMaxSize()
                .fingersOn(stage, tick)
                .semantics {
                    stateDescription = label
                    customActions = listOf(
                        CustomAccessibilityAction(nextBibLabel) { stage.nextBib(); true },
                        CustomAccessibilityAction(nextBloomLabel) { stage.nextBloom(); true },
                        CustomAccessibilityAction(palmsLabel) { stage.joinPalms(); true },
                        CustomAccessibilityAction(standLabel) { stage.standUp(); true },
                        CustomAccessibilityAction(crossLabel) { stage.crossLegs(); true },
                        CustomAccessibilityAction(sitLabel) { stage.sitDown(); true },
                    )
                },
            onTicks = tick,
        )
        Row(Modifier.fillMaxWidth().safeDrawingPadding(), horizontalArrangement = Arrangement.SpaceBetween) {
            TipIconButton(LotusIcons.ArrowLeft, stringResource(R.string.back), onClose, tint = Lotus.colors.inkSoft)
            // What 蓮寶 has waiting and has done, and 關於我, as from its small self in the bar.
            TipIconButton(LotusIcons.ClipboardList, stringResource(R.string.panel_open), onPanel, tint = Lotus.colors.inkSoft)
        }
    }
}

/** Palms together on the flower, a small still figure, as above the words of a dedication. */
@Composable
internal fun LotusPalms(modifier: Modifier = Modifier) {
    val vm = lotusViewModel(key = "lotus_look") { LotusLookModel(it) }
    val stage = remember { LotusStage(frugal = true).also { it.joinPalms(HOURS) } }
    val saved by vm.saved.collectAsState()
    LaunchedEffect(stage, saved) { saved?.let { stage.wear(it, null) } }
    LotusCanvas(stage, modifier)
}

/**
 * 蓮寶 whole on its flower, small and at rest, for a page with nothing on it yet: the one child, as it is at this hour
 * (asleep in the half-shut flower at night), wearing what it wears. With [still] its legs are crossed, as on the 功課 page.
 * It only blinks, and asks for no frame between.
 */
@Composable
fun LotusAtRest(modifier: Modifier = Modifier, still: Boolean = false) {
    val vm = lotusViewModel(key = "lotus_look") { LotusLookModel(it) }
    val stage = remember(still) {
        LotusStage(frugal = true).also {
            if (still) it.crossLegs()
            it.arriveAt(minuteNow())
        }
    }
    val saved by vm.saved.collectAsState()
    LaunchedEffect(stage, saved) { saved?.let { stage.wear(it, null) } }
    LotusCanvas(stage, modifier)
}

/** The big 蓮寶's size on the day's page. */
val LotusHeroWidth = 220.dp
val LotusHeroHeight = 176.dp

/**
 * The place of the big 蓮寶 on the day's page: only what a finger and TalkBack reach, scrolling with the page.
 * [LotusFlight] draws the child there. A tap opens [LotusPage], a long press the voice talk.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LotusHero(mood: LotusMood, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null, onOpen: () -> Unit) {
    val state = stringResource(mood.label)
    val open = stringResource(R.string.lotus_page_open)
    val talk = stringResource(R.string.lotus_talk)
    Box(
        modifier
            .size(LotusHeroWidth, LotusHeroHeight)
            .combinedClickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onClickLabel = open,
                onLongClickLabel = talk,
                onLongClick = onHold,
                onClick = onOpen,
            )
            .semantics { stateDescription = state },
    )
}

/** Where the day's 蓮寶 is: the top of its place on the page, and any way it is already gone towards the bar. */
class LotusAt(val heroTop: Float, val listTop: Float, val atLeast: Float = 0f)

/** How far towards the bar: nothing until its place on the page reaches the bar, all of it before the place has gone by. */
internal fun flightOf(heroTop: Float, listTop: Float, heroHeight: Float): Float =
    ((listTop - heroTop) / (heroHeight * FLIGHT_OVER)).coerceIn(0f, 1f)

private const val FLIGHT_OVER = .7f

/**
 * The frame between the big child on the page and the bust in the bar, its flower drawing in and its lower half fading
 * into the page on the way, so that what reaches the bar is the bust and nothing hangs below it.
 */
internal fun flightFrame(width: Float, heroWidth: Float, heroHeight: Float, heroTop: Float, barTop: Float, barSize: Float, gone: Float): LotusPlaced {
    val hero = LotusFrame.whole(heroWidth, heroHeight)
    val bar = LotusFrame.bust(barSize, barSize)
    val heroLeft = (width - heroWidth) / 2f + hero.left
    val barLeft = (width - barSize) / 2f + bar.left
    return LotusPlaced(
        LotusFrame(
            hero.scale + (bar.scale - hero.scale) * gone,
            heroLeft + (barLeft - heroLeft) * gone,
            heroTop + hero.top + (barTop + bar.top - heroTop - hero.top) * gone,
        ),
        1f + (SMALL_FLOWER - 1f) * gone,
        fadeFrom = if (gone <= 0f) Float.MAX_VALUE else heroTop + heroHeight + (barTop + barSize * BUST_FADE_FROM - heroTop - heroHeight) * gone,
        fadeTo = if (gone <= 0f) Float.MAX_VALUE else heroTop + heroHeight + heroHeight * .2f * (1f - gone) + (barTop + barSize * BUST_FADE_TO - heroTop - heroHeight) * gone,
    )
}

/**
 * The one 蓮寶 of the 蓮寶 tab, from its place on the day's page into the bar as the page scrolls, shrinking
 * all the way and with the flower drawing in, so nothing changes hands. Only drawing reads where things are, so a
 * scroll recomposes nothing; it takes no touch, as the page and the bar hold the buttons.
 */
@Composable
fun LotusFlight(
    mood: LotusMood,
    barTop: () -> Float,
    barSize: Float,
    heroWidth: Float,
    heroHeight: Float,
    modifier: Modifier = Modifier,
    at: () -> LotusAt?,
) {
    val vm = lotusViewModel(key = "lotus_look") { LotusLookModel(it) }
    val stage = smallOne
    SideEffect { stage.show(poseOf(mood)) }
    val saved by vm.saved.collectAsState()
    LotusDay(stage, saved)
    LotusCanvas(stage, modifier, place = { w, _ ->
        at()?.let { a ->
            val gone = maxOf(flightOf(a.heroTop, a.listTop, heroHeight), a.atLeast)
            flightFrame(w, heroWidth, heroHeight, a.heroTop, barTop(), barSize, gone)
        }
    })
}

/**
 * 蓮寶 small, for a bar or a list: the child from the crown to the chest, fading out below, as Muse shows its own,
 * so that the face reads at 48dp.
 * [mood] is what the conversation has it doing; where nothing is known of that, null leaves it as it is.
 */
@Composable
fun LotusFigure(mood: LotusMood?, modifier: Modifier = Modifier) {
    val vm = lotusViewModel(key = "lotus_look") { LotusLookModel(it) }
    val stage = smallOne
    if (mood != null) SideEffect { stage.show(poseOf(mood)) }
    val saved by vm.saved.collectAsState()
    LotusDay(stage, saved)
    LotusCanvas(stage, modifier, small = true)
}

private const val LEAVE_AFTER = 1.8f

/** As long as such a figure is on the screen. */
private const val HOURS = 86400f

