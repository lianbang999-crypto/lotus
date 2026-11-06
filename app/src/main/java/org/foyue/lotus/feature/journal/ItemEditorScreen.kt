package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.schedule
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.Lotus

/** Reminder choices, in minutes before the occurrence. */
internal val REMIND_OPTIONS = listOf(0, 5, 15, 30, 60, 1440)

class ItemEditorViewModel(
    private val c: AppContainer,
    private val itemId: String?,
    val day: LocalDate,
    private val draft: AssistantDraft? = null,
    /** Values to start a new item with, e.g. what was typed in the quick-add sheet. */
    private val preset: Preview? = null,
) : ViewModel() {
    private var original: Record? = null
    private var originalTags: List<String> = emptyList()

    /** The new record being made; kept, so that saving again after a failure cannot make a second one. */
    private var created: Record? = null

    var loaded by mutableStateOf(itemId == null)
        private set
    var missing by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set

    /** The last save did not reach the database; what was typed is still here to try again. */
    var failed by mutableStateOf(false)
        private set

    var kind by mutableStateOf(RecordType.Todo)
    var title by mutableStateOf("")
    var note by mutableStateOf("")
    var date by mutableStateOf(day)
    var time by mutableStateOf<Int?>(null)
    var repeat by mutableStateOf(Repeat.None)
    var remindBefore by mutableStateOf<Int?>(null)
    var tags by mutableStateOf<List<String>>(emptyList())
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var category by mutableStateOf<String?>(null)
    var categories by mutableStateOf<List<Category>>(emptyList())

    val isNew: Boolean get() = itemId == null

    /** Opened from one of 蓮寶's cards: saving answers that card. */
    val fromAssistant: Boolean get() = draft != null
    val repeats: Boolean get() = original?.repeat?.let { it != Repeat.None } == true
    val canSave: Boolean get() = loaded && !saving && title.isNotBlank()

    /**
     * Whether saving must first ask how far the change reaches: a repeating item, opened on a day
     * after its first, with something changed. A new start before that day can only be all of it.
     */
    val asksScope: Boolean get() {
        val o = original ?: return false
        if (fromAssistant || o.repeat == Repeat.None || day <= LocalDate.parse(o.date)) return false
        val moved = date.toString() != o.date
        if (moved && date < day) return false
        return moved || kind != o.kind || title.trim() != o.title || note.trim() != o.body || time != o.time ||
            repeat != o.repeat || remindBefore.takeIf { time != null } != o.remindBefore || category != o.category || tags != originalTags
    }

    init {
        viewModelScope.launch { suggestions = c.agenda.popularTags() }
        viewModelScope.launch { categories = c.agenda.categoriesNow() }
        if (itemId != null) {
            viewModelScope.launch {
                val item = c.agenda.get(itemId)?.takeIf { it.kind?.scheduled == true }
                if (item == null) {
                    missing = true
                } else {
                    original = item
                    kind = item.kind ?: RecordType.Todo
                    title = item.title
                    note = item.body
                    tags = c.agenda.tags(item.id)
                    originalTags = tags
                    date = LocalDate.parse(item.date)
                    time = item.time
                    repeat = item.repeat
                    remindBefore = item.remindBefore
                    category = item.category
                }
                draft?.let { apply(it.preview) }
                loaded = true
            }
        } else {
            (draft?.preview ?: preset)?.let(::apply)
        }
    }

    /** The repeat and its end as proposed, so the end survives adjusting other fields. */
    private var proposedRepeat: Repeat? = null
    private var proposedUntil: String? = null

    /** What 蓮寶 proposed (or the quick-add sheet held), for the user to adjust. */
    private fun apply(p: Preview) {
        proposedRepeat = p.repeat
        proposedUntil = p.repeatUntil
        RecordType.of(p.type.orEmpty())?.takeIf { it.scheduled }?.let { kind = it }
        title = p.title
        note = p.body
        p.date?.let { date = LocalDate.parse(it) }
        time = p.time
        repeat = p.repeat
        remindBefore = p.remindBefore
        tags = p.tags
        p.category?.let { category = it }
    }

    fun pickTime(minutes: Int?) {
        time = minutes
        if (minutes == null) remindBefore = null
    }

    /**
     * Writes the item, then calls [onSaved]. The write finishes even if the screen is closed meanwhile.
     * With [fromDay] a repeating item changes from the day it was opened on; earlier days stay as they were.
     */
    fun save(onSaved: () -> Unit, fromDay: Boolean = false) {
        if (!canSave) return
        saving = true
        failed = false
        val base = original
        val item = (base ?: created ?: c.agenda.create(kind, date).also { created = it }).copy(
            type = kind.id,
            title = title.trim(),
            body = note.trim(),
            date = date.toString(),
            time = time,
            repeat = repeat,
            // Changing how an item repeats starts its rule afresh; an end 蓮寶 proposed holds while the rule does.
            repeatUntil = proposedUntil?.takeIf { repeat == proposedRepeat && it >= date.toString() }
                ?: if (base != null && base.repeat == repeat && base.date == date.toString()) base.repeatUntil else null,
            remindBefore = remindBefore.takeIf { time != null },
            category = category,
        )
        val tagList = tags
        viewModelScope.launch {
            try {
                val reminded = withContext(NonCancellable) {
                    if (fromDay && base != null) c.agenda.split(base, startingOn(base, item), tagList) else c.agenda.save(item, tagList)
                }
                draft?.let { c.assistant.resolveEdited(it.threadId, it.callId, item, tagList) }
                if (!reminded) Toast.makeText(c.appContext, R.string.reminder_not_set, Toast.LENGTH_LONG).show()
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ItemEditor", "Could not save", e)
                failed = true
            } finally {
                saving = false
            }
        }
    }

    /** The new record that carries [item]'s change on from the day opened, or from the new date it was given. */
    private fun startingOn(base: Record, item: Record): Record {
        val start = if (item.date != base.date) date else base.schedule.nextOnOrAfter(day) ?: day
        val fresh = c.agenda.create(kind, start)
        return item.copy(
            id = fresh.id,
            date = start.toString(),
            createdAt = fresh.createdAt,
            repeatUntil = base.repeatUntil?.takeIf { repeat == base.repeat && it >= start.toString() },
        )
    }

    fun delete(scope: DeleteScope, onDeleted: () -> Unit) {
        val item = original ?: return
        viewModelScope.launch {
            withContext(NonCancellable) { c.agenda.delete(item, scope, day) }
            onDeleted()
        }
    }

    val notificationsAllowed: Boolean get() = c.reminders.notificationsAllowed
    val exactReminders: Boolean get() = c.reminders.exact
}

