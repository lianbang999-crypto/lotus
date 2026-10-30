package org.foyue.lotus.feature.journal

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
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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

/**
 * A sticker being dragged: from the tray, or [moving] one already on a day.
 * [finger] is in root coordinates.
 */
data class StickerDrag(val art: StickerArt, val finger: Offset, val moving: Sticker? = null)

/**
 * The sticker tray, as Lifebear's: low across the bottom with the month still in view and no
 * shade over it, five stickers to a row, two rows to a page (dots when there is more than one),
 * the packs along the bottom. Tap a sticker to put it on the selected day; press and hold to
 * lift it and drag it onto any day. The one line of help shows only until the first sticker
 * has been put down.
 */
@Composable
fun StickerTray(
    recent: List<String>,
    hasDay: Boolean,
    onTap: (StickerArt) -> Unit,
    onDrag: (StickerDrag?) -> Unit,
    onDrop: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Recent first when there is a recent page to show.
    var chosen by rememberSaveable { mutableStateOf(if (recent.isEmpty()) StickerPack.Practice.name else RECENT) }
    // Recent can empty while the tray is open (its last sticker taken off); then the first pack shows.
    val page = if (chosen == RECENT && recent.isEmpty()) StickerPack.Practice.name else chosen
    val shown = if (page == RECENT) recent.mapNotNull(StickerArt::of) else StickerArt.entries.filter { it.pack.name == page }
    val pages = shown.chunked(TRAY_COLUMNS * 2).ifEmpty { listOf(emptyList()) }
    val pager = rememberPagerState { pages.size }
    LaunchedEffect(page) { pager.scrollToPage(0) }
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(12.dp, shape, clip = false)
            .clip(shape)
            .background(if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background)
            .navigationBarsPadding(),
    ) {
        if (recent.isEmpty()) {
            Text(
                stringResource(if (hasDay) R.string.stickers_hint else R.string.stickers_pick_day),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                maxLines = 1,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp),
            )
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().padding(top = 6.dp), key = { it }) { i ->
            // Always two rows high, so a short page (a few recent ones) does not shrink the tray.
            Column(Modifier.height(TRAY_ITEM * 2).padding(horizontal = 8.dp)) {
                pages[i].chunked(TRAY_COLUMNS).forEach { row ->
                    Row(Modifier.fillMaxWidth()) {
                        row.forEach { art -> TrayItem(art, onTap, onDrag, onDrop, Modifier.weight(1f)) }
                        repeat(TRAY_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(12.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (pages.size > 1) {
                repeat(pages.size) { i ->
                    Box(Modifier.padding(horizontal = 3.dp).size(5.dp).clip(CircleShape).background(if (i == pager.currentPage) Lotus.colors.ink else Lotus.colors.hairline))
                }
            }
        }
        Hairline()
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // Each set is shown by its first sticker, as in Lifebear; the recent ones by a clock.
                if (recent.isNotEmpty()) PackTab(stringResource(R.string.stickers_recent), page == RECENT, onClick = { chosen = RECENT }) {
                    Icon(LotusIcons.History, null, tint = if (page == RECENT) Lotus.colors.ink else Lotus.colors.inkFaint, modifier = Modifier.size(22.dp))
                }
                StickerPack.entries.forEach { p ->
                    PackTab(stringResource(p.label), page == p.name, onClick = { chosen = p.name }) {
                        Image(painterResource(StickerArt.entries.first { it.pack == p }.image), null, modifier = Modifier.size(26.dp))
                    }
                }
            }
            IconButton(onClick = onClose) { Icon(LotusIcons.Close, stringResource(R.string.stickers_close), tint = Lotus.colors.inkFaint) }
        }
    }
}

private const val RECENT = "recent"

/** Five to a row, as in Lifebear. */
private const val TRAY_COLUMNS = 5

private val TRAY_ITEM = 64.dp

/** How tall the tray is above the navigation bar, with and without its line of help. */
val TRAY_HEIGHT = 200.dp
val TRAY_HINT = 22.dp

/** A set of stickers as a picture: the chosen one sits on a grey disc; its name for TalkBack and a long press. */
@Composable
private fun PackTab(label: String, selected: Boolean, onClick: () -> Unit, icon: @Composable () -> Unit) {
    Tip(label) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (selected) Lotus.colors.accentSoft else Color.Transparent)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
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
            .clip(RoundedCornerShape(12.dp))
            .stickerGestures(
                key = art,
                origin = { origin },
                onTap = { tap(art) },
                onLift = { drag(StickerDrag(art, it)) },
                onMove = { drag(StickerDrag(art, it)) },
                onDrop = { drop() },
                onCancel = { drag(null) },
            )
            .semantics {
                role = Role.Button
                contentDescription = label
                onClick { tap(art); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(art.image), null, Modifier.size(44.dp))
    }
}

/**
 * A sticker's one gesture, as in Lifebear: a tap, or a press held until it lifts, then carried
 * and let go. Being one gesture, a long press never also counts as a tap. Positions are in root
 * coordinates; [origin] is the element's top left there. A scroll that takes the finger first
 * is neither.
 */
fun Modifier.stickerGestures(
    key: Any,
    origin: () -> Offset,
    onTap: () -> Unit,
    onLift: (Offset) -> Unit,
    onMove: (Offset) -> Unit,
    onDrop: () -> Unit,
    onCancel: () -> Unit,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        // Taken at once, so the day under it does not also count the press as its own.
        val down = awaitFirstDown().also { it.consume() }
        var ended = false
        var up: PointerInputChange? = null
        withTimeoutOrNull(LIFT_MS) {
            up = waitForUpOrCancellation()
            ended = true
        }
        if (ended) {
            up?.let { it.consume(); onTap() }
            return@awaitEachGesture
        }
        var finger = origin() + down.position
        onLift(finger)
        val done = drag(down.id) { change ->
            finger += change.positionChange()
            change.consume()
            onMove(finger)
        }
        if (done) onDrop() else onCancel()
    }
}

/** How long a sticker is held before it lifts: a little quicker than the system's long press, so it comes up as soon as it is meant. */
private const val LIFT_MS = 300L

/**
 * The lifted sticker, drawn above the finger so the finger never hides it. [center]
 * is in the parent's coordinates and is exactly where the sticker will land. As in
 * Lifebear it is already the size it will be on the day ([size]), inside a dashed
 * ring that turns solid ink over a day it can land on.
 */
@Composable
fun DraggedSticker(art: StickerArt, center: Offset, valid: Boolean, size: Dp = 24.dp) {
    val half = with(LocalDensity.current) { 28.dp.toPx() }
    val ring = if (valid) Lotus.colors.accent else Lotus.colors.inkFaint
    // Lifted off the page: it comes up a little, quickly.
    val lift = remember { Animatable(0.7f) }
    LaunchedEffect(Unit) { lift.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessHigh)) }
    Box(
        Modifier
            .offset { IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()) }
            .graphicsLayer { scaleX = lift.value; scaleY = lift.value }
            .size(56.dp)
            .drawBehind {
                val w = 1.5.dp.toPx()
                val dash = 4.dp.toPx()
                drawCircle(ring, radius = (this.size.minDimension - w) / 2, style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash * 0.75f))))
            },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(art.image), null, Modifier.size(size))
    }
}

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
