package org.foyue.lotus.feature.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import java.time.LocalDate

class DiaryEditorViewModel(
    private val c: AppContainer,
    private val recordId: String?,
    val day: LocalDate,
    private val draft: AssistantDraft? = null,
    note: Boolean = false,
) : ViewModel() {
    /** A diary entry, or a free reading note: the same editor serves both. */
    val type: RecordType = if (note || draft?.preview?.type == RecordType.Note.id) RecordType.Note else RecordType.Diary

    private var original: Record? = null

    var loaded by mutableStateOf(recordId == null)
        private set
    var missing by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set

    var title by mutableStateOf("")
    var body by mutableStateOf("")
    var tags by mutableStateOf<List<String>>(emptyList())
    var suggestions by mutableStateOf<List<String>>(emptyList())

    /** Diaries start private: the assistant reads one only when the writer allows it. */
    var aiReadable by mutableStateOf(!type.privateByDefault)

    val isNew: Boolean get() = recordId == null
    val fromAssistant: Boolean get() = draft != null
    val canSave: Boolean get() = loaded && !saving && body.isNotBlank()

    init {
        viewModelScope.launch { suggestions = c.agenda.popularTags() }
        if (recordId != null) {
            viewModelScope.launch {
                val r = c.agenda.get(recordId)?.takeIf { it.kind == type }
                if (r == null) {
                    missing = true
                } else {
                    original = r
                    title = r.title
                    body = r.body
                    aiReadable = r.aiReadable
                    tags = c.agenda.tags(r.id)
                }
                draft?.let(::apply)
                loaded = true
            }
        } else {
            draft?.let(::apply)
        }
    }

    private fun apply(d: AssistantDraft) {
        title = d.preview.title
        body = d.preview.body
        tags = d.preview.tags
        aiReadable = d.preview.aiReadable
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        saving = true
        val record = (original ?: c.agenda.create(type, draft?.preview?.date?.let(LocalDate::parse) ?: day)).copy(
            title = title.trim(),
            body = body.trim(),
            aiReadable = aiReadable,
        )
        val tagList = tags
        viewModelScope.launch {
            try {
                withContext(NonCancellable) { c.agenda.save(record, tagList) }
                draft?.let { c.assistant.resolveEdited(it.threadId, it.callId, record, tagList) }
                onSaved()
            } finally {
                saving = false
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val record = original ?: return
        viewModelScope.launch {
            withContext(NonCancellable) { c.agenda.delete(record) }
            onDeleted()
        }
    }
}

@Composable
fun DiaryEditorScreen(recordId: String?, date: String, onDone: () -> Unit, draft: AssistantDraft? = null, note: Boolean = false) {
    val vm = lotusViewModel(key = "diary-$recordId-$date-${draft?.callId}-$note") {
        DiaryEditorViewModel(it, recordId, LocalDate.parse(date), draft, note)
    }
    var confirmDelete by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding()) {
        val heading = if (vm.type == RecordType.Note) R.string.note_title else R.string.diary_title
        TopBar(stringResource(heading, shortDate(vm.day)), onBack = onDone) {
            TextButton(onClick = { vm.save(onDone) }, enabled = vm.canSave) {
                Text(stringResource(R.string.item_save), color = if (vm.canSave) Lotus.colors.accent else Lotus.colors.inkFaint)
            }
        }
        if (vm.missing) {
            Faint(stringResource(R.string.not_found), Modifier.padding(16.dp))
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            OutlinedTextField(
                value = vm.title,
                onValueChange = { vm.title = it.take(200) },
                label = { Text(stringResource(R.string.diary_heading)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = vm.body,
                onValueChange = { vm.body = it.take(20_000) },
                placeholder = { Text(stringResource(R.string.diary_hint)) },
                minLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )
            Field(stringResource(R.string.record_tags)) {
                TagField(vm.tags, vm.suggestions, onChange = { vm.tags = it })
            }
            AiReadableRow(vm.aiReadable, onChange = { vm.aiReadable = it })
            if (!vm.isNew && !vm.fromAssistant) {
                OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.item_delete), color = Lotus.colors.fault)
                }
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    if (confirmDelete) {
        DeleteDialog(
            repeats = false,
            day = vm.day,
            onDelete = { confirmDelete = false; vm.delete(onDone) },
            onDismiss = { confirmDelete = false },
            title = R.string.diary_delete_title,
        )
    }
}
