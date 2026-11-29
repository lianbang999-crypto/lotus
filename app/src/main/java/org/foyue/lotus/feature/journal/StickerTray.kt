package org.foyue.lotus.feature.journal

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import kotlin.math.abs
import kotlinx.coroutines.launch
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.Decelerate

import androidx.compose.ui.geometry.Size
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import androidx.compose.foundation.Image
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.Popup
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import org.foyue.lotus.R
import org.foyue.lotus.data.Sticker
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.StickerArt
import org.foyue.lotus.ui.components.StickerPack
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.selected
import org.foyue.lotus.data.RecordType

/**
 * A sticker being dragged: from the tray, or [moving] one already on a day.
 * [finger] is in root coordinates.
 */
data class StickerDrag(val art: StickerArt, val finger: Offset, val moving: Sticker? = null)

/**
 * The sticker tray, as Lifebear's (its ＋ sheet on the smile, measured 10-18 and 11-28): low across the bottom with the
 * month still in view and no shade over it. At its head, 日程 and 待辦 hand the chosen day to quick add as that kind,
 * as Lifebear's 予定 and ToDo do, the smile standing chosen on a grey round, and ✕ at the right. Then pages of two rows
 * of five, set in the middle, turned by a finger across, every set's pages one after another (最近 first) so that turning
 * past a set's last page comes to the next set, its dots under them; the sets along the foot follow the page and take
 * you to their first. Tap a sticker to put it on the selected day; slide it up, or hold it, to lift it and carry it to
 * any day.
 */
@Composable
fun StickerTray(
    recent: List<String>,
    onTap: (StickerArt) -> Unit,
    onDrag: (StickerDrag?) -> Unit,
    onDrop: () -> Unit,
    onKind: (RecordType) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 最近 is always one page (it holds ten at most), so the pages after it never shift as stickers are put down.
    val pages = remember(recent) {
        (listOf(RECENT to recent.mapNotNull(StickerArt::of)) +
            StickerPack.entries.map { p -> p.name to StickerArt.entries.filter { it.pack == p } })
            .flatMap { (set, arts) ->
                val chunks = arts.chunked(PAGE_SIZE).ifEmpty { listOf(emptyList()) }
                chunks.mapIndexed { i, a -> TrayPage(set, i, chunks.size, a) }
            }
    }
    val latest by rememberUpdatedState(pages)
    // Opened on 最近 when there are any, as Lifebear's, otherwise on the first set.
    val pager = rememberPagerState(initialPage = if (recent.isEmpty()) 1 else 0) { latest.size }
    val scope = rememberCoroutineScope()
    val at = pages.getOrNull(pager.currentPage) ?: pages.first()
    val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(8.dp, shape, clip = false)
            .clip(shape)
            .background(if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
    ) {
        Row(Modifier.fillMaxWidth().height(TRAY_HEAD).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            KindIcon(LotusIcons.CalendarEvent, stringResource(R.string.item_kind_event), chosen = false) { onKind(RecordType.Event) }
            KindIcon(LotusIcons.CircleCheck, stringResource(R.string.item_kind_todo), chosen = false) { onKind(RecordType.Todo) }
            KindIcon(LotusIcons.MoodSmile, stringResource(R.string.stickers), chosen = true) {}
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onClose) { Icon(LotusIcons.Close, stringResource(R.string.stickers_close), tint = Lotus.colors.inkFaint) }
        }
        Hairline()
        Box(Modifier.fillMaxWidth().height(TRAY_PAGE)) {
            HorizontalPager(
                pager,
                Modifier.fillMaxSize(),
                key = { i -> latest.getOrNull(i)?.let { "${it.set}:${it.index}" } ?: i },
                verticalAlignment = Alignment.Top,
            ) { i ->
                val page = latest.getOrNull(i) ?: return@HorizontalPager
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    page.arts.chunked(TRAY_COLUMNS).forEach { row ->
                        Row(Modifier.width(TRAY_CELL * TRAY_COLUMNS)) {
                            row.forEach { art -> TrayItem(art, onTap, onDrag, onDrop, Modifier.width(TRAY_CELL)) }
                        }
                    }
                }
            }
            if (at.count > 1) PageDots(at.count, at.index, Modifier.align(Alignment.TopCenter).padding(top = TRAY_ITEM * 2 - 2.dp))
        }
        Hairline()
        // Each set is shown by its first sticker, as in Lifebear; the recent ones by a clock. Side by side from the edge.
        Row(Modifier.fillMaxWidth().height(TRAY_TABS).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            val go = { set: String -> scope.launch { pager.scrollToPage(latest.indexOfFirst { it.set == set }.coerceAtLeast(0)) }; Unit }
            PackTab(stringResource(R.string.stickers_recent), at.set == RECENT, onClick = { go(RECENT) }) {
                Icon(LotusIcons.History, null, tint = if (at.set == RECENT) Lotus.colors.ink else Lotus.colors.inkFaint, modifier = Modifier.size(24.dp))
            }
            StickerPack.entries.forEach { p ->
                PackTab(stringResource(p.label), at.set == p.name, onClick = { go(p.name) }) {
                    Image(painterResource(StickerArt.entries.first { it.pack == p }.image), null, modifier = Modifier.size(24.dp))
                }
            }
        }
    }
}

