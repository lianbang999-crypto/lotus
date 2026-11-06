package org.foyue.lotus.feature.journal

import android.Manifest
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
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
import org.foyue.lotus.core.QuickParse
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.core.caretAfter
import org.foyue.lotus.ui.components.rememberDictation
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.outline


/** As much as a diary holds; what is pasted beyond it is said to be left out, never dropped quietly. */
private const val MAX_TEXT = 20_000

/**
 * The one way to add, from the composer's 「＋」, the journal's ＋ and a day's ＋: one line to write,
 * with nothing to choose first. As it is typed the phone works out what it is ([QuickParse]: a time
 * makes an event, a long passage a diary, else a to-do), when, and whether a reminder was asked for,
 * and shows that in the chips under the line, each a tap from being changed; a chip once changed
 * stays as set. A diary stays on the day it was opened from: the days it mentions are its words, not
 * its date. Nothing leaves the phone to sort it. Saved with the arrow or the keyboard's ✓, the sheet
 * closes only once the record is stored; if storing fails the words stay, to try again. Closed
 * unsaved, what was typed is kept as [draft] for next time. [onSaved] is told the day and its name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    onOpen: (Route) -> Unit,
    onDismiss: () -> Unit,
    initialDate: LocalDate? = null,
    /** A title to start from, e.g. a sticker's name; it starts as an event, as Lifebear's 予定登録 does. */
    initialTitle: String? = null,
    /** Words typed and left unsaved last time, to start from when there is no [initialTitle]. */
    draft: String = "",
    onDraft: (String) -> Unit = {},
    onSaved: (LocalDate, String) -> Unit = { _, _ -> },
) {
    val c = LocalAppContainer.current
    val context = LocalContext.current
    val categories by produceState(emptyList<Category>()) { value = c.agenda.categoriesNow() }
    val today = remember { c.time.today() }
    val start = initialTitle ?: draft
    // The text, with the cursor after anything brought in so one can go on writing.
    var field by remember { mutableStateOf(TextFieldValue(start, TextRange(start.length))) }
    val text = field.text
    val guess = remember(text) { QuickParse.parse(text, today) }
    // What the user set by hand wins over the guess, and stays.
    var kindSet by remember { mutableStateOf(if (initialTitle != null) RecordType.Event else null) }
    var dateSet by remember { mutableStateOf<LocalDate?>(null) }
    var timeSet by remember { mutableStateOf<Int?>(null) }
    var timeTouched by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf<String?>(null) }
    var remindSet by remember { mutableStateOf<Int?>(null) }
    var remindTouched by remember { mutableStateOf(false) }
    var clipped by remember { mutableStateOf(false) }
    val kind = kindSet ?: guess.kind
    val diary = kind == RecordType.Diary
    val date = dateSet ?: guess.date.takeUnless { diary } ?: initialDate ?: today
    val time = if (timeTouched) timeSet else guess.time
    val remind = when {
        diary -> null
        remindTouched -> remindSet
        else -> guess.remind
    }
    var pickRemind by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var kinds by remember { mutableStateOf(false) }
    var sorts by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val voice = rememberDictation(text = { field.text }, onText = { field = TextFieldValue(it, TextRange(caretAfter(field.text, field.selection.end, it))) })
    val canSave = text.isNotBlank() && !saving
    val where = dayTitle(date)

    /** Closes without saving; what was typed waits for next time (a sticker's name does not). */
    fun close() {
        onDraft(if (initialTitle == null) text else "")
        onDismiss()
    }

    fun write() {
        saving = true
        failed = false
        // A diary keeps every word; anything else is the line with its day and time words taken out.
        val title = if (diary) text.trim() else guess.title.ifBlank { text.trim() }
        val record = c.agenda.create(kind, date).let { r ->
            if (diary) r.copy(body = title) else r.copy(title = title, time = time, category = category, remindBefore = remind.takeIf { time != null })
        }
        val day = date
        val name = where
        c.appScope.launch {
            val stored = runCatching { c.agenda.save(record, emptyList()) }
            withContext(Dispatchers.Main) {
                saving = false
                if (stored.isSuccess) {
                    if (stored.getOrNull() == false) Toast.makeText(context, R.string.reminder_not_set, Toast.LENGTH_LONG).show()
                    onDraft("")
                    onSaved(day, name)
                    onDismiss()
                } else {
                    failed = true
                }
            }
        }
    }

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Saved either way, as in the editor; without the permission the reminder simply cannot be shown.
        write()
    }

    fun save() {
        if (!canSave) return
        val needsPermission = remind != null && time != null && !c.reminders.notificationsAllowed &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (needsPermission) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else write()
    }

    /** The full editor (repeat, reminder, note), carrying what was typed and chosen. */
    fun more() {
        onDraft("")
        onDismiss()
        onOpen(
            Route.JournalItem(
                null,
                date.toString(),
                preset = Preview(Preview.Action.Create, type = kind.id, title = guess.title, date = date.toString(), time = time, remindBefore = remind.takeIf { time != null }, category = category),
            ),
        )
    }

    ModalBottomSheet(
        onDismissRequest = ::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val hint = stringResource(R.string.quick_hint)
                val style = if (diary) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
                BasicTextField(
                    value = field,
                    onValueChange = { v ->
                        clipped = v.text.length > MAX_TEXT
                        field = v.copy(text = v.text.take(MAX_TEXT))
                        failed = false
                    },
                    textStyle = style.copy(color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    maxLines = 8,
                    // A line is saved by the keyboard's ✓; a diary's return starts a new line.
                    keyboardOptions = if (diary) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { save() }),
                    modifier = Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (text.isEmpty()) Text(if (voice.listening) stringResource(if (voice.working) R.string.voice_working else R.string.voice_listening) else hint, style = style, color = Lotus.colors.inkFaint)
                            inner()
                        }
                    },
                )
                // Empty, the line offers the voice; written, it offers to save, as the composer does.
                if (voice.listening) {
                    IconButton(onClick = voice.toggle) {
                        Box(Modifier.size(36.dp).clip(CircleShape).background(Lotus.colors.accent), contentAlignment = Alignment.Center) {
                            Icon(LotusIcons.Microphone, stringResource(R.string.voice_stop_listening), tint = Lotus.colors.paper, modifier = Modifier.size(20.dp))
                        }
                    }
                } else if (text.isBlank()) {
                    IconButton(onClick = voice.toggle) {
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
            if (clipped) {
                Text(
                    stringResource(R.string.quick_too_long),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.fault,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (failed) {
                Text(
                    stringResource(R.string.quick_save_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.fault,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }

            // What it was taken to be, and when: each a tap from being changed.
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    Chip(kindIcon(kind), stringResource(kindName(kind)), label = stringResource(R.string.quick_kinds), trailing = true) { kinds = true }
                    DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = kinds, onDismissRequest = { kinds = false }) {
                        listOf(RecordType.Todo, RecordType.Event, RecordType.Diary).forEach { k ->
                            DropdownMenuItem(
                                text = { Text(stringResource(kindName(k)), fontWeight = if (k == kind) FontWeight.Bold else FontWeight.Normal) },
                                leadingIcon = { Icon(kindIcon(k), null) },
                                onClick = { kindSet = k; kinds = false },
                            )
                        }
                    }
                }
                // Today and tomorrow by name, as said; other days by their date.
                val day = when (date) {
                    today -> stringResource(R.string.journal_today)
                    today.plusDays(1) -> stringResource(R.string.journal_tomorrow)
                    else -> dayTitle(date)
                }
                Chip(null, day, label = stringResource(R.string.item_date)) { pickDate = true }
                if (!diary) {
                    // Unset, the time is only its clock; set, it shows the hour.
                    Chip(LotusIcons.Clock, time?.let(::clock), label = stringResource(R.string.quick_time)) { pickTime = true }
                    // Asked for in words: in plain sight, so what it will do is not a guess. It needs an hour first.
                    if (remind != null) {
                        Chip(
                            LotusIcons.Bell,
                            if (time != null) remindLabel(remind) else stringResource(R.string.quick_remind_needs_time),
                            label = stringResource(R.string.item_remind),
                        ) { if (time != null) pickRemind = true else pickTime = true }
                    }
                    // The category as its colour, one chip like the rest; its menu ends with editing them.
                    val chosen = categories.firstOrNull { it.id == category }
                    Box {
                        CategoryDot(
                            chosen?.let { CategoryColor.of(it.color).color } ?: CategoryColor.Uncategorized.color,
                            chosen?.name,
                            label = stringResource(R.string.item_category),
                        ) { sorts = true }
                        DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = sorts, onDismissRequest = { sorts = false }) {
                            categories.forEach { k ->
                                DropdownMenuItem(
                                    text = { Text(k.name, fontWeight = if (k.id == category) FontWeight.Bold else FontWeight.Normal) },
                                    leadingIcon = { Dot(CategoryColor.of(k.color).color) },
                                    onClick = { category = k.id; sorts = false },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.category_none), fontWeight = if (chosen == null) FontWeight.Bold else FontWeight.Normal) },
                                leadingIcon = { Dot(CategoryColor.Uncategorized.color) },
                                onClick = { category = null; sorts = false },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.category_edit)) },
                                leadingIcon = { Icon(LotusIcons.Pencil, null) },
                                onClick = { sorts = false; close(); onOpen(Route.Categories) },
                            )
                        }
                    }
                    Chip(LotusIcons.Adjustments, null, label = stringResource(R.string.quick_more), onClick = ::more)
                }
            }
            Spacer(Modifier.navigationBarsPadding().padding(bottom = 16.dp))
        }
    }

    LaunchedEffect(Unit) { focus.requestFocus() }
    if (pickDate) DateDialog(date, onPick = { dateSet = it; pickDate = false }, onDismiss = { pickDate = false })
    if (pickTime) TimeDialog(time ?: (8 * 60), onPick = { timeSet = it; timeTouched = true; pickTime = false }, onDismiss = { pickTime = false })
    if (pickRemind) {
        OptionSheet(
            stringResource(R.string.item_remind),
            listOf<Int?>(null).plus(REMIND_OPTIONS).map { m -> m to (m?.let { remindLabel(it) } ?: stringResource(R.string.item_remind_none)) },
            remind,
            onPick = { remindSet = it; remindTouched = true; pickRemind = false },
            onDismiss = { pickRemind = false },
        )
    }
}

