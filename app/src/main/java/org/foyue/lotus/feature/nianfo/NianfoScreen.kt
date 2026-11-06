package org.foyue.lotus.feature.nianfo

import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowCompat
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
import androidx.compose.foundation.layout.navigationBarsPadding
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.Flow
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
import androidx.compose.ui.semantics.Role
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
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.LocalVolumeKeys
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.text.style.TextOverflow
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.core.ChantPlayer
import org.foyue.lotus.data.Chant
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

class NianfoViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.Eagerly, CounterSettings())
    /** Today's and all-time counts of each 功課; the screen shows the one chosen, never a sum across units. */
    val todayByPhrase: StateFlow<Map<String, Int>> = c.counter.todayByPhrase.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val lifetimeByPhrase: StateFlow<Map<String, Long>> = c.counter.lifetimeByPhrase.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val failed: StateFlow<Boolean> = c.counter.failed

    fun recite() = c.counter.recite(settings.value.phrase, settings.value.tapCounts)
    val undoable: StateFlow<Set<String>> = c.counter.undoable
    fun failureSeen() = c.counter.failureSeen()

    /** The days whose count can still be set right, today first. */
    fun editableDays(): List<LocalDate> = c.counter.editableDays()

    /** The chosen 功課's count on [day], as it stands now. */
    fun countOn(day: LocalDate): Flow<Int> =
        c.database.recitation().dayByPhrase(day.toString()).map { l -> l.firstOrNull { it.phrase == settings.value.phrase }?.total?.toInt() ?: 0 }

    /** Sets the chosen 功課's count on [day] to [total]: beads counted elsewhere put in, or a wrong number set right. */
    fun correct(day: LocalDate, total: Int) {
        c.counter.failureSeen()
        c.counter.correct(settings.value.phrase, day, total)
    }

    /** Takes back the last thing done to the 功課 on the screen, whichever was counted since. */
    fun undo() = c.counter.undo(settings.value.phrase, settings.value.tapCounts)
    fun finish() = c.counter.close()

    fun setPhrase(p: String) = viewModelScope.launch { c.settings.setPhrase(p) }
    fun addPhrase(p: String, unit: PracticeUnit) = viewModelScope.launch { c.settings.addPhrase(p, unit) }
    fun removePhrase(p: String) = viewModelScope.launch { c.settings.removePhrase(p) }
    fun setGoal(g: Int) = viewModelScope.launch { c.settings.setGoal(settings.value.phrase, g) }
    fun setChant(chant: Chant) = viewModelScope.launch { c.settings.setChant(chant) }
    fun setChantVolume(v: Float) = viewModelScope.launch { c.settings.setChantVolume(v) }

    init {
        viewModelScope.launch { c.settings.settleGoals() }
    }
    fun setVolumeKeys(on: Boolean) = viewModelScope.launch { c.settings.setVolumeKeys(on) }
    fun setHaptics(on: Boolean) = viewModelScope.launch { c.settings.setHaptics(on) }
    fun setStep(step: Int) = viewModelScope.launch { c.settings.setStep(step) }
}

private const val MALA = 108

/** Whether a tap of [amount] from [shown] finishes a string: the beat a hand feels when it does. */
fun finishesString(shown: Int, amount: Int): Boolean = shown % MALA + amount >= MALA

/** How long 蓮寶 rejoices when the day's goal is reached. */
private const val GOAL_MOMENT_MS = 2_400L

/**
 * Whether this count, made by the user just now, is the one that reaches the day's goal.
 * Counts loaded from the record never are: the moment belongs to the reciting.
 */
fun reachesGoal(before: Int, after: Int, goal: Int, byUser: Boolean): Boolean =
    byUser && goal > 0 && before < goal && after >= goal

