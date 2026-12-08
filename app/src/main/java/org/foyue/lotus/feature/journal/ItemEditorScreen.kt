package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.ReminderOff
import org.foyue.lotus.ui.components.LotusSheet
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
import androidx.activity.compose.BackHandler
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.map
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.requiredSize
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
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.lastDay
import org.foyue.lotus.core.leadHasPassed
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
    var endTime by mutableStateOf<Int?>(null)
    var endDate by mutableStateOf<LocalDate?>(null)

    /** A to-do on no day; it keeps [date] as the day it was written. */
    var undated by mutableStateOf(false)
    var repeat by mutableStateOf(Repeat.None)

    /**
     * The last day a repeat holds, that day included; null repeats with no end. It is what a 佛七, a
     * 七七四十九天 or a 百日念佛 needs: every day, but only over that stretch.
     */
    var repeatUntil by mutableStateOf<LocalDate?>(null)
    var remindBefore by mutableStateOf<Int?>(null)
    var tags by mutableStateOf<List<String>>(emptyList())
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var category by mutableStateOf<String?>(null)
    var categories by mutableStateOf<List<Category>>(emptyList())

    val isNew: Boolean get() = itemId == null

    /** A new one that is a 定課 as it stands (a daily to-do under 修行), so the page says so. */
    val newPractice: Boolean get() = isNew && kind == RecordType.Todo && repeat == Repeat.Daily && category == org.foyue.lotus.feature.home.PRACTICE_CATEGORY

    /** Opened from one of 蓮寶's cards: saving answers that card. */
    val fromAssistant: Boolean get() = draft != null
    val repeats: Boolean get() = original?.repeat?.let { it != Repeat.None } == true
    val canSave: Boolean get() = loaded && !saving && title.isNotBlank()

    /** Everything the page holds, to tell whether anything was changed since it opened. */
    private fun snapshot(): List<Any?> =
        listOf(kind, title.trim(), note.trim(), date, time, endTime, endDate, undated, repeat, repeatUntil, remindBefore, tags, category)

    private var opened: List<Any?>? = null

    /** Something was changed and not saved: leaving asks first, so that nothing typed is lost by a Back. */
    /**
     * Written and not saved. A title left empty does not make the page clean: a note written just
     * before would go without a word. The question comes either way; with no title there is
     * nothing to save, so it offers only to leave it.
     */
    val dirty: Boolean get() = loaded && !saving && (
        opened?.let { it != snapshot() } == true ||
            // A new one that came with words (quick add's ⋯) holds them as its own: ✕ never lets them go unasked.
            isNew && !fromAssistant && (title.isNotBlank() || note.isNotBlank())
        )

    /** The day the editor opened showing: the item's own, or the later day of it that was opened. */
    private var shownStart: LocalDate = day

    /** A to-do with no day: no time, repeat or reminder either. */
    val noDay: Boolean get() = undated && kind == RecordType.Todo

    /**
     * Whether saving changes the item only from the day it was opened on: a repeating item, opened on a day
     * after its first, with something changed. Earlier days stay as they were, and the ↶ puts it all back.
     * A new start before that day can only be all of it.
     */
    val fromDay: Boolean get() {
        val o = original ?: return false
        if (fromAssistant || o.repeat == Repeat.None || day <= LocalDate.parse(o.date)) return false
        val moved = date != shownStart
        if (moved && date < day) return false
        return moved || kind != o.kind || title.trim() != o.title || note.trim() != o.body || time != o.time || endTime != o.endTime ||
            repeat != o.repeat || repeatUntil?.toString() != o.repeatUntil ||
            remindBefore.takeIf { time != null } != o.remindBefore || category != o.category || tags != originalTags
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
                    // A repeating item opened on a later day shows that day: a change is made from it on.
                    date = LocalDate.parse(item.date).let { first -> if (item.repeat != Repeat.None && !fromAssistant && day > first) day else first }
                    shownStart = date
                    time = item.time
                    endTime = item.endTime
                    endDate = item.lastDay
                    undated = item.undated
                    repeat = item.repeat
                    repeatUntil = item.repeatUntil?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    remindBefore = item.remindBefore
                    category = item.category
                }
                draft?.let { apply(it.preview) }
                opened = snapshot()
                loaded = true
            }
        } else {
            (draft?.preview ?: preset)?.let(::apply)
            opened = snapshot()
        }
    }

    /** What 蓮寶 proposed (or the quick-add sheet held), for the user to adjust. */
    private fun apply(p: Preview) {
        RecordType.of(p.type.orEmpty())?.takeIf { it.scheduled }?.let { kind = it }
        title = p.title
        note = p.body
        p.date?.let { date = LocalDate.parse(it) }
        time = p.time
        endTime = p.endTime
        endDate = p.endDate?.let(LocalDate::parse)
        undated = p.undated
        repeat = p.repeat
        repeatUntil = p.repeatUntil?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        remindBefore = p.remindBefore
        remindChosen = true
        tags = p.tags
        p.category?.let { category = it }
    }

    /** The reminder was chosen here, or came with what 蓮寶 or quick add proposed: no default is put over it. */
    private var remindChosen = false

    /** A reminder chosen by hand. */
    fun pickRemind(minutes: Int?) {
        remindBefore = minutes
        remindChosen = true
    }

    fun pickTime(minutes: Int?) {
        // A new item given its first hour gets the reminder any new item gets, as quick add and 蓮寶 give it.
        if (isNew && !remindChosen && time == null && minutes != null && remindBefore == null) remindBefore = defaultRemind(kind, minutes)
        // A start moved keeps the item as long as it was, while that still ends the same day.
        endTime = keptEnd(time, endTime, minutes)
        time = minutes
        if (minutes == null) remindBefore = null
    }

    /** Several whole days have no hour and no repeat. A last day that is not after the first is no last day. */
    fun pickEndDate(last: LocalDate?) {
        endDate = last?.takeIf { it > date }
        if (endDate != null) {
            pickTime(null)
            pickRepeat(Repeat.None)
        }
    }

    /** How it repeats; stopping the repeat takes its last day away with it. */
    fun pickRepeat(every: Repeat) {
        repeat = every
        if (every == Repeat.None) repeatUntil = null
    }

    /**
     * The last day the repeat holds, or none; the first day itself is allowed (one occurrence), as the
     * web's editor allows it, so a row written in the browser keeps its end when it is saved here.
     */
    fun pickRepeatUntil(last: LocalDate?) {
        repeatUntil = last?.takeIf { it >= date }
    }

    /** A new first day; a stretch keeps its number of days, and an end left behind by it goes. */
    fun pickDate(first: LocalDate) {
        endDate = keptLastDay(date, endDate, first)
        date = first
        repeatUntil = repeatUntil?.takeIf { it >= first }
        pickNoDay(false)
    }

    /** No day: the date picked back, or taken away. */
    fun pickNoDay(none: Boolean) {
        undated = none
        if (none) {
            pickTime(null)
            pickRepeat(Repeat.None)
        }
    }

    /**
     * Writes the item, then calls [onSaved]. The write finishes even if the screen is closed meanwhile.
     * A change from the day opened on ([fromDay]) is given to [onUndoable] with its way back.
     */
    fun save(onSaved: () -> Unit, onUndoable: (String, suspend () -> Unit) -> Unit) {
        if (!canSave) return
        saving = true
        failed = false
        val base = original
        val split = fromDay
        val none = noDay
        // Opened on a later day and saved for the whole of it (nothing moved), it keeps its own first day.
        val date = if (!split && base != null && date == shownStart) LocalDate.parse(base.date) else date
        val repeating = if (none) Repeat.None else repeat
        val item = (base ?: created ?: c.agenda.create(kind, date).also { created = it }).copy(
            type = kind.id,
            title = title.trim(),
            body = note.trim(),
            date = date.toString(),
            undated = none,
            time = time.takeUnless { none },
            endTime = endTime.takeIf { kind == RecordType.Event && time != null && it != null && it > time!! },
            endDate = endDate?.takeIf { kind == RecordType.Event && time == null && repeat == Repeat.None && it > date }?.toString(),
            repeat = repeating,
            // Only a repeat has an end, and only one on or after its first day.
            repeatUntil = repeatUntil.takeIf { repeating != Repeat.None && it != null && it >= date }?.toString(),
            remindBefore = remindBefore.takeIf { time != null && !none },
            category = category,
        )
        val tagList = tags
        viewModelScope.launch {
            try {
                val reminded = withContext(NonCancellable) {
                    if (split && base != null) {
                        val (set, back) = c.agenda.split(base, startingOn(base, item), tagList, day)
                        onUndoable(c.appContext.getString(R.string.journal_item_changed_from, item.title, c.appContext.getString(R.string.journal_date, day.monthValue, day.dayOfMonth)), back)
                        set
                    } else {
                        c.agenda.save(item, tagList)
                    }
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
            repeatUntil = item.repeatUntil?.takeIf { it >= start.toString() },
        )
    }

    /** Deletes as far as [scope] says; [onDeleted] is told what was done and given the way back. */
    fun delete(scope: DeleteScope, onDeleted: (String, suspend () -> Unit) -> Unit) {
        val item = original ?: return
        viewModelScope.launch {
            try {
                val back = withContext(NonCancellable) { c.agenda.delete(item, scope, day) }
                onDeleted(c.appContext.getString(R.string.journal_item_removed, item.title), back)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("ItemEditor", "Could not delete", e)
                failed = true
            }
        }
    }

    /** This to-do on the day it was opened on, to be ticked here as in the list; none while new. */
    val occurrence: StateFlow<Occurrence?> = (if (itemId == null) flowOf(null) else c.agenda.occurrences(day, day).map { list -> list.firstOrNull { it.item.id == itemId } })
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)

    val notificationsAllowed: Boolean get() = c.reminders.notificationsAllowed
    val exactReminders: Boolean get() = c.reminders.exact

    /**
     * Whether the minutes ahead have already run out for the day on the page, so that this
     * reminder comes on time ([leadHasPassed]); the page says so under the reminder's line.
     */
    val remindsOnTime: Boolean
        get() {
            val minutes = time ?: return false
            val before = remindBefore ?: return false
            if (noDay) return false
            val now = c.time.now()
            return leadHasPassed(ZonedDateTime.of(date, LocalTime.of(minutes / 60, minutes % 60), now.zone), before, now)
        }
}

