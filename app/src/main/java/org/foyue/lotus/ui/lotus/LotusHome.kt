package org.foyue.lotus.ui.lotus

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.BREATH_MS
import org.foyue.lotus.ui.Decelerate
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.components.LotusSlotSize
import org.foyue.lotus.ui.components.TabBarSide
import org.foyue.lotus.ui.components.TabBarTop
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

/** Where 蓮寶 was when its page was opened, so that it grows out of that place and goes back into it. */
sealed interface LotusFrom {
    /** Its round place in a bar. */
    data object Bar : LotusFrom

    /** The big one on the day's page, its place's top and size in the window. */
    data class Hero(val top: Float, val width: Float, val height: Float) : LotusFrom
}

/** The drawer's three heights. */
enum class DrawerStop { Peek, Half, Full }

/**
 * 蓮寶's one page, whichever 蓮寶 was tapped: the child large on its flower, to touch and dress as ever, over a drawer
 * that holds what 蓮寶 has for the user ([drawer]). The child grows out of the place it was tapped in and goes back
 * into it. Drawn up past half, the drawer takes the child with it: as in Muse it becomes the bar's small bust, the
 * flower and the lower body fading into the page on the way, and stays there in sight; a tap on it lets the drawer
 * back down to half. With nothing waiting the drawer rests down, one line of it showing ([peek]).
 */
