package org.foyue.lotus.ui.components

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings as SystemSettings
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.random.Random
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus

/**
 * What 蓮寶 is doing, shown by the lotus child. The set follows nanoMuse's (itself
 * after Muse's): at rest, working, waiting for you, pleased, sorry. Sorry is a small
 * bow, not a wince: nothing here should feel like blame. Two more are moments, not
 * states: writing, as a change the user confirmed goes into the journal, and the
 * greeting, palms together, on the first open of the day (Muse's wave).
 */
enum class LotusMood(@StringRes val label: Int) {
    Idle(R.string.lotus_mood_idle),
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

/** The still for a mood: one posed picture each (tools/art; drawn for 蓮寶, on transparency). */
@DrawableRes
private fun stillOf(mood: LotusMood): Int = when (mood) {
    LotusMood.Idle -> R.drawable.lotus_idle
    LotusMood.Working -> R.drawable.lotus_reading
    LotusMood.Waiting -> R.drawable.lotus_waiting
    LotusMood.Happy -> R.drawable.lotus_happy
    LotusMood.Sorry -> R.drawable.lotus_sorry
    LotusMood.Writing -> R.drawable.lotus_writing
    LotusMood.Greeting -> R.drawable.lotus_greeting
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
 * The lotus child in [mood], sized by [modifier]. It moves the way nanoMuse's face
 * does, only quieter: a slow breath at rest, a quicker one with a small bob while
 * working, a listening tilt while waiting, one soft pop when pleased and a small bow
 * when sorry. With [disc] it sits on a round ground that warms to lotus pink while
 * it works or waits. Under the system's "remove animations" it holds still.
 */
@Composable
fun LotusAvatar(mood: LotusMood, modifier: Modifier = Modifier, disc: Boolean = false) {
    val still = rememberAnimationsOff()
    val density = LocalDensity.current
    val label = stringResource(mood.label)

    val motion = rememberInfiniteTransition(label = "lotusMotion")
    val breath by motion.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = if (mood == LotusMood.Working) 800 else 2600, easing = FastOutSlowInEasing),
            RepeatMode.Reverse,
        ),
        label = "breath",
    )
    val tilt by motion.animateFloat(
        initialValue = -1f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "tilt",
    )
    val pop = remember { Animatable(1f) }
    val bow = remember { Animatable(0f) }
    LaunchedEffect(mood, still) {
        pop.snapTo(1f)
        bow.snapTo(0f)
        if (still) return@LaunchedEffect
        when (mood) {
            LotusMood.Happy -> {
                pop.animateTo(1.1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
                pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessLow))
            }
            // The greeting's bow is in the picture; the body only dips with it.
            LotusMood.Sorry, LotusMood.Greeting -> bow.animateTo(
                0f,
                keyframes {
                    durationMillis = 1200
                    1f at 350
                    1f at 750
                    0f at 1200
                },
            )
            else -> Unit
        }
    }

    val ground by animateColorAsState(
        when (mood) {
            LotusMood.Working, LotusMood.Waiting, LotusMood.Happy, LotusMood.Writing, LotusMood.Greeting -> Lotus.colors.lotusSoft
            else -> Lotus.colors.quiet
        },
        animationSpec = tween(400),
        label = "ground",
    )

    val b = if (still) 0f else breath
    val scale = when (mood) {
        LotusMood.Working -> 1f + 0.04f * b
        LotusMood.Happy -> pop.value
        else -> 1f + 0.02f * b
    }
    val bobPx = with(density) { (-2).dp.toPx() } * if (mood == LotusMood.Working) b else 0f
    val bowPx = with(density) { 3.dp.toPx() } * bow.value
    val rotation = when {
        still -> 0f
        mood == LotusMood.Waiting -> 4f * tilt
        else -> -4f * bow.value
    }

    Box(
        modifier
            .semantics { stateDescription = label }
            .then(if (disc) Modifier.clip(CircleShape).background(ground) else Modifier),
    ) {
        val pose = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // Pivot low, at the lotus seat, so a bow and a tilt read as the body moving.
                transformOrigin = TransformOrigin(0.5f, 0.85f)
                scaleX = scale
                scaleY = scale
                translationY = bobPx + bowPx
                rotationZ = rotation
            }
        PoseFade(stillOf(mood), still, pose)
        blinkOf(mood)?.let { Blink(it, still, pose) }
    }
}

/**
 * The same pose with the eyes shut, for a blink. Only the open-eyed poses have one; the
 * picture is drawn from its pose, so laying it over the pose closes the eyes and nothing else.
 */
@DrawableRes
private fun blinkOf(mood: LotusMood): Int? = when (mood) {
    LotusMood.Idle -> R.drawable.lotus_idle_blink
    LotusMood.Waiting -> R.drawable.lotus_waiting_blink
    else -> null
}

/** Shows [closed] over the pose for a blink every few seconds, now and then twice; never under [still]. */
@Composable
private fun Blink(@DrawableRes closed: Int, still: Boolean, modifier: Modifier) {
    var shut by remember { mutableStateOf(false) }
    LaunchedEffect(closed, still) {
        shut = false
        if (still) return@LaunchedEffect
        while (true) {
            delay(Random.nextLong(2_600, 5_200))
            repeat(if (Random.nextInt(5) == 0) 2 else 1) {
                shut = true
                delay(BLINK_MS)
                shut = false
                delay(BLINK_MS)
            }
        }
    }
    if (shut) Image(painterResource(closed), contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier)
}

private const val BLINK_MS = 130L

/**
 * Shows [target], fading a new picture in over the old one, which stays solid underneath:
 * 蓮寶's pictures share one outline, so a plain crossfade would leave a pale, see-through
 * frame between them. Under [still] it simply switches.
 */
@Composable
fun PoseFade(@DrawableRes target: Int, still: Boolean, modifier: Modifier, fadeMs: Int = 260) {
    var shown by remember { mutableIntStateOf(target) }
    var under by remember { mutableStateOf<Int?>(null) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(target, still) {
        if (target == shown) return@LaunchedEffect
        under = if (still) null else shown
        shown = target
        if (!still) {
            fade.snapTo(0f)
            fade.animateTo(1f, tween(fadeMs))
        }
        under = null
    }
    Box {
        under?.let { Image(painterResource(it), contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier) }
        Image(
            painterResource(shown),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alpha = if (under == null) 1f else fade.value,
            modifier = modifier,
        )
    }
}