/**
 * A to-do or event, Lifebear-style: a large title, then one line per field.
 * Unset fields read as grey prompts; tapping a line opens a small sheet.
 */
@Composable
fun ItemEditorScreen(
    itemId: String?,
    date: String,
    onDone: () -> Unit,
    draft: AssistantDraft? = null,
    preset: Preview? = null,
    /** Something done that can be taken back, said in words, and its way back: a delete, a change from one day on. */
    onUndoable: (String, suspend () -> Unit) -> Unit = { _, _ -> },
) {
    val vm = lotusViewModel(key = "item-$itemId-$date-${draft?.callId}") { ItemEditorViewModel(it, itemId, LocalDate.parse(date), draft, preset) }
    var sheet by remember { mutableStateOf<EditorSheet?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var askLeave by remember { mutableStateOf(false) }
    val leave = { if (vm.dirty) askLeave = true else onDone() }
    BackHandler(enabled = vm.dirty) { askLeave = true }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Saved either way; without the permission the reminder simply cannot be shown.
        vm.save(onDone, onUndoable)
    }
    // A repeating item opened on a later day changes from that day on, with no question: the past is as it was, and ↶ undoes it.
    val save = {
        val needsPermission = vm.remindBefore != null && vm.time != null && !vm.noDay && !vm.notificationsAllowed &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (needsPermission) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS) else vm.save(onDone, onUndoable)
    }
    val focusManager = LocalFocusManager.current
    val deleted: (String, suspend () -> Unit) -> Unit = { said, back ->
        onUndoable(said, back)
        onDone()
    }
    val color = CategoryColor.of(vm.categories.firstOrNull { it.id == vm.category }?.color).color

    Column(Modifier.fillMaxSize().imePadding()) {
        TopBar(stringResource(if (vm.newPractice) R.string.practice_add else if (vm.isNew) R.string.item_new else R.string.item_edit), onBack = leave, close = true) {
            SavePill(enabled = vm.canSave, onClick = save)
        }
        // An item still being read shows nothing rather than an empty new item's form: its title, its hour and
        // its bell came a moment after the page did, and the form writing itself over read as the page shaking.
        if (!vm.loaded) return@Column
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
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                // A to-do already kept is ticked here as in the list, at once; anything else shows its colour.
                val o by vm.occurrence.collectAsStateWithLifecycle()
                val tickable = o?.takeIf { vm.kind == RecordType.Todo && it.item.kind == RecordType.Todo }
                if (tickable != null) {
                    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.requiredSize(48.dp)) { TickCircle(tickable.done, color, vm.title) { vm.setDone(tickable, it) } }
                    }
                } else {
                    Box(
                        Modifier.size(22.dp).clip(CircleShape)
                            .background(if (vm.kind == RecordType.Event) color else Color.Transparent)
                            .border(1.8.dp, color, CircleShape),
                    )
                }
                val hint = stringResource(R.string.item_title)
                // A new item with nothing in it yet is ready to be written in.
                val focus = remember { FocusRequester() }
                if (vm.isNew && !vm.fromAssistant) LaunchedEffect(Unit) { if (vm.title.isEmpty()) focus.requestFocus() }
                BasicTextField(
                    value = vm.title,
                    onValueChange = { vm.title = it.take(200) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium, color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (vm.canSave) save() else focusManager.clearFocus() }),
                    modifier = Modifier.weight(1f).padding(start = 14.dp).focusRequester(focus).semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (vm.title.isEmpty()) Text(hint, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium), color = Lotus.colors.inkFaint)
                            inner()
                        }
                    },
                )
            }
            Hairline()
            val event = vm.kind == RecordType.Event
            val noDay = vm.noDay
            EditorRow(
                LotusIcons.Calendar,
                if (noDay) stringResource(R.string.item_no_date) else dayTitle(vm.date),
                set = !noDay,
                trailing = if (!event && !noDay && vm.repeat == Repeat.None) ({
                    // A to-do may be for no day in particular.
                    TipIconButton(LotusIcons.Close, stringResource(R.string.item_set_no_date), { vm.pickNoDay(true) }, tint = Lotus.colors.inkFaint)
                }) else if (event && vm.time == null && vm.repeat == Repeat.None) ({
                    EndChip(
                        vm.endDate?.let { stringResource(R.string.item_until, shortDate(it)) },
                        stringResource(R.string.item_add_end_date),
                        onClick = { sheet = EditorSheet.EndDate },
                        onClear = { vm.pickEndDate(null) },
                    )
                }) else null,
            ) { sheet = EditorSheet.Date }
            // Several whole days have no hour, and nor has no day.
            if (vm.endDate == null && !noDay) {
                EditorRow(
                    LotusIcons.Clock,
                    vm.time?.let(::clock) ?: stringResource(R.string.item_no_time),
                    set = vm.time != null,
                    trailing = if (vm.time != null) ({
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (event) {
                                EndChip(
                                    vm.endTime?.let { stringResource(R.string.item_until, clock(it)) },
                                    stringResource(R.string.item_add_end_time),
                                    onClick = { sheet = EditorSheet.EndTime },
                                    onClear = { vm.endTime = null },
                                )
                            }
                            // One ✕ at a time: the end goes first, then the time.
                            if (!event || vm.endTime == null) {
                                TipIconButton(LotusIcons.Close, stringResource(R.string.item_clear_time_label), { vm.pickTime(null) }, tint = Lotus.colors.inkFaint)
                            }
                        }
                    }) else null,
                ) { sheet = EditorSheet.Time }
            }
            // A repeating item changed on a later day changes from that day on; said before it is saved.
            if (vm.fromDay) {
                Text(
                    stringResource(R.string.item_changes_from, stringResource(R.string.journal_date, vm.day.monthValue, vm.day.dayOfMonth)),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(start = 56.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                )
            }
            Hairline()
            // What is set has its line; what is not is one small mark, since most things never need it and 蓮寶 can be told.
            if (vm.repeat != Repeat.None) {
                EditorRow(
                    LotusIcons.Repeat,
                    repeatText(vm.repeat, vm.date),
                    // How far it goes, beside how often: 佛七 and 四十九天 are a repeat with a last day.
                    trailing = {
                        EndChip(
                            vm.repeatUntil?.let { stringResource(R.string.item_until, shortDate(it)) },
                            stringResource(R.string.item_add_repeat_until),
                            onClick = { sheet = EditorSheet.RepeatUntil },
                            onClear = { vm.pickRepeatUntil(null) },
                            clearLabel = stringResource(R.string.item_clear_repeat_until),
                        )
                    },
                ) { sheet = EditorSheet.Repeat }
            }
            if (vm.time != null && vm.remindBefore != null) {
                EditorRow(LotusIcons.Bell, remindLabel(vm.remindBefore!!)) { sheet = EditorSheet.Remind }
                ReminderHints(vm)
            }
            if (vm.category != null) {
                EditorRow(
                    LotusIcons.Tag,
                    vm.categories.firstOrNull { it.id == vm.category }?.name ?: stringResource(R.string.category_none),
                    leading = { Box(Modifier.size(10.dp).clip(CircleShape).background(color)) },
                ) { sheet = EditorSheet.Category }
            }
            val noRepeat = vm.repeat == Repeat.None && vm.endDate == null && !noDay
            val noRemind = vm.time != null && vm.remindBefore == null && !noDay
            val unset = listOf(noRepeat, noRemind, vm.category == null).count { it }
            if (unset == 1) {
                // One mark alone on a whole line reads as a row left blank: it says what it is, quietly.
                when {
                    noRepeat -> EditorRow(LotusIcons.Repeat, stringResource(R.string.item_repeat), set = false) { sheet = EditorSheet.Repeat }
                    noRemind -> EditorRow(LotusIcons.Bell, stringResource(R.string.item_remind_add), set = false) { sheet = EditorSheet.Remind }
                    else -> EditorRow(LotusIcons.Tag, stringResource(R.string.item_category), set = false) { sheet = EditorSheet.Category }
                }
            } else if (unset > 1) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp)) {
                    if (noRepeat) TipIconButton(LotusIcons.Repeat, stringResource(R.string.item_repeat), { sheet = EditorSheet.Repeat }, tint = Lotus.colors.inkFaint)
                    if (noRemind) TipIconButton(LotusIcons.Bell, stringResource(R.string.item_remind_add), { sheet = EditorSheet.Remind }, tint = Lotus.colors.inkFaint)
                    if (vm.category == null) TipIconButton(LotusIcons.Tag, stringResource(R.string.item_category), { sheet = EditorSheet.Category }, tint = Lotus.colors.inkFaint)
                }
            }
            Hairline()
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
            Hairline()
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
                        // Only a repeating one asks, how far; anything else goes at once, and the ↶ brings it back.
                        .clickable(role = Role.Button) { if (vm.repeats) confirmDelete = true else vm.delete(DeleteScope.All, deleted) }
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                )
            }
            Spacer(Modifier.height(24.dp))
        }
        // The kinds at the foot, under the thumb and over the keyboard, as Lifebear's editor keeps them.
        Hairline()
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().height(KIND_FOOT).padding(start = 4.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KindIcon(LotusIcons.CalendarEvent, stringResource(R.string.item_kind_event), vm.kind == RecordType.Event) { vm.kind = RecordType.Event }
            KindIcon(LotusIcons.CircleCheck, stringResource(R.string.item_kind_todo), vm.kind == RecordType.Todo) { vm.kind = RecordType.Todo }
        }
    }

    when (sheet) {
        EditorSheet.Date -> DateDialog(vm.date, onPick = { vm.pickDate(it); sheet = null }, onDismiss = { sheet = null })
        EditorSheet.Time -> TimeDialog(
            vm.time ?: (8 * 60),
            onPick = { vm.pickTime(it); sheet = null },
            onDismiss = { sheet = null },
            onClear = { vm.pickTime(null); sheet = null },
            set = vm.time != null,
        )
        EditorSheet.EndDate -> DateDialog(
            vm.endDate ?: vm.date.plusDays(1),
            onPick = { vm.pickEndDate(it); sheet = null },
            onDismiss = { sheet = null },
            earliest = vm.date.plusDays(1),
            title = stringResource(R.string.item_end_date),
        )
        EditorSheet.EndTime -> TimeDialog(
            vm.endTime ?: ((vm.time ?: (8 * 60)) + 60).coerceAtMost(23 * 60 + 59),
            onPick = { picked -> vm.endTime = picked.takeIf { it > (vm.time ?: 0) }; sheet = null },
            onDismiss = { sheet = null },
            title = stringResource(R.string.item_end_time),
            from = vm.time,
            onClear = { vm.endTime = null; sheet = null },
            set = vm.endTime != null,
        )
        EditorSheet.Repeat -> OptionSheet(
            stringResource(R.string.item_repeat),
            Repeat.entries.map { it to repeatText(it, vm.date) },
            vm.repeat,
            onPick = { vm.pickRepeat(it); sheet = null },
            onDismiss = { sheet = null },
        )
        EditorSheet.RepeatUntil -> DateDialog(
            vm.repeatUntil ?: vm.date,
            onPick = { vm.pickRepeatUntil(it); sheet = null },
            onDismiss = { sheet = null },
            earliest = vm.date,
            title = stringResource(R.string.item_repeat_until),
        )
        EditorSheet.Remind -> OptionSheet(
            stringResource(R.string.item_remind),
            listOf<Int?>(null).plus(REMIND_OPTIONS).map { m -> m to (m?.let { remindLabel(it) } ?: stringResource(R.string.item_remind_none)) },
            vm.remindBefore,
            onPick = { vm.pickRemind(it); sheet = null },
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
    if (askLeave) {
        // Back with something changed: save it, or leave it as it was. Tapping outside goes on writing.
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text(stringResource(if (vm.canSave) R.string.item_leave_title else R.string.item_leave_untitled)) },
            // With no title there is nothing to save; the page is there to go back to, or to leave.
            confirmButton = {
                if (vm.canSave) TextButton(onClick = { askLeave = false; save() }) { Text(stringResource(R.string.item_save)) }
                else TextButton(onClick = { askLeave = false }) { Text(stringResource(R.string.item_leave_back)) }
            },
            dismissButton = { TextButton(onClick = { askLeave = false; onDone() }) { Text(stringResource(R.string.item_leave_discard), color = Lotus.colors.fault) } },
        )
    }
    if (confirmDelete) {
        DeleteDialog(
            repeats = vm.repeats,
            day = vm.day,
            onDelete = { scope -> confirmDelete = false; vm.delete(scope, deleted) },
            onDismiss = { confirmDelete = false },
        )
    }
}

