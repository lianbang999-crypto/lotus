package org.foyue.lotus.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import org.foyue.lotus.ui.theme.Lotus

/**
 * What every tab's bar reaches: the side panel (Muse's ≡) and 蓮寶's own panel; and a page
 * may hide the bottom bar while it needs the room (the sticker tray, as in Lifebear).
 * [LotusRoot] provides it.
 */
class Shell(val openSidePanel: () -> Unit, val openLotus: () -> Unit, val hideTabBar: (Boolean) -> Unit = {})

val LocalShell = staticCompositionLocalOf { Shell({}, {}) }

/** How tall the bar's row is; with [TabTopBar]'s `overlay` the avatar hangs below it over the page. */
private val BarHeight = 64.dp
private val AvatarSize = 88.dp
/** The status line under 蓮寶's name, with room for the fade to finish below it. */
private val StatusHeight = 48.dp
/** How far the fade under the bar runs from solid to clear. */
private val FadeLength = 20.dp

/**
 * The bar on every tab, as in Muse: ≡ for the side panel on the left, 蓮寶 in the middle on a
 * round ground with its name on a small pill (a tap opens its panel), and the page's one action
 * on the right. A quiet line under the name says what 蓮寶 is doing.
 *
 * With [overlay] the bar keeps only its row's height and the avatar hangs over the top of the
 * page below, which fades under it (Muse's main chat); [lotusShown] lets a page hide 蓮寶
 * while its own big one is in view.
 */
@Composable
fun TabTopBar(
    modifier: Modifier = Modifier,
    mood: LotusMood = LotusMood.Idle,
    lotusShown: Boolean = true,
    overlay: Boolean = false,
    pending: Int = 0,
    status: String? = null,
    onLotus: () -> Unit = LocalShell.current.openLotus,
    action: (@Composable () -> Unit)? = null,
) {
    val shell = LocalShell.current
    Box(
        modifier
            .fillMaxWidth()
            .zIndex(1f)
            .statusBarsPadding()
            .then(if (overlay) Modifier.height(BarHeight) else Modifier.heightIn(min = BarHeight)),
    ) {
        // Over the page: a fade from the ground, so the words passing under 蓮寶 and its status line
        // stay out of their way. It reaches as far down as what hangs over the page.
        if (overlay) {
            val reach = BarHeight + (if (lotusShown) AvatarSize - 8.dp else 0.dp) + (if (status != null) StatusHeight else 0.dp)
            val height by animateDpAsState(reach, tween(200), label = "fade")
            AnimatedVisibility(lotusShown || status != null, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .wrapContentHeight(Alignment.Top, unbounded = true)
                        .height(height)
                        // Solid behind everything that hangs there, fading only over its last stretch.
                        .background(Brush.verticalGradient(1f - FadeLength / height to Lotus.colors.ground, 1f to Lotus.colors.ground.copy(alpha = 0f))),
                )
            }
        }
        FloatingCircle(onClick = shell.openSidePanel, Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 8.dp)) {
            Icon(LotusIcons.Menu, stringResource(R.string.panel_side_open), modifier = Modifier.size(22.dp))
        }
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .then(if (overlay) Modifier.wrapContentHeight(Alignment.Top, unbounded = true) else Modifier)
                .padding(top = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(lotusShown, enter = fadeIn(tween(200)), exit = fadeOut(tween(150))) {
                LotusBadge(mood, pending, onLotus)
            }
            AnimatedContent(status, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(150)) }, label = "status") { s ->
                if (s != null) {
                    Text(
                        s,
                        style = MaterialTheme.typography.labelMedium,
                        color = Lotus.colors.inkFaint,
                        modifier = Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
        if (action != null) {
            Box(Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 8.dp)) { action() }
        }
    }
}

/** 蓮寶 on its round ground with its name on a pill tucked under it, and a count of what waits for a yes. */
@Composable
private fun LotusBadge(mood: LotusMood, pending: Int, onClick: () -> Unit) {
    val label = if (pending > 0) stringResource(R.string.panel_open_pending, pending) else stringResource(R.string.panel_open)
    Column(
        Modifier
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = label },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            LotusAvatar(mood = mood, disc = true, modifier = Modifier.size(AvatarSize))
            if (pending > 0) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-4).dp, y = 4.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Lotus.colors.accent),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(pending.toString(), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = Lotus.colors.paper)
                }
            }
        }
        Text(
            stringResource(R.string.agent_lotus),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier
                .offset(y = (-12).dp)
                .shadow(2.dp, CircleShape)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 14.dp, vertical = 4.dp),
        )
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