/**
 * A to-do or event, Lifebear-style: a large title, then one line per field.
 * Unset fields read as grey prompts; tapping a line opens a small sheet.
 */
@Composable
fun ItemEditorScreen(itemId: String?, date: String, onDone: () -> Unit, draft: AssistantDraft? = null, preset: Preview? = null) {
    val vm = lotusViewModel(key = "item-$itemId-$date-${draft?.callId}") { ItemEditorViewModel(it, itemId, LocalDate.parse(date), draft, preset) }
    var sheet by remember { mutableStateOf<EditorSheet?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var askScope by remember { mutableStateOf(false) }
    var fromDay by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Saved either way; without the permission the reminder simply cannot be shown.
        vm.save(onDone, fromDay)
    }
    val write = { onlyFromDay: Boolean ->
        fromDay = onlyFromDay
        val needsPermission = vm.remindBefore != null && vm.time != null && !vm.notificationsAllowed &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (needsPermission) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.save(onDone, onlyFromDay)
    }
    val save = { if (vm.asksScope) askScope = true else write(false) }
    val color = CategoryColor.of(vm.categories.firstOrNull { it.id == vm.category }?.color).color

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(if (vm.isNew) R.string.item_new else R.string.item_edit), onBack = onDone) {
            SavePill(enabled = vm.canSave, onClick = save)
        }
        if (vm.missing) {
            Faint(stringResource(R.string.not_found), Modifier.padding(16.dp))
            return@Column
        }
        if (vm.failed) {
            Text(
                stringResource(R.string.quick_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.fault,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // The same two icons as in quick add.
            Row(Modifier.padding(horizontal = 8.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                KindTab(LotusIcons.CircleCheck, stringResource(R.string.item_kind_todo), vm.kind == RecordType.Todo) { vm.kind = RecordType.Todo }
                KindTab(LotusIcons.CalendarEvent, stringResource(R.string.item_kind_event), vm.kind == RecordType.Event) { vm.kind = RecordType.Event }
            }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape)
                        .background(if (vm.kind == RecordType.Event) color else Color.Transparent)
                        .border(1.8.dp, color, CircleShape),
                )
                val hint = stringResource(R.string.item_title)
                BasicTextField(
                    value = vm.title,
                    onValueChange = { vm.title = it.take(200) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium, color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f).padding(start = 14.dp).semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (vm.title.isEmpty()) Text(hint, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium), color = Lotus.colors.inkFaint)
                            inner()
                        }
                    },
                )
            }
            Hairline()
            EditorRow(LotusIcons.Calendar, dayTitle(vm.date)) { sheet = EditorSheet.Date }
            EditorRow(
                LotusIcons.Clock,
                vm.time?.let(::clock) ?: stringResource(R.string.item_no_time),
                set = vm.time != null,
                trailing = if (vm.time != null) ({
                    TipIconButton(LotusIcons.Close, stringResource(R.string.item_clear_time_label), { vm.pickTime(null) }, tint = Lotus.colors.inkFaint)
                }) else null,
            ) { sheet = EditorSheet.Time }
            EditorRow(LotusIcons.Repeat, repeatText(vm.repeat, vm.date), set = vm.repeat != Repeat.None) { sheet = EditorSheet.Repeat }
            // A reminder needs a time, so its line comes only once there is one.
            if (vm.time != null) {
                EditorRow(
                    LotusIcons.Bell,
                    vm.remindBefore?.let { remindLabel(it) } ?: stringResource(R.string.item_remind_add),
                    set = vm.remindBefore != null,
                ) { sheet = EditorSheet.Remind }
                if (vm.remindBefore != null) ReminderHints(vm)
            }
            EditorRow(
                LotusIcons.Tag,
                vm.categories.firstOrNull { it.id == vm.category }?.name ?: stringResource(R.string.category_none),
                set = vm.category != null,
                leading = { Box(Modifier.size(10.dp).clip(CircleShape).background(color)) },
            ) { sheet = EditorSheet.Category }
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.Top) {
                Icon(LotusIcons.Notes, null, tint = Lotus.colors.inkFaint, modifier = Modifier.padding(top = 2.dp).size(20.dp))
                val hint = stringResource(R.string.item_note)
                BasicTextField(
                    value = vm.note,
                    onValueChange = { vm.note = it.take(2_000) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    modifier = Modifier.weight(1f).padding(start = 16.dp).semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (vm.note.isEmpty()) Text(hint, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkFaint)
                            inner()
                        }
                    },
                )
            }
            Hairline(Modifier.padding(start = 52.dp))
            // Categories are the one way to sort by hand; tags show only where a record already has some (蓮寶 may add them).
            if (vm.tags.isNotEmpty()) {
                EditorRow(LotusIcons.Hash, vm.tags.joinToString("  ") { "#$it" }, set = true) { sheet = EditorSheet.Tags }
            }
            if (!vm.isNew && !vm.fromAssistant) {
                Text(
                    stringResource(R.string.item_delete),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Lotus.colors.fault,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { confirmDelete = true }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                )
            }
            Spacer(Modifier.navigationBarsPadding().height(24.dp))
        }
    }

    when (sheet) {
        EditorSheet.Date -> DateDialog(vm.date, onPick = { vm.date = it; sheet = null }, onDismiss = { sheet = null })
        EditorSheet.Time -> TimeDialog(vm.time ?: (8 * 60), onPick = { vm.pickTime(it); sheet = null }, onDismiss = { sheet = null })
        EditorSheet.Repeat -> OptionSheet(
            stringResource(R.string.item_repeat),
            Repeat.entries.map { it to repeatText(it, vm.date) },
            vm.repeat,
            onPick = { vm.repeat = it; sheet = null },
            onDismiss = { sheet = null },
        )
        EditorSheet.Remind -> OptionSheet(
            stringResource(R.string.item_remind),
            listOf<Int?>(null).plus(REMIND_OPTIONS).map { m -> m to (m?.let { remindLabel(it) } ?: stringResource(R.string.item_remind_none)) },
            vm.remindBefore,
            onPick = { vm.remindBefore = it; sheet = null },
            onDismiss = { sheet = null },
        )
        EditorSheet.Category -> EditorBottomSheet(stringResource(R.string.item_category), onDismiss = { sheet = null }) {
            CategoryPicker(vm.categories, vm.category, onSelect = { vm.category = it; sheet = null }, modifier = Modifier.padding(horizontal = 16.dp))
        }
        EditorSheet.Tags -> EditorBottomSheet(stringResource(R.string.record_tags), onDismiss = { sheet = null }) {
            Box(Modifier.padding(horizontal = 16.dp)) { TagField(vm.tags, vm.suggestions, onChange = { vm.tags = it }) }
        }
        null -> Unit
    }
    if (askScope) {
        ChangeScopeDialog(
            day = vm.day,
            onChoose = { onlyFromDay -> askScope = false; write(onlyFromDay) },
            onDismiss = { askScope = false },
        )
    }
    if (confirmDelete) {
        DeleteDialog(
            repeats = vm.repeats,
            day = vm.day,
            onDelete = { scope -> confirmDelete = false; vm.delete(scope, onDone) },
            onDismiss = { confirmDelete = false },
        )
    }
}

