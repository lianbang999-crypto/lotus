package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiaryEditorScreen(recordId: String?, date: String, onDone: () -> Unit, draft: AssistantDraft? = null, note: Boolean = false) {
    val vm = lotusViewModel(key = "diary-$recordId-$date-${draft?.callId}-$note") {
        DiaryEditorViewModel(it, recordId, LocalDate.parse(date), draft, note)
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var tagsOpen by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().imePadding()) {
        val heading = if (vm.type == RecordType.Note) R.string.note_title else R.string.diary_title
        TopBar(stringResource(heading, shortDate(vm.day)), onBack = onDone) {
            SavePill(enabled = vm.canSave, onClick = { vm.save(onDone) })
        }
        if (vm.missing) {
            Faint(stringResource(R.string.not_found), Modifier.padding(16.dp))
            return@Column
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Like writing on paper: no boxes, the reading serif, room to breathe.
            Plain(
                value = vm.title,
                onChange = { vm.title = it.take(200) },
                hint = stringResource(R.string.diary_heading),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = ReadingFont, fontWeight = FontWeight.SemiBold),
                singleLine = true,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
            )
            Plain(
                value = vm.body,
                onChange = { vm.body = it.take(20_000) },
                hint = stringResource(R.string.diary_hint),
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont, lineHeight = 30.sp),
                singleLine = false,
                modifier = Modifier.heightIn(min = 240.dp).padding(horizontal = 20.dp, vertical = 16.dp),
            )
        }
        // At the foot of the page, and out of the way while the keyboard is up.
        if (!WindowInsets.isImeVisible) {
            Hairline()
            // Tags show only where an entry already has some (蓮寶 may add them); categories and dates do the sorting.
            if (vm.tags.isNotEmpty()) {
                EditorRow(LotusIcons.Hash, vm.tags.joinToString("  ") { "#$it" }, set = true) { tagsOpen = true }
            }
            Box(Modifier.padding(horizontal = 16.dp)) { AiReadableRow(vm.aiReadable, onChange = { vm.aiReadable = it }) }
            Hairline()
            if (!vm.isNew && !vm.fromAssistant) {
                Text(
                    stringResource(R.string.item_delete),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Lotus.colors.fault,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { confirmDelete = true }
                        .padding(16.dp),
                )
            }
            Spacer(Modifier.navigationBarsPadding().height(8.dp))
        }
    }

    if (tagsOpen) {
        EditorBottomSheet(stringResource(R.string.record_tags), onDismiss = { tagsOpen = false }) {
            Box(Modifier.padding(horizontal = 16.dp)) { TagField(vm.tags, vm.suggestions, onChange = { vm.tags = it }) }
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

/** A borderless text field with a grey prompt, for writing rather than filling in. */
@Composable
private fun Plain(value: String, onChange: (String) -> Unit, hint: String, style: TextStyle, singleLine: Boolean, modifier: Modifier) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = style.copy(color = Lotus.colors.ink),
        cursorBrush = SolidColor(Lotus.colors.accent),
        singleLine = singleLine,
        modifier = modifier.fillMaxWidth().semantics { contentDescription = hint },
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(hint, style = style, color = Lotus.colors.inkFaint)
                inner()
            }
        },
    )
}
