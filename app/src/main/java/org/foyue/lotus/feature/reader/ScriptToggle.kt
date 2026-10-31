package org.foyue.lotus.feature.reader

import androidx.compose.foundation.layout.size
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.theme.Lotus

/**
 * 繁/简 in one tap, as e-book readers have it: the glyph names the script the text turns to.
 * 按原文 stays a choice in the reader's settings; from it the first tap goes to 繁體.
 */
@Composable
fun ScriptToggle(mode: ScriptMode, onScript: (ScriptMode) -> Unit) {
    val next = if (mode == ScriptMode.Traditional) ScriptMode.Simplified else ScriptMode.Traditional
    val label = stringResource(if (next == ScriptMode.Traditional) R.string.reader_to_traditional else R.string.reader_to_simplified)
    Tip(label) {
        IconButton(onClick = { onScript(next) }, modifier = Modifier.size(48.dp).semantics { contentDescription = label }) {
            Text(
                if (next == ScriptMode.Traditional) "繁" else "简",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = Lotus.colors.ink,
            )
        }
    }
}
