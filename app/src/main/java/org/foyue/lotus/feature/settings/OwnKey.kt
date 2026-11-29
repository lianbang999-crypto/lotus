package org.foyue.lotus.feature.settings

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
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
import org.foyue.lotus.assistant.KeyFinder
import org.foyue.lotus.assistant.OpenAiCompatModel
import org.foyue.lotus.assistant.Provider
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus

/** Where a key of one's own is had cheaply; the project's invitation, said plainly under it. */
internal const val SILICONFLOW_INVITE = "https://cloud.siliconflow.cn/i/qnzpj5VH"

/**
 * A key of the user's own for 蓮寶: pasted, recognised, proved where it belongs and kept, all at once.
 * Nothing is kept until the service it belongs to has taken it.
 */
class OwnKeyViewModel(private val c: AppContainer) : ViewModel() {

    sealed interface Step {
        data object Idle : Step
        data object Checking : Step
        data class Refused(val name: String) : Step
        data class NoBalance(val name: String) : Step
        data object Unreachable : Step

        /** Its look fits no service we know; the user says which, and it is tried there alone. */
        data object Unknown : Step
    }

    private val _step = MutableStateFlow<Step>(Step.Idle)

    /** Goes up each time a key is taken, so the panel can empty its field. */
    private val _taken = MutableStateFlow(0)
    val taken: StateFlow<Int> = _taken.asStateFlow()
    val step: StateFlow<Step> = _step.asStateFlow()

    /** The key being tried, held only here until it is proved; never written anywhere before. */
    private var trying: String? = null

    /** What is kept now: where it goes, which model, and how the key starts and ends; null with none. */
    data class Kept(val provider: Provider?, val model: String, val masked: String)

    private val _masked = MutableStateFlow("")

    val kept: StateFlow<Kept?> = combine(c.secrets.present, c.settings.assistantBaseUrl, c.settings.assistantModel, _masked) { keys, url, model, masked ->
        if (SecretStore.MODEL_KEY !in keys) null
        else Kept(KeyFinder.providerOf(url), model.ifBlank { OpenAiCompatModel.DEFAULT_MODEL }, masked)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch {
            c.secrets.present.map { SecretStore.MODEL_KEY in it }.collect { set ->
                _masked.value = if (set) c.secrets.get(SecretStore.MODEL_KEY)?.let(KeyFinder::masked).orEmpty() else ""
            }
        }
    }

    /** Recognises [key] and proves it; [only] when the user said whose it is. */
    fun connect(key: String, only: Provider? = null) {
        val k = key.trim()
        if (k.isEmpty() || _step.value == Step.Checking) return
        trying = k
        _step.value = Step.Checking
        viewModelScope.launch {
            _step.value = when (val found = c.keyFinder.find(k, only)) {
                is KeyFinder.Found.Ok -> {
                    // The key first, then where it goes, so that no question goes out with one and not the other for long.
                    c.secrets.put(SecretStore.MODEL_KEY, k)
                    c.settings.setAssistantBaseUrl(if (found.provider == KeyFinder.SiliconFlow) "" else found.provider.baseUrl)
                    c.settings.setAssistantModel(found.model)
                    trying = null
                    _taken.value += 1
                    Step.Idle
                }
                is KeyFinder.Found.Refused -> Step.Refused(found.provider.name)
                is KeyFinder.Found.NoBalance -> Step.NoBalance(found.provider.name)
                KeyFinder.Found.Unreachable -> Step.Unreachable
                KeyFinder.Found.Unknown -> Step.Unknown
            }
        }
    }

    /** The service the user named for a key whose look fits none. */
    fun choose(p: Provider) {
        trying?.let { connect(it, p) }
    }

    fun forgetTry() {
        trying = null
        if (_step.value != Step.Checking) _step.value = Step.Idle
    }

    /** Takes the key away, and with it the address and model it chose: back to the project's service. */
    fun remove() {
        c.appScope.launch {
            c.secrets.remove(SecretStore.MODEL_KEY)
            c.settings.setAssistantBaseUrl("")
            c.settings.setAssistantModel("")
        }
        trying = null
        _step.value = Step.Idle
    }
}

/**
 * The key, as one place: once kept, where it goes and how it starts and ends, with 換一把 and 移除; until then one
 * field to paste into, which is tried as soon as it is pasted.
 */