/** One page of the tray: which set, which of its pages and how many it has, and the stickers on it. */
private data class TrayPage(val set: String, val index: Int, val count: Int, val arts: List<StickerArt>)

/** Lifebear's dots under a set's pages: the one in sight larger, all in ink, 14dp apart. */
@Composable
private fun PageDots(count: Int, index: Int, modifier: Modifier) {
    val ink = Lotus.colors.ink
    Row(modifier.height(10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val d by animateDpAsState(if (i == index) 10.dp else 6.dp, tween(BEAT_MS, easing = Decelerate), label = "dot")
            Box(Modifier.size(10.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(d).clip(CircleShape).background(ink)) }
        }
    }
}

/** One of Lifebear's kinds (予定, ToDo, スタンプ), as its sheet's head and its editor's foot show them: the one in use on a grey round. */
@Composable
internal fun KindIcon(icon: ImageVector, label: String, chosen: Boolean, onClick: () -> Unit) {
    Tip(label) {
        Box(
            Modifier
                .size(44.dp)
                .then(if (chosen) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick))
                .semantics { contentDescription = label; if (chosen) selected = true },
            contentAlignment = Alignment.Center,
        ) {
            if (chosen) Box(Modifier.size(36.dp).clip(CircleShape).background(Lotus.colors.hairline))
            Icon(icon, null, tint = if (chosen) Lotus.colors.ink else Lotus.colors.inkFaint, modifier = Modifier.size(24.dp))
        }
    }
}

private const val RECENT = "recent"

/** Five to a row and two rows to a page, as in Lifebear. */
private const val TRAY_COLUMNS = 5
private const val PAGE_SIZE = TRAY_COLUMNS * 2

/** Lifebear's cells: 61dp across, set in the middle, and 56dp high. */
private val TRAY_CELL = 61.dp
private val TRAY_ITEM = 56.dp

/** Lifebear's head, page (two rows, then its dots) and foot. */
private val TRAY_HEAD = 44.dp
private val TRAY_PAGE = 128.dp
private val TRAY_TABS = 48.dp

/** How tall the tray is above the navigation bar: Lifebear's 223dp, its two lines included. */
val TRAY_HEIGHT = TRAY_HEAD + TRAY_PAGE + TRAY_TABS + 2.dp

/** A set of stickers as a picture: the chosen one has an ink line under it, as Lifebear's; its name for TalkBack and a long press. */
@Composable
private fun PackTab(label: String, selected: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val ink = Lotus.colors.ink
    Tip(label) {
        Box(
            Modifier
                .size(48.dp)
                .selectable(selected = selected, role = Role.Tab, indication = null, interactionSource = null, onClick = onClick)
                .drawBehind {
                    if (selected) {
                        val h = 2.dp.toPx()
                        drawRect(ink, Offset(0f, size.height - h), Size(size.width, h))
                    }
                }
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) { icon() }
    }
}

