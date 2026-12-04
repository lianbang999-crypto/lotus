package org.foyue.lotus.ui.components

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.abs
import org.foyue.lotus.ui.theme.Lotus

/*
 * The app's one menu: the same rounded white card everywhere, growing out of what opened it and folding back into it.
 * It is also a gesture, as carrying a bean is: press a button that holds a menu and it is there; slide to a row and let go
 * and that is chosen; let go anywhere else and nothing has happened. A tap still opens it, for a second tap to choose.
 */

private const val OPEN_MS = 150
private const val CLOSE_MS = 120
private const val FOLDED = 0.4f
private val MenuEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/** What a finger on a menu's button meant by letting go. */
internal sealed interface MenuRelease {
    /** It never left the button, or the menu was not up: the menu stays as it is. */
    data object Stay : MenuRelease

    /** It slid to the row at this index. */
    data class Choose(val row: Int) : MenuRelease

    /** It slid somewhere that is no row: nothing was chosen, and the menu goes. */
    data object Away : MenuRelease
}

/** A row's place on the screen, in pixels. */
internal class MenuRowPlace(val left: Float, val top: Float, val right: Float, val bottom: Float)

/**
 * One finger on a menu's button, in plain arithmetic, so that "let go elsewhere and nothing happens" can be tested.
 * Coordinates are the screen's, as the menu lies in a window of its own. Sliding counts from the moment the menu is up, so
 * that a hold which opened it by a long press, with the finger wandering a little, is no slide.
 */
internal class MenuTouch(var slop: Float = 16f) {
    private var lastX = 0f
    private var lastY = 0f
    private var fromX = 0f
    private var fromY = 0f
    private var started = false
    var sliding = false
        private set

    fun down(x: Float, y: Float) {
        lastX = x
        lastY = y
        started = false
        sliding = false
    }

    /** The finger is at (x, y) with the menu up or not. The row under it, once it is sliding; -1 for none. */
    fun move(x: Float, y: Float, up: Boolean, rows: List<MenuRowPlace>): Int {
        follow(x, y, up)
        return if (sliding) rowAt(x, y, rows) else -1
    }

    fun up(x: Float, y: Float, up: Boolean, rows: List<MenuRowPlace>): MenuRelease {
        // A quick finger's last stretch may come only with its lifting.
        follow(x, y, up)
        if (!up || !sliding) return MenuRelease.Stay
        val row = rowAt(x, y, rows)
        return if (row >= 0) MenuRelease.Choose(row) else MenuRelease.Away
    }

    private fun follow(x: Float, y: Float, up: Boolean) {
        if (up && !started) {
            // It counts from where the finger was when the menu came up, even if it has gone on since.
            started = true
            fromX = lastX
            fromY = lastY
        }
        lastX = x
        lastY = y
        if (started && !sliding && (abs(x - fromX) > slop || abs(y - fromY) > slop)) sliding = true
    }

    private fun rowAt(x: Float, y: Float, rows: List<MenuRowPlace>): Int =
        rows.indexOfFirst { x >= it.left && x <= it.right && y >= it.top && y < it.bottom }
}

/** Ties a button to its menu for the slide. Remember one with [rememberMenuPress]. */
class MenuPress internal constructor(private val haptics: HapticFeedback) {
    internal val touch = MenuTouch()
    internal var expanded = false
    internal var dismiss: () -> Unit = {}
    internal var anchorOrigin = Offset.Zero
    private val rows = ArrayList<MenuRow>()

    internal var hover by mutableStateOf<Any?>(null)
        private set

    internal class MenuRow(val key: Any) {
        var place = MenuRowPlace(0f, 0f, 0f, 0f)
        var choose: () -> Unit = {}
    }

    internal fun register(row: MenuRow) {
        rows += row
    }

    internal fun unregister(row: MenuRow) {
        rows -= row
        if (hover == row.key) hover = null
    }

    // By their place down the menu: a row's composition order is not always that.
    private fun ordered(): List<MenuRow> = rows.sortedBy { it.place.top }

