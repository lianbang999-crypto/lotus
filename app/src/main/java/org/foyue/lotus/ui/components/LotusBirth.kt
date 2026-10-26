package org.foyue.lotus.ui.components

import android.provider.Settings as SystemSettings
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.foyue.lotus.R

/**
 * The lotus birth, in the pure land's way: a bud on the water opens, 蓮寶 looks out, then
 * greets palms together. Each picture and how long it holds.
 */
private val BIRTH: List<Pair<Int, Long>> = listOf(
    R.drawable.lotus_birth_bud to 1_000L,
    R.drawable.lotus_birth_open to 1_100L,
    R.drawable.lotus_greeting to 1_500L,
)

/** How long the whole birth takes, for whoever waits on it. */
val BIRTH_MS: Long = BIRTH.sumOf { it.second }

/**
 * 蓮寶's first appearance, once, on the first open of the app (Muse hatches its
 * character the same way). The bud rises from the water and the pictures follow one
 * another; a tap skips to the end. Under the system's "remove animations" only the
 * greeting is shown, briefly. Calls [onDone] when finished or skipped.
 */
@Composable
fun LotusBirth(modifier: Modifier = Modifier, onDone: () -> Unit) {
    val context = LocalContext.current
    val still = remember {
        SystemSettings.Global.getFloat(context.contentResolver, SystemSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val density = LocalDensity.current
    val done by rememberUpdatedState(onDone)
    var step by remember { mutableIntStateOf(if (still) BIRTH.lastIndex else 0) }
    val rise = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!still) rise.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
        while (step < BIRTH.lastIndex) {
            delay(BIRTH[step].second)
            step++
        }
        delay(BIRTH.last().second)
        done()
    }
    val description = stringResource(R.string.lotus_birth)
    val skip = stringResource(R.string.lotus_birth_skip)
    @DrawableRes val picture = BIRTH[step].first
    Box(
        modifier
            .semantics { contentDescription = description }
            .clickable(onClickLabel = skip, role = Role.Button) { done() },
    ) {
        PoseFade(
            picture,
            still,
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // The bud comes up out of the water, settling as it arrives.
                    transformOrigin = TransformOrigin(0.5f, 0.85f)
                    alpha = rise.value
                    translationY = with(density) { 14.dp.toPx() } * (1f - rise.value)
                    val s = 0.94f + 0.06f * rise.value
                    scaleX = s
                    scaleY = s
                },
            fadeMs = 420,
        )
    }
}
