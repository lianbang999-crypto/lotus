package org.foyue.lotus.feature.journal

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus

@Composable
fun JournalScreen() {
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(20.dp)) {
        Text(stringResource(R.string.journal_title), style = MaterialTheme.typography.headlineMedium)
        Text(
            stringResource(R.string.journal_soon),
            style = MaterialTheme.typography.bodyLarge,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}
