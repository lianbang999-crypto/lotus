package org.foyue.lotus.ui.components

import android.content.Intent
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import org.foyue.lotus.R
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.ui.theme.Lotus

/**
 * A reminder was asked for, but notifications are off, so the phone would show nothing: said once
 * where the reminder is, with the way to turn them on. 蓮寶's card says it after the write, as the
 * card is what the user answers; written by hand (quick add, the editor) it is said before, where
 * the line about the reminder already is, so the user knows before the alarm is silently kept.
 * Read again at every return, as the user may have just turned them on there; it then simply goes.
 */
@Composable
fun ReminderOff(modifier: Modifier = Modifier) {
    val reminders = LocalAppContainer.current.reminders
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    if (remember(resumed) { reminders.notificationsAllowed }) return
    val context = LocalContext.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(R.string.tool_reminder_off),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.fault,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = {
            context.startActivity(
                Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }) { Text(stringResource(R.string.tool_allow_notifications), color = Lotus.colors.accent) }
    }
}
