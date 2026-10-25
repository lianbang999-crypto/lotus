package org.foyue.lotus.feature.journal

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Reminder choices, in minutes before the occurrence. */
private val REMIND_OPTIONS = listOf(0, 5, 15, 30, 60, 1440)

class ItemEditorViewModel(
    private val c: AppContainer,
    private val itemId: String?,
    val day: LocalDate,
    private val draft: AssistantDraft? = null,
    /** Values to start a new item with, e.g. what was typed in the quick-add sheet. */
    private val preset: Preview? = null,
) : ViewModel() {
    private var original: Record? = null

    var loaded by mutableStateOf(itemId == null)
        private set
    var missing by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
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

    /** What 蓮寶 proposed (or the quick-add sheet held), for the user to adjust. */
    private fun apply(p: Preview) {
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

    /** Writes the item, then calls [onSaved]. The write finishes even if the screen is closed meanwhile. */
    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        saving = true
        val base = original
        val item = (base ?: c.agenda.create(kind, date)).copy(
            type = kind.id,
            title = title.trim(),
            body = note.trim(),
            date = date.toString(),
            time = time,
            repeat = repeat,
            // Changing how an item repeats starts its rule afresh.
            repeatUntil = if (base != null && base.repeat == repeat && base.date == date.toString()) base.repeatUntil else null,
            remindBefore = remindBefore.takeIf { time != null },
            category = category,
        )
        val tagList = tags
        viewModelScope.launch {
            try {
                withContext(NonCancellable) { c.agenda.save(item, tagList) }
                draft?.let { c.assistant.resolveEdited(it.threadId, it.callId, item, tagList) }
                onSaved()
            } finally {
                saving = false
            }
        }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ItemEditorScreen(itemId: String?, date: String, onDone: () -> Unit, draft: AssistantDraft? = null, preset: Preview? = null) {
    val vm = lotusViewModel(key = "item-$itemId-$date-${draft?.callId}") { ItemEditorViewModel(it, itemId, LocalDate.parse(date), draft, preset) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Saved either way; without the permission the reminder simply cannot be shown.
        vm.save(onDone)
    }
    val save = {
        val needsPermission = vm.remindBefore != null && vm.time != null && !vm.notificationsAllowed &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (needsPermission) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.save(onDone)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(if (vm.isNew) R.string.item_new else R.string.item_edit), onBack = onDone) {
            TextButton(onClick = save, enabled = vm.canSave) {
                Text(stringResource(R.string.item_save), color = if (vm.canSave) Lotus.colors.accent else Lotus.colors.inkFaint)
            }
        }
        if (vm.missing) {
            Faint(stringResource(R.string.not_found), Modifier.padding(16.dp))
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice(stringResource(R.string.item_kind_todo), vm.kind == RecordType.Todo) { vm.kind = RecordType.Todo }
                Choice(stringResource(R.string.item_kind_event), vm.kind == RecordType.Event) { vm.kind = RecordType.Event }
            }
            OutlinedTextField(
                value = vm.title,
                onValueChange = { vm.title = it.take(200) },
                label = { Text(stringResource(R.string.item_title)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            Field(stringResource(R.string.item_category)) {
                CategoryPicker(vm.categories, vm.category, onSelect = { vm.category = it })
            }

            Field(stringResource(R.string.item_date)) {
                PickerButton(Icons.Outlined.CalendarToday, dayTitle(vm.date)) { pickDate = true }
            }
            Field(stringResource(R.string.item_time)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerButton(Icons.Outlined.Schedule, vm.time?.let(::clock) ?: stringResource(R.string.item_no_time)) { pickTime = true }
                    if (vm.time != null) {
                        TextButton(onClick = { vm.pickTime(null) }) { Text(stringResource(R.string.item_clear_time), color = Lotus.colors.inkSoft) }
                    }
                }
            }
            Field(stringResource(R.string.item_repeat)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Repeat.entries.forEach { r -> Choice(stringResource(r.label()), vm.repeat == r) { vm.repeat = r } }
                }
            }
            Field(stringResource(R.string.item_remind)) {
                if (vm.time == null) {
                    Text(stringResource(R.string.item_remind_needs_time), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                } else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Choice(stringResource(R.string.item_remind_none), vm.remindBefore == null) { vm.remindBefore = null }
                        REMIND_OPTIONS.forEach { m -> Choice(remindLabel(m), vm.remindBefore == m) { vm.remindBefore = m } }
                    }
                    if (vm.remindBefore != null && !vm.notificationsAllowed && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                        Text(stringResource(R.string.item_notifications_off), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault)
                    }
                    if (vm.remindBefore != null && !vm.exactReminders && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        val context = LocalContext.current
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.item_inexact),
                                style = MaterialTheme.typography.bodySmall,
                                color = Lotus.colors.inkFaint,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                context.startActivity(
                                    Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()),
                                )
                            }) { Text(stringResource(R.string.item_allow_exact), color = Lotus.colors.accent) }
                        }
                    }
                }
            }
            OutlinedTextField(
                value = vm.note,
                onValueChange = { vm.note = it.take(2_000) },
                label = { Text(stringResource(R.string.item_note)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Field(stringResource(R.string.record_tags)) {
                TagField(vm.tags, vm.suggestions, onChange = { vm.tags = it })
            }
            if (!vm.isNew && !vm.fromAssistant) {
                OutlinedButton(onClick = { confirmDelete = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.item_delete), color = Lotus.colors.fault)
                }
            }
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    if (pickDate) DateDialog(vm.date, onPick = { vm.date = it; pickDate = false }, onDismiss = { pickDate = false })
    if (pickTime) TimeDialog(vm.time ?: (8 * 60), onPick = { vm.pickTime(it); pickTime = false }, onDismiss = { pickTime = false })
    if (confirmDelete) {
        DeleteDialog(
            repeats = vm.repeats,
            day = vm.day,
            onDelete = { scope -> confirmDelete = false; vm.delete(scope, onDone) },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
internal fun Field(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.titleSmall, color = Lotus.colors.inkSoft)
        content()
    }
}

@Composable
private fun PickerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(icon, null, tint = Lotus.colors.accent)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

private fun Repeat.label(): Int = when (this) {
    Repeat.None -> R.string.repeat_none
    Repeat.Daily -> R.string.repeat_daily
    Repeat.Weekly -> R.string.repeat_weekly
    Repeat.Monthly -> R.string.repeat_monthly
    Repeat.Yearly -> R.string.repeat_yearly
}

@Composable
private fun remindLabel(minutes: Int): String = when {
    minutes == 0 -> stringResource(R.string.remind_on_time)
    minutes < 60 -> stringResource(R.string.remind_minutes, minutes)
    minutes < 1440 -> stringResource(R.string.remind_hours, minutes / 60)
    else -> stringResource(R.string.remind_days, minutes / 1440)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    // The picker works in UTC midnights.
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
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