    internal fun moved(x: Float, y: Float): Boolean {
        val list = ordered()
        val at = touch.move(x, y, expanded, list.map { it.place })
        if (touch.sliding) {
            val key = list.getOrNull(at)?.key
            if (key != hover) {
                hover = key
                if (key != null) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        return touch.sliding
    }

    internal fun released(x: Float, y: Float) {
        val list = ordered()
        val release = touch.up(x, y, expanded, list.map { it.place })
        hover = null
        when (release) {
            is MenuRelease.Choose -> list[release.row].choose()
            MenuRelease.Away -> dismiss()
            MenuRelease.Stay -> Unit
        }
    }

    internal fun cancelled() {
        hover = null
    }

    internal fun opened() = haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
}

@Composable
fun rememberMenuPress(): MenuPress {
    val haptics = LocalHapticFeedback.current
    return remember(haptics) { MenuPress(haptics) }
}

/**
 * On whatever holds a menu. With [onOpen], a finger landing opens it at once (for a button in a bar: not on anything a
 * finger may land on to scroll). Without it, the menu opens as it did (a long press, say) and the finger then slides.
 * It only watches: what is inside still gets its tap, so TalkBack and a keyboard open the menu as they always did.
 */
fun Modifier.menuPress(press: MenuPress, onOpen: (() -> Unit)? = null): Modifier = then(
    Modifier.pointerInput(press) {
        press.touch.slop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val landed = press.anchorOrigin + down.position
            press.touch.down(landed.x, landed.y)
            if (onOpen != null && !press.expanded) {
                onOpen()
                press.opened()
            }
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                val screen = press.anchorOrigin + change.position
                // Android taking the touch away looks like a lift, with no real event behind it.
                if (event.motionEvent == null) {
                    press.cancelled()
                    break
                }
                if (!change.pressed) {
                    press.released(screen.x, screen.y)
                    break
                }
                // A slide is the menu's: nothing under the finger scrolls or presses meanwhile.
                if (press.moved(screen.x, screen.y)) change.consume()
            }
        }
    }.onGloballyPositioned { press.anchorOrigin = it.positionOnScreen() },
)

private val LocalMenuPress = compositionLocalOf<MenuPress?> { null }
private val LocalMenuAnimate = compositionLocalOf { true }

/**
 * The card, anchored as a dropdown is to the layout it sits in; [offset] moves it from there. Give it [press] for the slide.
 * Rows go in as [LotusMenuItem].
 */
@Composable
fun LotusMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    offset: DpOffset = DpOffset.Zero,
    press: MenuPress? = null,
    /** Drawn under the rows in place of the white card, for a page in a painted hand (the counter's, the 功過格's). */
    paper: (DrawScope.() -> Unit)? = null,
    /**
     * Opened over a box being written in (quick add's kind, repeat and category): the menu does not take the focus,
     * so the keyboard stays up under it, as Lifebear's kinds at the editor's foot leave it, instead of going down
     * with the sheet and staying down once a kind is chosen. Its Back is then the page's to give.
     */
    keepsKeyboard: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = remember { MutableTransitionState(false) }
    state.targetState = expanded
    val dismiss by rememberUpdatedState(onDismissRequest)
    SideEffect {
        press?.expanded = expanded
        press?.dismiss = { dismiss() }
    }
    if (!state.currentState && !state.targetState) return
    val still = rememberAnimationsOff()
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val position = remember(offset, density) {
        LotusMenuPosition(
            offsetX = with(density) { offset.x.roundToPx() },
            offsetY = with(density) { offset.y.roundToPx() },
            margin = with(density) { 8.dp.roundToPx() },
            onPlaced = { origin = it },
        )
    }
    Popup(popupPositionProvider = position, onDismissRequest = onDismissRequest, properties = PopupProperties(focusable = !keepsKeyboard)) {
        val transition = rememberTransition(state, label = "menu")
        val open by transition.animateFloat(
            transitionSpec = {
                if (still) tween(0) else if (targetState) tween(OPEN_MS, easing = MenuEasing) else tween(CLOSE_MS, easing = MenuEasing)
            },
            label = "open",
        ) { if (it) 1f else 0f }
        CompositionLocalProvider(LocalMenuPress provides press, LocalMenuAnimate provides !still) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (paper != null) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 0.dp,
                shadowElevation = if (paper != null) 0.dp else 8.dp,
                modifier = Modifier
                    .graphicsLayer {
                        val k = FOLDED + (1f - FOLDED) * open
                        scaleX = k
                        scaleY = k
                        alpha = open
                        transformOrigin = origin
                    },
            ) {
                Column(
                    modifier
                        .then(if (paper != null) Modifier.drawBehind { paper() } else Modifier)
                        .padding(vertical = 8.dp)
                        .width(IntrinsicSize.Max)
                        .verticalScroll(rememberScrollState()),
                    content = content,
                )
            }
        }
    }
}

/**
 * A row. [checked] makes it an on-or-off: it is then a switch that leaves the menu up, so that two can be set at one
 * opening, and a tick is drawn on as it comes on. Anything else leaves it to [onClick] to close the menu.
 */