@Composable
private fun TrayItem(art: StickerArt, onTap: (StickerArt) -> Unit, onDrag: (StickerDrag?) -> Unit, onDrop: () -> Unit, modifier: Modifier) {
    val label = stringResource(art.label)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    val tap by rememberUpdatedState(onTap)
    Box(
        modifier
            .height(TRAY_ITEM)
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .stickerGestures(
                key = art,
                origin = { origin },
                onTap = { tap(art) },
                onLift = { drag(StickerDrag(art, it)) },
                onMove = { drag(StickerDrag(art, it)) },
                onDrop = { drop() },
                onCancel = { drag(null) },
                liftUpward = true,
            )
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick { tap(art); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(art.image), null, Modifier.size(STICKER_IN_TRAY))
    }
}

private enum class Press { Tap, Lift, Gone }

/**
 * A sticker's one gesture, as in Lifebear: a tap, or a press held until it lifts, then carried and let go; in the tray
 * ([liftUpward]) a slide upward lifts it at once too, as Lifebear's first-time 1·2·3 shows (touch, slide, let go), while
 * a finger across is left to turn the page. Being one gesture, a lift never also counts as a tap. Positions are in root
 * coordinates; [origin] is the element's top left there. A scroll that takes the finger first is neither.
 */
fun Modifier.stickerGestures(
    key: Any,
    origin: () -> Offset,
    onTap: () -> Unit,
    onLift: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
    liftUpward: Boolean = false,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        // Taken at once, so the day under it does not also count the press as its own.
        val down = awaitFirstDown().also { it.consume() }
        val slop = viewConfiguration.touchSlop
        var last = down.position
        var wandered = false
        val press = withTimeoutOrNull(LIFT_MS) {
            var said: Press? = null
            while (said == null) {
                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                if (change == null) { said = Press.Gone; break }
                last = change.position
                val d = change.position - down.position
                if (d.getDistance() > slop) wandered = true
                said = when {
                    change.changedToUp() -> if (wandered) Press.Gone else Press.Tap.also { change.consume() }
                    change.isConsumed -> Press.Gone
                    liftUpward && -d.y > slop && -d.y > abs(d.x) -> Press.Lift.also { change.consume() }
                    // A scroll or a page turned over it takes the finger after this pass.
                    awaitPointerEvent(PointerEventPass.Final).changes.any { it.id == down.id && it.isConsumed } -> Press.Gone
                    else -> null
                }
            }
            said
        } ?: Press.Lift
        when (press) {
            Press.Tap -> onTap()
            Press.Gone -> Unit
            Press.Lift -> {
                var finger = origin() + last
                onLift(finger)
                val done = drag(down.id) { change ->
                    finger += change.positionChange()
                    change.consume()
                    onMove(finger)
                }
                if (done) onDrop() else onCancel()
            }
        }
    }
}

/** How long a sticker is held before it lifts: a little quicker than the system's long press, so it comes up as soon as it is meant. */
private const val LIFT_MS = 300L

/** A sticker in the tray, Lifebear's 32dp. */
private val STICKER_IN_TRAY = 32.dp

/**
 * The lifted sticker, drawn above the finger so the finger never hides it. [center] is in the parent's coordinates and
 * is exactly where the sticker will land. As in Lifebear it is already the size it will be on the day ([size]), inside
 * a ring of fine ink dots that is there only over a day it can land on, so that letting go elsewhere is seen to do
 * nothing.
 */
