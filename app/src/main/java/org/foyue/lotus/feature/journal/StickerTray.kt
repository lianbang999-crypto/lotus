package org.foyue.lotus.feature.journal

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

/**
 * A sticker being dragged: from the tray, or [moving] one already on a day.
 * [finger] is in root coordinates.
 */
data class StickerDrag(val art: StickerArt, val finger: Offset, val moving: Sticker? = null)

/**
 * The sticker tray, rising from the bottom like the day drawer while the month
 * stays in view. Tap a sticker to put it on the selected day; press and hold to
 * lift it and drag it onto any day.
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
    var page by rememberSaveable { mutableStateOf(if (recent.isEmpty()) StickerPack.Practice.name else RECENT) }
    val shown = if (page == RECENT) recent.mapNotNull(StickerArt::of) else StickerArt.entries.filter { it.pack.name == page }
    val shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
    Column(
        modifier
            .fillMaxWidth()
            .shadow(12.dp, shape, clip = false)
            .clip(shape)
            .background(if (LocalDarkTheme.current) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.background),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.stickers), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
            Text(
                stringResource(if (hasDay) R.string.stickers_hint else R.string.stickers_pick_day),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                maxLines = 1,
                modifier = Modifier.weight(1f).padding(start = 10.dp),
            )
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, stringResource(R.string.stickers_close), tint = Lotus.colors.inkFaint) }
        }
        LazyHorizontalGrid(
            rows = GridCells.Fixed(2),
            modifier = Modifier.fillMaxWidth().height(136.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(shown, key = { it.key }) { art -> TrayItem(art, onTap, onDrag, onDrop) }
        }
        Hairline()
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (recent.isNotEmpty()) PackTab(stringResource(R.string.stickers_recent), page == RECENT) { page = RECENT }
            StickerPack.entries.forEach { p -> PackTab(stringResource(p.label), page == p.name) { page = p.name } }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private const val RECENT = "recent"

@Composable
private fun TrayItem(art: StickerArt, onTap: (StickerArt) -> Unit, onDrag: (StickerDrag?) -> Unit, onDrop: () -> Unit) {
    val label = stringResource(art.label)
    var origin by remember { mutableStateOf(Offset.Zero) }
    val drag by rememberUpdatedState(onDrag)
    val drop by rememberUpdatedState(onDrop)
    Box(
        Modifier
            .size(64.dp)
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button) { onTap(art) }
            .pointerInput(art) {
                var finger = Offset.Zero
                detectDragGesturesAfterLongPress(
                    onDragStart = { at -> finger = origin + at; drag(StickerDrag(art, finger)) },
                    onDrag = { change, delta -> change.consume(); finger += delta; drag(StickerDrag(art, finger)) },
                    onDragEnd = { drop() },
                    onDragCancel = { drag(null) },
                )
            }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Image(painterResource(art.image), null, Modifier.size(48.dp))
    }
}

@Composable
private fun PackTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
        color = if (selected) Lotus.colors.paper else Lotus.colors.inkSoft,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (selected) Lotus.colors.accent else Color.Transparent)
            .border(1.dp, if (selected) Color.Transparent else Lotus.colors.hairline, CircleShape)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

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
    Box(
        Modifier
            .offset { IntOffset((center.x - half).roundToInt(), (center.y - half).roundToInt()) }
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