@Composable
fun LotusMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    checked: Boolean? = null,
    /** In place of the drawn-on tick of an on-or-off row, for a page in a painted hand. */
    tick: (@Composable (Boolean) -> Unit)? = null,
) {
    val press = LocalMenuPress.current
    val row = remember { MenuPress.MenuRow(Any()) }
    val click by rememberUpdatedState(onClick)
    if (press != null) {
        row.choose = { click() }
        DisposableEffect(press) {
            press.register(row)
            onDispose { press.unregister(row) }
        }
    }
    val lit = press != null && press.hover == row.key
    val base = Modifier
        .fillMaxWidth()
        .sizeIn(minWidth = 112.dp, maxWidth = 280.dp, minHeight = 48.dp)
        .then(if (lit) Modifier.background(Lotus.colors.ink.copy(alpha = 0.07f)) else Modifier)
        .onGloballyPositioned {
            val at = it.positionOnScreen()
            row.place = MenuRowPlace(at.x, at.y, at.x + it.size.width, at.y + it.size.height)
        }
    Row(
        base.then(
            if (checked != null) {
                Modifier.toggleable(value = checked, role = Role.Checkbox, onValueChange = { click() })
            } else {
                Modifier.clickable(role = Role.Button, onClick = onClick)
            },
        ).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leadingIcon?.let { CompositionLocalProvider(LocalContentColor provides Lotus.colors.inkSoft, content = it) }
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(
                LocalContentColor provides Lotus.colors.ink,
                LocalTextStyle provides MaterialTheme.typography.labelLarge,
                content = text,
            )
        }
        if (checked != null) tick?.invoke(checked) ?: MenuTick(checked)
        trailingIcon?.invoke()
    }
}

/** The tick of an on-or-off row, drawn on from its start as a stroke of ink would be. */
@Composable
private fun MenuTick(on: Boolean) {
    val animate = LocalMenuAnimate.current
    val state = remember { MutableTransitionState(on) }
    state.targetState = on
    val transition = rememberTransition(state, label = "tick")
    val drawn by transition.animateFloat(
        transitionSpec = { if (animate) tween(if (targetState) 160 else 100) else tween(0) },
        label = "drawn",
    ) { if (it) 1f else 0f }
    Icon(
        LotusIcons.Check,
        null,
        tint = Lotus.colors.inkSoft,
        modifier = Modifier
            .size(18.dp)
            .clipToBounds()
            .drawWithContent {
                if (drawn > 0f) clipRect(right = size.width * drawn) { this@drawWithContent.drawContent() }
            },
    )
}

/** A row of the usual kind: an icon and its words. */
@Composable
fun LotusMenuItem(label: String, icon: ImageVector?, onClick: () -> Unit, checked: Boolean? = null) {
    LotusMenuItem(
        text = { Text(label) },
        leadingIcon = icon?.let { { Icon(it, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(20.dp)) } },
        onClick = onClick,
        checked = checked,
    )
}

/**
 * Below what opened it, and on the side of the screen it has room on; over it where there is no room below. Its edge
 * nearest the anchor is where it grows from.
 */
internal class LotusMenuPosition(
    private val offsetX: Int,
    private val offsetY: Int,
    private val margin: Int,
    private val onPlaced: (TransformOrigin) -> Unit,
) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val at = menuPlace(anchorBounds, windowSize, layoutDirection, popupContentSize, offsetX, offsetY, margin)
        onPlaced(menuOrigin(anchorBounds, at, popupContentSize))
        return at
    }
}

/** Where the card goes. Plain arithmetic. */
internal fun menuPlace(anchor: IntRect, window: IntSize, direction: LayoutDirection, menu: IntSize, offsetX: Int, offsetY: Int, margin: Int): IntOffset {
    val dx = if (direction == LayoutDirection.Ltr) offsetX else -offsetX
    val fromStart = if (direction == LayoutDirection.Ltr) anchor.left + dx else anchor.right + dx - menu.width
    val fromEnd = if (direction == LayoutDirection.Ltr) anchor.right + dx - menu.width else anchor.left + dx
    // What lies in the half of the screen towards its far side has more room going back the other way.
    val startsFar = if (direction == LayoutDirection.Ltr) anchor.center.x > window.width / 2 else anchor.center.x < window.width / 2
    val xs = if (startsFar) listOf(fromEnd, fromStart) else listOf(fromStart, fromEnd)
    val x = xs.firstOrNull { it >= margin && it + menu.width <= window.width - margin }
        ?: xs.first().coerceIn(margin, (window.width - margin - menu.width).coerceAtLeast(margin))
    val below = anchor.bottom + offsetY
    val above = anchor.top + offsetY - menu.height
    val y = when {
        below + menu.height <= window.height - margin -> below
        above >= margin -> above
        else -> (window.height - margin - menu.height).coerceAtLeast(margin)
    }
    return IntOffset(x, y)
}

/** The point of the card nearest the middle of what opened it, as a fraction of the card. */
internal fun menuOrigin(anchor: IntRect, at: IntOffset, menu: IntSize): TransformOrigin {
    if (menu.width == 0 || menu.height == 0) return TransformOrigin(0.5f, 0f)
    return TransformOrigin(
        ((anchor.center.x - at.x).toFloat() / menu.width).coerceIn(0f, 1f),
        ((anchor.center.y - at.y).toFloat() / menu.height).coerceIn(0f, 1f),
    )
}