@Composable
fun OwnKeyPanel(vm: OwnKeyViewModel, modifier: Modifier = Modifier) {
    val kept by vm.kept.collectAsStateWithLifecycle()
    val step by vm.step.collectAsStateWithLifecycle()
    var replacing by rememberSaveable { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val context = LocalContext.current
    // A key taken: the field empties and folds away under what is kept.
    val taken by vm.taken.collectAsStateWithLifecycle()
    LaunchedEffect(taken) {
        input = ""
        replacing = false
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val k = kept
        if (k != null) KeptCard(k, replacing, onReplace = { replacing = !replacing; vm.forgetTry() }, onRemove = { replacing = false; input = ""; vm.remove() })
        if (k == null || replacing) {
            if (k == null) Text(stringResource(R.string.own_key_hint), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
            val checking = step == OwnKeyViewModel.Step.Checking
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.trim(); vm.forgetTry() },
                label = { Text(stringResource(R.string.own_key_input)) },
                singleLine = true,
                enabled = !checking,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.connect(input) }),
                trailingIcon = {
                    // Most keys arrive by copying: one tap pastes and tries it.
                    TipIconButton(LotusIcons.ClipboardList, stringResource(R.string.own_key_paste), enabled = !checking, onClick = {
                        val pasted = clipText(context)
                        if (pasted.isNotEmpty()) {
                            input = pasted
                            vm.connect(pasted)
                        }
                    })
                },
                modifier = Modifier.fillMaxWidth(),
            )
            StepLine(step, onChoose = vm::choose)
            if (!checking && step !is OwnKeyViewModel.Step.Unknown) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (k == null) {
                        TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, SILICONFLOW_INVITE.toUri())) } }) {
                            Text(stringResource(R.string.settings_get_key), color = Lotus.colors.accent)
                        }
                        Spacer(Modifier.weight(1f))
                    }
                    FilledTonalButton(onClick = { vm.connect(input) }, enabled = input.isNotBlank()) { Text(stringResource(R.string.own_key_connect)) }
                }
            }
            if (k == null && !checking) {
                Text(stringResource(R.string.settings_invite_note), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
        }
    }
}

/** What is kept: a small seal, where the words go, the model, and the key's two ends. */
@Composable
private fun KeptCard(k: OwnKeyViewModel.Kept, replacing: Boolean, onReplace: () -> Unit, onRemove: () -> Unit) {
    val script = LocalInterfaceScript.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerLowest), contentAlignment = Alignment.Center) {
                Icon(LotusIcons.CircleCheck, null, tint = Lotus.colors.good, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    stringResource(R.string.own_key_connected, k.provider?.name?.let { script(it) } ?: stringResource(R.string.own_key_custom)),
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    listOf(k.model, k.masked).filter { it.isNotEmpty() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                )
            }
        }
        Text(
            k.provider?.let { stringResource(R.string.own_key_where, script(it.name)) } ?: stringResource(R.string.own_key_where_custom),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkSoft,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onReplace) { Text(stringResource(if (replacing) R.string.cancel else R.string.own_key_replace), color = Lotus.colors.accent) }
            TextButton(onClick = onRemove) { Text(stringResource(R.string.settings_key_remove), color = Lotus.colors.fault) }
        }
    }
}

/** What trying the key came to, in one line; when its look fits none, the services to say which. */
@Composable
private fun StepLine(step: OwnKeyViewModel.Step, onChoose: (Provider) -> Unit) {
    val polite = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    val script = LocalInterfaceScript.current
    when (step) {
        OwnKeyViewModel.Step.Idle -> Unit
        OwnKeyViewModel.Step.Checking -> Row(polite.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Lotus.colors.inkSoft)
            Text(stringResource(R.string.own_key_checking), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft, modifier = Modifier.padding(start = 8.dp))
        }
        is OwnKeyViewModel.Step.Refused -> Text(stringResource(R.string.own_key_refused, script(step.name)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault, modifier = polite)
        is OwnKeyViewModel.Step.NoBalance -> Text(stringResource(R.string.own_key_no_balance, script(step.name)), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault, modifier = polite)
        OwnKeyViewModel.Step.Unreachable -> Text(stringResource(R.string.own_key_unreachable), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault, modifier = polite)
        OwnKeyViewModel.Step.Unknown -> Column(polite, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.own_key_unknown), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KeyFinder.ALL.forEach { p -> Choice(script(p.name), false) { onChoose(p) } }
            }
        }
    }
}

private fun clipText(context: Context): String = runCatching {
    val clip = (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
    clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
}.getOrDefault("")

/**
 * The same place over a conversation, when today's credits run short or 蓮寶 needs a key; once one is taken, 好了 goes
 * back to where the user was.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OwnKeySheet(onDismiss: () -> Unit) {
    val vm = lotusViewModel(key = "own-key") { OwnKeyViewModel(it) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Text(stringResource(R.string.own_key_title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 12.dp))
            OwnKeyPanel(vm)
            val kept by vm.kept.collectAsStateWithLifecycle()
            if (kept != null) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.End) {
                    FilledTonalButton(onClick = onDismiss) { Text(stringResource(R.string.own_key_done)) }
                }
            }
        }
    }
}
