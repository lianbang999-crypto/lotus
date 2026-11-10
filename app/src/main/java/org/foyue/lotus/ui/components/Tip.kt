package org.foyue.lotus.ui.components

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import org.foyue.lotus.ui.theme.Lotus

/**
 * Where an icon stands in for words, its words are still there: TalkBack reads them, and a long
 * press shows them above the icon, as the bottom bar's icons do. [content] carries its own label.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Tip(label: String, content: @Composable () -> Unit) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        content = content,
    )
}

/** An icon-only button that names itself to TalkBack and on a long press. */
@Composable
fun TipIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Lotus.colors.ink,
    enabled: Boolean = true,
) {
    Tip(label) {
        IconButton(onClick = onClick, enabled = enabled, modifier = modifier) { Icon(icon, label, tint = tint) }
    }
}
