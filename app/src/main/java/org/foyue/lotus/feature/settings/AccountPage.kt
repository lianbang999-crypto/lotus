package org.foyue.lotus.feature.settings

import android.content.ClipData
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AccountInfo
import org.foyue.lotus.sync.SyncProblem
import org.foyue.lotus.sync.SyncStatus
import org.foyue.lotus.sync.SyncStopped
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat

/**
 * 帳號, optional: without one the app works as it always has. Signed out, one form that signs
 * in or makes an account, and a way back in by email. Signed in, the account's name, a bound
 * email (the only way to recover a lost password), a new password, signing out (asked once) and deleting the
 * account, and sync: one switch, a few plain lines before it is first on, the recovery code shown once, and what is
 * wrong when something is. What the service answers stands under the button that asked it ([AccountPart]).
 */
@Composable
internal fun AccountPage(vm: SettingsViewModel) {
    val account by vm.account.collectAsStateWithLifecycle()
    val busy by vm.accountBusy.collectAsStateWithLifecycle()
    val signedIn = account
    if (signedIn == null) SignedOut(vm, busy) else SignedIn(vm, signedIn, busy)
}

/** The parts of the account page that ask the service something; what it answers is said under the part's button. */
internal enum class AccountPart { Enter, Reset, Bind, Password, Sync, Delete }

private enum class Way { SignIn, Register, Reset }

