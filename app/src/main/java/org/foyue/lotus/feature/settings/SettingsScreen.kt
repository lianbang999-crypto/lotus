package org.foyue.lotus.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val wenchaoKeySet: StateFlow<Boolean> = c.secrets.present
        .map { SecretStore.WENCHAO_KEY in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun saveWenchaoKey(key: String, done: () -> Unit) {
        viewModelScope.launch {
            c.secrets.put(SecretStore.WENCHAO_KEY, key.trim())
            done()
        }
    }

    fun removeWenchaoKey() {
        viewModelScope.launch { c.secrets.remove(SecretStore.WENCHAO_KEY) }
    }
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val vm = lotusViewModel { SettingsViewModel(it) }
    val keySet by vm.wenchaoKeySet.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.settings_title), onBack = onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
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
