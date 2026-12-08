package org.foyue.lotus.ui.components

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus

/**
 * The way to turn notifications on, wherever the app offers it: Android's own question where there
 * is still one to put, and the app's notification settings where there is not (before Android 13,
 * or once the question has been put and answered), so the tap always leads somewhere.
 */
@Composable
fun rememberAllowNotifications(): () -> Unit {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    // True until the flow arrives, so an early tap opens the settings page rather than launching a
    // question Android would not show.
    val asked by container.settings.notifyAsked.collectAsStateWithLifecycle(true)
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    return {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !asked) {
            container.appScope.launch { container.settings.setNotifyAsked() }
            ask.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            context.startActivity(
                Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }
}

/**
 * 齋日提醒 is on without being asked for, so Android's own question would come with nothing said.
 * This is said first, in the app's own words: what will be reminded and when. 開啟通知 puts
 * Android's question; 稍後 leaves it, and 設定 › 提醒 keeps the same words and the same button for
 * whenever the user wants it. It is said once, never again on its own.
 */
@Composable
fun NotifyAsk(onDone: () -> Unit) {
    val allow = rememberAllowNotifications()
    AlertDialog(
        onDismissRequest = onDone,
        text = { Text(stringResource(R.string.notify_eve_ask)) },
        confirmButton = {
            TextButton(onClick = { allow(); onDone() }) {
                Text(stringResource(R.string.tool_allow_notifications), color = Lotus.colors.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDone) { Text(stringResource(R.string.notify_later)) }
        },
    )
}
