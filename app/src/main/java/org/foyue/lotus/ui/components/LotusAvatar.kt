package org.foyue.lotus.ui.components

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings as SystemSettings
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.delay
import org.foyue.lotus.R
import org.foyue.lotus.ui.lotus.LotusCanvas
import org.foyue.lotus.ui.lotus.LotusStage
import org.foyue.lotus.ui.lotus.poseOf
import org.foyue.lotus.ui.theme.Lotus

/**
 * What 蓮寶 is doing, shown by the lotus child. The set follows nanoMuse's (itself
 * after Muse's): at rest, working, waiting for you, pleased, sorry. Sorry is a small
 * bow, not a wince: nothing here should feel like blame. Two more are moments, not
 * states: writing, as a change the user confirmed goes into the journal, and the
 * greeting, a small bow with smiling eyes, on the first open of the day (Muse's wave).
 * Listening is for the voice conversation, and for words spoken into the box.
 */
enum class LotusMood(@StringRes val label: Int) {
    Idle(R.string.lotus_mood_idle),
    Listening(R.string.lotus_mood_listening),
    Working(R.string.lotus_mood_working),
    Waiting(R.string.lotus_mood_waiting),
    Happy(R.string.lotus_mood_happy),
    Sorry(R.string.lotus_mood_sorry),
    Writing(R.string.lotus_mood_writing),
    Greeting(R.string.lotus_mood_greeting),
}

/**
 * The mood, by priority: a card waiting for the user's yes comes first, then the
 * moment a confirmed change is written, then an answer in progress, then the short
 * afterglow of the one that just ended.
 */
fun moodOf(pending: Int, working: Boolean, afterglow: LotusMood?, writing: Boolean = false): LotusMood = when {
    pending > 0 -> LotusMood.Waiting
    writing -> LotusMood.Writing
    working -> LotusMood.Working
    else -> afterglow ?: LotusMood.Idle
}

/** How an answer that just ended colours the afterglow. One the user stopped ends quietly. */
fun afterglowOf(ended: AnswerEnd): LotusMood? = when (ended) {
    AnswerEnd.Done -> LotusMood.Happy
    AnswerEnd.Failed -> LotusMood.Sorry
    AnswerEnd.Stopped -> null
}

enum class AnswerEnd { Done, Failed, Stopped }

private const val HAPPY_MS = 3_000L
private const val SORRY_MS = 4_000L
private const val WRITING_MS = 1_600L

/** How long the greeting lasts on the first open of the day. */
const val GREETING_MS = 2_400L

/**
 * The mood of a conversation. Nothing new is stored: [pending], [working] and
 * [written] (how many confirmed changes are done) come from the messages; only the
 * afterglow, set when [working] turns off, and the moment after a write are kept here.
 * [ended] says how the last answer finished, read at that moment.
 */
@Composable
fun rememberLotusMood(pending: Int, working: Boolean, written: Int = 0, ended: () -> AnswerEnd?): LotusMood {
    // A newly written change shows the brush for a moment; another one keeps it up.
    var shownWrites by remember { mutableIntStateOf(written) }
    LaunchedEffect(written) {
        if (written > shownWrites) delay(WRITING_MS)
        shownWrites = written
    }
    var afterglow by remember { mutableStateOf<LotusMood?>(null) }
    var wasWorking by remember { mutableStateOf(working) }
    LaunchedEffect(working) {
        if (working) {
            afterglow = null
        } else if (wasWorking) {
            afterglow = ended()?.let(::afterglowOf)
            afterglow?.let { delay(if (it == LotusMood.Sorry) SORRY_MS else HAPPY_MS) }
            afterglow = null
        }
        wasWorking = working
    }
    return moodOf(pending, working, afterglow, writing = written > shownWrites)
}

/** Longer than this, a sentence is a request and not a greeting, whatever words are in it. */
private const val MOMENT_WORDS = 10

