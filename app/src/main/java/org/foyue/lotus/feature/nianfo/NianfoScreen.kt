package org.foyue.lotus.feature.nianfo

import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.text.NumberFormat
import kotlin.math.min
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.delay
import org.foyue.lotus.ui.components.Choice
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusAvatar
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalVolumeKeys
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

class NianfoViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.Eagerly, CounterSettings())
    val today: StateFlow<Int> = c.counter.today.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val lifetime: StateFlow<Long> = c.counter.lifetime.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)
    val failed: StateFlow<Boolean> = c.counter.failed

    fun recite() = c.counter.recite(settings.value.phrase)
    val undoable: StateFlow<Boolean> = c.counter.undoable

    /** A 補記: [daysAgo] 0 is today, 1 yesterday, 2 the day before. Returns the day it went on. */
    fun add(amount: Int, daysAgo: Int): LocalDate {
        val day = c.time.now().toLocalDate().minusDays(daysAgo.toLong())
        c.counter.recite(settings.value.phrase, amount, day.takeIf { daysAgo > 0 })
        return day
    }
    fun undo() = c.counter.undo()
    fun finish() = c.counter.close()

    fun setPhrase(p: String) = viewModelScope.launch { c.settings.setPhrase(p) }
    fun addPhrase(p: String) = viewModelScope.launch { c.settings.addPhrase(p) }
    fun removePhrase(p: String) = viewModelScope.launch { c.settings.removePhrase(p) }
    fun setGoal(g: Int) = viewModelScope.launch { c.settings.setDailyGoal(g) }
    fun setVolumeKeys(on: Boolean) = viewModelScope.launch { c.settings.setVolumeKeys(on) }
    fun setHaptics(on: Boolean) = viewModelScope.launch { c.settings.setHaptics(on) }
}

private const val MALA = 108

/** How long 蓮寶 rejoices when the day's goal is reached. */
private const val GOAL_MOMENT_MS = 2_400L

/**
 * Whether this count, made by the user just now, is the one that reaches the day's goal.
 * Counts loaded from the record never are: the moment belongs to the reciting.
 */
fun reachesGoal(before: Int, after: Int, goal: Int, byUser: Boolean): Boolean =
    byUser && goal > 0 && before < goal && after >= goal

