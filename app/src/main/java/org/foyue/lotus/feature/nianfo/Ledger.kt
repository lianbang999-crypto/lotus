package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.theme.Lotus

/*
 * 功過格 as 大安法師 tells of it: a white bean for each good thought or deed, a black one for each
 * fault, so that the good grows and the faults lessen. The user's own, for themselves, as 印光大師
 * says it must be: off unless turned on in 設定, never read by 蓮寶, and nothing adds the beans up
 * across days, scores them or counts days in a row. A bean is a `Merit` or `Fault` record, private.
 */

/** A bean as drawn here: white or black in either theme, ringed so both show on any ground. */
@Composable
internal fun Bean(white: Boolean, size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(if (white) Color.White else BLACK_BEAN)
            .border(1.dp, Lotus.colors.inkFaint, CircleShape),
    )
}

private val BLACK_BEAN = Color(0xFF1C1C1C)

/** Whether a 功過格 record is a white bean; anything else of the day's is a black one. */
internal val Record.white: Boolean get() = kind == RecordType.Merit

/**
 * The 功過格's row among the 定課: today's beans, and a white and a black one to put down. A tap on
 * the row opens the day's, where a bean can be taken back; ⋮ puts the row away again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LedgerRow(beans: List<Record>, onBean: (white: Boolean) -> Unit, onOpen: () -> Unit, onHide: () -> Unit) {
    val title = stringResource(R.string.journal_section_reflection)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Bean(white = true, size = 10.dp)
                Bean(white = false, size = 10.dp)
            }
        }
        Column(Modifier.weight(1f).padding(top = 12.dp, start = 4.dp, end = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Lotus.colors.ink)
            if (beans.isEmpty()) {
                Text(stringResource(R.string.ledger_hint), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
            } else {
                val said = stringResource(R.string.ledger_today, beans.count { it.white }, beans.count { !it.white })
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 2.dp).clearAndSetSemantics { contentDescription = said },
                ) {
                    beans.forEach { Bean(it.white, 10.dp) }
                }
            }
        }
        BeanButton(white = true) { onBean(true) }
        BeanButton(white = false) { onBean(false) }
        var open by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { open = true }) {
                Icon(LotusIcons.DotsVertical, stringResource(R.string.practice_more, title), tint = Lotus.colors.inkFaint)
            }
            DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(text = { Text(stringResource(R.string.ledger_hide)) }, onClick = { open = false; onHide() })
            }
        }
    }
}

@Composable
private fun BeanButton(white: Boolean, onClick: () -> Unit) {
    val label = stringResource(if (white) R.string.ledger_add_white else R.string.ledger_add_black)
    Tip(label) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Bean(white, 20.dp)
        }
    }
}

/** Putting a bean down, with a line of what it was for if the user likes; [onPut] gets the line. */
@Composable
internal fun BeanDialog(white: Boolean, onPut: (String) -> Unit, onDismiss: () -> Unit) {
    var words by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Bean(white, 24.dp) },
        title = { Text(stringResource(if (white) R.string.ledger_add_white else R.string.ledger_add_black)) },
        text = {
            OutlinedTextField(
                value = words,
                onValueChange = { words = it.take(200) },
                placeholder = { Text(stringResource(R.string.ledger_words_hint)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onPut(words.trim()) }) { Text(stringResource(R.string.ledger_put)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