@Composable
fun LotusHome(
    mood: LotusMood,
    from: LotusFrom,
    /** What 蓮寶 is doing, under its name; nothing when it is idle. */
    status: @Composable () -> Unit,
    peek: String,
    startHalf: Boolean,
    onClose: () -> Unit,
    drawer: @Composable ColumnScope.() -> Unit,
) {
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
    val still = rememberAnimationsOff()
    val scope = rememberCoroutineScope()
    val closeNow by rememberUpdatedState(onClose)
    // How far the page has come in: 0 is 蓮寶 still where it was tapped, 1 the page standing.
    var arrive by remember { mutableFloatStateOf(if (still) 1f else 0f) }
    var leaving by remember { mutableStateOf(false) }
    // The drawer's top in the window; NaN until the window's height is known.
    var drawerY by remember { mutableFloatStateOf(Float.NaN) }
    var stop by remember { mutableStateOf(if (startHalf) DrawerStop.Half else DrawerStop.Peek) }
    var settling by remember { mutableStateOf<Job?>(null) }

    val nextBibLabel = stringResource(R.string.lotus_action_next_bib)
    val nextBloomLabel = stringResource(R.string.lotus_action_next_bloom)
    val palmsLabel = stringResource(R.string.lotus_action_palms)
    val standLabel = stringResource(R.string.lotus_action_stand)
    val crossLabel = stringResource(R.string.lotus_action_cross)
    val sitLabel = stringResource(R.string.lotus_action_sit)
    val drawerLabel = stringResource(R.string.panel_drawer)
    val upLabel = stringResource(R.string.panel_drawer_up)
    val downLabel = stringResource(R.string.panel_drawer_down)
    val backLabel = stringResource(R.string.panel_back_half)
    val stopWords = mapOf(
        DrawerStop.Peek to stringResource(R.string.panel_drawer_peek),
        DrawerStop.Half to stringResource(R.string.panel_drawer_half),
        DrawerStop.Full to stringResource(R.string.panel_drawer_full),
    )

    fun leave() {
        if (leaving) return
        leaving = true
        settling?.cancel()
        if (still) {
            closeNow()
            return
        }
        scope.launch {
            val from0 = arrive
            launch { animate(drawerY, drawerY + 2000f, animationSpec = tween(BREATH_MS, easing = Decelerate)) { v, _ -> drawerY = v } }
            animate(from0, 0f, animationSpec = tween(BREATH_MS, easing = Decelerate)) { v, _ -> arrive = v }
            closeNow()
        }
    }

    LotusWindow(onDismiss = { leave() }, ground = Color.Transparent, plain = true) {
        BackHandler { leave() }
        FeelTheLean(stage)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val w = constraints.maxWidth.toFloat()
            val h = constraints.maxHeight.toFloat()
            val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
            val navBottom = WindowInsets.navigationBars.getBottom(density).toFloat()
            val px = { d: Float -> d * density.density }
            // The bar's own place for the small one, as every tab's bar has it.
            val barTop = statusTop + px(TabBarTop.value)
            val barSize = px(LotusSlotSize.value)
            val full = barTop + barSize + px(10f)
            val half = maxOf(h * .52f, full + px(300f)).coerceAtMost(h - navBottom - px(200f))
            val peekY = h - navBottom - px(PEEK_DP)
            fun yOf(s: DrawerStop) = when (s) {
                DrawerStop.Peek -> peekY
                DrawerStop.Half -> half
                DrawerStop.Full -> full
            }
            // Where the child stands whole. Its size is what fits above its name with the drawer at half, and it keeps that
            // size; with its name under it, it stands in the middle of what the drawer leaves of the page, so resting low
            // the drawer leaves no empty band under the name (the user, 11-21: 居中).
            val pageTop = statusTop + px(12f)
            val childHeight = LotusFrame.WHOLE_H * minOf(w / LotusFrame.WHOLE_W, (half - px(NAME_DP) - pageTop) / LotusFrame.WHOLE_H)
            /** How far the drawer is let down below half: 0 at half or above, 1 resting at its one line. */
            fun lowered() = ((drawerY - half) / (peekY - half)).let { if (it.isNaN()) 1f else it.coerceIn(0f, 1f) }
            fun childTop(): Float {
                val room = half + (peekY - half) * lowered() - pageTop
                return pageTop + maxOf(0f, (room - childHeight - px(NAME_DP)) / 2f)
            }
            /** How far the drawer has taken the child up: 0 at half or below, 1 at full. */
            fun fold() = ((half - drawerY) / (half - full)).let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) }

            fun settleTo(s: DrawerStop) {
                stop = s
                settling?.cancel()
                val target = yOf(s)
                if (still || drawerY.isNaN()) {
                    drawerY = target
                    return
                }
                settling = scope.launch {
                    animate(drawerY, target, animationSpec = tween(BEAT_MS + 60, easing = Decelerate)) { v, _ -> drawerY = v }
                }
            }
            fun settle(velocity: Float) {
                val stops = DrawerStop.entries.sortedBy { yOf(it) }
                val target = when {
                    velocity < -FLING -> stops.lastOrNull { yOf(it) < drawerY - 1f } ?: stops.first()
                    velocity > FLING -> stops.firstOrNull { yOf(it) > drawerY + 1f } ?: stops.last()
                    else -> stops.minBy { abs(yOf(it) - drawerY) }
                }
                settleTo(target)
            }
            fun moveBy(dy: Float): Float {
                settling?.cancel()
                val next = (drawerY + dy).coerceIn(full, peekY)
                val used = next - drawerY
                drawerY = next
                return used
            }

            // In from where 蓮寶 was: the page's ground comes up and the drawer rises a little after.
            LaunchedEffect(h) {
                if (leaving) return@LaunchedEffect
                if (drawerY.isNaN() && !still) {
                    drawerY = h
                    launch { animate(arrive, 1f, animationSpec = tween(BREATH_MS, easing = Decelerate)) { v, _ -> arrive = v } }
                    delay(BREATH_MS * 2L / 5L)
                }
                settleTo(stop)
            }

            val placed = { cw: Float ->
                val a = arrive
                val g = fold()
                when (from) {
                    LotusFrom.Bar -> flightFrame(cw, cw, childHeight, childTop(), barTop, barSize, maxOf(g, 1f - a))
                    is LotusFrom.Hero -> flightFrame(
                        cw,
                        from.width + (cw - from.width) * a,
                        from.height + (childHeight - from.height) * a,
                        from.top + (childTop() - from.top) * a,
                        barTop, barSize, g,
                    )
                }
            }

            // The page's own ground, coming up as the child grows.
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = arrive }.background(Lotus.colors.paper))
            // The bar's round white place, under the small one once the drawer has taken it up.
            Box(
                Modifier
                    .offset { IntOffset(((w - barSize) / 2f).roundToInt(), barTop.roundToInt()) }
                    .size(LotusSlotSize)
                    .graphicsLayer { alpha = ramp(maxOf(fold(), if (from == LotusFrom.Bar) 1f - arrive else 0f), .7f, 1f) }
                    .padding(1.dp)
                    .shadow(2.dp, CircleShape)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            )
            val tick = {
                if (stage.drainTicks() > 0) feel.performHapticFeedback(HapticFeedbackType.SegmentTick)
            }
            LotusCanvas(
                stage,
                Modifier
                    .fillMaxSize()
                    .fingersOn(stage, tick, placed = { cw, _ -> placed(cw).frame }, enabled = { arrive >= 1f && fold() < .02f && !leaving })
                    .semantics {
                        contentDescription = label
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
                place = { cw, _ -> placed(cw) },
            )
            // Its name and what it is doing, under it; they fade as the drawer takes it up.
            Column(
                Modifier
                    .offset { IntOffset(0, (childTop() + childHeight).roundToInt()) }
                    .fillMaxWidth()
                    .graphicsLayer { alpha = arrive * (1f - fold() * 2f).coerceAtLeast(0f) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.agent_lotus), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
                status()
            }
            FloatingCircle(
                onClick = { leave() },
                Modifier
                    .offset { IntOffset(px(TabBarSide.value).roundToInt(), barTop.roundToInt()) }
                    .graphicsLayer { alpha = arrive },
            ) {
                Icon(LotusIcons.Close, stringResource(R.string.close), modifier = Modifier.size(24.dp))
            }
            // Taken up into the bar's place, a tap on it lets the drawer back down to half.
            if (stop == DrawerStop.Full) {
                Box(
                    Modifier
                        .offset { IntOffset(((w - barSize) / 2f).roundToInt(), barTop.roundToInt()) }
                        .size(LotusSlotSize)
                        .clip(CircleShape)
                        .clickable(onClickLabel = backLabel, role = Role.Button) { settleTo(DrawerStop.Half) }
                        .semantics { contentDescription = backLabel },
                )
            }

            // The drawer, drawn by its head or by its list as a bottom sheet is.
            val list = rememberScrollState()
            val nested = remember(full, half, peekY) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
                        if (available.y < 0f && drawerY > full + .5f && source == NestedScrollSource.UserInput) Offset(0f, moveBy(available.y)) else Offset.Zero

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                        if (available.y > 0f && source == NestedScrollSource.UserInput) Offset(0f, moveBy(available.y)) else Offset.Zero

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (DrawerStop.entries.any { abs(yOf(it) - drawerY) < 1f }) return Velocity.Zero
                        settle(available.y)
                        return available
                    }
                }
            }
            val sheetHeight = with(density) { (h - full).toDp() }
            Column(
                Modifier
                    .offset { IntOffset(0, (if (drawerY.isNaN()) h else drawerY).roundToInt()) }
                    .fillMaxWidth()
                    .height(sheetHeight)
                    .shadow(8.dp, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(Lotus.colors.paper),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .draggable(
                            rememberDraggableState { d -> moveBy(d) },
                            Orientation.Vertical,
                            onDragStopped = { v -> settle(v) },
                        )
                        .clickable(onClickLabel = upLabel, role = Role.Button) {
                            settleTo(
                                when (stop) {
                                    DrawerStop.Peek -> DrawerStop.Half
                                    DrawerStop.Half -> DrawerStop.Full
                                    DrawerStop.Full -> DrawerStop.Peek
                                },
                            )
                        }
                        .semantics {
                            contentDescription = drawerLabel
                            stateDescription = stopWords.getValue(stop)
                            customActions = listOf(
                                CustomAccessibilityAction(upLabel) { settleTo(if (stop == DrawerStop.Peek) DrawerStop.Half else DrawerStop.Full); true },
                                CustomAccessibilityAction(downLabel) { settleTo(if (stop == DrawerStop.Full) DrawerStop.Half else DrawerStop.Peek); true },
                            )
                        }
                        .heightIn(min = 48.dp)
                        .padding(top = 8.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(Lotus.colors.hairline))
                    // Its one line shows only while it rests down; drawn up, the sections say it themselves.
                    Text(
                        peek,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Lotus.colors.inkFaint,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .padding(top = 10.dp, start = 16.dp, end = 16.dp)
                            .graphicsLayer { alpha = ((drawerY - half) / (peekY - half)).let { if (it.isNaN()) 1f else it.coerceIn(0f, 1f) } },
                    )
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        // Resting down, only its one line shows; what it holds comes up as it is drawn.
                        .graphicsLayer { alpha = 1f - ((drawerY - half) / (peekY - half)).let { if (it.isNaN()) 0f else it.coerceIn(0f, 1f) } }
                        .nestedScroll(nested)
                        .verticalScroll(list)
                        .padding(start = 16.dp, end = 16.dp, bottom = with(density) { navBottom.toDp() } + 24.dp),
                    content = drawer,
                )
            }
        }
    }
}

private fun ramp(p: Float, from: Float, to: Float) = ((p - from) / (to - from)).coerceIn(0f, 1f)

/** How much of the drawer shows when it rests down: its grip and one line. */
private const val PEEK_DP = 64f

/** Room under the child for its name and what it is doing. */
private const val NAME_DP = 64f

/** A drawer let go faster than this goes on to the next height in its direction, in pixels a second. */
private const val FLING = 1200f
