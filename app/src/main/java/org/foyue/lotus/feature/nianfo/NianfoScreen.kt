package org.foyue.lotus.feature.nianfo

import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.beat
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.material3.rememberModalBottomSheetState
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
import org.foyue.lotus.feature.journal.DateDialog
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
import androidx.compose.ui.text.input.ImeAction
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
import androidx.compose.runtime.key
import androidx.compose.animation.animateColorAsState
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.BREATH_MS
import org.foyue.lotus.ui.Decelerate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.delay
import org.foyue.lotus.ui.components.Choice
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import java.time.LocalDate
import org.foyue.lotus.ui.components.FloatingCircle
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
import org.foyue.lotus.data.PracticeId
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
    val todayByPractice: StateFlow<Map<String, Int>> = c.counter.todayByPractice.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val failed: StateFlow<Boolean> = c.counter.failed

    /** The beads, the lotus or the wooden fish; kept here so that coming back to the page finds them as they were. */
    internal val stage = CounterStage()

    fun recite() = c.counter.recite(settings.value.practice, settings.value.tapCounts)

    /**
     * 一字一下: the words of the name said so far by this sitting's taps. Nothing is written until the last word,
     * which counts one 聲, so a name left half said counts nothing, and turning to another 功課 starts afresh.
     */
    var said by mutableIntStateOf(0)
        private set

    /** One tap; whether it counted, as the last word of the name (or every tap where a tap is a 聲 or more). */
    fun tap(): Boolean {
        val words = settings.value.tapsPerCount
        // The whole name still in ink from the last 聲: this tap begins the next.
        if (said >= words) said = 0
        if (words > 1 && said + 1 < words) {
            said++
            return false
        }
        // Said whole, the name stands in ink for a beat ([lineRead]) before it is blank again.
        said = if (words > 1) words else 0
        recite()
        return true
    }

    /** The name said whole has stood its beat. */
    fun lineRead() {
        if (said >= settings.value.tapsPerCount) said = 0
    }

    /** Takes back the last tap: a word of the name being said, or else the last thing counted. */
    fun undoTap() {
        val words = settings.value.tapsPerCount
        when {
            said >= words -> {
                said = 0
                undo()
            }
            said > 0 -> said--
            else -> undo()
        }
    }

    fun forgetWords() {
        said = 0
    }
    val undoable: StateFlow<Set<String>> = c.counter.undoable
    fun failureSeen() = c.counter.failureSeen()

    /** The days whose count can still be set right, today first. */
    fun editableDays(): List<LocalDate> = c.counter.editableDays()

    /** The chosen 功課's count on [day], as it stands now. */
    fun countOn(day: LocalDate): Flow<Int> =
        c.database.recitation().dayByPractice(day.toString()).map { l -> l.firstOrNull { it.practice == settings.value.practice }?.total?.toInt() ?: 0 }

    /** Sets the chosen 功課's count on [day] to [total]: beads counted elsewhere put in, or a wrong number set right. */
    fun correct(day: LocalDate, total: Int) {
        c.counter.failureSeen()
        c.counter.correct(settings.value.practice, day, total)
    }

    /** Takes back the last thing done to the 功課 on the screen, whichever was counted since. */
    fun undo() = c.counter.undo(settings.value.practice, settings.value.tapCounts)

    /** Ends the sitting and says what it held, once its last count is written. */
    fun finish(onEnded: (Sitting?) -> Unit) {
        viewModelScope.launch { onEnded(c.counter.end()) }
    }

    /** A sitting given a length; it ends with the page. */
    val timerEndsAt: StateFlow<Long?> = c.sittingTimer.endsAt
    val timerLength: StateFlow<Long?> = c.sittingTimer.length
    val timerRung: StateFlow<Int> = c.sittingTimer.rung

    /** The last bell this page has answered, so that coming back to it answers one rung while it was away, once. */
    var rungSeen = c.sittingTimer.rung.value
    fun startTimer(minutes: Int) = c.sittingTimer.start(minutes)
    fun cancelTimer() = c.sittingTimer.cancel()

    override fun onCleared() {
        c.sittingTimer.cancel()
    }

    fun setPractice(p: String) = viewModelScope.launch { c.settings.setPractice(p) }
    val censerShown = c.settings.censerShown
    fun markCenserShown() = viewModelScope.launch { c.settings.setCenserShown() }
    fun addPractice(name: String, unit: PracticeUnit, word: String? = null) = viewModelScope.launch { c.settings.addPractice(name, unit, word) }
    fun removePractice(p: String) = viewModelScope.launch { c.settings.removePractice(p) }
    fun renamePractice(p: String, name: String) = viewModelScope.launch { c.settings.renamePractice(p, name) }
    fun setGoal(g: Int) = viewModelScope.launch { c.settings.setGoal(settings.value.practice, g) }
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

    init {
        viewModelScope.launch { c.settings.settleGoals() }
    }
    fun setVolumeKeys(on: Boolean) = viewModelScope.launch { c.settings.setVolumeKeys(on) }
    fun setHaptics(on: Boolean) = viewModelScope.launch { c.settings.setHaptics(on) }
    fun setStep(step: Int) = viewModelScope.launch { c.settings.setStep(step) }
    fun setByWord() = viewModelScope.launch { c.settings.setByWord() }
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

