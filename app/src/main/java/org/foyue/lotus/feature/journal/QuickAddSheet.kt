package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.rememberVoiceInput
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus


/**
 * The one way to add, from the composer's 「＋」, the journal's ＋ and a day's ＋: a to-do, event or
 * diary without leaving the screen, on [initialDate] or today. A line to write, sent with the
 * arrow or the keyboard's ✓; under it, small chips for the date, the time and 「更多」 (the full
 * editor, with what was typed), and one row of categories. [onSaved] is told the day and its name
 * once the record is stored.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    onOpen: (Route) -> Unit,
    onDismiss: () -> Unit,
    initialDate: LocalDate? = null,
    /** A title to start from, e.g. a sticker's name; it starts as an event, as Lifebear's 予定登録 does. */
    initialTitle: String? = null,
    onSaved: (LocalDate, String) -> Unit = { _, _ -> },
) {
    val c = LocalAppContainer.current
    val categories by produceState(emptyList<Category>()) { value = c.agenda.categoriesNow() }
    var kind by remember { mutableStateOf(if (initialTitle != null) RecordType.Event else RecordType.Todo) }
    // A title brought in (a sticker's name) leaves the cursor after it, to go on writing.
    var field by remember { mutableStateOf(initialTitle.orEmpty().let { TextFieldValue(it, TextRange(it.length)) }) }
    val text = field.text
    var date by remember { mutableStateOf(initialDate ?: c.time.today()) }
    var time by remember { mutableStateOf<Int?>(null) }
    var category by remember { mutableStateOf<String?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val voice = rememberVoiceInput { spoken -> (if (field.text.isBlank()) spoken else field.text + spoken).let { field = TextFieldValue(it, TextRange(it.length)) } }
    val diary = kind == RecordType.Diary
    val canSave = text.isNotBlank()
    val where = dayTitle(date)

    fun save() {
        if (!canSave) return
        val record = c.agenda.create(kind, date).let { r ->
            if (diary) r.copy(body = text.trim()) else r.copy(title = text.trim(), time = time, category = category)
        }
        val day = date
        val name = where
        // The sheet closes at once; the write runs on the app's scope, and only once it is stored is it said where it went.
        c.appScope.launch {
            c.agenda.save(record, emptyList())
            withContext(Dispatchers.Main) { onSaved(day, name) }
        }
        onDismiss()
    }

    fun more() {
        onDismiss()
        onOpen(
            Route.JournalItem(
                null,
                date.toString(),
                preset = Preview(Preview.Action.Create, type = kind.id, title = text.trim(), date = date.toString(), time = time, category = category),
            ),
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(LotusIcons.Close, stringResource(R.string.quick_close)) }
                Spacer(Modifier.width(4.dp))
                val kindsLabel = stringResource(R.string.quick_kinds)
                Row(Modifier.selectableGroup().semantics { contentDescription = kindsLabel }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    KindTab(LotusIcons.CircleCheck, stringResource(R.string.item_kind_todo), kind == RecordType.Todo) { kind = RecordType.Todo }
                    KindTab(LotusIcons.CalendarEvent, stringResource(R.string.item_kind_event), kind == RecordType.Event) { kind = RecordType.Event }
                    KindTab(LotusIcons.Notebook, stringResource(R.string.journal_section_diary), diary) { kind = RecordType.Diary }
                }
            }

            // A title's line sits level with its button; a diary's lines grow down from the top.
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = if (diary) Alignment.Top else Alignment.CenterVertically) {
                if (!diary) {
                    Box(
                        Modifier.padding(end = 12.dp).size(22.dp).clip(CircleShape)
                            .border(1.8.dp, if (kind == RecordType.Todo) Lotus.colors.inkFaint else Color.Transparent, CircleShape)
                            .background(if (kind == RecordType.Event) Lotus.colors.inkFaint else Color.Transparent),
                    )
                }
                val hint = stringResource(
                    when (kind) {
                        RecordType.Event -> R.string.quick_event_hint
                        RecordType.Diary -> R.string.quick_diary_hint
                        else -> R.string.quick_todo_hint
                    },
                )
                val style = if (diary) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
                BasicTextField(
                    value = field,
                    onValueChange = { field = it.copy(text = it.text.take(if (diary) 2_000 else 200)) },
                    textStyle = style.copy(color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    singleLine = !diary,
                    minLines = if (diary) 4 else 1,
                    // A title is one line: the keyboard's ✓ saves it. A diary's return starts a new line.
                    keyboardOptions = if (diary) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (text.isEmpty()) Text(hint, style = style, color = Lotus.colors.inkFaint)
                            inner()
                        }
                    },
                )
                // Empty, the line offers the voice; written, it offers to save, as the composer does.
                if (!canSave && voice != null) {
                    IconButton(onClick = voice) {
                        Icon(LotusIcons.Microphone, stringResource(R.string.voice_input), tint = Lotus.colors.inkSoft)
                    }
                } else {
                    IconButton(onClick = ::save, enabled = canSave) {
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(if (canSave) Lotus.colors.accent else Lotus.colors.accentSoft),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(LotusIcons.ArrowUp, stringResource(R.string.item_save), tint = if (canSave) Lotus.colors.paper else Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // The date reads for itself; an icon by it would look like the 日程 one above.
                Chip(null, dayTitle(date), label = stringResource(R.string.item_date)) { pickDate = true }
                if (!diary) {
                    // Unset, the time is only its clock; set, it shows the hour.
                    Chip(LotusIcons.Clock, time?.let(::clock), label = stringResource(R.string.quick_time)) { pickTime = true }
                    Chip(LotusIcons.Adjustments, null, label = stringResource(R.string.quick_more), onClick = ::more)
                }
            }
            if (!diary) {
                // One line of categories that scrolls sideways, to the screen's edge; its last chip edits them.
                CategoryPicker(
                    categories,
                    category,
                    onSelect = { category = it },
                    oneLine = true,
                    onEdit = { onDismiss(); onOpen(Route.Categories) },
                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                )
            }
            Spacer(Modifier.navigationBarsPadding().padding(bottom = 16.dp))
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    if (pickDate) DateDialog(date, onPick = { date = it; pickDate = false }, onDismiss = { pickDate = false })
    if (pickTime) TimeDialog(time ?: (8 * 60), onPick = { time = it; pickTime = false }, onDismiss = { pickTime = false })
}

/** A kind of record as an icon: filled in ink when chosen; its name for TalkBack and a long press. */
@Composable
internal fun KindTab(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Tip(label) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(if (selected) Lotus.colors.accent else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = if (selected) Lotus.colors.paper else Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** A small rounded chip under the line: an icon and what it is set to, or the icon alone (named by [label]) while unset. */
@Composable
private fun Chip(icon: ImageVector?, text: String?, label: String? = null, onClick: () -> Unit) {
    val name = text ?: label.orEmpty()
    Tip(name) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .widthIn(min = 48.dp)
                .clip(CircleShape)
                .border(1.dp, Lotus.colors.hairline, CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = if (label != null && text != null) "$label $text" else name }
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, null, tint = if (text == null) Lotus.colors.inkSoft else Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
            if (text != null) {
                if (icon != null) Spacer(Modifier.width(6.dp))
                Text(text, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.ink)
            }
        }
    }
}
