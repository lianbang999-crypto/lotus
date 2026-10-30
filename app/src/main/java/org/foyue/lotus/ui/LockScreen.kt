package org.foyue.lotus.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.foyue.lotus.LocalLaunchReady
import org.foyue.lotus.R
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.theme.Lotus

/**
 * What App 鎖 shows instead of the app: 蓮寶 at rest and one way in. The phone's own
 * prompt comes up at once; the button brings it back after the user put it away.
 */
@Composable
fun LockScreen(onUnlock: () -> Unit) {
    val ready = LocalLaunchReady.current
    LaunchedEffect(Unit) {
        ready()
        onUnlock()
    }
    Column(
        Modifier.fillMaxSize().background(Lotus.colors.ground).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(painterResource(R.drawable.lotus_idle), null, Modifier.size(120.dp))
        Text(
            stringResource(R.string.lock_locked),
            style = MaterialTheme.typography.titleMedium,
            color = Lotus.colors.inkSoft,
            modifier = Modifier.padding(top = 16.dp, bottom = 24.dp),
        )
        FilledTonalButton(onClick = onUnlock) {
            Icon(LotusIcons.Lock, null, Modifier.size(18.dp))
            Text(stringResource(R.string.lock_unlock), modifier = Modifier.padding(start = 8.dp))
        }
    }
}
