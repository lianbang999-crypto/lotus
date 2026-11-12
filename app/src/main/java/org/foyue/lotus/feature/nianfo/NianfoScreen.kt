package org.foyue.lotus.feature.nianfo

import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.onClick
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
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import org.foyue.lotus.core.TapSound
import kotlinx.coroutines.flow.MutableStateFlow
import org.foyue.lotus.data.CounterMode
import kotlinx.coroutines.async
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.Unlocked
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.core.ChantPlayer
import org.foyue.lotus.data.Chant
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import android.os.PowerManager
import androidx.compose.runtime.produceState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

class NianfoViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.Eagerly, CounterSettings())
    /** Today's and all-time counts of each 功課; the screen shows the one chosen, never a sum across units. */
    val todayByPhrase: StateFlow<Map<String, Int>> = c.counter.todayByPhrase.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val failed: StateFlow<Boolean> = c.counter.failed

    /** The beads, the lotus or the wooden fish; kept here so that coming back to the page finds them as they were. */
    internal val stage = CounterStage()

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

    /** Ends the sitting and says what it held, once its last count is written. */
    fun finish(onEnded: (Sitting?) -> Unit) {
        viewModelScope.launch { onEnded(c.counter.end()) }
    }

    /** A sitting given a length; it ends with the page. */
    val timerEndsAt: StateFlow<Long?> = c.sittingTimer.endsAt
    val timerRung: StateFlow<Int> = c.sittingTimer.rung

    /** The last bell this page has answered, so that coming back to it answers one rung while it was away, once. */
    var rungSeen = c.sittingTimer.rung.value
    fun startTimer(minutes: Int) = c.sittingTimer.start(minutes)
    fun cancelTimer() = c.sittingTimer.cancel()

    override fun onCleared() {
        c.sittingTimer.cancel()
    }

    fun setPhrase(p: String) = viewModelScope.launch { c.settings.setPhrase(p) }
    fun addPhrase(p: String, unit: PracticeUnit) = viewModelScope.launch { c.settings.addPhrase(p, unit) }
    fun removePhrase(p: String) = viewModelScope.launch { c.settings.removePhrase(p) }
    fun setGoal(g: Int) = viewModelScope.launch { c.settings.setGoal(settings.value.phrase, g) }
    fun setMode(mode: CounterMode) = viewModelScope.launch { c.settings.setCounterMode(mode) }

    /** Credits and what is exchanged, as the service last said. */
    val quota: StateFlow<Quota?> get() = c.service.quota

    /** How exchanging the lotus went; it does not outlive the page. */
    private val _exchanging = MutableStateFlow<ExchangeState>(ExchangeState.Asking)
    val exchanging: StateFlow<ExchangeState> = _exchanging

    fun resetExchange() {
        _exchanging.value = ExchangeState.Asking
        viewModelScope.launch { c.service.refreshQuota() }
    }

    /** Pays for the lotus and turns to it; it belongs to the app, so leaving the page does not lose what was paid for. */
    fun exchangeLotus(onDone: () -> Unit) {
        _exchanging.value = ExchangeState.Working
        viewModelScope.launch {
            val went = c.appScope.async { exchangeLotusNow(c) }.await()
            _exchanging.value = went
            if (went == ExchangeState.Done) onDone()
        }
    }

    fun setSound(on: Boolean) = viewModelScope.launch { c.settings.setCounterSound(on) }
    fun setSoundVolume(v: Float) = viewModelScope.launch { c.settings.setCounterSoundVolume(v) }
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

/** Where exchanging the lotus has got to. */
sealed interface ExchangeState {
    data object Asking : ExchangeState
    data object Working : ExchangeState
    data object Done : ExchangeState
    data object NotEnough : ExchangeState
    data object Failed : ExchangeState
}

/** Exchanges the lotus for credits once, from what was bought, and turns the counter to it. Shared with the 積分 page. */
suspend fun exchangeLotusNow(c: AppContainer): ExchangeState = try {
    if (c.service.unlock("lotus") == Unlocked.Done) {
        c.settings.setLotusOwned(true)
        c.settings.setCounterMode(CounterMode.Lotus)
        ExchangeState.Done
    } else {
        ExchangeState.NotEnough
    }
} catch (e: AskFailure) {
    ExchangeState.Failed
}