private fun kindIcon(kind: RecordType): ImageVector = when (kind) {
    RecordType.Event -> LotusIcons.CalendarEvent
    RecordType.Diary -> LotusIcons.Notebook
    else -> LotusIcons.CircleCheck
}

private fun kindName(kind: RecordType): Int = when (kind) {
    RecordType.Event -> R.string.item_kind_event
    RecordType.Diary -> R.string.journal_section_diary
    else -> R.string.item_kind_todo
}

/**
 * A kind of record to choose: the chosen one is an ink pill with its icon and name, the others
 * only their icon (named for TalkBack and on a long press).
 */
@Composable
internal fun KindTab(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Tip(label) {
        Row(
            Modifier
                .heightIn(min = 48.dp)
                .widthIn(min = 48.dp)
                .clip(CircleShape)
                .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                .semantics { contentDescription = label },
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier
                    .heightIn(min = 36.dp)
                    .clip(CircleShape)
                    .background(if (selected) Lotus.colors.accent else Color.Transparent)
                    .padding(horizontal = if (selected) 12.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, null, tint = if (selected) Lotus.colors.paper else Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
                if (selected) {
                    Text(label, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.paper, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun Dot(color: Color) {
    Box(Modifier.size(12.dp).clip(CircleShape).background(color).border(1.dp, outline(color), CircleShape))
}

/** The category chip: its colour, and its name once one is chosen. */
@Composable
private fun CategoryDot(color: Color, name: String?, label: String, onClick: () -> Unit) {
    val said = name?.let { "$label $it" } ?: label
    Tip(name ?: label) {
        Row(
            Modifier
                .heightIn(min = 40.dp)
                .widthIn(min = 48.dp)
                .clip(CircleShape)
                .border(1.dp, Lotus.colors.hairline, CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = said }
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(color)
            if (name != null) Text(name, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.ink, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/**
 * A small rounded chip under the line: an icon and what it is set to, or the icon alone (named by
 * [label]) while unset; [trailing] adds a ⌄ where the chip opens a choice.
 */
@Composable
private fun Chip(icon: ImageVector?, text: String?, label: String? = null, trailing: Boolean = false, onClick: () -> Unit) {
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
            if (icon != null) Icon(icon, null, tint = if (text == null) Lotus.colors.inkSoft else Lotus.colors.ink, modifier = Modifier.size(18.dp))
            if (text != null) {
                if (icon != null) Spacer(Modifier.width(6.dp))
                Text(text, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.ink)
            }
            if (trailing) Icon(LotusIcons.ChevronDown, null, tint = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 2.dp).size(16.dp))
        }
    }
}
