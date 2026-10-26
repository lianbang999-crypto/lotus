package org.foyue.lotus.feature.settings

import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.OpenAiCompatModel
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.feature.reader.label
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus

/**
 * Where to sign up with SiliconFlow for a key of one's own: the project's invite link. The project's
 * invite credit pays for everyone's free questions, and the screen says so.
 */
private const val SILICONFLOW_INVITE = "https://cloud.siliconflow.cn/i/qnzpj5VH"

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val wenchaoKeySet: StateFlow<Boolean> = c.secrets.present
        .map { SecretStore.WENCHAO_KEY in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val modelKeySet: StateFlow<Boolean> = c.secrets.present
        .map { SecretStore.MODEL_KEY in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val model: StateFlow<String> = c.settings.assistantModel.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val baseUrl: StateFlow<String> = c.settings.assistantBaseUrl.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /** Today's allowance on the project's service; null with a key of one's own, or before the first question. */
    val quota: StateFlow<Quota?> = combine(c.service.quota, modelKeySet) { q, own -> q.takeUnless { own } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch { c.service.refreshQuota() }
    }

    fun saveModelKey(key: String, done: () -> Unit) {
        viewModelScope.launch {
            c.secrets.put(SecretStore.MODEL_KEY, key.trim())
            done()
        }
    }

    fun removeModelKey() {
        viewModelScope.launch { c.secrets.remove(SecretStore.MODEL_KEY) }
    }

    sealed interface Check {
        data object Idle : Check
        data object Running : Check

        /** [current] is false when the chosen model is not among those offered. */
        data class Ok(val models: List<String>, val current: Boolean) : Check
        data class Failed(val kind: AskFailure.Kind, val words: String?) : Check
    }

    private val _check = MutableStateFlow<Check>(Check.Idle)
    val check: StateFlow<Check> = _check.asStateFlow()

    /** Asks the service for its models: proves the key and address work, and offers a list to pick from. */
    fun testConnection() {
        _check.value = Check.Running
        viewModelScope.launch {
            _check.value = try {
                val models = c.model.listModels()
                val chosen = model.value.ifBlank { OpenAiCompatModel.DEFAULT_MODEL }
                Check.Ok(models, chosen in models)
            } catch (e: AskFailure) {
                Check.Failed(e.kind, e.message)
            } catch (e: Exception) {
                Check.Failed(AskFailure.Kind.Protocol, null)
            }
        }
    }

    fun saveEndpoint(model: String, baseUrl: String, done: () -> Unit) {
        viewModelScope.launch {
            c.settings.setAssistantModel(model)
            c.settings.setAssistantBaseUrl(baseUrl)
            done()
        }
    }

    fun saveWenchaoKey(key: String, done: () -> Unit) {
        viewModelScope.launch {
            c.secrets.put(SecretStore.WENCHAO_KEY, key.trim())
            done()
        }
    }

    fun removeWenchaoKey() {
        viewModelScope.launch { c.secrets.remove(SecretStore.WENCHAO_KEY) }
    }

    val script: StateFlow<ScriptMode> = c.settings.script.stateIn(viewModelScope, SharingStarted.Eagerly, ScriptMode.Source)

    fun setScript(mode: ScriptMode) {
        viewModelScope.launch { c.settings.setScript(mode) }
    }

    val notificationsAllowed: Boolean get() = c.reminders.notificationsAllowed
    val exactReminders: Boolean get() = c.reminders.exact
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onAboutMe: () -> Unit) {
    val vm = lotusViewModel { SettingsViewModel(it) }
    val keySet by vm.wenchaoKeySet.collectAsStateWithLifecycle()
    val modelKeySet by vm.modelKeySet.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val script by vm.script.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    val context = LocalContext.current
    // Permissions can change in system settings while we are away.
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    val notifications = remember(resumed) { vm.notificationsAllowed }
    val exact = remember(resumed) { vm.exactReminders }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.settings_title), onBack = onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.settings_display), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.settings_script), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScriptMode.entries.forEach { m -> Choice(stringResource(m.label()), script == m) { vm.setScript(m) } }
            }
            Text(stringResource(R.string.settings_script_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)

            Hairline(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.settings_reminders), style = MaterialTheme.typography.titleLarge)
            StatusRow(
                title = stringResource(R.string.settings_notifications),
                status = stringResource(if (notifications) R.string.settings_notifications_on else R.string.settings_notifications_off),
                ok = notifications,
                onFix = {
                    context.startActivity(
                        Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
                    )
                },
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                StatusRow(
                    title = stringResource(R.string.settings_exact),
                    status = stringResource(if (exact) R.string.settings_exact_on else R.string.settings_exact_off),
                    ok = exact,
                    onFix = {
                        context.startActivity(
                            Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()),
                        )
                    },
                )
            }

            Hairline(Modifier.padding(vertical = 8.dp))
            BackupSection()

            Hairline(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.settings_lotus), style = MaterialTheme.typography.titleLarge)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onAboutMe),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.about_me), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.about_me_summary), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = Lotus.colors.inkFaint)
            }
            KeyRow(stringResource(R.string.settings_model_key), modelKeySet)
            Text(stringResource(R.string.settings_model_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            quota?.let { q ->
                Text(
                    stringResource(R.string.settings_quota_today, q.used, q.left, q.limit),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (q.usedUp) Lotus.colors.fault else Lotus.colors.inkSoft,
                )
            }
            if (!modelKeySet) {
                TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, SILICONFLOW_INVITE.toUri())) }) {
                    Text(stringResource(R.string.settings_get_key), color = Lotus.colors.accent)
                }
                Text(stringResource(R.string.settings_invite_note), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
            KeyEditor(isSet = modelKeySet, onSave = vm::saveModelKey, onRemove = vm::removeModelKey)
            EndpointEditor(vm)

            Hairline(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.settings_ai), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.settings_daan_status), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.settings_wenchao_key), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    stringResource(if (keySet) R.string.settings_key_set else R.string.settings_key_unset),
                    color = if (keySet) Lotus.colors.good else Lotus.colors.inkFaint,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(stringResource(R.string.settings_wenchao_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            OutlinedTextField(
                value = input,
                onValueChange = { input = it; saved = false },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(
                    onClick = { vm.saveWenchaoKey(input) { input = ""; saved = true } },
                    enabled = input.isNotBlank(),
                ) { Text(stringResource(R.string.settings_key_save)) }
                if (keySet) {
                    TextButton(onClick = vm::removeWenchaoKey) {
                        Text(stringResource(R.string.settings_key_remove), color = Lotus.colors.fault)
                    }
                }
                if (saved) Text(stringResource(R.string.settings_key_saved), color = Lotus.colors.good, style = MaterialTheme.typography.bodySmall)
            }

            Hairline(Modifier.padding(vertical = 8.dp))
            Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.settings_about_text), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        }
    }
}