@Composable
fun NianfoScreen(onBack: () -> Unit) {
    val vm = lotusViewModel { NianfoViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val today by vm.today.collectAsStateWithLifecycle()
    val lifetime by vm.lifetime.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val pulse = remember { Animatable(1f) }
    var showSettings by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    val undoable by vm.undoable.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    // The database is the only source of the count; a write is visible within a frame or two.
    val shown = today

    // 蓮寶 rejoices once, quietly, when the user's own counting reaches the day's goal:
    // no streak, no comparison, nothing kept.
    var counting by remember { mutableStateOf(false) }
    var before by remember { mutableIntStateOf(shown) }
    var rejoicing by remember { mutableStateOf(false) }
    LaunchedEffect(shown) {
        val reached = reachesGoal(before, shown, settings.dailyGoal, counting)
        before = shown
        if (reached) {
            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            rejoicing = true
            delay(GOAL_MOMENT_MS)
            rejoicing = false
        }
    }

    val tap: () -> Unit = {
        counting = true
        vm.recite()
        if (settings.haptics) {
            haptic.performHapticFeedback(
                if ((shown + 1) % MALA == 0) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
            )
        }
        scope.launch {
            pulse.snapTo(0.965f)
            pulse.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
        notice = null
    }

    // Keep the screen awake while counting, and let the volume keys count.
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val volumeKeys = LocalVolumeKeys.current
    val currentTap by rememberUpdatedState(tap)
    DisposableEffect(settings.volumeKeys) {
        val handler = { currentTap() }
        if (settings.volumeKeys) volumeKeys.claim(handler)
        onDispose { volumeKeys.release(handler) }
    }

    val number = remember { NumberFormat.getIntegerInstance() }

    Column(Modifier.fillMaxSize()) {
        // Opened from the 功課 page: back on the left, the phrase being recited, its settings on the right.
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FloatingCircle(onClick = onBack) {
                Icon(LotusIcons.ArrowLeft, contentDescription = stringResource(R.string.back), modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
            PhrasePicker(settings, onPick = { vm.setPhrase(it) }, onAdd = { vm.addPhrase(it) }, onRemove = { vm.removePhrase(it) })
            Spacer(Modifier.weight(1f))
            FloatingCircle(onClick = { showSettings = true }) {
                Icon(LotusIcons.Adjustments, contentDescription = stringResource(R.string.nianfo_settings), modifier = Modifier.size(22.dp))
            }
        }

        val tapDescription = stringResource(R.string.nianfo_tap_hint)
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = tap)
                .semantics { contentDescription = "$tapDescription，${shown}" },
            contentAlignment = Alignment.Center,
        ) {
            val diameter = min(maxWidth.value, maxHeight.value).dp * 0.82f
            Box(Modifier.width(diameter).aspectRatio(1f).scale(pulse.value), contentAlignment = Alignment.Center) {
                GoalRing(today = shown, goal = settings.dailyGoal, round = if (shown > 0 && shown % MALA == 0) MALA else shown % MALA)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // The day's label gives way to a pleased 蓮寶 for a moment when the goal is reached.
                    AnimatedContent(rejoicing, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) }, label = "goalMoment") { glad ->
                        if (glad) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                LotusAvatar(LotusMood.Happy, Modifier.size(72.dp))
                                Text(
                                    stringResource(R.string.nianfo_goal_reached),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Lotus.colors.lotus,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                        } else {
                            Text(stringResource(R.string.nianfo_today), style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkFaint)
                        }
                    }
                    Text(
                        number.format(shown),
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Light,
                        color = Lotus.colors.ink,
                    )
                    // The phrase is the bar's; under the count, the string of beads and the day's goal on one line.
                    val round = if (shown > 0 && shown % MALA == 0) stringResource(R.string.nianfo_round_complete, shown / MALA)
                    else stringResource(R.string.nianfo_round, shown % MALA) // a full string is a completion, not a fresh zero
                    val goal = if (settings.dailyGoal > 0) stringResource(R.string.nianfo_goal, number.format(settings.dailyGoal)) else null
                    Text(listOfNotNull(round, goal).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
            }
        }

        Text(
            when {
                failed -> stringResource(R.string.save_failed)
                notice != null -> notice!!
                else -> stringResource(R.string.nianfo_lifetime, number.format(lifetime))
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed) Lotus.colors.fault else Lotus.colors.inkFaint,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            // A 補記 put on an earlier day can be taken back too, though today shows none.
            ActionButton(LotusIcons.Undo, R.string.nianfo_undo, enabled = shown > 0 || undoable) {
                vm.undo()
            }
            ActionButton(LotusIcons.Plus, R.string.nianfo_add) { showAdd = true }
            ActionButton(LotusIcons.CircleCheck, R.string.nianfo_finish) {
                vm.finish()
                notice = context.getString(R.string.nianfo_finished)
            }
        }
    }

    if (showAdd) {
        AddDialog(
            onAdd = { amount, daysAgo ->
                counting = daysAgo == 0
                val day = vm.add(amount, daysAgo)
                // Today's number does not move for an earlier day, so say where it went.
                if (daysAgo > 0) notice = context.getString(R.string.nianfo_added_to, context.getString(R.string.journal_date, day.monthValue, day.dayOfMonth))
                showAdd = false
            },
            onDismiss = { showAdd = false },
        )
    }
    if (showSettings) {
        CounterSettingsSheet(settings, vm, onDismiss = { showSettings = false })
    }
}

@Composable
private fun GoalRing(today: Int, goal: Int, round: Int) {
    val goalProgress by animateFloatAsState(if (goal > 0) (today.toFloat() / goal).coerceAtMost(1f) else 0f, label = "goal")
    val roundProgress = round / MALA.toFloat()
    val track = Lotus.colors.hairline
    val ink = Lotus.colors.accent
    val mala = Lotus.colors.inkFaint
    // The day's goal as the outer ring; the current mala of 108 as a fine line inside it.
    Canvas(Modifier.fillMaxSize()) {
        val outer = 10.dp.toPx()
        val beads = 3.dp.toPx()
        drawArc(track, -90f, 360f, false, style = Stroke(outer, cap = StrokeCap.Round), topLeft = Offset(outer / 2, outer / 2), size = Size(size.width - outer, size.height - outer))
        drawArc(ink, -90f, 360f * goalProgress, false, style = Stroke(outer, cap = StrokeCap.Round), topLeft = Offset(outer / 2, outer / 2), size = Size(size.width - outer, size.height - outer))
        val inset = outer * 2.2f
        drawArc(mala.copy(alpha = 0.7f), -90f, 360f * roundProgress, false, style = Stroke(beads, cap = StrokeCap.Round), topLeft = Offset(inset, inset), size = Size(size.width - inset * 2, size.height - inset * 2))
    }
}

