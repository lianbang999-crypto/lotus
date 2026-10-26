package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Virtue
import org.foyue.lotus.data.VirtueState
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

enum class NoteStatus { Idle, Saving, Saved, Failed }

class ReflectionViewModel(private val c: AppContainer, val day: LocalDate) : ViewModel() {
    private val reflection: StateFlow<Record?> = c.agenda.reflection(day)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val marks: StateFlow<Map<Virtue, VirtueState>> = reflection
        .map { Agenda.marksOf(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Reflections start private; the writer may let the assistant read this one. */
    val aiReadable: StateFlow<Boolean> = reflection
        .map { it?.aiReadable ?: !RecordType.Reflection.privateByDefault }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)
    val deeds: StateFlow<List<Record>> = c.agenda.deeds(day).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val keepDeeds: StateFlow<Boolean> = c.settings.keepDeeds.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    var draft by mutableStateOf("")
        private set
    var noteLoaded by mutableStateOf(false)
        private set
    var status by mutableStateOf(NoteStatus.Idle)
        private set

    private var saveJob: Job? = null

    init {
        viewModelScope.launch {
            draft = c.agenda.reflectionNow(day)?.body.orEmpty()
            noteLoaded = true
        }
    }

    /** Tapping the state already chosen clears it. */
    fun mark(virtue: Virtue, state: VirtueState) {
        val next = if (marks.value[virtue] == state) null else state
        c.appScope.launch { c.agenda.setMark(day, virtue, next) }
    }

    fun edit(text: String) {
        draft = text
        status = NoteStatus.Idle
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(800)
            persist(text)
        }
    }

    private suspend fun persist(text: String) = withContext(NonCancellable) {
        status = NoteStatus.Saving
        status = try {
            c.agenda.setReflectionText(day, text)
            NoteStatus.Saved
        } catch (e: Exception) {
            NoteStatus.Failed
        }
    }

    fun setAiReadable(on: Boolean) {
        val r = reflection.value ?: return
        c.appScope.launch { c.agenda.setAiReadable(r, on) }
    }

    fun addDeed(type: RecordType, text: String) {
        if (text.isBlank()) return
        c.appScope.launch { c.agenda.addDeed(day, type, text) }
    }

    fun deleteDeed(deed: Record) {
        c.appScope.launch { c.agenda.delete(deed) }
    }

    fun setKeepDeeds(on: Boolean) {
        viewModelScope.launch { c.settings.setKeepDeeds(on) }
    }

    override fun onCleared() {
        // Leaving within the debounce window must not lose what was typed.
        if (saveJob?.isActive == true) {
            saveJob?.cancel()
            val text = draft
            c.appScope.launch { c.agenda.setReflectionText(day, text) }
        }
    }
}

private class Group(val title: Int, val virtues: List<Virtue>)

private val GROUPS = listOf(
    Group(R.string.virtue_group_body, listOf(Virtue.NoKilling, Virtue.NoStealing, Virtue.NoSexualMisconduct)),
    Group(R.string.virtue_group_speech, listOf(Virtue.NoLying, Virtue.NoDivisiveSpeech, Virtue.NoHarshSpeech, Virtue.NoIdleTalk)),
    Group(R.string.virtue_group_mind, listOf(Virtue.NoGreed, Virtue.NoAnger, Virtue.NoWrongView)),
)