/** The ways a name is told, in the order the menu lists them: beads first, as most begin. */
internal val MENU_MODES = listOf(CounterMode.Mala, CounterMode.Fish, CounterMode.Lotus)

/** The line over a picture: tall enough for 蓮寶's moment, so that it never pushes the picture about. */
private val COUNT_LABEL_HEIGHT = 40.dp

/** How long a name said whole, one word to a tap, stands in ink before the line is blank for the next. */
private const val NAME_SAID_MS = 420L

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
    val todayByPractice by vm.todayByPractice.collectAsStateWithLifecycle()
    val failed by vm.failed.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    // Read through LocalResources, so what is said follows a change of locale or script.
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val pulse = remember { Animatable(1f) }
    var showSettings by remember { mutableStateOf(false) }
    var showCorrect by remember { mutableStateOf(false) }
    var showVow by remember { mutableStateOf(false) }
    var sitting by remember { mutableStateOf<Sitting?>(null) }
    val timerEndsAt by vm.timerEndsAt.collectAsStateWithLifecycle()
    val timerLength by vm.timerLength.collectAsStateWithLifecycle()
    val timerRung by vm.timerRung.collectAsStateWithLifecycle()
    val undoable by vm.undoable.collectAsStateWithLifecycle()
    var notice by remember { mutableStateOf<String?>(null) }
    var askExchange by remember { mutableStateOf(false) }
    val quota by vm.quota.collectAsStateWithLifecycle()
    val lotusPrice = quota?.lotusPrice?.takeIf { it > 0 } ?: LOTUS_PRICE

    // The database is the only source of the count; a write is visible within a frame or two.
    // What shows is the chosen 功課's own: 聲 of one name are never added to 遍 of a sutra.
    val shown = todayByPractice[settings.practice] ?: 0
    val unit = settings.unit
    val unitLabel = settings.unitLabel()
    val goal = settings.goal

    // 蓮寶 rejoices once, quietly, when the user's own counting reaches the day's goal:
    // no streak, no comparison, nothing kept.
    var counting by remember { mutableStateOf(false) }
    var before by remember { mutableIntStateOf(shown) }
    var countedOn by remember { mutableStateOf(settings.practice) }
    var moment by remember { mutableIntStateOf(0) }
    var gladFor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(shown, settings.practice) {
        // Turning to another 功課 is not reaching its goal.
        val reached = countedOn == settings.practice && reachesGoal(before, shown, goal, counting)
        countedOn = settings.practice
        before = shown
        if (reached) {
            if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            gladFor = settings.practice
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
    val rejoicing = gladFor == settings.practice

    // What is drawn follows the database, so a write that failed moves nothing. Quiet, nothing is drawn at all.
    val stage = vm.stage
    val animate = !rememberAnimationsOff()
    LaunchedEffect(settings.practice, settings.tapsPerCount) {
        stage.forget()
        vm.forgetWords()
    }
    LaunchedEffect(vm.said) {
        if (settings.tapsPerCount > 1 && vm.said >= settings.tapsPerCount) {
            delay(NAME_SAID_MS)
            vm.lineRead()
        }
    }
    LaunchedEffect(shown, settings.practice) { stage.setCount(shown) }

    // The lotus not yet exchanged is tried for this visit, as long as one likes: nothing is kept, and it counts as ever.
    var trying by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(settings.lotusOwned) { if (settings.lotusOwned) trying = false }
    val mode = if (trying && !settings.lotusOwned) CounterMode.Lotus else settings.shownMode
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
    val soundFor = if (settings.sound || showSettings) mode else null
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
        // Quiet, nothing is drawn and nothing is left to catch up on: the page comes back at the number. The sound goes
        // on in the dark (the user, 11-28: 熄燈 is for the eyes, the wooden fish is still heard).
        if (!quiet) {
            stage.expectChange()
            stage.tap()
        }
        if (settings.sound) sound?.play(settings.soundVolume)
        val counts = vm.tap()
        if (settings.haptics) {
            haptic.performHapticFeedback(
                if (counts && finishesString(shown, settings.tapCounts)) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
            )
        }
        scope.launch {
            pulse.snapTo(0.965f)
            pulse.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
        }
        notice = null
    }

    // Keep the screen awake while counting, and let a ring's or clicker's keys count (never the volume keys).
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

    // The screen turned off on this page during a timed sitting: its bell still comes on time, until the phone is
    // unlocked or the page comes back. Started while the page is still visible, as Android asks.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentTimer by rememberUpdatedState(timerEndsAt)
    DisposableEffect(lifecycle) {
        val power = context.getSystemService(PowerManager::class.java)
        val watch = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> if (!power.isInteractive && currentTimer != null) TimedSitting.start(context)
                Lifecycle.Event.ON_RESUME -> TimedSitting.stop(context)
                else -> {}
            }
        }
        lifecycle.addObserver(watch)
        onDispose {
            lifecycle.removeObserver(watch)
            TimedSitting.stop(context)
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
        QuietCounting(onTap = tap, onExit = { quiet = false }, animate = animate, words = LocalInterfaceScript.current(settings.name).takeIf { settings.tapsPerCount > 1 }, said = vm.said)
        return
    }

    // A 補記 put on an earlier day can be taken back too, though today shows none.
    val canUndo = shown > 0 || settings.practice in undoable || vm.said > 0
    val canUndoAny = canUndo
    // Its own paper, so that nothing of the 功課 page shows through as it grows out of its window.
    Column(Modifier.fillMaxSize().background(Lotus.colors.paper)) {
        // A sitting ends with its 回向, as the teachers ask; the sheet only offers the words.
        val finish = {
            vm.cancelTimer()
            sitting = null
            vm.finish { sitting = it }
            notice = null
            showVow = true
        }
        val undo = {
            stage.expectChange()
            vm.undoTap()
        }
        // Back, the 功課 being recited on its slip (which opens all that is seldom wanted), and taking back for a
        // little while after a count. There is no menu: what is wanted often lies on the foot's table.
        StageBar(
            onBack = onBack,
            items = emptyList(),
            end = { StageUndo(undoShown && canUndo, stringResource(R.string.nianfo_undo), animate, undo) },
        ) {
            StageSlip(stringResource(R.string.nianfo_phrase), { showSettings = true }) {
                Text(LocalInterfaceScript.current(settings.name), fontFamily = ReadingFont, style = MaterialTheme.typography.titleSmall, color = Lotus.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            }
        }

        val tapDescription = stringResource(R.string.nianfo_tap_hint)
        // Today's number and what goes with it, wherever the picture leaves room for it.
        val countBlock: @Composable (Boolean) -> Unit = { small ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // A pleased 蓮寶 for a moment when the goal is reached, in room kept for it so that nothing is pushed about.
                Box(Modifier.height(COUNT_LABEL_HEIGHT), contentAlignment = Alignment.Center) {
                    AnimatedContent(rejoicing, transitionSpec = { fadeIn(tween(250)) togetherWith fadeOut(tween(250)) }, label = "goalMoment") { glad ->
                        if (glad) {
                            // A lotus opening in the brush's hand, and the words in its brown: the page's own, not a face pasted on.
                            val tones = stageTones()
                            val open = remember { Animatable(if (animate) 0f else 1f) }
                            LaunchedEffect(Unit) { if (animate) open.animateTo(1f, tween(BREATH_MS * 3, easing = Decelerate)) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StageMark({ t, _ -> paintOpening(t, open.value) }, size = COUNT_LABEL_HEIGHT)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    stringResource(R.string.nianfo_goal_reached),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = ReadingFont,
                                    color = tones.line,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                )
                            }
                        }
                    }
                }
                Text(
                    number.format(shown),
                    fontSize = if (small) 44.sp else 56.sp,
                    fontFamily = ReadingFont,
                    fontWeight = FontWeight.Light,
                    color = Lotus.colors.ink,
                )
                // The 功課 is the bar's; under the count, the string of beads (for a name) and the day's goal on one line.
                val round = when {
                    // Under one string the number above already says it.
                    shown < MALA -> null
                    shown % MALA == 0 -> stringResource(R.string.nianfo_round_complete, shown / MALA) // a completion, not a fresh zero
                    else -> stringResource(R.string.nianfo_round, shown % MALA)
                }
                val target = if (goal > 0) stringResource(R.string.nianfo_goal_short, number.format(goal)) else null
                // A tap worth more than one is said where the count is read, so no number surprises.
                val each = settings.tapCounts.takeIf { it > 1 }?.let { stringResource(R.string.nianfo_step_on, it) }
                Text(listOfNotNull(round, target, each).ifEmpty { listOf(unitLabel) }.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                // 一字一下: the name, its words inked in as they are tapped; the last one counts and the line is blank again.
                if (settings.tapsPerCount > 1) WordsSaid(LocalInterfaceScript.current(settings.name), vm.said, Modifier.padding(top = 10.dp))
            }
        }
        val finishNow by rememberUpdatedState(finish)
        var pull by remember { mutableFloatStateOf(0f) }
        val pullShown by animateFloatAsState(pull, if (animate && pull == 0f) spring() else snap(), label = "pull")
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                // Every finger counts on its own; drawn up the page it ends the sitting. What it is told on is chosen
                // at the head of the menu, never by a finger across the page, which is only a tap.
                .countingPage(
                    PULL_TO_FINISH,
                    onTap = { currentTap() },
                    onPull = { pull = it },
                    onPulled = {
                        if (settings.haptics) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        finishNow()
                    },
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
                // Every 功課 is told on what the user picked, a name, a sutra or a bow alike.
                when {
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
                PaperWord(onClick = { vm.resetExchange(); askExchange = true }) {
                    Text(stringResource(R.string.lotus_exchange_for, lotusPrice), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                }
                PaperWord(onClick = { trying = false }) {
                    Text(stringResource(R.string.lotus_leave), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                }
            }
        }
        // The foot is a low table: the censer for a timed sitting, the way to end the sitting, the lamp for the dark.
        val now by produceState(System.currentTimeMillis(), timerEndsAt) {
            while (timerEndsAt != null) {
                value = System.currentTimeMillis()
                delay(15_000L)
            }
        }
        // Each thing on the table is level with the others; the censer's line of minutes left hangs under it.
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.Top,
        ) {
            val censerShown by vm.censerShown.collectAsStateWithLifecycle(initialValue = true)
            CenserFoot(
                timerEndsAt, timerLength, now, animate, onLight = vm::startTimer, onPutOut = vm::cancelTimer,
                showOnce = !censerShown, onShown = vm::markCenserShown,
            )
            Box(Modifier.weight(1f).height(56.dp), contentAlignment = Alignment.Center) {
                Row(
                    Modifier
                        .graphicsLayer { translationY = -pullShown * PULL_LIFT.toPx() }
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = finish)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StageMark(Upward, size = 20.dp)
                    Text(stringResource(R.string.nianfo_finish), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint)
                }
            }
            LampFoot(animate, onDark = { quiet = true })
        }
    }

    if (showCorrect) {
        CorrectDialog(
            title = stringResource(R.string.nianfo_correct_title, LocalInterfaceScript.current(settings.name)),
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
                    notice = resources.getString(R.string.nianfo_corrected_on, resources.getString(R.string.journal_date, day.monthValue, day.dayOfMonth), number.format(total), unitLabel)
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
            have = quota?.total,
            onExchange = { vm.exchangeLotus { askExchange = false } },
            onCredits = { askExchange = false; onCredits() },
            onDismiss = { askExchange = false },
        )
    }
    if (showVow) {
        val line = sitting?.let { s ->
            val u = settings.unitLabel(s.practice)
            if (s.minutes >= 1) stringResource(R.string.nianfo_sitting_minutes, number.format(s.count), u, s.minutes)
            else stringResource(R.string.nianfo_sitting, number.format(s.count), u)
        }
        VowSheet(palms = true, sitting = line, onOpenArticle = { showVow = false; onOpenArticle(it) }, onDismiss = { showVow = false })
    }
    if (showSettings) {
        CounterSettingsSheet(
            settings, vm, mode, lotusPrice,
            canUndo = canUndoAny,
            onPractice = { vm.setPractice(it); showSettings = false },
            onMode = { choose(it); showSettings = false },
            onCorrect = { showSettings = false; showCorrect = true },
            onUndo = { showSettings = false; stage.expectChange(); vm.undoTap() },
            onSoundTried = { sound?.play(it) },
            onDismiss = { showSettings = false },
        )
    }
}