private val PALMS_WORDS = listOf("阿彌陀佛", "阿弥陀佛", "合十", "頂禮", "顶礼", "隨喜", "随喜", "晚安", "早安")
private val THANKS_WORDS = listOf("謝謝", "谢谢", "感恩", "多謝", "多谢", "感謝", "感谢")

/**
 * What a short sentence of the user's own asks of 蓮寶 before any answer: 阿彌陀佛, 合十 or 晚安 is met with the
 * palms together, thanks with a glad face. Worked out on the phone from the words alone, in either script;
 * a longer sentence is a request, and gets none.
 */
fun momentOf(words: String): LotusMood? {
    val said = words.filter { it.isLetterOrDigit() }
    if (said.isEmpty() || said.length > MOMENT_WORDS) return null
    return when {
        PALMS_WORDS.any { it in said } -> LotusMood.Greeting
        THANKS_WORDS.any { it in said } -> LotusMood.Happy
        else -> null
    }
}

/**
 * The mood with what the user is doing this moment laid over it: a card waiting still comes first; then the
 * [moment] their last words asked for; and while they speak into the box and nothing else is going on, it listens.
 */
fun moodWith(mood: LotusMood, moment: LotusMood?, listening: Boolean): LotusMood = when {
    mood == LotusMood.Waiting -> mood
    moment != null -> moment
    listening && mood == LotusMood.Idle -> LotusMood.Listening
    else -> mood
}

/** Words said longer ago than this were said before the page was opened, and are not answered again. */
private const val MOMENT_FRESH_MS = 5_000L

/**
 * The moment the user's newest words ask for ([momentOf]), for as long as a greeting lasts. [id] is that
 * message's and [saidAt] when it was said: words already there when the page opens are not answered again.
 */
@Composable
fun rememberLotusMoment(id: String?, saidAt: Long, now: () -> Long, words: () -> String): LotusMood? {
    var moment by remember { mutableStateOf<LotusMood?>(null) }
    LaunchedEffect(id) {
        moment = if (id != null && now() - saidAt in 0..MOMENT_FRESH_MS) momentOf(words()) else null
        if (moment != null) delay(GREETING_MS)
        moment = null
    }
    return moment
}

/** Whether the system's "remove animations" is on, following the setting if it changes while the page lives. */
@Composable
internal fun rememberAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun off() = SystemSettings.Global.getFloat(resolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var still by remember { mutableStateOf(off()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                still = off()
            }
        }
        resolver.registerContentObserver(SystemSettings.Global.getUriFor(SystemSettings.Global.ANIMATOR_DURATION_SCALE), false, observer)
        still = off()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return still
}

/**
 * 蓮寶's face in [mood], sized by [modifier]: the same head as on its own page, drawn in code on the
 * master's skin, so that every mood is the one child. It blinks and glances, works and waits, and asks
 * for no frame in between. With [disc] it sits on a round ground that warms to lotus pink while it works
 * or waits. Under the system's "remove animations" it holds still.
 */
@Composable
fun LotusAvatar(mood: LotusMood, modifier: Modifier = Modifier, disc: Boolean = false) {
    val label = stringResource(mood.label)
    val stage = remember { LotusStage(frugal = true) }
    SideEffect { stage.show(poseOf(mood)) }
    val ground by animateColorAsState(
        when (mood) {
            LotusMood.Working, LotusMood.Waiting, LotusMood.Happy, LotusMood.Writing, LotusMood.Greeting, LotusMood.Listening -> Lotus.colors.lotusSoft
            else -> Lotus.colors.quiet
        },
        animationSpec = tween(400),
        label = "ground",
    )
    Box(
        modifier
            .semantics { stateDescription = label }
            .then(if (disc) Modifier.clip(CircleShape).background(ground) else Modifier),
    ) {
        LotusCanvas(stage, Modifier.fillMaxSize(), headOnly = true)
    }
}
