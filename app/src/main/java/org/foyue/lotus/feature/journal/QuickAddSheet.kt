package org.foyue.lotus.feature.journal

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.foyue.lotus.ui.components.ReminderOff
import org.foyue.lotus.ui.components.HoldToTalk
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
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.SheetValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.platform.LocalResources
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
import java.time.LocalTime
import java.time.ZonedDateTime
import org.foyue.lotus.LocalAppContainer
import androidx.compose.runtime.rememberCoroutineScope
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.core.today
import org.foyue.lotus.core.Clip
import org.foyue.lotus.core.leadHasPassed
import org.foyue.lotus.core.QuickParse
import org.foyue.lotus.data.Category
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat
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
 * A to-do may be for no day ("哪天要買香"), and opened from the list of what is not done it starts so. Words that
 * say more than the phone could place ("每週三", "初一十五") bring a small 蓮寶 to the end of the grey line: a tap
 * hands the words to 蓮寶 ([onAskLotus]), who answers with cards; nothing is sent unless it is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    onOpen: (Route) -> Unit,
    onDismiss: () -> Unit,
    initialDate: LocalDate? = null,
    /** A title to start from, e.g. a sticker's name; it starts as an event, as Lifebear's 予定登録 does. */
    initialTitle: String? = null,
    /** A time to start from, e.g. an empty hour tapped in the week; it starts as an event. */
    initialTime: Int? = null,
    /** Opened from the list of what is not done: a to-do starts on no day. */
    initialUndated: Boolean = false,
    /** A kind to start as, chosen on the sticker tray's head. */
    initialKind: RecordType? = null,
    /** Words typed and left unsaved last time, to start from when there is no [initialTitle]. */
    draft: String = "",
    onDraft: (String) -> Unit = {},
    /** What was chosen by hand with [draft], to come back with its words. */
    held: QuickHeld? = null,
    onHeld: (QuickHeld?) -> Unit = {},
    onSaved: (QuickSaved) -> Unit = {},
    /** The words handed to 蓮寶 as they stand. */
    onAskLotus: ((String) -> Unit)? = null,
) {
    val c = LocalAppContainer.current
    val context = LocalContext.current
    // Read through LocalResources, so what is said follows a change of locale or script.
    val resources = LocalResources.current
    val categories by produceState(emptyList<Category>()) { value = c.agenda.categoriesNow() }
    val today = remember { c.time.today() }
    val start = initialTitle ?: draft
    // The text, with the cursor after anything brought in so one can go on writing. Kept across a
    // phone turned or an app rebuilt under the sheet: a line typed and not yet saved is the user's.
    var field by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(start, TextRange(start.length)))
    }
    val text = field.text
    val guess = remember(text) { QuickParse.parse(text, today) }
    // What the user set by hand wins over the guess, and stays; a draft brings back what was chosen with it.
    val back = held?.takeIf { initialTitle == null && initialTime == null && start.isNotBlank() }
    var kindSet by remember { mutableStateOf(initialKind ?: if (initialTitle != null || initialTime != null) RecordType.Event else back?.kind) }
    var dateSet by remember { mutableStateOf(back?.date) }
    var timeSet by remember { mutableStateOf(initialTime ?: back?.time) }
    var timeTouched by remember { mutableStateOf(initialTime != null || back?.timeTouched == true) }
    var category by remember { mutableStateOf(back?.category) }
    var remindSet by remember { mutableStateOf(back?.remind) }
    var remindTouched by remember { mutableStateOf(back?.remindTouched == true) }
    var repeatSet by remember { mutableStateOf(back?.repeat) }
    var clipped by remember { mutableStateOf(false) }
    val kind = kindSet ?: guess.kind
    val diary = kind == RecordType.Diary
    val date = dateSet ?: guess.date.takeUnless { diary } ?: initialDate ?: today
    val time = if (timeTouched) timeSet else guess.time
    // No day: said in words, or opened from the list of what is not done, until a day or an hour is given.
    val undated = kind == RecordType.Todo && dateSet == null && time == null &&
        (guess.undated || initialUndated && guess.date == null)
    // A stretch said in words holds until the time or the day it belongs to is changed by hand.
    // An hour or a first day changed by hand keeps the stretch as long as it was said.
    // An end picked by hand stays as set (as long as it is after the start).
    var endSet by remember { mutableStateOf(back?.end) }
    var endTouched by remember { mutableStateOf(back?.endTouched == true) }
    val endTime = (if (endTouched) endSet else if (timeTouched) keptEnd(guess.time, guess.endTime, timeSet) else guess.endTime)
        .takeIf { kind == RecordType.Event && time != null && it != null && it > time }
    val endDate = (if (dateSet != null) guess.date?.let { keptLastDay(it, guess.endDate, dateSet!!) } else guess.endDate)
        .takeIf { kind == RecordType.Event && time == null }
    val remind = when {
        diary -> null
        remindTouched -> remindSet
        // Unsaid, the same reminder 蓮寶 would set; the grey line and its bell say so before it is kept.
        else -> guess.remind ?: defaultRemind(kind, time)
    }
    // A repeat said in words, or chosen on its chip; a to-do for no day and a stretch of days have none.
    val repeat = (repeatSet ?: guess.repeat).takeIf { !diary && !undated && endDate == null } ?: Repeat.None
    var pickRemind by remember { mutableStateOf(false) }
    var repeats by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    var kinds by remember { mutableStateOf(false) }
    var sorts by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // The grey line opened into its chips; once changed by hand they stay in sight.
    var adjusting by remember { mutableStateOf(back != null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val leaving = rememberCoroutineScope()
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
        onHeld(
            QuickHeld(kindSet, dateSet, timeSet, timeTouched, category, remindSet, remindTouched, repeatSet, endSet, endTouched)
                .takeIf { initialTitle == null && text.isNotBlank() && it.anything },
        )
        onDismiss()
    }

    // What the keyboard's return stored, with the sheet left up for the next line; the ↶ beside it takes it back.
    var lastSaved by remember { mutableStateOf<QuickSaved?>(null) }
    // Asked for the notification permission first: whether that write then stays for the next line.
    var keepAfterAsking by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    // Stored and going down: its words are not kept as a draft when the keyboard goes with it.
    var finished by remember { mutableStateOf(false) }

    /** Ready for the next line: the day and category stay, the rest is as it began. */
    fun next(saved: QuickSaved) {
        lastSaved = saved
        field = TextFieldValue("")
        kindSet = null
        timeSet = null
        timeTouched = false
        endSet = null
        endTouched = false
        remindSet = null
        remindTouched = false
        repeatSet = null
        adjusting = false
        clipped = false
    }

    fun write(keep: Boolean = false) {
        saving = true
        failed = false
        // A diary keeps every word; anything else is the line with its day and time words taken out.
        val title = if (diary) text.trim() else guess.title.ifBlank { text.trim() }
        val record = c.agenda.create(kind, if (undated) today else date).let { r ->
            when {
                diary -> r.copy(body = title)
                undated -> r.copy(title = title, undated = true, category = category)
                else -> r.copy(title = title, time = time, endTime = endTime, endDate = endDate?.toString(), repeat = repeat, category = category, remindBefore = remind.takeIf { time != null })
            }
        }
        val day = date
        val name = if (undated) resources.getString(R.string.journal_todos) else where
        c.appScope.launch {
            val stored = runCatching { c.agenda.save(record, emptyList()) }
            withContext(Dispatchers.Main) {
                saving = false
                if (stored.isSuccess) {
                    if (stored.getOrNull() == false) Toast.makeText(context, R.string.reminder_not_set, Toast.LENGTH_LONG).show()
                    onDraft("")
                    val saved = QuickSaved(record, text.trim(), name)
                    onSaved(saved)
                    // Stored; with the return key the sheet stays for the next line, else it goes down as any sheet does.
                    if (!keep) finished = true
                    if (keep) next(saved) else leaving.launch {
                        try {
                            sheetState.hide()
                        } finally {
                            onDismiss()
                        }
                    }
                } else {
                    failed = true
                }
            }
        }
    }

    // Android's notification question, once put, is remembered for good (`notifyAsked`), so a line that
    // says the reminder will not sound is not forgotten the next time the sheet is opened.
    val notifyAsked by c.settings.notifyAsked.collectAsStateWithLifecycle(false)

    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        // Saved either way, as in the editor; without the permission the reminder simply cannot be shown.
        asking = false
        write(keepAfterAsking)
    }

    /** Saves; with [keep] (the keyboard's return) the sheet stays for the next line. */
    fun save(keep: Boolean = false) {
        // Read as it stands, not as this composition found it: a burst of taps lands before the
        // button has been drawn again, and a line must be written down once however often it is tapped.
        if (saving || field.text.isBlank()) return
        val needsPermission = remind != null && time != null && !c.reminders.notificationsAllowed &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        if (needsPermission) {
            keepAfterAsking = keep
            asking = true
            c.appScope.launch { c.settings.setNotifyAsked() }
            askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            write(keep)
        }
    }

    /** The full editor (repeat, reminder, note), carrying what was typed and chosen. */
    fun more() {
        onDraft("")
        onDismiss()
        onOpen(
            Route.JournalItem(
                null,
                date.toString(),
                preset = Preview(Preview.Action.Create, type = kind.id, title = guess.title, date = date.toString(), time = time, endTime = endTime, endDate = endDate?.toString(), repeat = repeat, remindBefore = remind.takeIf { time != null }, category = category, undated = undated),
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
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        // One Back closes the sheet: Android gives the first Back to the keyboard, so the keyboard going away
        // while nothing else was opened from here is taken as that Back. The words wait for next time.
        @OptIn(ExperimentalLayoutApi::class)
        val imeShown = WindowInsets.isImeVisible
        var imeSeen by remember { mutableStateOf(false) }
        val elsewhere by rememberUpdatedState(
            pickDate || pickTime || pickEnd || pickRemind || kinds || sorts || asking || saving || finished || voice.listening || heldTake || consentAsked != null,
        )
        LaunchedEffect(imeShown) {
            if (imeShown) {
                imeSeen = true
            } else if (imeSeen && (kinds || repeats || sorts)) {
                // A menu that left the keyboard up: the Back that took the keyboard down was meant for it.
                kinds = false
                repeats = false
                sorts = false
            } else if (imeSeen && !elsewhere) {
                leaving.launch {
                    try {
                        sheetState.hide()
                    } finally {
                        close()
                    }
                }
            }
        }
        // The kind, repeat and category menus leave the keyboard up and so take no Back of their own: it closes them here.
        BackHandler(enabled = kinds || repeats || sorts) {
            kinds = false
            repeats = false
            sorts = false
        }
        Column(Modifier.fillMaxWidth().imePadding()) {
            // Room for two lines from the start, as a line written here is often longer than it looks; the button keeps to the foot, as the composer's does.
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
                val hint = stringResource(R.string.quick_hint)
                val style = if (diary) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium)
                val lineHeightPx = with(LocalDensity.current) { (style.lineHeight.takeIf { it.isSp } ?: style.fontSize).toPx() }
                BasicTextField(
                    value = field,
                    onValueChange = { v ->
                        clipped = Clip.over(v.text, MAX_TEXT)
                        field = v.copy(text = Clip.to(v.text, MAX_TEXT))
                        failed = false
                    },
                    textStyle = style.copy(color = Lotus.colors.ink),
                    cursorBrush = SolidColor(Lotus.colors.accent),
                    minLines = 2,
                    maxLines = 8,
                    // The keyboard's return saves the line and leaves the sheet for the next; the arrow saves and closes.
                    // A diary's return starts a new line.
                    keyboardOptions = if (diary) KeyboardOptions.Default else KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { save(keep = true) }),
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 10.dp)
                        .focusRequester(focus)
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
            lastSaved?.let { saved ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.quick_saved_line, saved.record.title.ifBlank { saved.words }, saved.dayName),
                        style = MaterialTheme.typography.bodySmall,
                        color = Lotus.colors.inkFaint,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    )
                    // Taken back, it is deleted and its words come back into the box.
                    org.foyue.lotus.ui.components.TipIconButton(LotusIcons.Undo, stringResource(R.string.sticker_undo), {
                        lastSaved = null
                        c.appScope.launch { runCatching { c.agenda.delete(saved.record) } }
                        // The next line already begun is the user's: it is not written over.
                        if (field.text.isBlank()) field = TextFieldValue(saved.words, TextRange(saved.words.length))
                    }, tint = Lotus.colors.inkSoft)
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
            // A line written down just before its hour: the minutes ahead have run out, so the
            // reminder comes on time. Said before it is kept, as the bell still says 提前.
            val onTime = remember(date, time, remind, diary, undated) {
                val minutes = time
                minutes != null && remind != null && !diary && !undated &&
                    c.time.now().let { leadHasPassed(ZonedDateTime.of(date, LocalTime.of(minutes / 60, minutes % 60), it.zone), remind, it) }
            }
            if (onTime) {
                Text(
                    stringResource(R.string.item_remind_on_time),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
            }

            // A reminder written by hand says, as 蓮寶's card does, that the phone would show nothing while
            // notifications are off, with the way to turn them on. Only once the user has had Android's own
            // question and notifications are still off, or before Android 13, where there is no question to
            // put: until then saving puts it, and saying it first would be saying it twice. It goes as soon
            // as they are on (ReminderOff reads that at every return).
            val willNotAsk = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || notifyAsked
            if (time != null && remind != null && !diary && !undated && willNotAsk) {
                ReminderOff(Modifier.padding(start = 16.dp, end = 4.dp))
            }

            // What it was taken to be, and when, in one plain line: what will happen is never a guess.
            val dayWord = when {
                undated -> stringResource(R.string.item_no_date)
                else -> when (date) {
                today -> stringResource(R.string.journal_today)
                today.plusDays(1) -> stringResource(R.string.journal_tomorrow)
                else -> dayTitle(date)
                }
            }
            // More said than the phone could place: 蓮寶 can take the words as they are.
            val askLotus = onAskLotus?.takeIf { guess.unsure && !diary && text.isNotBlank() && !saving }
            val handOver: () -> Unit = {
                val words = text.trim()
                onDraft("")
                onDismiss()
                askLotus?.invoke(words)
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
                        listOfNotNull(stringResource(kindName(kind)), dayWord, endDate?.let { stringResource(R.string.item_until, shortDate(it)) }, repeat.takeIf { it != Repeat.None }?.let { repeatText(it, date) }, time?.takeUnless { diary }?.let { t -> clock(t) + (endTime?.let { "–" + clock(it) } ?: "") }, remindWord, chosen).joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Lotus.colors.inkSoft,
                        modifier = Modifier.weight(1f),
                    )
                    if (askLotus != null) AskLotus(handOver)
                    Icon(LotusIcons.ChevronDown, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
                }
            }
            if (adjusting) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box {
                    Chip(kindIcon(kind), stringResource(kindName(kind)), label = stringResource(R.string.quick_kinds), trailing = true) { kinds = true }
                    LotusMenu(expanded = kinds, onDismissRequest = { kinds = false }, keepsKeyboard = true) {
                        listOf(RecordType.Todo, RecordType.Event, RecordType.Diary).forEach { k ->
                            LotusMenuItem(
                                text = { Text(stringResource(kindName(k)), fontWeight = if (k == kind) FontWeight.Bold else FontWeight.Normal) },
                                leadingIcon = { Icon(kindIcon(k), null) },
                                onClick = {
                                    kinds = false
                                    if (k == RecordType.Diary) {
                                        // A diary is written on its own page, as Lifebear's is: the words go with it.
                                        onDraft("")
                                        onDismiss()
                                        onOpen(Route.Diary(null, (dateSet ?: initialDate ?: today).toString(), text = text.trim().ifBlank { null }))
                                    } else {
                                        kindSet = k
                                    }
                                },
                            )
                        }
                    }
                }
                // Today and tomorrow by name, as said; other days by their date.
                Chip(null, dayWord, label = stringResource(R.string.item_date)) { pickDate = true }
                if (!diary) {
                    // Unset, the time is only its clock; set, it shows the hour.
                    Chip(LotusIcons.Clock, time?.let(::clock), label = stringResource(R.string.quick_time)) { pickTime = true }
                    // An event with an hour may have an end, as in the editor.
                    if (kind == RecordType.Event && time != null) {
                        Chip(null, endTime?.let { stringResource(R.string.item_until, clock(it)) } ?: stringResource(R.string.item_add_end), label = stringResource(R.string.item_add_end_time)) { pickEnd = true }
                    }
                    // A repeat said in words, in plain sight and changed in place; one never said is chosen in the editor.
                    if (repeat != Repeat.None) Box {
                        Chip(LotusIcons.Repeat, repeatText(repeat, date), label = stringResource(R.string.item_repeat), trailing = true) { repeats = true }
                        LotusMenu(expanded = repeats, onDismissRequest = { repeats = false }, keepsKeyboard = true) {
                            Repeat.entries.forEach { r ->
                                LotusMenuItem(
                                    text = { Text(repeatText(r, date), fontWeight = if (r == repeat) FontWeight.Bold else FontWeight.Normal) },
                                    onClick = {
                                        repeats = false
                                        repeatSet = r
                                        adjusting = true
                                    },
                                )
                            }
                        }
                    }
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
                        LotusMenu(expanded = sorts, onDismissRequest = { sorts = false }, keepsKeyboard = true) {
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
                if (askLotus != null) AskLotus(handOver)
            }
            Spacer(Modifier.navigationBarsPadding().padding(bottom = 16.dp))
        }
    }

    // The sheet rises first and the keyboard after it, as two steps one sees, not one jump.
    LaunchedEffect(Unit) {
        snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Expanded }
        focus.requestFocus()
    }
    if (pickDate) DateDialog(date, onPick = { dateSet = it; pickDate = false }, onDismiss = { pickDate = false })
    if (pickTime) TimeDialog(
        time ?: (8 * 60),
        onPick = { picked ->
            // A start moved keeps the length it had.
            if (endTouched) endSet = keptEnd(time, endTime, picked)
            timeSet = picked
            timeTouched = true
            pickTime = false
        },
        onDismiss = { pickTime = false },
        // Heard in the words but not meant: taken away here, the words left as they are.
        onClear = { timeSet = null; timeTouched = true; pickTime = false },
        set = time != null,
    )
    if (pickEnd && time != null) TimeDialog(
        endTime ?: (time + 60).coerceAtMost(23 * 60 + 59),
        onPick = { endSet = it; endTouched = true; pickEnd = false },
        onDismiss = { pickEnd = false },
        title = stringResource(R.string.item_end_time),
        from = time,
        onClear = { endSet = null; endTouched = true; pickEnd = false },
        set = endTime != null,
    )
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

/** 蓮寶 small, as in the bars: a tap gives it the words. */
@Composable
private fun AskLotus(onClick: () -> Unit) {
    val label = stringResource(R.string.quick_ask_lotus)
    Tip(label) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            org.foyue.lotus.ui.lotus.LotusFigure(null, Modifier.size(36.dp))
        }
    }
}

/** What was stored from the sheet. */
class QuickSaved(
    val record: Record,
    /** The words as they stood in the box, to come back to it if this is taken back. */
    val words: String,
    /** Its day, as said in a note. */
    val dayName: String,
)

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

/** What was chosen by hand in quick add, kept with its unsaved words so they come back as they were left. */
data class QuickHeld(
    val kind: RecordType?,
    val date: LocalDate?,
    val time: Int?,
    val timeTouched: Boolean,
    val category: String?,
    val remind: Int?,
    val remindTouched: Boolean,
    val repeat: Repeat?,
    val end: Int?,
    val endTouched: Boolean,
) {
    val anything: Boolean get() = kind != null || date != null || timeTouched || category != null || remindTouched || repeat != null || endTouched
}