/**
 * Counting with nothing to look at: a black page, no number, the screen as dim as it goes, for a
 * train or the dark before sleep. Taps and a ring's keys count as ever, and the hand feels each
 * string by the same beat. A long press anywhere lights the lamp again (its flame rises where it stood
 * on the table, then the page comes back); Back returns at once. The screen stays on: nothing here can
 * count with it off. How to count and how to light it are said in one line as the page goes dark, then
 * the line goes; the lamp, out and barely there, stays in its corner to show where the light is.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun QuietCounting(onTap: () -> Unit, onExit: () -> Unit, animate: Boolean, words: String? = null, said: Int = 0) {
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
    // Said as the page goes dark, then gone: the page is meant to be empty.
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(QUIET_HINT_MS)
        hint = false
    }
    val hintShown by animateFloatAsState(if (hint) 1f else 0f, if (animate) tween(BREATH_MS) else snap(), label = "hint")
    // A long press lights the lamp: its flame rises over a breath, and then the page comes back. Taps meanwhile count
    // nothing, as the page is already on its way.
    var lighting by remember { mutableStateOf(false) }
    val flame by animateFloatAsState(if (lighting) 1f else 0f, if (animate) tween(BREATH_MS, easing = Decelerate) else snap(), label = "relight")
    LaunchedEffect(lighting, flame) { if (lighting && flame >= 1f) onExit() }
    val quietLabel = stringResource(R.string.nianfo_quiet_said)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onLongClick = { if (animate) lighting = true else onExit() },
                onClick = { if (!lighting) onTap() },
            )
            .semantics { contentDescription = quietLabel },
        contentAlignment = Alignment.Center,
    ) {
        if (hintShown > 0f) {
            Text(
                stringResource(R.string.nianfo_quiet_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF8A8A8A),
                modifier = Modifier.graphicsLayer { alpha = hintShown },
            )
        } else if (words != null) {
            // 一字一下 in the dark: only the name, barely there, its words lit as they are said; no number, as ever here.
            WordsSaid(words, said, ink = Color(0xFF6A6A6A), faint = Color(0xFF1E1E1E))
        }
        DarkLamp(
            flame,
            Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        )
    }
}

private const val QUIET_BRIGHTNESS = 0.01f
private const val QUIET_HINT_MS = 4_000L

private fun Context.activityWindow(): Window? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c.window
        c = c.baseContext
    }
    return null
}

/**
 * A 功課 of one's own: its words, and its unit, which follows the words as they are typed until one is picked:
 * 聲, 遍, 拜, or a word of the user's own written on a second slip (the user, 11-21).
 */