private enum class EditorSheet { Date, EndDate, Time, EndTime, Repeat, RepeatUntil, Remind, Category, Tags }

/** "到 11:00" beside a start, or a faint "到…" to add one; a tap picks it, and its ✕ takes it away. */
@Composable
private fun EndChip(
    said: String?,
    addLabel: String,
    onClick: () -> Unit,
    onClear: () -> Unit,
    clearLabel: String? = null,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            said ?: stringResource(R.string.item_add_end),
            style = MaterialTheme.typography.bodyMedium,
            color = if (said != null) Lotus.colors.ink else Lotus.colors.inkFaint,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button, onClickLabel = addLabel, onClick = onClick)
                .padding(horizontal = 12.dp, vertical = 14.dp),
        )
        if (said != null) TipIconButton(LotusIcons.Close, clearLabel ?: stringResource(R.string.item_clear_end), onClear, tint = Lotus.colors.inkFaint)
    }
}

/** Why a reminder may not show, or may not come as far ahead as it says, right under the reminder line. */
@Composable
private fun ReminderHints(vm: ItemEditorViewModel) {
    if (vm.remindsOnTime) {
        Text(
            stringResource(R.string.item_remind_on_time),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.padding(start = 52.dp, end = 16.dp, bottom = 8.dp),
        )
    }
    // Before Android 13 there is no question for saving to put, so the line says it here, in the one
    // wording 蓮寶's card and quick add use, with the way to turn them on.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        ReminderOff(Modifier.padding(start = 52.dp, end = 8.dp, bottom = 4.dp))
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

/** One field as one line: an icon, its value (or a grey prompt), and room for an action. Lines part groups, not rows, as Lifebear's editor. */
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

/** A choice in a sheet from the foot, Lifebear's sheet ([LotusSheet]): its title, then what is chosen from. */
@Composable
internal fun EditorBottomSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    LotusSheet(onDismiss) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 12.dp))
        content()
        Spacer(Modifier.height(16.dp))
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
                    TextButton(onClick = { onDelete(DeleteScope.Only) }) {
                        Text(stringResource(R.string.item_delete_only, shortDate(day)), color = Lotus.colors.fault)
                    }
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

/** The editor's foot: Lifebear's, 48dp. */
private val KIND_FOOT = 48.dp
