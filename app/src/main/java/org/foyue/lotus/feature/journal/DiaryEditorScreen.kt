package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.LotusIcons
import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.CancellationException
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

/** How long the hand rests before the words are kept as a draft. */
private const val DRAFT_PAUSE_MS = 800L

@OptIn(FlowPreview::class)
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

    /** The last save or delete did not reach the database; what was written is still here to try again. */
    var failed by mutableStateOf(false)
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

    private var opened: List<Any?>? = null
    private fun snapshot(): List<Any?> = listOf(title.trim(), body.trim(), tags, aiReadable)

    /** Written and not saved: leaving asks first, as a page of one's own words is not lost to a Back. */
    val dirty: Boolean get() = loaded && !saving && body.isNotBlank() && opened?.let { it != snapshot() } == true

    /** The page's words as they are written, kept on the phone until saved or let go ([DiaryDrafts]); not for 蓮寶's cards. */
    private val drafts = DiaryDrafts(File(c.appContext.filesDir, "diary-draft.json"))
    private val draftKey = DiaryDraft.keyOf(recordId, day.toString(), type.id)
    private var startTitle = ""
    private var startBody = ""

    /** Saved, deleted or let go: no draft is kept after that, though a pause in typing was still being waited out. */
    @Volatile private var settled = false

    /** What was written here last time and not saved, brought back; 不用 puts the page as it was. */
    var restored by mutableStateOf(false)
        private set

    private fun bringBack() {
        startTitle = title
        startBody = body
        if (draft != null) return
        drafts.read(draftKey)?.takeIf { it.title != title || it.body != body }?.let {
            title = it.title
            body = it.body
            restored = true
        }
    }

    /** The page as it was before the words kept from last time were brought back. */
    fun dropRestored() {
        title = startTitle
        body = startBody
        restored = false
        drafts.clear(draftKey)
    }

    /** Keeps the words as they now stand, a moment after the hand stops; nothing kept once they are as they were. */
    private fun keepDrafts() {
        if (draft != null) return
        viewModelScope.launch {
            snapshotFlow { title to body }
                .drop(1)
                .debounce(DRAFT_PAUSE_MS)
                .collect { (t, b) ->
                    if (settled) return@collect
                    withContext(Dispatchers.IO) {
                        if (b.isBlank() || (t == startTitle && b == startBody)) drafts.clear(draftKey) else drafts.write(DiaryDraft(draftKey, t, b))
                    }
                }
        }
    }

    /** Let go without saving: the draft goes too. */
    fun discard() {
        settled = true
        viewModelScope.launch(Dispatchers.IO + NonCancellable) { drafts.clear(draftKey) }
    }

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
                opened = snapshot()
                bringBack()
                loaded = true
                keepDrafts()
            }
        } else {
            draft?.let(::apply)
            opened = snapshot()
            bringBack()
            keepDrafts()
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
        failed = false
        val record = (original ?: c.agenda.create(type, draft?.preview?.date?.let(LocalDate::parse) ?: day)).copy(
            title = title.trim(),
            body = body.trim(),
            aiReadable = aiReadable,
        )
        val tagList = tags
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    c.agenda.save(record, tagList)
                    settled = true
                    withContext(Dispatchers.IO) { drafts.clear(draftKey) }
                }
                draft?.let { c.assistant.resolveEdited(it.threadId, it.callId, record, tagList) }
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DiaryEditor", "Could not save", e)
                failed = true
            } finally {
                saving = false
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val record = original ?: return
        failed = false
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    c.agenda.delete(record)
                    settled = true
                    withContext(Dispatchers.IO) { drafts.clear(draftKey) }
                }
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DiaryEditor", "Could not delete", e)
                failed = true
            }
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
    var askLeave by remember { mutableStateOf(false) }
    val leave = { if (vm.dirty) askLeave = true else onDone() }
    BackHandler(enabled = vm.dirty) { askLeave = true }
    // A new page is ready to be written on; the heading is left for whoever wants one.
    val bodyFocus = remember { FocusRequester() }
    if (vm.isNew && !vm.fromAssistant) LaunchedEffect(Unit) { if (vm.body.isEmpty()) bodyFocus.requestFocus() }

    Column(Modifier.fillMaxSize().imePadding()) {
        val heading = if (vm.type == RecordType.Note) R.string.note_title else R.string.diary_title
        TopBar(stringResource(heading, shortDate(vm.day)), onBack = leave, close = true) {
            SavePill(enabled = vm.canSave, onClick = { vm.save(onDone) })
        }
        if (vm.missing) {
            Faint(stringResource(R.string.not_found), Modifier.padding(16.dp))
            return@Column
        }
        if (vm.restored) {
            // Brought back from last time, said once in a quiet line; 不用 lets it go.
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.diary_restored),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextButton(onClick = vm::dropRestored) { Text(stringResource(R.string.diary_restored_drop), color = Lotus.colors.inkSoft) }
            }
        }
        if (vm.failed) {
            Text(
                stringResource(R.string.quick_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.fault,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Like writing on paper: no boxes, the reading serif, room to breathe.
            Plain(
                value = vm.title,
                onChange = { vm.title = it.take(200) },
                hint = stringResource(R.string.diary_heading),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = ReadingFont, fontWeight = FontWeight.SemiBold),
                singleLine = true,
                // The heading's return goes on to the page.
                onNext = { bodyFocus.requestFocus() },
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
            )
            Plain(
                value = vm.body,
                onChange = { vm.body = it.take(20_000) },
                hint = stringResource(R.string.diary_hint),
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont, lineHeight = 30.sp),
                singleLine = false,
                modifier = Modifier.heightIn(min = 240.dp).padding(horizontal = 20.dp, vertical = 16.dp).focusRequester(bodyFocus),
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
    if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text(stringResource(R.string.item_leave_title)) },
            confirmButton = { TextButton(onClick = { askLeave = false; vm.save(onDone) }) { Text(stringResource(R.string.item_save)) } },
            dismissButton = { TextButton(onClick = { askLeave = false; vm.discard(); onDone() }) { Text(stringResource(R.string.item_leave_discard), color = Lotus.colors.fault) } },
        )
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
private fun Plain(value: String, onChange: (String) -> Unit, hint: String, style: TextStyle, singleLine: Boolean, modifier: Modifier, onNext: (() -> Unit)? = null) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = style.copy(color = Lotus.colors.ink),
        cursorBrush = SolidColor(Lotus.colors.accent),
        singleLine = singleLine,
        keyboardOptions = if (onNext != null) KeyboardOptions(imeAction = ImeAction.Next) else KeyboardOptions.Default,
        keyboardActions = KeyboardActions(onNext = { onNext?.invoke() }),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = hint },
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(hint, style = style, color = Lotus.colors.inkFaint)
                inner()
            }
        },
    )
}
