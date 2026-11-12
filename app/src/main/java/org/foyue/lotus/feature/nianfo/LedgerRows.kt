package org.foyue.lotus.feature.nianfo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.data.Record
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus

/*
 * A day's beans as rows, the same on today's list and on an earlier day's: a tap on the words writes them, a
 * tap on the bean turns it over to the other colour, and 拿掉 takes it out at once, with ↶ for a little while.
 */

/** One bean: its line, or when it was put down; a tap writes, the bean turns over, and it can be taken out. */
@Composable
internal fun BeanRow(bean: Record, animate: Boolean, onWords: () -> Unit, onTurn: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        TurnableBean(bean.white, animate, onTurn)
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onWords).padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                bean.title.ifBlank { stringResource(R.string.ledger_time_and_words, bean.whenPut(), stringResource(R.string.ledger_add_words)) },
                style = MaterialTheme.typography.bodyMedium,
                color = if (bean.title.isBlank()) Lotus.colors.inkFaint else Lotus.colors.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onRemove) { Text(stringResource(R.string.ledger_remove), color = Lotus.colors.inkSoft) }
    }
}

/** A bean that a tap turns over, as a bean is turned in the hand: it shows its other side. */
@Composable
private fun TurnableBean(white: Boolean, animate: Boolean, onTurn: () -> Unit) {
    val name = stringResource(if (white) R.string.ledger_white else R.string.ledger_black)
    val action = stringResource(if (white) R.string.ledger_turn_black else R.string.ledger_turn_white)
    val turn by animateFloatAsState(if (white) 0f else 180f, tween(if (animate) 260 else 0), label = "turn")
    Tip(action) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = action, onClick = onTurn)
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            // Halfway round it is edge on; past that, the other side.
            Bean(turn < 90f, 22.dp, Modifier.graphicsLayer { rotationY = if (turn < 90f) turn else turn - 180f })
        }
    }
}

/** Something just done, which for a little while can be taken back. */
@Composable
internal fun UndoRow(said: String, sayIt: Boolean, animate: Boolean, onUndo: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (!sayIt) contentDescription = said
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageUndo(true, stringResource(R.string.ledger_undo), animate, onUndo)
        if (sayIt) {
            Text(said, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
            Spacer(Modifier.width(8.dp))
        }
    }
}

/** One line of words, for a bean or the vow: the keyboard's Done or ✓ puts it down. */
@Composable
internal fun WordsField(value: String, onChange: (String) -> Unit, onDone: () -> Unit, hint: String, lead: (@Composable () -> Unit)? = null) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        lead?.invoke()
        OutlinedTextField(
            value = value,
            onValueChange = {
                // A line, as the box says: Enter on a keyboard that has one finishes it, and a pasted break is a space.
                if (it.endsWith('\n')) {
                    onChange(it.trimEnd('\n').replace('\n', ' '))
                    onDone()
                } else {
                    onChange(it.replace('\n', ' '))
                }
            },
            placeholder = { Text(hint) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        TipIconButton(LotusIcons.Check, stringResource(R.string.ledger_words_done), onClick = onDone)
    }
}