@Composable
private fun ActionButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    // Icons alone, as across the app; the name is TalkBack's and a long press's.
    TipIconButton(icon, stringResource(label), onClick, enabled = enabled, tint = if (enabled) Lotus.colors.inkSoft else Lotus.colors.hairline)
}

/**
 * The phrase being recited: the three every practitioner knows, then the user's own, each of
 * those with ✕ to remove it, and a last row to add one. Counts keep the phrase they were made with.
 */
@Composable
private fun PhrasePicker(settings: CounterSettings, onPick: (String) -> Unit, onAdd: (String) -> Unit, onRemove: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable { open = true }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(settings.phrase, fontFamily = ReadingFont, style = MaterialTheme.typography.titleSmall)
            Icon(LotusIcons.ChevronDown, contentDescription = stringResource(R.string.nianfo_phrase), tint = Lotus.colors.inkFaint)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            settings.choices.forEach { p ->
                DropdownMenuItem(
                    text = { Text(p, fontFamily = ReadingFont) },
                    onClick = { onPick(p); open = false },
                    leadingIcon = {
                        // The one being recited carries a tick; the others leave its room.
                        if (p == settings.phrase) Icon(LotusIcons.Check, null, modifier = Modifier.size(18.dp))
                        else Spacer(Modifier.size(18.dp))
                    },
                    trailingIcon = if (settings.isOwn(p)) {
                        { TipIconButton(LotusIcons.Close, stringResource(R.string.nianfo_phrase_remove, p), onClick = { onRemove(p) }, tint = Lotus.colors.inkFaint) }
                    } else {
                        null
                    },
                )
            }
            if (settings.own.size < CounterSettings.MAX_OWN) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.nianfo_phrase_add)) },
                    onClick = { open = false; adding = true },
                    leadingIcon = { Icon(LotusIcons.Plus, null, modifier = Modifier.size(18.dp)) },
                )
            }
        }
    }
    if (adding) {
        var text by remember { mutableStateOf("") }
        val phrase = CounterSettings.clean(text)
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.nianfo_phrase_add)) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.replace("\n", "").take(CounterSettings.MAX_LENGTH) },
                    placeholder = { Text(stringResource(R.string.nianfo_phrase_hint)) },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont),
                )
            },
            confirmButton = { TextButton(onClick = { phrase?.let(onAdd); adding = false }, enabled = phrase != null) { Text(stringResource(R.string.nianfo_phrase_save)) } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun AddDialog(onAdd: (amount: Int, daysAgo: Int) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    // Beads are often counted one day and written down the next.
    var daysAgo by remember { mutableIntStateOf(0) }
    val amount = text.toIntOrNull()?.takeIf { it in 1..100_000 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.nianfo_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.nianfo_add_hint), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(R.string.journal_today, R.string.nianfo_yesterday, R.string.nianfo_day_before).forEachIndexed { i, label ->
                        Choice(stringResource(label), daysAgo == i) { daysAgo = i }
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter(Char::isDigit).take(6) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(108, 1000, 3000).forEach { n ->
                        TextButton(onClick = { text = n.toString() }) { Text("$n") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { amount?.let { onAdd(it, daysAgo) } }, enabled = amount != null) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CounterSettingsSheet(settings: CounterSettings, vm: NianfoViewModel, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text(stringResource(R.string.nianfo_settings), style = MaterialTheme.typography.titleLarge)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nianfo_daily_goal))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0, 1000, 3000, 10000, 30000).forEach { g ->
                        val on = settings.dailyGoal == g
                        Text(
                            if (g == 0) "—" else NumberFormat.getIntegerInstance().format(g),
                            color = if (on) Lotus.colors.ink else Lotus.colors.inkSoft,
                            fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(if (on) Lotus.colors.accentSoft else MaterialTheme.colorScheme.surfaceContainer)
                                .clickable { vm.setGoal(g) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
            ToggleRow(stringResource(R.string.nianfo_volume_keys), stringResource(R.string.nianfo_volume_keys_hint), settings.volumeKeys, vm::setVolumeKeys)
            ToggleRow(stringResource(R.string.nianfo_haptics), null, settings.haptics, vm::setHaptics)
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun ToggleRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Lotus.colors.accent),
        )
    }
}
