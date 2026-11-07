package org.foyue.lotus.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import org.foyue.lotus.R
import org.foyue.lotus.ui.lotus.LotusFigure
import org.foyue.lotus.ui.theme.Lotus

/**
 * What every tab's bar reaches: the side panel (Muse's ≡), 蓮寶 itself and 蓮寶's own panel; and a page
 * may hide the bottom bar while it needs the room (the sticker tray, as in Lifebear).
 * [LotusRoot] provides it.
 */
class Shell(val openSidePanel: () -> Unit, val openLotus: () -> Unit, val hideTabBar: (Boolean) -> Unit = {}, val showLotus: () -> Unit = {})

val LocalShell = staticCompositionLocalOf { Shell({}, {}) }

/** How tall the bar's row is. */
private val BarHeight = 64.dp

/** 蓮寶's place in the bar: its size, and how far its top lies above the bar's foot. */
val LotusSlotSize = 48.dp
val LotusSlotAbove = BarHeight - 8.dp

/**
 * The bar on every tab, as in Muse: ≡ for the side panel on the left, 蓮寶 whole in the middle with
 * no name (a tap opens it, and a count on it says what waits for a yes), and the page's one action on the right.
 * [lotusShown] lets a page hide 蓮寶 while its own big one is in view; with [lotusDrawn] false something
 * else draws the child in the same place, and only the button is here.
 */
@Composable
fun TabTopBar(
    modifier: Modifier = Modifier,
    mood: LotusMood = LotusMood.Idle,
    lotusShown: Boolean = true,
    lotusDrawn: Boolean = true,
    pending: Int = 0,
    onLotus: () -> Unit = LocalShell.current.showLotus,
    onLotusHold: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    val shell = LocalShell.current
    Box(
        modifier
            .fillMaxWidth()
            .zIndex(1f)
            .statusBarsPadding()
            .height(BarHeight),
    ) {
        FloatingCircle(onClick = shell.openSidePanel, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 8.dp)) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(22.dp))
        }
        if (lotusShown) {
            LotusFigureButton(mood, pending, onLotus, onLotusHold, Modifier.align(Alignment.TopCenter).padding(top = 8.dp).size(LotusSlotSize), drawn = lotusDrawn, hasMood = mood != LotusMood.Idle)
        }
        if (action != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 8.dp)) { action() }
        }
    }
}

/** 蓮寶 small and whole, with a count of what waits for a yes. A tap is [onClick], a long press [onHold]; its name is for TalkBack. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LotusFigureButton(mood: LotusMood, pending: Int, onClick: () -> Unit, onHold: (() -> Unit)?, modifier: Modifier = Modifier, drawn: Boolean = true, hasMood: Boolean = true) {
    val label = if (pending > 0) stringResource(R.string.panel_open_pending, pending) else stringResource(R.string.lotus_page_open)
    val talk = stringResource(R.string.lotus_talk)
    Box(
        modifier
            .combinedClickable(
                interactionSource = null,
                indication = null,
                role = Role.Button,
                onLongClickLabel = if (onHold != null) talk else null,
                onLongClick = onHold,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) {
                contentDescription = label
                // What waits for a yes is said aloud as it comes; to the eye it is only the count.
                if (pending > 0) liveRegion = LiveRegionMode.Polite
            },
    ) {
        if (drawn) LotusFigure(mood.takeIf { hasMood }, Modifier.fillMaxSize())
        if (pending > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Lotus.colors.accent),
                contentAlignment = Alignment.Center,
            ) {
                Text(pending.toString(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Lotus.colors.paper)
            }
        }
    }
}

/** The page's name, large and to the left under the bar (Muse's "Goals", "Ideas"). */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp).semantics { heading() },
    )
}
