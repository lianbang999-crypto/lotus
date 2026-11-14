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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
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
class Shell(val openSidePanel: () -> Unit, val openLotus: () -> Unit, val hideTabBar: (Boolean) -> Unit = {})

val LocalShell = staticCompositionLocalOf { Shell({}, {}) }

/** How tall the bar's row is, as Muse's (measured on its Android app, 2026-11-11): 14dp, a 48dp circle, 14dp. */
val TabBarHeight = 76.dp

/** Where the bar's circles and 蓮寶 begin, below the status bar, and how far the circles stand from the sides. */
val TabBarTop = 14.dp
val TabBarSide = 16.dp

/**
 * 蓮寶's place in the bar: its top level with the circles', so it hangs a little below the bar's foot over the page,
 * where the bust has already faded; and how far its top lies above the bar's foot. Smaller than Muse's 91dp (the
 * user, 11-14: 「尺寸要再小一點」).
 */
val LotusSlotSize = 76.dp
val LotusSlotAbove = TabBarHeight - TabBarTop

/**
 * The bar on every tab, as in Muse: ≡ for the side panel on the left and the page's one action on the right. Only
 * the 蓮寶 tab has 蓮寶 whole in the middle with no name ([lotus]; a tap opens it, and a count on it says what waits
 * for a yes); the other tabs are its own pages, not 蓮寶's (the user, 11-14: 「只在蓮寶頁出現」).
 * [lotusShown] lets the page hide 蓮寶 while its own big one is in view; with [lotusDrawn] false something
 * else draws the child in the same place, and only the button is here.
 */
@Composable
fun TabTopBar(
    modifier: Modifier = Modifier,
    mood: LotusMood = LotusMood.Idle,
    lotus: Boolean = false,
    lotusShown: Boolean = true,
    lotusDrawn: Boolean = true,
    pending: Int = 0,
    onLotus: () -> Unit = LocalShell.current.openLotus,
    onLotusHold: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    ground: Color = MaterialTheme.colorScheme.background,
) {
    val shell = LocalShell.current
    Box(
        modifier
            .fillMaxWidth()
            .zIndex(1f)
            .statusBarsPadding()
            .height(TabBarHeight)
            .fadeBelow(ground),
    ) {
        FloatingCircle(onClick = shell.openSidePanel, Modifier.align(Alignment.TopStart).padding(start = TabBarSide, top = TabBarTop)) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(24.dp))
        }
        // Its round place comes up softly as the big one on the day's page flies into it.
        if (lotus) AnimatedVisibility(lotusShown, Modifier.align(Alignment.TopCenter), enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
            LotusFigureButton(mood, pending, onLotus, onLotusHold, Modifier.lotusSlot(), drawn = lotusDrawn, hasMood = mood != LotusMood.Idle)
        }
        if (action != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(end = TabBarSide, top = TabBarTop)) { action() }
        }
    }
}

/** How far below the bar's foot what scrolls under it fades out, as in Muse, so nothing is cut off at a line. */
private val FadeBelow = 20.dp

/**
 * Draws, under the bar's foot and over the page, the page's [ground] fading to nothing: what scrolls up goes out
 * softly instead of being cut at the bar's edge. It takes no room and no touch.
 */
fun Modifier.fadeBelow(ground: Color): Modifier = drawBehind {
    val fade = FadeBelow.toPx()
    drawRect(
        Brush.verticalGradient(listOf(ground, ground.copy(alpha = 0f)), startY = size.height, endY = size.height + fade),
        topLeft = Offset(0f, size.height),
        size = Size(size.width, fade),
    )
}

/** 蓮寶's place in a bar of [TabBarHeight]: level with the circles, and let hang below the bar's foot. */
fun Modifier.lotusSlot(): Modifier = padding(top = TabBarTop).wrapContentHeight(Alignment.Top, unbounded = true).size(LotusSlotSize)

/** 蓮寶 small and whole, with a count of what waits for a yes. A tap is [onClick], a long press [onHold]; its name is for TalkBack. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LotusFigureButton(
    mood: LotusMood,
    pending: Int,
    onClick: () -> Unit,
    onHold: (() -> Unit)?,
    modifier: Modifier = Modifier,
    drawn: Boolean = true,
    hasMood: Boolean = true,
    label: String = if (pending > 0) stringResource(R.string.panel_open_pending, pending) else stringResource(R.string.panel_open),
) {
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
        // A round place of its own, as Muse's, the same white as the bar's circles; the bust fades out inside it.
        Box(Modifier.fillMaxSize().padding(1.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
            if (drawn) LotusFigure(mood.takeIf { hasMood }, Modifier.fillMaxSize())
        }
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

/** How far 蓮寶 hangs below the bar's foot. */
val LotusSlotBelow = LotusSlotSize - LotusSlotAbove

/** The page's name, large and to the left under the bar (Muse's "Goals", "Ideas"); no 蓮寶 hangs over it there. */
@Composable
fun PageTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp).semantics { heading() },
    )
}