private enum class EditorSheet { Date, Time, Repeat, Remind, Category, Tags }

/** Why a reminder may not show, right under the reminder line. */
@Composable
private fun ReminderHints(vm: ItemEditorViewModel) {
    if (!vm.notificationsAllowed && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Text(
            stringResource(R.string.item_notifications_off),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.fault,
            modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 8.dp),
        )
    }
    if (!vm.exactReminders && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val context = LocalContext.current
        Row(Modifier.padding(start = 52.dp, end = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.item_inexact), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                context.startActivity(Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()))
            }) { Text(stringResource(R.string.item_allow_exact), color = Lotus.colors.accent) }
        }
    }
}

/** One field as one line: an icon, its value (or a grey prompt), and room for an action. */
@Composable
internal fun EditorRow(
    icon: ImageVector,
    text: String,
    set: Boolean = true,
    enabled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
            leading?.let { it(); Spacer(Modifier.width(8.dp)) }
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = if (set) Lotus.colors.ink else Lotus.colors.inkFaint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(vertical = 12.dp),
            )
            trailing?.invoke()
        }
        Hairline(Modifier.padding(start = 52.dp))
    }
}

/** The black 保存 pill in the top bar; grey until there is something to save. */
@Composable
internal fun SavePill(enabled: Boolean, onClick: () -> Unit) {
    Text(
        stringResource(R.string.item_save),
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = if (enabled) Lotus.colors.paper else Lotus.colors.inkFaint,
        modifier = Modifier
            .padding(end = 8.dp)
            .clip(CircleShape)
            .background(if (enabled) Lotus.colors.accent else Lotus.colors.accentSoft)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorBottomSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, bottom = 12.dp))
        content()
        Spacer(Modifier.navigationBarsPadding().height(16.dp))
    }
}

