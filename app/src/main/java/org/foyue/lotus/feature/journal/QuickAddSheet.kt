package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.rememberVoiceInput
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus

/**
 * The one way to add, from the composer's 「＋」, the journal's, a day's, or a long press on a day:
 * a to-do, event or diary in a few taps without leaving the screen, on [initialDate] or today.
 * Title, date, time and category first; 「顯示更多」 opens the full editor with what was typed.
 * Or hand it to 蓮寶 in words. [onSaved] is told the day and its name once the record is stored.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    onOpen: (Route) -> Unit,
    onAsk: () -> Unit,
    onStickers: () -> Unit,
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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(LotusIcons.Close, stringResource(R.string.quick_close)) }
                val kindsLabel = stringResource(R.string.quick_kinds)
                Row(Modifier.selectableGroup().semantics { contentDescription = kindsLabel }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    KindTab(stringResource(R.string.item_kind_todo), kind == RecordType.Todo) { kind = RecordType.Todo }
                    KindTab(stringResource(R.string.item_kind_event), kind == RecordType.Event) { kind = RecordType.Event }
                    KindTab(stringResource(R.string.journal_section_diary), diary) { kind = RecordType.Diary }
                    KindTab(stringResource(R.string.stickers), false) { onDismiss(); onStickers() }
                }
                Spacer(Modifier.weight(1f))
                Text(
                    stringResource(R.string.item_save),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (canSave) Lotus.colors.paper else Lotus.colors.inkFaint,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (canSave) Lotus.colors.accent else Lotus.colors.accentSoft)
                        .clickable(enabled = canSave, role = Role.Button) { save() }
                        .padding(horizontal = 18.dp, vertical = 9.dp),
                )
            }

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.Top) {
                if (!diary) {
                    Box(
                        Modifier.padding(top = 4.dp, end = 12.dp).size(22.dp).clip(CircleShape)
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
                BasicTextField(
                    value = field,
                    onValueChange = { field = it.copy(text = it.text.take(if (diary) 2_000 else 200)) },
                    textStyle = (if (diary) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium))
                        .copy(color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    singleLine = !diary,
                    minLines = if (diary) 4 else 1,
                    // A title is one line: the keyboard's ✓ saves it. A diary's return starts a new line.
                    keyboardOptions = if (diary) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (text.isEmpty()) {
                                Text(
                                    hint,
                                    style = if (diary) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                                    color = Lotus.colors.inkFaint,
                                )
                            }
                            inner()
                        }
                    },
                )
                if (voice != null) {
                    IconButton(onClick = voice, modifier = Modifier.size(40.dp)) {
                        Icon(LotusIcons.Microphone, stringResource(R.string.voice_input), tint = Lotus.colors.inkSoft)
                    }
                }
            }
            Hairline()
            SheetRow(LotusIcons.Calendar, dayTitle(date)) { pickDate = true }
            if (!diary) {
                SheetRow(LotusIcons.Clock, time?.let(::clock) ?: stringResource(R.string.item_no_time), faint = time == null) { pickTime = true }
                // One line of categories that scrolls sideways, to the screen's edge.
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(LotusIcons.Tag, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(16.dp))
                    CategoryPicker(categories, category, onSelect = { category = it }, oneLine = true)
                }
                Text(
                    stringResource(R.string.quick_more),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier
                        .padding(start = 44.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            onDismiss()
                            onOpen(
                                Route.JournalItem(
                                    null,
                                    date.toString(),
                                    preset = Preview(Preview.Action.Create, type = kind.id, title = text.trim(), date = date.toString(), time = time, category = category),
                                ),
                            )
                        }
                        .padding(horizontal = 4.dp, vertical = 12.dp),
                )
            }
            Hairline(Modifier.padding(top = 8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(role = Role.Button) { onDismiss(); onAsk() }
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).border(1.dp, Lotus.colors.hairline, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Icon(LotusIcons.Lotus, null, tint = Lotus.colors.lotus, modifier = Modifier.size(22.dp)) }
                Text(
                    stringResource(R.string.quick_ask),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            Spacer(Modifier.navigationBarsPadding().padding(bottom = 8.dp))
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    if (pickDate) DateDialog(date, onPick = { date = it; pickDate = false }, onDismiss = { pickDate = false })
    if (pickTime) TimeDialog(time ?: (8 * 60), onPick = { time = it; pickTime = false }, onDismiss = { pickTime = false })
}

@Composable
private fun KindTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
        color = if (selected) Lotus.colors.paper else Lotus.colors.inkSoft,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(if (selected) Lotus.colors.accent else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun SheetRow(icon: ImageVector, text: String, faint: Boolean = false, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
            Text(text, style = MaterialTheme.typography.bodyLarge, color = if (faint) Lotus.colors.inkFaint else Lotus.colors.ink)
        }
        Hairline(Modifier.padding(start = 52.dp))
    }
}