@Composable
fun DraggedSticker(art: StickerArt, center: Offset, valid: Boolean, size: Dp = 24.dp) {
    val half = with(LocalDensity.current) { (RING / 2).toPx() }
    val ink = Lotus.colors.ink
    // Lifted off the page: it comes up a little, quickly.
    val lift = remember { Animatable(0.7f) }
    LaunchedEffect(Unit) { lift.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessHigh)) }
    Box(
        Modifier
            .offset { IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()) }
            .graphicsLayer { scaleX = lift.value; scaleY = lift.value }
            .size(RING)
            .drawBehind {
                if (!valid) return@drawBehind
                val w = 1.5.dp.toPx()
                val dash = 2.5.dp.toPx()
                drawCircle(ink, radius = (this.size.minDimension - w) / 2, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.8f))))
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(art.image), null, Modifier.size(size))
    }
}

/** Lifebear's ring round a carried sticker, 53dp across. */
private val RING = 54.dp

/**
 * Lifebear's little bubble over a sticker: two icons, 記一筆｜移除 (named for TalkBack and on a long
 * press), just above it (below it when there is no room above) and kept inside the screen. As in
 * Lifebear it is small and plain, white with a thin line and a point toward its sticker, and no
 * shadow; each half still answers across a full 48dp. [anchor] is the sticker's centre in the
 * parent. A tap elsewhere or Back closes it.
 */
@Composable
fun StickerMenu(anchor: Offset, onNote: () -> Unit, onRemove: (() -> Unit)?, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val provider = remember(density) { AboveSticker(gap = with(density) { 14.dp.roundToPx() }, margin = with(density) { 8.dp.roundToPx() }) }
    val fill = MaterialTheme.colorScheme.background
    val line = Lotus.colors.inkSoft
    Box(Modifier.offset { IntOffset(anchor.x.roundToInt(), anchor.y.roundToInt()) }.size(1.dp)) {
        Popup(popupPositionProvider = provider, onDismissRequest = onDismiss, properties = PopupProperties(focusable = true)) {
            Row(
                Modifier.drawBehind {
                    // The bubble is drawn inside the row's 48dp; its point reaches out toward the sticker.
                    val top = (size.height - BUBBLE.toPx()) / 2
                    val bottom = size.height - top
                    val r = 8.dp.toPx()
                    val w = POINT.toPx()
                    val x = provider.point.toFloat().coerceIn(r + w, size.width - r - w)
                    val shape = Path().apply {
                        addRoundRect(RoundRect(0f, top, size.width, bottom, CornerRadius(r)))
                        if (provider.below) {
                            moveTo(x - w, top); lineTo(x, top - w); lineTo(x + w, top); close()
                        } else {
                            moveTo(x - w, bottom); lineTo(x, bottom + w); lineTo(x + w, bottom); close()
                        }
                    }
                    // The line drawn first and the fill over it leave one outline round bubble and point.
                    drawPath(shape, line, style = Stroke(2.dp.toPx()))
                    drawPath(shape, fill)
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MenuIcon(LotusIcons.FilePencil, stringResource(R.string.sticker_note), onNote)
                if (onRemove != null) {
                    Box(Modifier.width(1.dp).height(BUBBLE - 14.dp).background(Lotus.colors.hairline))
                    MenuIcon(LotusIcons.Trash, stringResource(R.string.sticker_remove), onRemove)
                }
            }
        }
    }
}

/** How tall the bubble looks, as Lifebear's; the touch area around it is 48dp. */
private val BUBBLE = 34.dp

/** How far the bubble's point reaches toward its sticker. */
private val POINT = 6.dp

@Composable
private fun MenuIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Tip(label) {
        Box(
            Modifier
                .size(width = 52.dp, height = 48.dp)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, tint = Lotus.colors.ink, modifier = Modifier.size(20.dp))
        }
    }
}

/** Places the menu over its sticker and remembers, for its point, where the sticker is across it and on which side. */
private class AboveSticker(val gap: Int, val margin: Int) : PopupPositionProvider {
    var point = 0
    var below = false

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.left - popupContentSize.width / 2).coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
        val above = anchorBounds.top - gap - popupContentSize.height
        point = anchorBounds.left - x
        below = above < margin
        return IntOffset(x, if (below) anchorBounds.top + gap else above)
    }
}