@Composable
private fun SignedOut(vm: SettingsViewModel, busy: Boolean) {
    var way by rememberSaveable { mutableStateOf(Way.SignIn) }
    var login by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    if (way == Way.Reset) {
        Reset(vm, busy, email = login, onBack = { way = Way.SignIn })
        return
    }
    val register = way == Way.Register
    val ready = !busy && login.isNotBlank() && password.isNotEmpty()
    val enter = {
        if (ready) vm.account(AccountPart.Enter, after = { password = "" }) { if (register) register(login, password) else login(login, password) }
    }
    Text(stringResource(R.string.account_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(stringResource(R.string.account_sign_in), way == Way.SignIn) { way = Way.SignIn }
        Choice(stringResource(R.string.account_register), register) { way = Way.Register }
    }
    Field(login, { login = it.trim() }, stringResource(R.string.account_login), KeyboardType.Email, ContentType.Username)
    Secret(
        password, { password = it },
        stringResource(if (register) R.string.account_password_new else R.string.account_password),
        if (register) ContentType.NewPassword else ContentType.Password,
        onDone = enter,
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Act(vm, AccountPart.Enter, stringResource(if (register) R.string.account_register else R.string.account_sign_in), ready, enter)
        if (way == Way.SignIn) {
            TextButton(onClick = { way = Way.Reset }) { Text(stringResource(R.string.account_forgot), color = Lotus.colors.inkSoft) }
        }
    }
    Said(vm, AccountPart.Enter)
}

/** A lost password, set again by a code sent to the bound email; it signs in too. */
@Composable
private fun Reset(vm: SettingsViewModel, busy: Boolean, email: String, onBack: () -> Unit) {
    var address by rememberSaveable { mutableStateOf(email.takeIf { '@' in it }.orEmpty()) }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    val ready = !busy && address.isNotBlank() && code.length == 6 && password.isNotEmpty()
    val reset = { if (ready) vm.account(AccountPart.Reset, after = { password = ""; code = "" }) { resetPassword(address, code, password) } }
    Text(stringResource(R.string.account_reset), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.account_reset_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    CodeFields(vm, busy, AccountPart.Reset, address, { address = it.trim() }, code, { code = it }, reset = true)
    Secret(password, { password = it }, stringResource(R.string.account_password_new), ContentType.NewPassword, onDone = reset)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Act(vm, AccountPart.Reset, stringResource(R.string.account_reset_action), ready, reset)
        TextButton(onClick = onBack) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
    }
    Said(vm, AccountPart.Reset)
}

@Composable
private fun SignedIn(vm: SettingsViewModel, account: AccountInfo, busy: Boolean) {
    Text(account.name, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.account_signed_in_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    Hairline(Modifier.padding(vertical = 4.dp))
    SyncSection(vm, busy)
    if (!account.emailVerified) {
        Hairline(Modifier.padding(vertical = 4.dp))
        var address by rememberSaveable { mutableStateOf(account.email.orEmpty()) }
        var code by rememberSaveable { mutableStateOf("") }
        Text(stringResource(R.string.account_bind), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.account_bind_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        CodeFields(vm, busy, AccountPart.Bind, address, { address = it.trim() }, code, { code = it }, reset = false)
        Act(vm, AccountPart.Bind, stringResource(R.string.account_bind_action), !busy && address.isNotBlank() && code.length == 6) {
            vm.account(AccountPart.Bind, after = { code = "" }) { bindEmail(address, code) }
        }
        Said(vm, AccountPart.Bind)
    }
    Hairline(Modifier.padding(vertical = 4.dp))
    var changing by rememberSaveable { mutableStateOf(false) }
    if (!changing) {
        TextButton(onClick = { changing = true }) { Text(stringResource(R.string.account_change_password), color = Lotus.colors.ink) }
    } else {
        var old by rememberSaveable { mutableStateOf("") }
        var password by rememberSaveable { mutableStateOf("") }
        val changed = stringResource(R.string.account_password_changed)
        val ready = !busy && old.isNotEmpty() && password.isNotEmpty()
        val change = {
            if (ready) vm.account(AccountPart.Password, done = changed, after = { old = ""; password = ""; changing = false }) { changePassword(old, password) }
        }
        Secret(old, { old = it }, stringResource(R.string.account_password_old), ContentType.Password, ImeAction.Next)
        Secret(password, { password = it }, stringResource(R.string.account_password_new), ContentType.NewPassword, onDone = change)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Act(vm, AccountPart.Password, stringResource(R.string.settings_key_save), ready, change)
            TextButton(onClick = { changing = false }) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
        }
    }
    Said(vm, AccountPart.Password)
    var leaving by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { leaving = true }, enabled = !busy) { Text(stringResource(R.string.account_sign_out), color = Lotus.colors.fault) }
    if (leaving) {
        val syncing by vm.sync.collectAsStateWithLifecycle()
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text(stringResource(R.string.account_sign_out_title)) },
            text = {
                Text(
                    stringResource(R.string.account_sign_out_text) +
                        if (syncing.on) stringResource(R.string.account_sign_out_sync) else "",
                )
            },
            confirmButton = {
                TextButton(onClick = { leaving = false; vm.logout() }) { Text(stringResource(R.string.account_sign_out), color = Lotus.colors.fault) }
            },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    DeleteAccount(vm, busy)
}

/** Deleting the account, at the page's foot: what goes and what stays, and the password once more. */
@Composable
private fun DeleteAccount(vm: SettingsViewModel, busy: Boolean) {
    var asking by rememberSaveable { mutableStateOf(false) }
    if (!asking) {
        TextButton(onClick = { asking = true }, enabled = !busy) { Text(stringResource(R.string.account_delete), color = Lotus.colors.inkSoft) }
        return
    }
    var password by rememberSaveable { mutableStateOf("") }
    val ready = !busy && password.isNotEmpty()
    val delete = { if (ready) vm.deleteAccount(password) { password = ""; asking = false } }
    Hairline(Modifier.padding(vertical = 4.dp))
    Text(stringResource(R.string.account_delete), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.account_delete_text), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
    Secret(password, { password = it }, stringResource(R.string.account_password), ContentType.Password, onDone = delete)
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = delete, enabled = ready) {
            Text(stringResource(if (busy) R.string.account_wait else R.string.account_delete_action), color = Lotus.colors.fault)
        }
        TextButton(onClick = { asking = false; password = "" }) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
    }
    Said(vm, AccountPart.Delete)
}

/** An email, a button that sends it a code (and then waits the minute the service waits), and the box for the code. */
@Composable
private fun CodeFields(
    vm: SettingsViewModel,
    busy: Boolean,
    part: AccountPart,
    email: String,
    onEmail: (String) -> Unit,
    code: String,
    onCode: (String) -> Unit,
    reset: Boolean,
) {
    val sent = stringResource(R.string.account_code_sent)
    val sentAt by vm.codeSentAt.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sentAt) {
        while (true) {
            now = System.currentTimeMillis()
            if (now >= sentAt + CODE_GAP_MS) break
            delay(1000)
        }
    }
    val wait = ((sentAt + CODE_GAP_MS - now + 999) / 1000).toInt()
    Field(email, onEmail, stringResource(R.string.account_email), KeyboardType.Email, ContentType.EmailAddress)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Field(code, { onCode(it.filter(Char::isDigit).take(6)) }, stringResource(R.string.account_code), KeyboardType.NumberPassword, null)
        }
        TextButton(
            onClick = { vm.account(part, done = sent, code = true) { sendCode(email, reset) } },
            enabled = !busy && '@' in email && wait <= 0,
        ) {
            Text(
                if (wait > 0) stringResource(R.string.account_code_again, wait) else stringResource(R.string.account_send_code),
                color = if (wait > 0) Lotus.colors.inkFaint else Lotus.colors.ink,
            )
        }
    }
}