@Composable
private fun StatusRow(title: String, status: String, ok: Boolean, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(status, style = MaterialTheme.typography.bodySmall, color = if (ok) Lotus.colors.good else Lotus.colors.inkFaint)
        }
        if (!ok) {
            TextButton(onClick = onFix) { Text(stringResource(R.string.settings_open_system), color = Lotus.colors.accent) }
        }
    }
}

@Composable
private fun KeyRow(title: String, isSet: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(
            stringResource(if (isSet) R.string.settings_key_set else R.string.settings_key_unset),
            color = if (isSet) Lotus.colors.good else Lotus.colors.inkFaint,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** A key field that never shows the stored key: it only replaces or removes it. */
@Composable
private fun KeyEditor(isSet: Boolean, onSave: (String, () -> Unit) -> Unit, onRemove: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = input,
        onValueChange = { input = it; saved = false },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = { onSave(input) { input = ""; saved = true } }, enabled = input.isNotBlank()) {
            Text(stringResource(R.string.settings_key_save))
        }
        if (isSet) {
            TextButton(onClick = onRemove) { Text(stringResource(R.string.settings_key_remove), color = Lotus.colors.fault) }
        }
        if (saved) Text(stringResource(R.string.settings_key_saved), color = Lotus.colors.good, style = MaterialTheme.typography.bodySmall)
    }
}

/** Which model, at which OpenAI-compatible address; blank keeps the defaults. */
@Composable
private fun EndpointEditor(vm: SettingsViewModel) {
    val model by vm.model.collectAsStateWithLifecycle()
    val baseUrl by vm.baseUrl.collectAsStateWithLifecycle()
    var modelInput by remember(model) { mutableStateOf(model) }
    var urlInput by remember(baseUrl) { mutableStateOf(baseUrl) }
    var saved by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = modelInput,
        onValueChange = { modelInput = it; saved = false },
        label = { Text(stringResource(R.string.settings_model_name)) },
        placeholder = { Text(OpenAiCompatModel.DEFAULT_MODEL) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val urlValid = urlInput.isBlank() || OpenAiCompatModel.isValidBaseUrl(urlInput)
    OutlinedTextField(
        value = urlInput,
        onValueChange = { urlInput = it; saved = false },
        label = { Text(stringResource(R.string.settings_model_url)) },
        placeholder = { Text(OpenAiCompatModel.SILICONFLOW) },
        isError = !urlValid,
        supportingText = if (urlValid) null else ({ Text(stringResource(R.string.settings_model_url_invalid)) }),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    val check by vm.check.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(
            onClick = { vm.saveEndpoint(modelInput, urlInput) { saved = true } },
            enabled = urlValid && (modelInput.trim() != model || urlInput.trim() != baseUrl),
        ) { Text(stringResource(R.string.settings_model_save)) }
        TextButton(onClick = vm::testConnection, enabled = check != SettingsViewModel.Check.Running) {
            Text(stringResource(R.string.settings_model_test), color = Lotus.colors.accent)
        }
        if (saved) Text(stringResource(R.string.settings_key_saved_short), color = Lotus.colors.good, style = MaterialTheme.typography.bodySmall)
    }
    when (val c = check) {
        SettingsViewModel.Check.Idle -> Unit
        SettingsViewModel.Check.Running -> Text(stringResource(R.string.settings_model_testing), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        is SettingsViewModel.Check.Failed -> Text(
            stringResource(
                when (c.kind) {
                    AskFailure.Kind.NeedsKey -> R.string.settings_model_need_key
                    AskFailure.Kind.Unauthorized -> R.string.settings_model_bad_key
                    AskFailure.Kind.Network -> R.string.chat_err_network
                    else -> R.string.settings_model_failed
                },
            ) + (c.words?.let { "（$it）" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.fault,
        )
        is SettingsViewModel.Check.Ok -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(if (c.current) R.string.settings_model_ok else R.string.settings_model_missing, c.models.size),
                style = MaterialTheme.typography.bodySmall,
                color = if (c.current) Lotus.colors.good else Lotus.colors.fault,
            )
            Box {
                TextButton(onClick = { picking = true }) { Text(stringResource(R.string.settings_model_pick), color = Lotus.colors.accent) }
                DropdownMenu(expanded = picking, onDismissRequest = { picking = false }) {
                    c.models.forEach { id ->
                        DropdownMenuItem(text = { Text(id, style = MaterialTheme.typography.bodyMedium) }, onClick = {
                            modelInput = id
                            saved = false
                            picking = false
                        })
                    }
                }
            }
        }
    }
}