/** What the lotus costs, until the service says. */
const val LOTUS_PRICE = 450

/** The line over a picture: tall enough for 蓮寶's moment, so that it never pushes the picture about. */
private val COUNT_LABEL_HEIGHT = 40.dp

/** How far a finger is drawn up the page to end the sitting: well past where a wandering thumb goes. */
private val PULL_TO_FINISH = 96.dp

/** How far the picture rises with the finger on the way there, and the words at the foot with it. */
private val PULL_LIFT = 28.dp

/** A sound slider let go below this is off. */
private const val SOUND_OFF_BELOW = 0.04f

/** How long taking back stays at the foot after a tap. */
private const val UNDO_SHOWS_MS = 5_000L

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
fun NianfoScreen(onBack: () -> Unit, onOpenArticle: (String) -> Unit, onCredits: () -> Unit = {}) {
    val vm = lotusViewModel { NianfoViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val todayByPhrase by vm.todayByPhrase.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pulse = remember { Animatable(1f) }
    var showSettings by remember { mutableStateOf(false) }
    var showCorrect by remember { mutableStateOf(false) }
    var showVow by remember { mutableStateOf(false) }
    var sitting by remember { mutableStateOf<Sitting?>(null) }
    var showTimer by remember { mutableStateOf(false) }
    val timerEndsAt by vm.timerEndsAt.collectAsStateWithLifecycle()
    val timerRung by vm.timerRung.collectAsStateWithLifecycle()
    val undoable by vm.undoable.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    var askExchange by remember { mutableStateOf(false) }
    val quota by vm.quota.collectAsStateWithLifecycle()
    val lotusPrice = quota?.lotusPrice?.takeIf { it > 0 } ?: LOTUS_PRICE

    // The database is the only source of the count; a write is visible within a frame or two.
    // What shows is the chosen 功課's own: 聲 of one name are never added to 遍 of a sutra.
    val shown = todayByPhrase[settings.phrase] ?: 0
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
    var countedOn by remember { mutableStateOf(settings.phrase) }
    var moment by remember { mutableIntStateOf(0) }
    var gladFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(shown, settings.phrase) {
        // Turning to another 功課 is not reaching its goal.
        val reached = countedOn == settings.phrase && reachesGoal(before, shown, goal, counting)
        countedOn = settings.phrase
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

    // What is drawn follows the database, so a write that failed moves nothing. Quiet, nothing is drawn at all.
    val stage = vm.stage
    val animate = !rememberAnimationsOff()
    LaunchedEffect(settings.phrase) { stage.forget() }
    LaunchedEffect(shown, settings.phrase) { stage.setCount(shown) }

    // The lotus not yet exchanged is tried for this visit, as long as one likes: nothing is kept, and it counts as ever.
    var trying by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.lotusOwned) { if (settings.lotusOwned) trying = false }
    val mode = if (trying) CounterMode.Lotus else settings.shownMode
    val choose: (CounterMode) -> Unit = { m ->
        if (m == CounterMode.Lotus && !settings.lotusOwned) {
            trying = true
        } else {
            trying = false
            vm.setMode(m)
        }
    }
    // Only while it is on and a picture is on the page, so nothing is loaded for anyone else.
    // Loaded with the settings open too, as moving the slider there answers with the sound itself.
    val soundFor = if ((settings.sound || showSettings) && unit == PracticeUnit.Sheng) mode else null
    val sound = remember(soundFor) { soundFor?.let { TapSound(context, it.soundRes()) } }
    DisposableEffect(sound) { onDispose { sound?.release() } }
    var quiet by rememberSaveable { mutableStateOf(false) }
    // Taking back shows for a little while after each tap; the menu always has it.
    var counted by remember { mutableIntStateOf(0) }
    var undoShown by remember { mutableStateOf(false) }
    LaunchedEffect(counted) {
        if (counted > 0) {
            undoShown = true
            delay(UNDO_SHOWS_MS)
            undoShown = false
        }
    }

    val tap: () -> Unit = {
        counting = true
        counted++
        // Quiet, nothing is drawn and nothing is left to catch up on: the page comes back at the number.
        if (!quiet) {
            stage.expectChange()
            if (unit == PracticeUnit.Sheng) stage.tap()
            if (settings.sound) sound?.play(settings.soundVolume)
        }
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

    // The screen turned off on this page: the volume keys go on counting, and a timed sitting's bell waits, until the
    // phone is unlocked or the page comes back. Started while the page is still visible, as Android asks.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentSettings by rememberUpdatedState(settings)
    val currentTimer by rememberUpdatedState(timerEndsAt)
    DisposableEffect(lifecycle) {
        val power = context.getSystemService(PowerManager::class.java)
        val watch = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> if (!power.isInteractive && (currentSettings.volumeKeys || currentTimer != null)) PocketCounting.start(context)
                Lifecycle.Event.ON_RESUME -> PocketCounting.stop(context)
                else -> {}
            }
        }
        lifecycle.addObserver(watch)
        onDispose {
            lifecycle.removeObserver(watch)
            PocketCounting.stop(context)
        }
    }

    val number = remember { NumberFormat.getIntegerInstance() }

    // A timed sitting's bell, rung while the page was here or away, ends the sitting once, with its 回向.
    LaunchedEffect(timerRung) {
        if (timerRung > vm.rungSeen) {
            vm.rungSeen = timerRung
            quiet = false
            notice = null
            sitting = null
            vm.finish { sitting = it }
            showVow = true
        }
    }

    // Nothing shows while it is on, so a write that failed brings the page back to say so.
    LaunchedEffect(failed) { if (failed) quiet = false }
    if (quiet) {
        QuietCounting(onTap = tap, onExit = { quiet = false })
        return
    }

    Column(Modifier.fillMaxSize()) {
        // A sitting ends with its 回向, as the teachers ask; the sheet only offers the words.
        val finish = {
            vm.cancelTimer()
            sitting = null
            vm.finish { sitting = it }
            notice = null
            showVow = true
        }
        val canUndo = shown > 0 || settings.phrase in undoable
        val undo = {
            stage.expectChange()
            vm.undo()
        }
        // Opened from the 功課 page: back on the left, the phrase being recited, all else in one menu.
        StageBar(
            onBack = onBack,
            items = buildList {
                // 東林佛號 to recite along with, the version kept in 計數設定; stopped or made softer at the foot while it plays.
                if (chanting == null) {
                    add(
                        StageItem(LotusIcons.Headphones, stringResource(R.string.nianfo_chant_item, stringResource(settings.chant.label()))) {
                            player.play(settings.chant, settings.chantVolume)
                        },
                    )
                }
                if (timerEndsAt == null) add(StageItem(LotusIcons.Clock, stringResource(R.string.nianfo_timer)) { showTimer = true })
                add(StageItem(LotusIcons.Moon, stringResource(R.string.nianfo_quiet)) { quiet = true })
                // A 補記 put on an earlier day can be taken back too, though today shows none.
                if (canUndo) add(StageItem(LotusIcons.Undo, stringResource(R.string.nianfo_undo), onClick = undo))
                add(StageItem(LotusIcons.Pencil, stringResource(R.string.nianfo_correct)) { showCorrect = true })
                add(StageItem(LotusIcons.Adjustments, stringResource(R.string.nianfo_settings)) { showSettings = true })
            },
        ) {
            PhrasePicker(settings, onPick = { vm.setPhrase(it) }, onAdd = { p, u -> vm.addPhrase(p, u) }, onRemove = { vm.removePhrase(it) })
        }

        val tapDescription = stringResource(R.string.nianfo_tap_hint)
        // Today's number and what goes with it, wherever the picture leaves room for it.
        val countBlock: @Composable (Boolean) -> Unit = { small ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // A pleased 蓮寶 for a moment when the goal is reached, in room kept for it so that nothing is pushed about.
                Box(Modifier.height(COUNT_LABEL_HEIGHT), contentAlignment = Alignment.Center) {
                    AnimatedContent(rejoicing, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) }, label = "goalMoment") { glad ->
                        if (glad) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                LotusAvatar(LotusMood.Happy, Modifier.size(COUNT_LABEL_HEIGHT))
                                Text(
                                    stringResource(R.string.nianfo_goal_reached),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Lotus.colors.lotus,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                        }
                    }
                }
                Text(
                    number.format(shown),
                    fontSize = if (small) 44.sp else 56.sp,
                    fontWeight = FontWeight.Light,
                    color = Lotus.colors.ink,
                )
                // The 功課 is the bar's; under the count, the string of beads (for a name) and the day's goal on one line.
                val round = when {
                    unit != PracticeUnit.Sheng -> null
                    // Under one string the number above already says it.
                    shown < MALA -> null
                    shown % MALA == 0 -> stringResource(R.string.nianfo_round_complete, shown / MALA) // a completion, not a fresh zero
                    else -> stringResource(R.string.nianfo_round, shown % MALA)
                }
                val target = if (goal > 0) stringResource(R.string.nianfo_goal_short, number.format(goal)) else null
                // A tap worth more than one is said where the count is read, so no number surprises.
                val each = settings.tapCounts.takeIf { it > 1 }?.let { stringResource(R.string.nianfo_step_on, it) }
                Text(listOfNotNull(round, target, each).ifEmpty { listOf(unitLabel) }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
        }
        val finishNow by rememberUpdatedState(finish)
        // What the page is told on, turned by a finger across it.
        val turnNow by rememberUpdatedState { by: Int ->
            if (unit == PracticeUnit.Sheng) {
                val modes = CounterMode.entries
                val next = modes[Math.floorMod(modes.indexOf(mode) + by, modes.size)]
                if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                choose(next)
            }
        }
        var pull by remember { mutableFloatStateOf(0f) }
        val pullShown by animateFloatAsState(pull, if (animate && pull == 0f) spring() else snap(), label = "pull")
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                // Every finger counts on its own; drawn up the page it ends the sitting, across it it turns the picture.
                .countingPage(
                    PULL_TO_FINISH,
                    onTap = { currentTap() },
                    onPull = { pull = it },
                    onPulled = {
                        if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        finishNow()
                    },
                    onAcross = { turnNow(it) },
                )
                .semantics {
                    contentDescription = "$tapDescription，$shown $unitLabel"
                    onClick {
                        currentTap()
                        true
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val roomWide = maxWidth
            val roomHigh = maxHeight
            Box(
                Modifier.fillMaxSize().graphicsLayer { translationY = -pullShown * PULL_LIFT.toPx() },
                contentAlignment = Alignment.Center,
            ) {
                when {
                    // Only a name recited is told on beads, a flower or the wooden fish; a sutra or a bow keeps its plain ring.
                    unit != PracticeUnit.Sheng -> {
                        val diameter = min(roomWide.value, roomHigh.value).dp * 0.82f
                        Box(Modifier.width(diameter).aspectRatio(1f).scale(pulse.value), contentAlignment = Alignment.Center) {
                            GoalRing(today = shown, goal = goal, round = 0)
                            countBlock(false)
                        }
                    }
                    mode == CounterMode.Mala -> {
                        CounterCanvas(stage, CounterMode.Mala, animate, Modifier.fillMaxSize())
                        // In the middle of the ring, wherever the room has put it.
                        val density = LocalDensity.current
                        val fit = with(density) { CounterFit.of(CounterMode.Mala, roomWide.toPx(), roomHigh.toPx(), density.density) }
                        var blockHeight by remember { mutableIntStateOf(0) }
                        Box(
                            Modifier
                                .align(Alignment.TopCenter)
                                .onSizeChanged { blockHeight = it.height }
                                .offset { IntOffset(0, (fit.oy + MalaRing.CY * fit.scale - blockHeight / 2f).roundToInt()) },
                        ) { countBlock(false) }
                    }
                    else -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                        countBlock(true)
                        CounterCanvas(stage, mode, animate, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }

        Text(
            when {
                failed -> stringResource(R.string.nianfo_write_failed)
                notice != null -> notice!!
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
        // The lotus being tried: what it costs, plainly, and the way to leave it. Nothing more is said, and it does not come back by itself.
        if (trying) {
            // As quiet as the rest of the foot: the price is said plainly, never louder than the page's own words.
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.lotus_trying), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                TextButton(onClick = { vm.resetExchange(); askExchange = true }) {
                    Text(stringResource(R.string.lotus_exchange_for, lotusPrice), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                }
                TextButton(onClick = { trying = false }) {
                    Text(stringResource(R.string.lotus_leave), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                }
            }
        }
        // A timed sitting: the minutes left, and the way to stop timing it. The bell comes when they are gone.
        timerEndsAt?.let { end ->
            val now by produceState(System.currentTimeMillis(), end) {
                while (true) {
                    value = System.currentTimeMillis()
                    delay(15_000L)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(LotusIcons.Clock, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.nianfo_timer_left, SittingTimer.minutesLeft(end, now)), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                TipIconButton(LotusIcons.Close, stringResource(R.string.nianfo_timer_cancel), onClick = vm::cancelTimer, tint = Lotus.colors.inkFaint)
            }
        }
        // The chant while it plays: how loud, and the way to stop it. The volume keys may be counting, so it has its own.
        if (chanting != null) {
            var volume by remember { mutableFloatStateOf(settings.chantVolume) }
            val volumeLabel = stringResource(R.string.nianfo_chant_volume)
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                TipIconButton(LotusIcons.StopFilled, stringResource(R.string.nianfo_chant_stop), onClick = { player.stop() }, tint = Lotus.colors.inkSoft)
                Slider(
                    value = volume,
                    onValueChange = {
                        volume = it
                        player.setVolume(it)
                    },
                    onValueChangeFinished = { vm.setChantVolume(volume) },
                    modifier = Modifier.weight(1f).semantics { contentDescription = volumeLabel },
                )
            }
        }
        // At the foot only what is wanted now: taking back, for a little while, and the way to end the sitting.
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageUndo(undoShown && canUndo, stringResource(R.string.nianfo_undo), animate, undo)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .graphicsLayer { translationY = -pullShown * PULL_LIFT.toPx() }
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = finish)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(LotusIcons.ChevronDown, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp).rotate(180f))
                    Text(stringResource(R.string.nianfo_finish), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint)
                }
            }
            Spacer(Modifier.size(48.dp))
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
                stage.expectChange()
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
    if (askExchange) {
        val state by vm.exchanging.collectAsStateWithLifecycle()
        ExchangeDialog(
            state = state,
            price = lotusPrice,
            paid = quota?.paid,
            onExchange = { vm.exchangeLotus { askExchange = false } },
            onCredits = { askExchange = false; onCredits() },
            onDismiss = { askExchange = false },
        )
    }
    if (showVow) {
        val line = sitting?.let { s ->
            val u = stringResource(settings.unitOf(s.phrase).label())
            if (s.minutes >= 1) stringResource(R.string.nianfo_sitting_minutes, number.format(s.count), u, s.minutes)
            else stringResource(R.string.nianfo_sitting, number.format(s.count), u)
        }
        VowSheet(palms = true, sitting = line, onOpenArticle = { showVow = false; onOpenArticle(it) }, onDismiss = { showVow = false })
    }
    if (showTimer) {
        AlertDialog(
            onDismissRequest = { showTimer = false },
            title = { Text(stringResource(R.string.nianfo_timer)) },
            text = {
                // One tap starts it; the bell is the only thing that comes.
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SittingTimer.LENGTHS.forEach { m ->
                        Choice(stringResource(R.string.nianfo_timer_minutes, m), false) {
                            vm.startTimer(m)
                            showTimer = false
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showTimer = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (showSettings) {
        CounterSettingsSheet(
            settings, vm, mode, lotusPrice,
            onMode = choose,
            onSoundTried = { sound?.play(it) },
            onDismiss = { showSettings = false },
        )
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
internal fun GoalRing(today: Int, goal: Int, round: Int) {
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
        LotusMenu(expanded = open, onDismissRequest = { open = false }) {
            settings.choices.forEach { p ->
                LotusMenuItem(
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
                LotusMenuItem(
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
private fun CounterSettingsSheet(
    settings: CounterSettings,
    vm: NianfoViewModel,
    mode: CounterMode,
    lotusPrice: Int,
    onMode: (CounterMode) -> Unit,
    onSoundTried: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var typing by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Only a name recited is told on a picture; which one shows at once behind the sheet, and needs no more words.
            if (settings.unit == PracticeUnit.Sheng) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CounterMode.entries.forEach { m ->
                        // Not yet exchanged, the lotus says what it costs; chosen, it is tried first.
                        val priced = m == CounterMode.Lotus && !settings.lotusOwned
                        Choice(if (priced) stringResource(R.string.nianfo_mode_lotus_price, lotusPrice) else stringResource(m.label()), mode == m) { onMode(m) }
                    }
                }
            }
            // The goal is the chosen 功課's own, in its own unit; each keeps its own.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nianfo_daily_goal))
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
            if (settings.unit == PracticeUnit.Sheng) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.nianfo_step))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CounterSettings.STEPS.forEach { s -> Choice(s.toString(), settings.step == s) { vm.setStep(s) } }
                    }
                }
                // One slider: all the way down is no sound, and letting go answers with the sound itself.
                var soundVolume by remember { mutableFloatStateOf(if (settings.sound) settings.soundVolume else 0f) }
                val soundVolumeLabel = stringResource(R.string.nianfo_sound_volume)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(LotusIcons.Volume, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp))
                    Slider(
                        value = soundVolume,
                        onValueChange = { soundVolume = it },
                        onValueChangeFinished = {
                            val on = soundVolume >= SOUND_OFF_BELOW
                            vm.setSound(on)
                            if (on) {
                                vm.setSoundVolume(soundVolume)
                                onSoundTried(soundVolume)
                            }
                        },
                        modifier = Modifier.weight(1f).semantics { contentDescription = soundVolumeLabel },
                    )
                }
            }
            // Which 東林佛號 the menu plays along with.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nianfo_chant))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chant.entries.forEach { ch -> Choice(stringResource(ch.label()), settings.chant == ch) { vm.setChant(ch) } }
                }
            }
            ToggleRow(stringResource(R.string.nianfo_haptics), null, settings.haptics, vm::setHaptics)
            ToggleRow(stringResource(R.string.nianfo_volume_keys), stringResource(R.string.nianfo_volume_keys_hint), settings.volumeKeys, vm::setVolumeKeys)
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

/** What it costs, what there is, and nothing to hurry anyone. Paying needs this yes, every time. */
@Composable
internal fun ExchangeDialog(state: ExchangeState, price: Int, paid: Int?, onExchange: () -> Unit, onCredits: (() -> Unit)?, onDismiss: () -> Unit) {
    // Known too little, the service decides; known too little to pay, it is said at once.
    val short = state == ExchangeState.NotEnough || (state != ExchangeState.Failed && paid != null && paid < price)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lotus_exchange_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.lotus_exchange_text, price))
                if (paid != null) Text(stringResource(R.string.lotus_exchange_have, paid), color = Lotus.colors.inkSoft)
                if (short) Text(stringResource(R.string.lotus_exchange_short), color = Lotus.colors.inkSoft)
                if (state == ExchangeState.Failed) Text(stringResource(R.string.lotus_exchange_failed), color = Lotus.colors.fault)
            }
        },
        confirmButton = {
            if (short) { if (onCredits != null) TextButton(onClick = onCredits) { Text(stringResource(R.string.shop_title)) } }
            else TextButton(onClick = onExchange, enabled = state != ExchangeState.Working) { Text(stringResource(R.string.lotus_exchange)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