/** The part's one button; while its request runs, it says so, as stretching a password takes most of a second. */
@Composable
private fun Act(vm: SettingsViewModel, part: AccountPart, label: String, enabled: Boolean, onClick: () -> Unit) {
    val busy by vm.accountBusy.collectAsStateWithLifecycle()
    val at by vm.accountAt.collectAsStateWithLifecycle()
    FilledTonalButton(onClick = onClick, enabled = enabled && !busy) {
        Text(if (busy && at == part) stringResource(R.string.account_wait) else label)
    }
}

/** What the service last said for [part], under its button. */
@Composable
private fun Said(vm: SettingsViewModel, part: AccountPart) {
    val said by vm.accountSaid.collectAsStateWithLifecycle()
    val at by vm.accountAt.collectAsStateWithLifecycle()
    val words = said
    if (words != null && at == part) {
        Text(words, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, kind: ContentType?) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().semantics { if (kind != null) contentType = kind },
    )
}

/**
 * A password, hidden until its eye is tapped, named for the phone's password manager ([kind]: the one kept, or a new
 * one to keep). The keyboard's action goes on to the next box, or with [onDone] does what the part's button does.
 */
@Composable
private fun Secret(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    kind: ContentType,
    ime: ImeAction = ImeAction.Done,
    onDone: (() -> Unit)? = null,
) {
    var shown by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ime, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        trailingIcon = {
            TipIconButton(
                if (shown) LotusIcons.EyeOff else LotusIcons.Eye,
                stringResource(if (shown) R.string.account_hide_password else R.string.account_show_password),
                onClick = { shown = !shown },
                tint = Lotus.colors.inkSoft,
            )
        },
        modifier = Modifier.fillMaxWidth().semantics { contentType = kind },
    )
}

private const val CODE_GAP_MS = 60_000L

/** Where turning sync on has got to, on this page. */
internal sealed interface SyncStep {
    data object Idle : SyncStep
    /** What sync means; [other]: this phone's rows came from another account's sync, and would go into this one. */
    data class Explain(val other: Boolean = false) : SyncStep
    data object Password : SyncStep
    data object Recovery : SyncStep
    data class Code(val code: String) : SyncStep
}

internal fun problemText(p: SyncProblem): Int = when (p) {
    SyncProblem.Offline -> R.string.sync_offline
    SyncProblem.SignedOut -> R.string.sync_signed_out
    SyncProblem.Password -> R.string.sync_password
    SyncProblem.Recovery -> R.string.sync_recovery
    SyncProblem.UpdateApp -> R.string.sync_update_app
    SyncProblem.Clock -> R.string.sync_clock
    SyncProblem.Full -> R.string.sync_full
    SyncProblem.Unavailable -> R.string.sync_unavailable
    SyncProblem.Failed -> R.string.sync_failed
}

private fun stoppedText(s: SyncStopped): Int = when (s) {
    SyncStopped.Gone -> R.string.sync_stopped_gone
    SyncStopped.KeyChanged -> R.string.sync_stopped_key
    SyncStopped.Restored -> R.string.sync_stopped_restored
    SyncStopped.OtherAccount -> R.string.sync_stopped_other
}