/** A short list of choices in a bottom sheet, the chosen one ticked. */
@Composable
internal fun <T> OptionSheet(title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit, onDismiss: () -> Unit) {
    EditorBottomSheet(title, onDismiss) {
        Column(Modifier.selectableGroup()) {
            options.forEach { (value, label) ->
                val on = value == selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .selectable(selected = on, role = Role.RadioButton) { onPick(value) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                    if (on) Icon(LotusIcons.Check, null)
                }
            }
        }
    }
}


@Composable
internal fun remindLabel(minutes: Int): String = when {
    minutes == 0 -> stringResource(R.string.remind_on_time)
    minutes < 60 -> stringResource(R.string.remind_minutes, minutes)
    minutes < 1440 -> stringResource(R.string.remind_hours, minutes / 60)
    else -> stringResource(R.string.remind_days, minutes / 1440)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, latest: LocalDate? = null) {
    // The picker works in UTC midnights.
    val selectable = remember(latest) {
        if (latest == null) {
            DatePickerDefaults.AllDates
        } else {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) =
                    !Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate().isAfter(latest)

                override fun isSelectableYear(year: Int) = year <= latest.year
            }
        }
    }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = selectable,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPick(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }) { Text(stringResource(R.string.confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimeDialog(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = initial / 60, initialMinute = initial % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        text = { TimePicker(state = state) },
    )
}

@Composable
internal fun DeleteDialog(
    repeats: Boolean,
    day: LocalDate,
    onDelete: (DeleteScope) -> Unit,
    onDismiss: () -> Unit,
    title: Int = R.string.item_delete_title,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = {
            Text(
                if (repeats) stringResource(R.string.item_delete_repeating, shortDate(day))
                else stringResource(R.string.item_delete_single),
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (repeats) {
                    TextButton(onClick = { onDelete(DeleteScope.FromDay) }) {
                        Text(stringResource(R.string.item_delete_from_day, shortDate(day)), color = Lotus.colors.fault)
                    }
                }
                TextButton(onClick = { onDelete(DeleteScope.All) }) {
                    Text(stringResource(if (repeats) R.string.item_delete_all else R.string.item_delete), color = Lotus.colors.fault)
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** How far a change to a repeating item reaches, asked when it was opened on a later day. */
@Composable
private fun ChangeScopeDialog(day: LocalDate, onChoose: (fromDay: Boolean) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.item_change_title)) },
        text = { Text(stringResource(R.string.item_change_repeating, shortDate(day))) },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { onChoose(true) }) { Text(stringResource(R.string.item_change_from_day, shortDate(day))) }
                TextButton(onClick = { onChoose(false) }) { Text(stringResource(R.string.item_change_all)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}
