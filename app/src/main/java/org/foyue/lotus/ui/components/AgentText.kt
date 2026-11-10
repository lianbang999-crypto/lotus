package org.foyue.lotus.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.foyue.lotus.ask.Label

/** An agent's words as shown: its string resource, or the service's own text. */
@Composable
fun Label.text(): String = when (this) {
    is Label.Res -> stringResource(id)
    is Label.Plain -> text
}