/** One switch and a grey line under it; while being turned on, the step it is at; at the foot, deleting the vault. */
@Composable
private fun SyncSection(vm: SettingsViewModel, busy: Boolean) {
    val status by vm.sync.collectAsStateWithLifecycle()
    val step by vm.syncStep.collectAsStateWithLifecycle()
    var erase by rememberSaveable { mutableStateOf(false) }
    var startOver by rememberSaveable { mutableStateOf(false) }
    SwitchRow(stringResource(R.string.sync_title), syncLine(status), on = status.on || step != SyncStep.Idle) { on ->
        when {
            busy -> Unit
            on -> vm.syncAsk()
            step != SyncStep.Idle -> vm.syncBack()
            else -> vm.syncOff()
        }
    }
    when (val s = step) {
        SyncStep.Idle -> when {
            status.on && status.problem == SyncProblem.Password -> PasswordAsk(vm, busy, cancel = false)
            status.on && status.problem == SyncProblem.Recovery -> RecoveryAsk(vm, busy, cancel = false) { startOver = true }
        }
        is SyncStep.Explain -> {
            // Said first and in the ink: what turning it on would do with someone else's synced words.
            if (s.other) Text(stringResource(R.string.sync_explain_other), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.ink)
            listOf(R.string.sync_explain_1, R.string.sync_explain_2, R.string.sync_explain_3, R.string.sync_explain_4, R.string.sync_explain_files)
                .forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = vm::syncStart, enabled = !busy) { Text(stringResource(R.string.sync_start)) }
                TextButton(onClick = vm::syncBack) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
            }
        }
        SyncStep.Password -> PasswordAsk(vm, busy, cancel = true)
        SyncStep.Recovery -> RecoveryAsk(vm, busy, cancel = true) { startOver = true }
        is SyncStep.Code -> CodeShown(vm, busy, s.code)
    }
    Said(vm, AccountPart.Sync)
    if (status.on && step == SyncStep.Idle) {
        val mobile by vm.syncFilesOnMobile.collectAsStateWithLifecycle()
        SwitchRow(stringResource(R.string.sync_files_mobile), stringResource(R.string.sync_files_mobile_line), on = mobile, onChange = vm::setSyncFilesOnMobile)
        TextButton(onClick = { erase = true }, enabled = !busy) { Text(stringResource(R.string.sync_erase), color = Lotus.colors.fault) }
    }
    if (erase || startOver) {
        val over = startOver
        AlertDialog(
            onDismissRequest = { erase = false; startOver = false },
            title = { Text(stringResource(if (over) R.string.sync_start_over else R.string.sync_erase_title)) },
            text = { Text(stringResource(if (over) R.string.sync_start_over_text else R.string.sync_erase_text)) },
            confirmButton = {
                TextButton(onClick = { erase = false; startOver = false; vm.syncErase(startOver = over) }) {
                    Text(stringResource(if (over) R.string.sync_start_over else R.string.delete), color = Lotus.colors.fault)
                }
            },
            dismissButton = { TextButton(onClick = { erase = false; startOver = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun syncLine(s: SyncStatus): String = when {
    !s.on -> s.stopped?.let { stringResource(stoppedText(it)) } ?: stringResource(R.string.sync_off)
    s.busy -> stringResource(R.string.sync_busy)
    s.problem != null -> stringResource(problemText(s.problem))
    s.lastAt != null -> stringResource(R.string.sync_last, DateUtils.formatSameDayTime(s.lastAt, System.currentTimeMillis(), DateFormat.SHORT, DateFormat.SHORT).toString())
    else -> stringResource(R.string.sync_not_yet)
}

@Composable
private fun PasswordAsk(vm: SettingsViewModel, busy: Boolean, cancel: Boolean) {
    var password by rememberSaveable { mutableStateOf("") }
    if (cancel) Text(stringResource(R.string.sync_password), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
    val ready = !busy && password.isNotEmpty()
    val confirm = { if (ready) { vm.syncPassword(password); password = "" } }
    Secret(password, { password = it }, stringResource(R.string.account_password), ContentType.Password, onDone = confirm)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Act(vm, AccountPart.Sync, stringResource(R.string.confirm), ready, confirm)
        if (cancel) TextButton(onClick = vm::syncBack) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
    }
}

/** The recovery code typed in; without one, the vault can only be begun again from this phone. */
@Composable
private fun RecoveryAsk(vm: SettingsViewModel, busy: Boolean, cancel: Boolean, onStartOver: () -> Unit) {
    var code by rememberSaveable { mutableStateOf("") }
    if (cancel) Text(stringResource(R.string.sync_recovery), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
    Field(code, { code = it.take(48) }, stringResource(R.string.sync_code_field), KeyboardType.Ascii, null)
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = { vm.syncRecover(code) }, enabled = !busy && code.isNotBlank()) { Text(stringResource(R.string.confirm)) }
        TextButton(onClick = onStartOver, enabled = !busy) { Text(stringResource(R.string.sync_no_code), color = Lotus.colors.inkSoft) }
        if (cancel) TextButton(onClick = vm::syncBack) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
    }
}

/** The recovery code, shown once, in two lines that can be read off and copied; sync begins once it is written down. */
@Composable
private fun CodeShown(vm: SettingsViewModel, busy: Boolean, code: String) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }
    Text(stringResource(R.string.sync_code_title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.sync_code_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    SelectionContainer {
        Text(
            code.split('-').chunked(4).joinToString("\n") { it.joinToString("-") },
            style = MaterialTheme.typography.titleMedium,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = vm::syncCodeKept, enabled = !busy) { Text(stringResource(R.string.sync_code_kept)) }
        TextButton(onClick = {
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("code", code))) }
            copied = true
        }) { Text(stringResource(if (copied) R.string.sync_code_copied else R.string.copy), color = Lotus.colors.ink) }
        TextButton(onClick = vm::syncBack) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
    }
}