@Composable
private fun PhraseAddDialog(counter: CounterSettings, onAdd: (String, PracticeUnit, String?) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    // The unit follows the name as it is typed (經、咒 → 遍, 拜 → 拜) until the user picks one.
    var picked by remember { mutableStateOf<PracticeUnit?>(null) }
    var word by remember { mutableStateOf("") }
    val name = CounterSettings.clean(text)
    // A name counted before keeps what it was counted in, so its old number still reads right: it is
    // the same 功課, since a name written again takes the id it had before.
    val keptId = name?.let { PracticeId.of(it) }?.takeIf { it in counter.units }
    val kept = keptId?.let { counter.unitOf(it) }
    val unit = kept ?: picked ?: PracticeUnit.guess(text)
    val ownWord = PracticeUnit.cleanWord(word)
    val ready = name != null && (kept != null || unit != PracticeUnit.Own || ownWord != null)
    val save = { if (ready) onAdd(name, unit, ownWord.takeIf { kept == null }); onDismiss() }
    PaperDialog(
        onDismissRequest = { onDismiss() },
        title = { Text(stringResource(R.string.nianfo_phrase_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PaperField(
                    value = text,
                    onValueChange = { text = it.take(CounterSettings.MAX_LENGTH) },
                    hint = stringResource(R.string.nianfo_phrase_hint),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (ready) save() }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PracticeUnit.entries.forEach { u ->
                        PaperChoice(stringResource(u.label()), unit == u, enabled = kept == null) { picked = u }
                    }
                }
                if (kept == null && unit == PracticeUnit.Own) {
                    PaperField(
                        value = word,
                        onValueChange = { v -> word = v.filterNot(Char::isWhitespace).let { w -> PracticeUnit.cleanWord(w) ?: "" } },
                        hint = stringResource(R.string.nianfo_unit_own_hint),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (ready) save() }),
                    )
                }
                if (keptId != null) {
                    Text(
                        stringResource(R.string.nianfo_phrase_counted_before, counter.unitLabel(keptId)),
                        style = MaterialTheme.typography.bodySmall,
                        color = Lotus.colors.inkFaint,
                    )
                }
            }
        },
        confirmButton = { PaperWord(onClick = { save() }, enabled = ready) { Text(stringResource(R.string.nianfo_phrase_save)) } },
        dismissButton = { PaperWord(onClick = { onDismiss() }) { Text(stringResource(R.string.cancel)) } },
    )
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
    var picking by remember { mutableStateOf(false) }
    if (picking) {
        DateDialog(
            initial = day,
            onPick = { d ->
                if (d in days) day = d
                picking = false
            },
            onDismiss = { picking = false },
            latest = days.first(),
            earliest = days.last(),
            shadeStretch = false,
        )
    }
    val recorded by remember(day) { countOn(day) }.collectAsStateWithLifecycle(initialValue = null)
    var text by remember(day) { mutableStateOf<String?>(null) }
    // Until the user types, the box holds what the day holds.
    val shownText = text ?: recorded?.toString().orEmpty()
    val total = shownText.toIntOrNull()?.takeIf { it in 0..1_000_000 }
    val number = remember { NumberFormat.getIntegerInstance() }
    PaperDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // One day at a time, in the same grey pill as the name at the page's head: a tap opens the small month,
                // where only the days that can be set right are open.
                val i = days.indexOf(day)
                val label = when (i) {
                    0 -> stringResource(R.string.journal_today)
                    1 -> stringResource(R.string.nianfo_yesterday)
                    2 -> stringResource(R.string.nianfo_day_before)
                    else -> stringResource(R.string.journal_date, day.monthValue, day.dayOfMonth)
                }
                StageSlip(stringResource(R.string.item_date), { picking = true }) {
                    Text(label, style = MaterialTheme.typography.titleSmall, color = Lotus.colors.ink)
                }
                PaperField(
                    value = shownText,
                    onValueChange = { v -> text = v.filter(Char::isDigit).take(7) },
                    suffix = unit,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(108, 1000).forEach { n ->
                        PaperWord(onClick = { text = ((shownText.toIntOrNull() ?: 0) + n).coerceAtMost(1_000_000).toString() }) { Text("＋" + number.format(n)) }
                    }
                }
            }
        },
        confirmButton = {
            PaperWord(onClick = { total?.let { onSet(day, it) } }, enabled = total != null && recorded != null && total != recorded) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = { PaperWord(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CounterSettingsSheet(
    settings: CounterSettings,
    vm: NianfoViewModel,
    mode: CounterMode,
    lotusPrice: Int,
    canUndo: Boolean,
    onPractice: (String) -> Unit,
    onMode: (CounterMode) -> Unit,
    onCorrect: () -> Unit,
    onUndo: () -> Unit,
    onSoundTried: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    var typing by remember { mutableStateOf(false) }
    var typingStep by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    // Everything seldom wanted, on one sheet of paper behind the name: what is recited, what it is told on, and how.
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = paperOf(stageTones()), dragHandle = { PaperHandle() }) {
        Column(
            Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // The 功課: the one being recited ticked; one's own can be taken away; and one more can be added.
            Column {
                settings.choices.forEach { p ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            // One of the user's own is written otherwise by a long press too; its counts stay with it.
                            .combinedClickable(
                                role = Role.Button,
                                onLongClick = if (settings.isOwn(p)) ({ renaming = p }) else null,
                                onClick = { onPractice(p) },
                            )
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { if (p == settings.practice) StageMark(Tick) }
                        // A 功課 not counted in 聲 says its unit, so 大悲咒 reads as 遍 before it is chosen.
                        val u = settings.unitOf(p)
                        val name = LocalInterfaceScript.current(settings.nameOf(p))
                        Text(if (u == PracticeUnit.Sheng) name else name + " · " + settings.unitLabel(p), fontFamily = ReadingFont, color = Lotus.colors.ink, modifier = Modifier.weight(1f))
                        if (settings.isOwn(p)) {
                            MarkButton(stringResource(R.string.nianfo_phrase_rename, settings.nameOf(p)), { renaming = p }, WritingBrush)
                            MarkButton(stringResource(R.string.nianfo_phrase_remove, settings.nameOf(p)), { vm.removePractice(p) }, Cross)
                        }
                    }
                }
                if (settings.own.size < CounterSettings.MAX_OWN) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { adding = true }.heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { StageMark(Add, size = 20.dp) }
                        Text(stringResource(R.string.nianfo_phrase_add), color = Lotus.colors.inkSoft)
                    }
                }
            }
            // Each way drawn small, the one in use washed as a chosen slip is; every 功課 is told on it.
            run {
                val stills = remember { CounterMode.entries.associateWith { CounterStage() } }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MENU_MODES.forEach { m ->
                        val priced = m == CounterMode.Lotus && !settings.lotusOwned
                        ModeTile(
                            name = stringResource(m.label()),
                            note = if (priced) stringResource(R.string.nianfo_mode_cost, lotusPrice) else null,
                            chosen = m == mode,
                            onClick = { onMode(m) },
                            modifier = Modifier.weight(1f),
                        ) { CounterCanvas(stills.getValue(m), m, animate = false, modifier = Modifier.fillMaxSize()) }
                    }
                }
            }
            // Setting a day's number right, and taking back the last one when it was put on an earlier day.
            Column {
                SheetRow(WritingBrush, stringResource(R.string.nianfo_correct), onCorrect)
                if (canUndo) SheetRow(TakeBack, stringResource(R.string.nianfo_undo), onUndo)
            }
            // The goal is the chosen 功課's own, in its own unit; each keeps its own.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.nianfo_daily_goal))
                val number = remember { NumberFormat.getIntegerInstance() }
                val choices = settings.unit.goalChoices()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { g ->
                        PaperChoice(if (g == 0) "—" else number.format(g), settings.goal == g) { vm.setGoal(g) }
                    }
                    val other = settings.goal.takeIf { it !in choices }
                    PaperChoice(other?.let(number::format) ?: stringResource(R.string.nianfo_goal_custom), other != null) { typing = true }
                }
            }
            // A sutra or a bow is always one to a tap; a name may count a string or any number to it.
            if (settings.unit == PracticeUnit.Sheng) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.nianfo_step))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        CounterSettings.STEPS.forEach { s -> PaperChoice(s.toString(), !settings.byWord && settings.step == s) { vm.setStep(s) } }
                        // One tap to each word of the name, as a wooden fish is struck to each word.
                        PaperChoice(stringResource(R.string.nianfo_step_by_word), settings.byWord) { vm.setByWord() }
                        val other = settings.step.takeIf { !settings.byWord && it !in CounterSettings.STEPS }
                        PaperChoice(other?.toString() ?: stringResource(R.string.nianfo_goal_custom), other != null) { typingStep = true }
                    }
                }
            }
            run {
                // One slider: all the way down is no sound, and letting go answers with the sound itself.
                var soundVolume by remember { mutableFloatStateOf(if (settings.sound) settings.soundVolume else 0f) }
                val soundVolumeLabel = stringResource(R.string.nianfo_sound_volume)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StageMark(Sound, size = 28.dp, on = soundVolume >= SOUND_OFF_BELOW)
                    PaperSlider(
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
            ToggleRow(stringResource(R.string.nianfo_haptics), null, settings.haptics, vm::setHaptics)
            ToggleRow(stringResource(R.string.nianfo_volume_keys), stringResource(R.string.nianfo_volume_keys_hint), settings.volumeKeys, vm::setVolumeKeys)
            Spacer(Modifier.height(4.dp))
        }
    }
    if (adding) PhraseAddDialog(settings, onAdd = { p, u, w -> vm.addPractice(p, u, w) }, onDismiss = { adding = false })
    if (typing) {
        var text by remember { mutableStateOf("") }
        val goal = text.toIntOrNull()?.takeIf { it in 1..1_000_000 }
        PaperDialog(
            onDismissRequest = { typing = false },
            title = { Text(stringResource(R.string.nianfo_goal_title, LocalInterfaceScript.current(settings.name))) },
            text = {
                PaperField(
                    value = text,
                    onValueChange = { v -> text = v.filter(Char::isDigit).take(7) },
                    hint = NumberFormat.getIntegerInstance().format(settings.goal.takeIf { it > 0 } ?: CounterSettings.defaultGoal(settings.unit)),
                    suffix = settings.unitLabel(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { goal?.let(vm::setGoal); typing = false }),
                )
            },
            confirmButton = { PaperWord(onClick = { goal?.let(vm::setGoal); typing = false }, enabled = goal != null) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { PaperWord(onClick = { typing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    // A 功課 of one's own written otherwise: the same 功課, so every count it holds stays with it.
    renaming?.let { p ->
        var text by remember(p) { mutableStateOf(settings.nameOf(p)) }
        val name = CounterSettings.clean(text)
        val done = { name?.let { vm.renamePractice(p, it) }; renaming = null }
        PaperDialog(
            onDismissRequest = { renaming = null },
            title = { Text(stringResource(R.string.nianfo_phrase_rename_title)) },
            text = {
                PaperField(
                    value = text,
                    onValueChange = { text = it.take(CounterSettings.MAX_LENGTH) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { done() }),
                )
            },
            confirmButton = { PaperWord(onClick = { done() }, enabled = name != null) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { PaperWord(onClick = { renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    // Any number a tap is worth, for one who counts on beads of their own and taps once a round of them.
    if (typingStep) {
        var text by remember { mutableStateOf("") }
        val step = text.toIntOrNull()?.takeIf { it in 1..CounterSettings.MAX_STEP }
        PaperDialog(
            onDismissRequest = { typingStep = false },
            title = { Text(stringResource(R.string.nianfo_step)) },
            text = {
                PaperField(
                    value = text,
                    onValueChange = { v -> text = v.filter(Char::isDigit).take(4) },
                    hint = settings.step.toString(),
                    suffix = stringResource(R.string.unit_sheng),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { step?.let(vm::setStep); typingStep = false }),
                )
            },
            confirmButton = { PaperWord(onClick = { step?.let(vm::setStep); typingStep = false }, enabled = step != null) { Text(stringResource(R.string.confirm)) } },
            dismissButton = { PaperWord(onClick = { typingStep = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** The name, one word to a tap: those said so far in ink, the rest still faint, as a line being written. */
@Composable
private fun WordsSaid(
    name: String,
    said: Int,
    modifier: Modifier = Modifier,
    ink: Color = Lotus.colors.ink,
    faint: Color = Lotus.colors.inkFaint.copy(alpha = 0.45f),
) {
    val words = CounterSettings.wordsOf(name)
    // A long name (南無藥師琉璃光如來, a 咒's line) stays on one line: smaller and closer set the longer it is.
    val style = when {
        words.size <= 7 -> MaterialTheme.typography.titleLarge
        words.size <= 10 -> MaterialTheme.typography.titleMedium
        else -> MaterialTheme.typography.bodyLarge
    }
    val spacing = when {
        words.size <= 7 -> 6.sp
        words.size <= 10 -> 3.sp
        else -> 1.sp
    }
    // Ink goes on at once, as a brush puts it; a name said whole fades back together, a breath of it.
    val colors = key(name) {
        words.indices.map { i ->
            val lit = i < said
            animateColorAsState(if (lit) ink else faint, if (lit) snap() else tween(BEAT_MS * 2), label = "word").value
        }
    }
    val line = buildAnnotatedString {
        words.forEachIndexed { i, w -> withStyle(SpanStyle(color = colors[i])) { append(w) } }
    }
    Text(
        line,
        fontFamily = ReadingFont,
        style = style,
        letterSpacing = spacing,
        textAlign = TextAlign.Center,
        modifier = modifier.padding(horizontal = 24.dp).clearAndSetSemantics { },
    )
}

@Composable
private fun ToggleRow(title: String, hint: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        PaperSwitch(checked = checked, onCheckedChange = onChange)
    }
}

/** What it costs, what there is, and nothing to hurry anyone. Paying needs this yes, every time. */
@Composable
internal fun ExchangeDialog(
    state: ExchangeState,
    price: Int,
    /** All the credits there are; any of them pay. */
    have: Int?,
    onExchange: () -> Unit,
    onCredits: (() -> Unit)?,
    onDismiss: () -> Unit,
    /** What is exchanged, in its own words; the lotus's where not said. */
    title: String? = null,
    text: String? = null,
) {
    // Known too little, the service decides; known too little to pay, it is said at once.
    val short = state == ExchangeState.NotEnough || (state != ExchangeState.Failed && have != null && have < price)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title ?: stringResource(R.string.lotus_exchange_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text ?: stringResource(R.string.lotus_exchange_text, price))
                if (have != null) Text(stringResource(R.string.lotus_exchange_have, have), color = Lotus.colors.inkSoft)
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

/** One way of telling a name, drawn small on a slip of paper with its name under it; the one in use washed ochre. */
@Composable
private fun ModeTile(name: String, note: String?, chosen: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, picture: @Composable () -> Unit) {
    val tones = stageTones()
    val wash by animateFloatAsState(if (chosen) 1f else 0f, beat(), label = "chosen")
    Column(
        modifier
            .drawBehind { paintSlip(tones, size, wash) }
            .clip(RoundedCornerShape(14.dp))
            .selectable(selected = chosen, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 6.dp)) { picture() }
        Text(name, style = MaterialTheme.typography.labelLarge, color = if (chosen) Lotus.colors.ink else Lotus.colors.inkSoft)
        Text(note ?: "", style = MaterialTheme.typography.labelSmall, color = Lotus.colors.inkFaint, maxLines = 1)
    }
}

/** A row of the sheet: a painted picture and its words. */
@Composable
private fun SheetRow(picture: StagePicture, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { StageMark(picture) }
        Spacer(Modifier.width(8.dp))
        Text(label, color = Lotus.colors.ink)
    }
}