@Composable
fun NianfoScreen(onBack: () -> Unit, onOpenArticle: (String) -> Unit) {
    val vm = lotusViewModel { NianfoViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val todayByPhrase by vm.todayByPhrase.collectAsStateWithLifecycle()
    val lifetimeByPhrase by vm.lifetimeByPhrase.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pulse = remember { Animatable(1f) }
    var showSettings by remember { mutableStateOf(false) }
    var showCorrect by remember { mutableStateOf(false) }
    var showVow by remember { mutableStateOf(false) }
    val undoable by vm.undoable.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }

    // The database is the only source of the count; a write is visible within a frame or two.
    // What shows is the chosen 功課's own: 聲 of one name are never added to 遍 of a sutra.
    val shown = todayByPhrase[settings.phrase] ?: 0
    val lifetime = lifetimeByPhrase[settings.phrase] ?: 0L
    val unit = settings.unit
    val unitLabel = stringResource(unit.label())
    val goal = settings.goal

    // Played to recite along with, on this page only; it stops when the page is left.
    val player = remember { ChantPlayer(context) }
    DisposableEffect(player) { onDispose { player.stop() } }
    val chanting by player.now.collectAsStateWithLifecycle()
    LaunchedEffect(settings.chantVolume) { player.setVolume(settings.chantVolume) }

    // 蓮寶 rejoices once, quietly, when the user's own counting reaches the day's goal:
    // no streak, no comparison, nothing kept.
    var counting by remember { mutableStateOf(false) }
    var before by remember { mutableIntStateOf(shown) }
    var counted by remember { mutableStateOf(settings.phrase) }
    var moment by remember { mutableIntStateOf(0) }
    var gladFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(shown, settings.phrase) {
        // Turning to another 功課 is not reaching its goal.
        val reached = counted == settings.phrase && reachesGoal(before, shown, goal, counting)
        counted = settings.phrase
        before = shown
        if (reached) {
            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            gladFor = settings.phrase
            moment++
        }
    }
    // Timed apart from the count above: the next tap changes the count, and must not cut this short and leave it on screen.
    LaunchedEffect(moment) {
        if (moment > 0) {
            delay(GOAL_MOMENT_MS)
            gladFor = null
        }
    }
    val rejoicing = gladFor == settings.phrase

    val tap: () -> Unit = {
        counting = true
        vm.recite()
        if (settings.haptics) {
            haptic.performHapticFeedback(
                if (unit == PracticeUnit.Sheng && finishesString(shown, settings.tapCounts)) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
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

    // Nothing shows while it is on, so a write that failed brings the page back to say so.
    var quiet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(failed) { if (failed) quiet = false }
    if (quiet) {
        QuietCounting(onTap = tap, onExit = { quiet = false })
        return
    }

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
            PhrasePicker(settings, onPick = { vm.setPhrase(it) }, onAdd = { p, u -> vm.addPhrase(p, u) }, onRemove = { vm.removePhrase(it) }, modifier = Modifier.weight(1f))
            // 東林佛號 to recite along with: one tap plays the version last chosen, another stops it.
            if (chanting != null) {
                TipIconButton(LotusIcons.StopFilled, stringResource(R.string.nianfo_chant_stop), onClick = { player.stop() })
            } else {
                TipIconButton(LotusIcons.Volume, stringResource(R.string.nianfo_chant), onClick = { player.play(settings.chant, settings.chantVolume) }, tint = Lotus.colors.inkSoft)
            }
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
                .semantics { contentDescription = "$tapDescription，$shown $unitLabel" },
            contentAlignment = Alignment.Center,
        ) {
            val diameter = min(maxWidth.value, maxHeight.value).dp * 0.82f
            Box(Modifier.width(diameter).aspectRatio(1f).scale(pulse.value), contentAlignment = Alignment.Center) {
                // The fine inner ring is a string of 108 beads, which only names recited are counted on.
                val beads = if (unit != PracticeUnit.Sheng) 0 else if (shown > 0 && shown % MALA == 0) MALA else shown % MALA
                GoalRing(today = shown, goal = goal, round = beads)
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
                    // The 功課 is the bar's; under the count, the string of beads (for a name) and the day's goal on one line.
                    val round = when {
                        unit != PracticeUnit.Sheng -> null
                        shown > 0 && shown % MALA == 0 -> stringResource(R.string.nianfo_round_complete, shown / MALA) // a completion, not a fresh zero
                        else -> stringResource(R.string.nianfo_round, shown % MALA)
                    }
                    val target = if (goal > 0) stringResource(R.string.nianfo_goal, number.format(goal), unitLabel) else null
                    // A tap worth more than one is said where the count is read, so no number surprises.
                    val each = settings.tapCounts.takeIf { it > 1 }?.let { stringResource(R.string.nianfo_step_on, it) }
                    Text(listOfNotNull(round, target, each).ifEmpty { listOf(unitLabel) }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
            }
        }

        Text(
            when {
                failed -> stringResource(R.string.nianfo_write_failed)
                notice != null -> notice!!
                // The whole count only once there is more of it than today's, as on the 功課 page; the line keeps its place.
                lifetime > shown -> stringResource(R.string.nianfo_lifetime, number.format(lifetime), unitLabel)
                else -> ""
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (failed) Lotus.colors.fault else Lotus.colors.inkFaint,
            textAlign = TextAlign.Center,
            // A write that failed stays said until it is read: a tap puts the notice away.
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (failed) Modifier.clickable(role = Role.Button, onClick = vm::failureSeen).semantics { liveRegion = LiveRegionMode.Polite }
                    else Modifier,
                )
                .padding(horizontal = 24.dp),
        )
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ActionButton(LotusIcons.Moon, R.string.nianfo_quiet) { quiet = true }
            // A 補記 put on an earlier day can be taken back too, though today shows none.
            ActionButton(LotusIcons.Undo, R.string.nianfo_undo, enabled = shown > 0 || settings.phrase in undoable) {
                vm.undo()
            }
            ActionButton(LotusIcons.Pencil, R.string.nianfo_correct) { showCorrect = true }
            // The sitting ends with its 回向, as the teachers ask; the sheet only offers the words.
            ActionButton(LotusIcons.CircleCheck, R.string.nianfo_finish) {
                vm.finish()
                notice = context.getString(R.string.nianfo_finished)
                showVow = true
            }
        }
    }

    if (showCorrect) {
        CorrectDialog(
            title = stringResource(R.string.nianfo_correct_title, LocalInterfaceScript.current(settings.phrase)),
            unit = unitLabel,
            days = remember { vm.editableDays() },
            countOn = vm::countOn,
            onSet = { day, total ->
                // Setting a number right is not reciting: it brings no goal moment.
                counting = false
                vm.correct(day, total)
                // Today's number moves in view; for an earlier day, say where it went.
                if (day != vm.editableDays().first()) {
                    notice = context.getString(R.string.nianfo_corrected_on, context.getString(R.string.journal_date, day.monthValue, day.dayOfMonth), number.format(total), unitLabel)
                }
                showCorrect = false
            },
            onDismiss = { showCorrect = false },
        )
    }
    if (showVow) VowSheet(onOpenArticle = { showVow = false; onOpenArticle(it) }, onDismiss = { showVow = false })
    if (showSettings) {
        CounterSettingsSheet(settings, vm, onChantVolume = player::setVolume, onDismiss = { showSettings = false })
    }
}

/**
 * Counting with nothing to look at: a black page, no number, the screen as dim as it goes, for a
 * train or the dark before sleep. Taps and the volume keys count as ever, and the hand feels each
 * string by the same beat. A long press or Back returns. The screen stays on: nothing here can count
 * with it off.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuietCounting(onTap: () -> Unit, onExit: () -> Unit) {
    val view = LocalView.current
    DisposableEffect(view) {
        val window = view.context.activityWindow()
        // The system bars stay, dimmed by the page: hiding them brings Android's first-time notice,
        // which would swallow taps that no one here can see were lost.
        val bars = window?.let { WindowCompat.getInsetsController(it, view) }
        val lightStatus = bars?.isAppearanceLightStatusBars
        val lightNavigation = bars?.isAppearanceLightNavigationBars
        window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = QUIET_BRIGHTNESS } }
        bars?.isAppearanceLightStatusBars = false
        bars?.isAppearanceLightNavigationBars = false
        onDispose {
            window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE } }
            lightStatus?.let { bars.isAppearanceLightStatusBars = it }
            lightNavigation?.let { bars.isAppearanceLightNavigationBars = it }
        }
    }
    BackHandler(onBack = onExit)
    // Said once, then gone: the page is meant to be empty.
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(QUIET_HINT_MS)
        hint = false
    }
    val said = stringResource(R.string.nianfo_quiet_said)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = onExit,
                onClick = onTap,
            )
            .semantics { contentDescription = said },
        contentAlignment = Alignment.Center,
    ) {
        if (hint) Text(stringResource(R.string.nianfo_quiet_hint), style = MaterialTheme.typography.bodyMedium, color = Color(0xFF8A8A8A))
    }
}

private const val QUIET_BRIGHTNESS = 0.01f
private const val QUIET_HINT_MS = 3_000L

private fun Context.activityWindow(): Window? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c.window
        c = c.baseContext
    }
    return null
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
 * The 功課 being counted: the three names every practitioner knows, then the user's own (a sutra,
 * a mantra, prostrations…), each of those with ✕ to remove it, and 自定義 to add one. Counts keep
 * the 功課 they were made with.
 */
@Composable
private fun PhrasePicker(
    settings: CounterSettings,
    onPick: (String) -> Unit,
    onAdd: (String, PracticeUnit) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(role = Role.Button, onClickLabel = stringResource(R.string.nianfo_phrase)) { open = true }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(LocalInterfaceScript.current(settings.phrase), fontFamily = ReadingFont, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(LotusIcons.ChevronDown, contentDescription = null, tint = Lotus.colors.inkFaint)
        }
        DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = open, onDismissRequest = { open = false }) {
            settings.choices.forEach { p ->
                DropdownMenuItem(
                    text = {
                        // A 功課 not counted in 聲 says its unit, so 大悲咒 reads as 遍 before it is chosen.
                        val u = settings.unitOf(p)
                        val name = LocalInterfaceScript.current(p)
                        Text(if (u == PracticeUnit.Sheng) name else name + " · " + stringResource(u.label()), fontFamily = ReadingFont)
                    },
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
        // The unit follows the name as it is typed (經、咒 → 遍, 拜 → 拜) until the user picks one.
        var picked by remember { mutableStateOf<PracticeUnit?>(null) }
        val unit = picked ?: PracticeUnit.guess(text)
        val phrase = CounterSettings.clean(text)
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text(stringResource(R.string.nianfo_phrase_add)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it.replace("\n", "").take(CounterSettings.MAX_LENGTH) },
                        placeholder = { Text(stringResource(R.string.nianfo_phrase_hint)) },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont),
                    )
                    Text(stringResource(R.string.nianfo_unit), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PracticeUnit.entries.forEach { u -> Choice(stringResource(u.label()), unit == u) { picked = u } }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { phrase?.let { onAdd(it, unit) }; adding = false }, enabled = phrase != null) { Text(stringResource(R.string.nianfo_phrase_save)) } },
            dismissButton = { TextButton(onClick = { adding = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * The chosen 功課's count on one of the last seven days, set right: the day, what it holds now, and
 * the number it should hold. ＋108 and ＋1,000 add beads counted elsewhere to what is typed.
 */
@Composable
private fun CorrectDialog(
    title: String,
    unit: String,
    days: List<LocalDate>,
    countOn: (LocalDate) -> Flow<Int>,
    onSet: (LocalDate, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var day by remember { mutableStateOf(days.first()) }
    val recorded by remember(day) { countOn(day) }.collectAsStateWithLifecycle(initialValue = null)
    var text by remember(day) { mutableStateOf<String?>(null) }
    // Until the user types, the box holds what the day holds.
    val shownText = text ?: recorded?.toString().orEmpty()
    val total = shownText.toIntOrNull()?.takeIf { it in 0..1_000_000 }
    val number = remember { NumberFormat.getIntegerInstance() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.nianfo_correct_hint), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    days.forEachIndexed { i, d ->
                        val label = when (i) {
                            0 -> stringResource(R.string.journal_today)
                            1 -> stringResource(R.string.nianfo_yesterday)
                            2 -> stringResource(R.string.nianfo_day_before)
                            else -> stringResource(R.string.journal_date, d.monthValue, d.dayOfMonth)
                        }
                        Choice(label, d == day) { day = d }
                    }
                }
                Text(
                    recorded?.let { stringResource(R.string.nianfo_correct_recorded, number.format(it), unit) }.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                )
                OutlinedTextField(
                    value = shownText,
                    onValueChange = { v -> text = v.filter(Char::isDigit).take(7) },
                    singleLine = true,
                    suffix = { Text(unit) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(108, 1000).forEach { n ->
                        TextButton(onClick = { text = ((shownText.toIntOrNull() ?: 0) + n).coerceAtMost(1_000_000).toString() }) { Text("＋" + number.format(n)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { total?.let { onSet(day, it) } }, enabled = total != null && recorded != null && total != recorded) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CounterSettingsSheet(settings: CounterSettings, vm: NianfoViewModel, onChantVolume: (Float) -> Unit, onDismiss: () -> Unit) {
    var typing by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(stringResource(R.string.nianfo_settings), style = MaterialTheme.typography.titleLarge)
            // The goal is the chosen 功課's own, in its own unit; each keeps its own.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nianfo_goal_title, LocalInterfaceScript.current(settings.phrase)))
                val number = remember { NumberFormat.getIntegerInstance() }
                val choices = settings.unit.goalChoices()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { g ->
                        Choice(if (g == 0) "—" else number.format(g), settings.goal == g) { vm.setGoal(g) }
                    }
                    val other = settings.goal.takeIf { it !in choices }
                    Choice(other?.let(number::format) ?: stringResource(R.string.nianfo_goal_custom), other != null) { typing = true }
                }
            }
            // Only a name recited is counted by the string; a sutra is one 遍 to a tap.
            if (settings.unit == PracticeUnit.Sheng) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.nianfo_step))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CounterSettings.STEPS.forEach { s -> Choice(s.toString(), settings.step == s) { vm.setStep(s) } }
                    }
                }
            }
            ToggleRow(stringResource(R.string.nianfo_volume_keys), stringResource(R.string.nianfo_volume_keys_hint), settings.volumeKeys, vm::setVolumeKeys)
            ToggleRow(stringResource(R.string.nianfo_haptics), null, settings.haptics, vm::setHaptics)
            // The chant to recite along with, and how loud: the volume keys may be counting, so the sound has its own slider.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nianfo_chant_title))
                Text(stringResource(R.string.nianfo_chant_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chant.entries.forEach { ch ->
                        Choice(stringResource(if (ch == Chant.Standard) R.string.chant_standard else R.string.chant_together), settings.chant == ch) { vm.setChant(ch) }
                    }
                }
                var volume by remember { mutableFloatStateOf(settings.chantVolume) }
                val volumeLabel = stringResource(R.string.nianfo_chant_volume)
                Slider(
                    value = volume,
                    onValueChange = { volume = it; onChantVolume(it) },
                    onValueChangeFinished = { vm.setChantVolume(volume) },
                    modifier = Modifier.semantics { contentDescription = volumeLabel },
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
    if (typing) {
        var text by remember { mutableStateOf("") }
        val goal = text.toIntOrNull()?.takeIf { it in 1..1_000_000 }
        AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(stringResource(R.string.nianfo_goal_title, LocalInterfaceScript.current(settings.phrase))) },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { v -> text = v.filter(Char::isDigit).take(7) },
                    singleLine = true,
                    suffix = { Text(stringResource(settings.unit.label())) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = { TextButton(onClick = { goal?.let(vm::setGoal); typing = false }, enabled = goal != null) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { TextButton(onClick = { typing = false }) { Text(stringResource(R.string.cancel)) } },
        )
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
