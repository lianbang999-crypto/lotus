package org.foyue.lotus.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.BackupException
import org.foyue.lotus.data.BackupManifest
import org.foyue.lotus.data.Snapshot
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class BackupViewModel(private val c: AppContainer) : ViewModel() {
    sealed interface State {
        data object Idle : State
        data object Working : State
        data class Exported(val manifest: BackupManifest) : State
        data class Failed(val reason: BackupException.Reason?) : State

        /** Checked and put aside; restoring waits for the user to confirm. */
        data class Staged(val manifest: BackupManifest) : State
    }

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state.asStateFlow()

    private val _snapshots = MutableStateFlow<List<Snapshot>>(emptyList())
    val snapshots: StateFlow<List<Snapshot>> = _snapshots.asStateFlow()

    init {
        viewModelScope.launch { refresh() }
    }

    private suspend fun refresh() {
        _snapshots.value = runCatching { c.backups.snapshots() }.getOrDefault(emptyList())
    }

    fun export(uri: Uri) = act {
        val out = c.appContext.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("No output")
        State.Exported(out.use { c.backups.export(it) })
    }

    fun open(uri: Uri) = act {
        val input = c.appContext.contentResolver.openInputStream(uri) ?: throw IOException("No input")
        State.Staged(input.use { c.backups.stage(it) })
    }

    fun open(snapshot: Snapshot) = act { State.Staged(snapshot.file.inputStream().use { c.backups.stage(it) }) }

    fun cancel() {
        viewModelScope.launch { c.backups.discardStaged() }
        _state.value = State.Idle
    }

    /** Keeps what is here as a snapshot, then restarts into the restored data. */
    fun confirm(restart: () -> Unit) = act {
        c.backups.commitStaged()
        restart()
        State.Idle
    }

    private fun act(block: suspend () -> State) {
        if (_state.value == State.Working) return
        _state.value = State.Working
        viewModelScope.launch {
            _state.value = try {
                block()
            } catch (e: BackupException) {
                State.Failed(e.reason)
            } catch (e: IOException) {
                State.Failed(null)
            }
            refresh()
        }
    }
}

/** 備份與恢復, a page of settings: export to a file, restore from one or from the phone's own snapshots. */
@Composable
fun BackupSection() {
    val vm = lotusViewModel { BackupViewModel(it) }
    val state by vm.state.collectAsStateWithLifecycle()
    val snapshots by vm.snapshots.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val today = remember { DateTimeFormatter.ofPattern("yyyyMMdd").format(LocalDate.now()) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let(vm::export)
    }
    val opener = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.open(it) }
    }
    val working = state == BackupViewModel.State.Working

    Text(stringResource(R.string.backup_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = { exporter.launch("lotus-backup-$today.zip") }, enabled = !working) {
            Text(stringResource(R.string.backup_export))
        }
        TextButton(onClick = { opener.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = !working) {
            Text(stringResource(R.string.backup_restore_file), color = Lotus.colors.accent)
        }
    }
    when (val s = state) {
        BackupViewModel.State.Working -> Text(stringResource(R.string.backup_working), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft)
        is BackupViewModel.State.Exported -> Text(
            // Sittings are not records, so a phone used for counting alone would otherwise read 共 0 條記錄.
            when {
                s.manifest.recitations > 0 && s.manifest.books > 0 ->
                    stringResource(R.string.backup_exported_sittings_books, s.manifest.records, s.manifest.recitations, s.manifest.books)
                s.manifest.recitations > 0 -> stringResource(R.string.backup_exported_sittings, s.manifest.records, s.manifest.recitations)
                s.manifest.books > 0 -> stringResource(R.string.backup_exported_books, s.manifest.records, s.manifest.books)
                else -> stringResource(R.string.backup_exported, s.manifest.records)
            },
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.good,
        )
        is BackupViewModel.State.Failed -> Text(
            stringResource(
                when (s.reason) {
                    BackupException.Reason.NotABackup -> R.string.backup_err_not_backup
                    BackupException.Reason.Newer -> R.string.backup_err_newer
                    BackupException.Reason.Damaged -> R.string.backup_err_damaged
                    null -> R.string.backup_err_io
                },
            ),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.fault,
        )
        else -> Unit
    }

    if (snapshots.isNotEmpty()) {
        Text(stringResource(R.string.backup_snapshots), style = MaterialTheme.typography.titleMedium)
        Column {
            snapshots.forEach { snap ->
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(takenAt(context, snap.manifest.createdAt), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.backup_counts, snap.manifest.records, snap.manifest.memories, snap.manifest.chats) +
                                sittings(snap.manifest.recitations),
                            style = MaterialTheme.typography.bodySmall,
                            color = Lotus.colors.inkFaint,
                        )
                    }
                    TextButton(onClick = { vm.open(snap) }, enabled = !working) {
                        Text(stringResource(R.string.backup_restore), color = Lotus.colors.accent)
                    }
                }
            }
        }
    }

    (state as? BackupViewModel.State.Staged)?.let { s ->
        AlertDialog(
            onDismissRequest = vm::cancel,
            title = { Text(stringResource(R.string.backup_confirm_title, takenAt(context, s.manifest.createdAt))) },
            text = {
                Text(
                    stringResource(R.string.backup_counts, s.manifest.records, s.manifest.memories, s.manifest.chats) +
                        sittings(s.manifest.recitations) +
                        (if (s.manifest.books > 0) " · " + stringResource(R.string.backup_counts_books, s.manifest.books) else "") + "\n\n" +
                        stringResource(R.string.backup_confirm_text),
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.confirm { restart(context) } }) {
                    Text(stringResource(R.string.backup_restore), color = Lotus.colors.fault)
                }
            },
            dismissButton = { TextButton(onClick = vm::cancel) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The sittings a backup holds, said only where there are some; they are not records and are not counted as any. */
@Composable
private fun sittings(count: Int): String = if (count > 0) " · " + stringResource(R.string.backup_counts_sittings, count) else ""

private fun takenAt(context: Context, millis: Long): String =
    DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR)

/** Starts the app afresh, so the restored data is what everything opens. */
private fun restart(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    context.startActivity(Intent.makeRestartActivityTask(launch.component))
    Runtime.getRuntime().exit(0)
}
