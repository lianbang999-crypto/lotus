package org.foyue.lotus.feature.nianfo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import org.foyue.lotus.R
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus

/*
 * What the 念佛 and 功過格 pages share. Each is one picture to be touched, and all that is not the picture
 * keeps out of its way: back and a name above, the rest in one menu, and what can be taken back comes
 * up only when there is something to take back.
 */

/** One thing in a stage's menu. */
internal class StageItem(
    val icon: ImageVector,
    val label: String,
    /** For something turned on or off: whether it is on. It stays on the menu's word, with a tick beside it. */
    val checked: Boolean? = null,
    val onClick: () -> Unit,
)

/** Back, the page's name in the middle, and one menu. */
@Composable
internal fun StageBar(onBack: () -> Unit, items: List<StageItem>, center: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FloatingCircle(onClick = onBack) {
            Icon(LotusIcons.ArrowLeft, contentDescription = stringResource(R.string.back), modifier = Modifier.size(22.dp))
        }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) { center() }
        Box {
            FloatingCircle(onClick = { open = true }) {
                Icon(LotusIcons.DotsVertical, contentDescription = stringResource(R.string.stage_more), modifier = Modifier.size(22.dp))
            }
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shadowElevation = 8.dp,
                tonalElevation = 0.dp,
            ) {
                items.forEach { item ->
                    DropdownMenuItem(
                        text = { androidx.compose.material3.Text(item.label) },
                        leadingIcon = { Icon(item.icon, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(20.dp)) },
                        trailingIcon = item.checked?.let { on ->
                            { if (on) Icon(LotusIcons.Check, stringResource(R.string.stage_on), tint = Lotus.colors.inkSoft, modifier = Modifier.size(18.dp)) else Spacer(Modifier.size(18.dp)) }
                        },
                        onClick = {
                            open = false
                            item.onClick()
                        },
                    )
                }
            }
        }
    }
}

/** Taking back, there only for a little while after something was done. It keeps its room so that nothing moves when it goes. */
@Composable
internal fun StageUndo(visible: Boolean, label: String, animate: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible,
            enter = fadeIn(tween(if (animate) 160 else 0)),
            exit = fadeOut(tween(if (animate) 280 else 0)),
        ) {
            TipIconButton(LotusIcons.Undo, label, onClick, tint = Lotus.colors.inkSoft)
        }
    }
}

/**
 * Calls [onPulled] once when a finger has been drawn up far enough. Until then it leaves the touch alone, so that
 * a thumb that wanders during a long sitting still counts its tap; past that it takes the touch, and no tap follows.
 */
internal fun Modifier.pullUp(distance: Dp, onPulled: () -> Unit): Modifier = pointerInput(Unit) {
    val far = distance.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        var pulled = false
        while (true) {
            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
            val up = down.position.y - change.position.y
            if (!pulled && up > far && abs(change.position.x - down.position.x) < up) {
                pulled = true
                onPulled()
            }
            if (pulled) change.consume()
            if (!change.pressed) break
        }
    }
}
