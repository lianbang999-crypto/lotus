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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.min
import java.time.LocalDate
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.today
import org.foyue.lotus.core.QuickParse
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.Record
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
 * and says that in one grey line under the words; a tap opens it into chips, each a tap from being
 * changed, and a chip once changed stays as set. A diary stays on the day it was opened from: the days
 * it mentions are its words, not its date. Nothing leaves the phone to sort it. The microphone listens
 * on a tap; held, it listens while it is held and what was heard is saved when it is let go (drawn off
 * it first, the words stay here unsaved). Saved with the arrow or the keyboard's ✓, the sheet closes
 * only once the record is stored; if storing fails the words stay, to try again. Closed unsaved, what
 * was typed is kept as [draft] for next time. [onSaved] is told what was stored and where its words were.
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
    onSaved: (QuickSaved) -> Unit = {},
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
    // The grey line opened into its chips; once changed by hand they stay in sight.
    var adjusting by remember { mutableStateOf(false) }
    // Where the words are on the screen, for them to set out from, and the sheet's top.
    var wordsAt by remember { mutableStateOf<Rect?>(null) }
    var sheetAt by remember { mutableStateOf<Float?>(null) }
    // A take held down: what it heard is saved when it ends, unless the finger was drawn off.
    var heldTake by remember { mutableStateOf(false) }
    var holding by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    // The question of recording may be on the screen: nothing is being listened to until it is answered.
    val consentAsked by c.recordingConsent.asking.collectAsState()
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
                    onSaved(QuickSaved(record, text.trim(), name, wordsAt, sheetAt))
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

    // The held take has ended and its last words are in: they are saved as if the arrow were pressed.
    // A take the recognizer ended by itself waits for the finger.
    LaunchedEffect(voice.listening, holding) {
        if (!voice.listening && !holding && heldTake) {
            heldTake = false
            if (field.text.isNotBlank()) save()
        }
    }

    ModalBottomSheet(
        onDismissRequest = ::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth().imePadding().onGloballyPositioned { sheetAt = it.positionOnScreen().y }) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val hint = stringResource(R.string.quick_hint)
                val style = if (diary) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
                val lineHeightPx = with(LocalDensity.current) { (style.lineHeight.takeIf { it.isSp } ?: style.fontSize).toPx() }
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
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus)
                        .onGloballyPositioned {
                            val at = it.positionOnScreen()
                            wordsAt = Rect(at.x, at.y, at.x + it.size.width, at.y + min(it.size.height.toFloat(), lineHeightPx))
                        }
                        .semantics { contentDescription = hint },
                    decorationBox = { inner ->
                        Box {
                            if (text.isEmpty()) {
                                val said = when {
                                    !voice.listening || consentAsked != null -> hint
                                    voice.working -> stringResource(R.string.voice_working)
                                    heldTake && holding -> stringResource(R.string.voice_let_go)
                                    // Let go: the last words are on their way.
                                    heldTake -> stringResource(R.string.voice_working)
                                    else -> stringResource(R.string.voice_listening)
                                }
                                Text(said, style = style, color = Lotus.colors.inkFaint)
                            }
                            inner()
                        }
                    },
                )
                // Empty, the line offers the voice; written, it offers to save, as the composer does.
                // One button while it listens or not, so that a finger held on it is not lost as the words come in.
                if (voice.listening || text.isBlank()) {
                    HoldToTalk(
                        listening = voice.listening,
                        level = voice.level,
                        onTap = voice.toggle,
                        onHold = {
                            heldTake = true
                            holding = true
                            // Already listening from a tap, the take simply goes on under the finger.
                            if (!voice.listening) voice.toggle()
                        },
                        onRelease = { keep ->
                            heldTake = heldTake && keep
                            holding = false
                            if (voice.listening) voice.toggle()
                        },
                    )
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

            // What it was taken to be, and when, in one plain line: what will happen is never a guess.
            val dayWord = when (date) {
                today -> stringResource(R.string.journal_today)
                today.plusDays(1) -> stringResource(R.string.journal_tomorrow)
                else -> dayTitle(date)
            }
            if (!adjusting) {
                val adjustLabel = stringResource(R.string.quick_adjust)
                val remindWord = when {
                    remind == null || diary -> null
                    time != null -> remindLabel(remind)
                    else -> stringResource(R.string.quick_remind_needs_time)
                }
                val chosen = categories.firstOrNull { it.id == category }?.name.takeUnless { diary }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(role = Role.Button, onClickLabel = adjustLabel) { adjusting = true }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        listOfNotNull(stringResource(kindName(kind)), dayWord, time?.takeUnless { diary }?.let(::clock), remindWord, chosen).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Lotus.colors.inkSoft,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(LotusIcons.ChevronDown, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
                }
            }
            if (adjusting) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    Chip(kindIcon(kind), stringResource(kindName(kind)), label = stringResource(R.string.quick_kinds), trailing = true) { kinds = true }
                    LotusMenu(expanded = kinds, onDismissRequest = { kinds = false }) {
                        listOf(RecordType.Todo, RecordType.Event, RecordType.Diary).forEach { k ->
                            LotusMenuItem(
                                text = { Text(stringResource(kindName(k)), fontWeight = if (k == kind) FontWeight.Bold else FontWeight.Normal) },
                                leadingIcon = { Icon(kindIcon(k), null) },
                                onClick = { kindSet = k; kinds = false },
                            )
                        }
                    }
                }
                // Today and tomorrow by name, as said; other days by their date.
                Chip(null, dayWord, label = stringResource(R.string.item_date)) { pickDate = true }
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
                        LotusMenu(expanded = sorts, onDismissRequest = { sorts = false }) {
                            categories.forEach { k ->
                                LotusMenuItem(
                                    text = { Text(k.name, fontWeight = if (k.id == category) FontWeight.Bold else FontWeight.Normal) },
                                    leadingIcon = { Dot(CategoryColor.of(k.color).color) },
                                    onClick = { category = k.id; sorts = false },
                                )
                            }
                            LotusMenuItem(
                                text = { Text(stringResource(R.string.category_none), fontWeight = if (chosen == null) FontWeight.Bold else FontWeight.Normal) },
                                leadingIcon = { Dot(CategoryColor.Uncategorized.color) },
                                onClick = { category = null; sorts = false },
                            )
                            LotusMenuItem(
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

/** What was stored from the sheet, and where its words were on the screen when it was. */
class QuickSaved(
    val record: Record,
    /** The words as they stood in the box, to come back to it if this is taken back. */
    val words: String,
    /** Its day, as said in a note. */
    val dayName: String,
    val wordsAt: Rect?,
    val sheetTop: Float?,
)

/**
 * The microphone. A tap starts or ends listening. A press held for a moment listens as long as it is held
 * and [onRelease] says whether to keep going to save: let go over the button, yes; drawn well off it, no.
 * TalkBack has the tap.
 */
@Composable
private fun HoldToTalk(listening: Boolean, level: Float, onTap: () -> Unit, onHold: () -> Unit, onRelease: (keep: Boolean) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val release by rememberUpdatedState(onRelease)
    val haptic = LocalHapticFeedback.current
    val label = stringResource(if (listening) R.string.voice_stop_listening else R.string.voice_input)
    val off = with(LocalDensity.current) { 72.dp.toPx() }
    val ring = Lotus.colors.inkFaint
    val heard by rememberUpdatedState(level)
    Box(
        Modifier
            .size(48.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var up: PointerInputChange? = null
                    val ended = withTimeoutOrNull(HOLD_MS) {
                        up = waitForUpOrCancellation()
                        true
                    } ?: false
                    if (ended) {
                        up?.let { it.consume(); tap() }
                        return@awaitEachGesture
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    hold()
                    var at = down.position
                    var stillHere = true
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        at = change.position
                        change.consume()
                        if (!change.pressed) break
                    }
                    if ((at - Offset(size.width / 2f, size.height / 2f)).getDistance() > off) stillHere = false
                    release(stillHere)
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                onClick { tap(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(36.dp)
                // The voice as it comes: a ring that breathes with it, still when nothing is heard.
                .drawBehind {
                    if (listening && heard > 0f) drawCircle(ring.copy(alpha = 0.35f), radius = size.minDimension / 2f + 9.dp.toPx() * heard.coerceIn(0f, 1f))
                }
                .clip(CircleShape)
                .background(if (listening) Lotus.colors.accent else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(LotusIcons.Microphone, null, tint = if (listening) Lotus.colors.paper else Lotus.colors.inkSoft, modifier = Modifier.size(if (listening) 20.dp else 24.dp))
        }
    }
}

/** How long the microphone is pressed before it is a held take; a little quicker than the system's long press. */
private const val HOLD_MS = 300L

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