@Composable
fun ReflectionScreen(date: String, onBack: () -> Unit) {
    val day = LocalDate.parse(date)
    val vm = lotusViewModel(key = "reflection-$date") { ReflectionViewModel(it, day) }
    val marks by vm.marks.collectAsStateWithLifecycle()
    val deeds by vm.deeds.collectAsStateWithLifecycle()
    val keepDeeds by vm.keepDeeds.collectAsStateWithLifecycle()
    val aiReadable by vm.aiReadable.collectAsStateWithLifecycle()
    var deleting by remember { mutableStateOf<Record?>(null) }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(R.string.reflection_title, shortDate(day)), onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.reflection_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkSoft,
            )
            Text(stringResource(R.string.virtue_cycle_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            GROUPS.forEach { g ->
                DaySection(stringResource(g.title)) {
                    g.virtues.forEach { v -> VirtueRow(v, marks[v], onMark = { vm.mark(v, it) }) }
                }
                Spacer(Modifier.height(4.dp))
            }

            DaySection(stringResource(R.string.reflection_note_title)) {
                val hint = stringResource(R.string.reflection_note_hint)
                BasicTextField(
                    value = vm.draft,
                    onValueChange = vm::edit,
                    enabled = vm.noteLoaded,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont, lineHeight = 28.sp, color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    minLines = 4,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (vm.draft.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont), color = Lotus.colors.inkFaint)
                            inner()
                        }
                    },
                )
                Hairline()
                val statusText = when (vm.status) {
                    NoteStatus.Idle -> null
                    NoteStatus.Saving -> stringResource(R.string.reflection_saving)
                    NoteStatus.Saved -> stringResource(R.string.reflection_saved)
                    NoteStatus.Failed -> stringResource(R.string.save_failed)
                }
                if (statusText != null) {
                    Text(
                        statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (vm.status == NoteStatus.Failed) Lotus.colors.fault else Lotus.colors.good,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.reflection_deeds_toggle), style = MaterialTheme.typography.bodyLarge)
                    Text(stringResource(R.string.reflection_deeds_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
                Switch(
                    checked = keepDeeds,
                    onCheckedChange = vm::setKeepDeeds,
                    colors = SwitchDefaults.colors(checkedTrackColor = Lotus.colors.accent),
                )
            }
            if (keepDeeds || deeds.isNotEmpty()) {
                DeedList(R.string.reflection_merits, RecordType.Merit, deeds, vm::addDeed, onDelete = { deleting = it })
                DeedList(R.string.reflection_faults, RecordType.Fault, deeds, vm::addDeed, onDelete = { deleting = it })
            }
            if (marks.isNotEmpty() || vm.draft.isNotBlank()) {
                Column(Modifier.padding(horizontal = 4.dp)) { AiReadableRow(aiReadable, vm::setAiReadable) }
            }
            Text(
                stringResource(R.string.reflection_footer),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    deleting?.let { d ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.reflection_delete_title)) },
            text = { Text(d.title) },
            confirmButton = {
                TextButton(onClick = { vm.deleteDeed(d); deleting = null }) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * One deed as one row. Tapping cycles 未記 → 做到了 → 有疏失 → 未記; the state
 * shows as a small pill. Nothing is scored.
 */
@Composable
private fun VirtueRow(v: Virtue, state: VirtueState?, onMark: (VirtueState) -> Unit) {
    val (name, hint) = v.labels()
    val stateText = stringResource(
        when (state) {
            VirtueState.Kept -> R.string.virtue_kept
            VirtueState.Slipped -> R.string.virtue_slipped
            null -> R.string.virtue_unmarked
        },
    )
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                // Marking the state already shown clears it, so Slipped → 未記.
                .clickable(role = Role.Button) { onMark(if (state == VirtueState.Kept) VirtueState.Slipped else state ?: VirtueState.Kept) }
                .semantics { stateDescription = stateText }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(name), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
            when (state) {
                VirtueState.Kept -> Text(
                    stateText,
                    style = MaterialTheme.typography.labelLarge,
                    color = Lotus.colors.paper,
                    modifier = Modifier.clip(CircleShape).background(Lotus.colors.accent).padding(horizontal = 12.dp, vertical = 6.dp),
                )
                VirtueState.Slipped -> Text(
                    stateText,
                    style = MaterialTheme.typography.labelLarge,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier.clip(CircleShape).border(1.dp, Lotus.colors.inkFaint, CircleShape).padding(horizontal = 12.dp, vertical = 6.dp),
                )
                null -> Text("—", style = MaterialTheme.typography.labelLarge, color = Lotus.colors.hairline, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
        Hairline()
    }
}

/** A deed's name and its short gloss. */
internal fun Virtue.labels(): Pair<Int, Int> = when (this) {
    Virtue.NoKilling -> R.string.virtue_no_killing to R.string.virtue_no_killing_hint
    Virtue.NoStealing -> R.string.virtue_no_stealing to R.string.virtue_no_stealing_hint
    Virtue.NoSexualMisconduct -> R.string.virtue_no_sexual to R.string.virtue_no_sexual_hint
    Virtue.NoLying -> R.string.virtue_no_lying to R.string.virtue_no_lying_hint
    Virtue.NoDivisiveSpeech -> R.string.virtue_no_divisive to R.string.virtue_no_divisive_hint
    Virtue.NoHarshSpeech -> R.string.virtue_no_harsh to R.string.virtue_no_harsh_hint
    Virtue.NoIdleTalk -> R.string.virtue_no_idle to R.string.virtue_no_idle_hint
    Virtue.NoGreed -> R.string.virtue_no_greed to R.string.virtue_no_greed_hint
    Virtue.NoAnger -> R.string.virtue_no_anger to R.string.virtue_no_anger_hint
    Virtue.NoWrongView -> R.string.virtue_no_wrong_view to R.string.virtue_no_wrong_view_hint
}

@Composable
private fun DeedList(title: Int, kind: RecordType, deeds: List<Record>, onAdd: (RecordType, String) -> Unit, onDelete: (Record) -> Unit) {
    var input by remember { mutableStateOf("") }
    DaySection(stringResource(title)) {
        deeds.filter { it.kind == kind }.forEach { d ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(d.title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { onDelete(d) }) { Icon(Icons.Outlined.Close, stringResource(R.string.delete), tint = Lotus.colors.inkFaint) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.take(300) },
                placeholder = { Text(stringResource(if (kind == RecordType.Merit) R.string.reflection_merit_hint else R.string.reflection_fault_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onAdd(kind, input); input = "" }, enabled = input.isNotBlank()) {
                Text(stringResource(R.string.reflection_add))
            }
        }
    }
}
