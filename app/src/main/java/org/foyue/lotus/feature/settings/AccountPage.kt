package org.foyue.lotus.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AccountInfo
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.theme.Lotus

/**
 * 帳號, optional: without one the app works as it always has. Signed out, one form that signs
 * in or makes an account, and a way back in by email. Signed in, the account's name, a bound
 * email (the only way to recover a lost password), a new password and signing out.
 */
@Composable
internal fun AccountPage(vm: SettingsViewModel) {
    val account by vm.account.collectAsStateWithLifecycle()
    val busy by vm.accountBusy.collectAsStateWithLifecycle()
    val said by vm.accountSaid.collectAsStateWithLifecycle()
    val signedIn = account
    if (signedIn == null) SignedOut(vm, busy) else SignedIn(vm, signedIn, busy)
    said?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft) }
}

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
    Text(stringResource(R.string.account_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(stringResource(R.string.account_sign_in), way == Way.SignIn) { way = Way.SignIn }
        Choice(stringResource(R.string.account_register), way == Way.Register) { way = Way.Register }
    }
    Field(login, { login = it.trim() }, stringResource(R.string.account_login), KeyboardType.Email)
    Field(password, { password = it }, stringResource(if (way == Way.Register) R.string.account_password_new else R.string.account_password), KeyboardType.Password, secret = true)
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(
            onClick = {
                vm.account(after = { password = "" }) { if (way == Way.Register) register(login, password) else login(login, password) }
            },
            enabled = !busy && login.isNotBlank() && password.isNotEmpty(),
        ) { Text(stringResource(if (way == Way.Register) R.string.account_register else R.string.account_sign_in)) }
        if (way == Way.SignIn) {
            TextButton(onClick = { way = Way.Reset }) { Text(stringResource(R.string.account_forgot), color = Lotus.colors.inkSoft) }
        }
    }
}

/** A lost password, set again by a code sent to the bound email; it signs in too. */
@Composable
private fun Reset(vm: SettingsViewModel, busy: Boolean, email: String, onBack: () -> Unit) {
    var address by rememberSaveable { mutableStateOf(email.takeIf { '@' in it }.orEmpty()) }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    Text(stringResource(R.string.account_reset), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.account_reset_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    CodeFields(vm, busy, address, { address = it.trim() }, code, { code = it }, reset = true)
    Field(password, { password = it }, stringResource(R.string.account_password_new), KeyboardType.Password, secret = true)
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(
            onClick = { vm.account(after = { password = ""; code = "" }) { resetPassword(address, code, password) } },
            enabled = !busy && address.isNotBlank() && code.length == 6 && password.isNotEmpty(),
        ) { Text(stringResource(R.string.account_reset_action)) }
        TextButton(onClick = onBack) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
    }
}

@Composable
private fun SignedIn(vm: SettingsViewModel, account: AccountInfo, busy: Boolean) {
    Text(account.name, style = MaterialTheme.typography.titleMedium)
    Text(stringResource(R.string.account_signed_in_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    if (!account.emailVerified) {
        Hairline(Modifier.padding(vertical = 4.dp))
        var address by rememberSaveable { mutableStateOf(account.email.orEmpty()) }
        var code by rememberSaveable { mutableStateOf("") }
        Text(stringResource(R.string.account_bind), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.account_bind_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        CodeFields(vm, busy, address, { address = it.trim() }, code, { code = it }, reset = false)
        FilledTonalButton(
            onClick = { vm.account(done = null, after = { code = "" }) { bindEmail(address, code) } },
            enabled = !busy && address.isNotBlank() && code.length == 6,
        ) { Text(stringResource(R.string.account_bind_action)) }
    }
    Hairline(Modifier.padding(vertical = 4.dp))
    var changing by rememberSaveable { mutableStateOf(false) }
    if (!changing) {
        TextButton(onClick = { changing = true }) { Text(stringResource(R.string.account_change_password), color = Lotus.colors.ink) }
    } else {
        var old by rememberSaveable { mutableStateOf("") }
        var password by rememberSaveable { mutableStateOf("") }
        val changed = stringResource(R.string.account_password_changed)
        Field(old, { old = it }, stringResource(R.string.account_password_old), KeyboardType.Password, secret = true)
        Field(password, { password = it }, stringResource(R.string.account_password_new), KeyboardType.Password, secret = true)
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalButton(
                onClick = { vm.account(done = changed, after = { old = ""; password = ""; changing = false }) { changePassword(old, password) } },
                enabled = !busy && old.isNotEmpty() && password.isNotEmpty(),
            ) { Text(stringResource(R.string.settings_key_save)) }
            TextButton(onClick = { changing = false }) { Text(stringResource(R.string.cancel), color = Lotus.colors.inkSoft) }
        }
    }
    TextButton(onClick = vm::logout, enabled = !busy) { Text(stringResource(R.string.account_sign_out), color = Lotus.colors.fault) }
}

/** An email, a button that sends it a code, and the box for the code. */
@Composable
private fun CodeFields(
    vm: SettingsViewModel,
    busy: Boolean,
    email: String,
    onEmail: (String) -> Unit,
    code: String,
    onCode: (String) -> Unit,
    reset: Boolean,
) {
    val sent = stringResource(R.string.account_code_sent)
    Field(email, onEmail, stringResource(R.string.account_email), KeyboardType.Email)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Field(code, { onCode(it.filter(Char::isDigit).take(6)) }, stringResource(R.string.account_code), KeyboardType.NumberPassword)
        }
        TextButton(onClick = { vm.account(done = sent) { sendCode(email, reset) } }, enabled = !busy && '@' in email) {
            Text(stringResource(R.string.account_send_code), color = Lotus.colors.ink)
        }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, secret: Boolean = false) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        modifier = Modifier.fillMaxWidth(),
    )
}
