package org.foyue.lotus.feature.pond

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.foyue.lotus.R
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.Decelerate
import org.foyue.lotus.ui.beat
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

/**
 * The game's one card (the user, 11-14: one design throughout): what is held on the pail, the masters' words, a
 * creature at the market. It grows out of [from], what was touched, in one movement over the page dimmed behind it,
 * and stands at the foot of the screen, whole at once; it goes back into [from] a little quicker, as a menu folds. A
 * tap on the dimmed page, a drag down once its words are at their top, or Back closes it, the last two following the
 * finger and settling back if let go short. [content] is drawn while it is [open] and while it closes, so a caller
 * keeps what it shows until it is gone. Under "remove animations" it is simply there and simply gone.
 */
@Composable
internal fun PondCard(open: Boolean, from: Offset, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val still = rememberAnimationsOff()
    val grow = remember { Animatable(0f) }
    val back = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val closeNow by rememberUpdatedState(onDismiss)
    LaunchedEffect(open) {
        if (open) {
            back.snapTo(0f)
            if (still) grow.snapTo(1f) else grow.animateTo(1f, tween(CARD_OPEN_MS, easing = Decelerate))
        } else {
            if (still) grow.snapTo(0f) else grow.animateTo(0f, tween(CARD_CLOSE_MS, easing = FastOutLinearInEasing))
        }
    }
    PredictiveBackHandler(enabled = open) { progress ->
        try {
            progress.collect { back.snapTo(it.progress) }
            closeNow()
        } catch (e: CancellationException) {
            scope.launch { back.animateTo(0f, beat()) }
            throw e
        }
    }
    if (!open && grow.value == 0f) return

    var drag by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(open) { if (open) drag = 0f }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val far = with(LocalDensity.current) { CARD_DRAG_CLOSE.dp.toPx() }
    // A drag down once its words are at their top draws the card down with the finger; let go far enough, or quickly,
    // and it closes, otherwise it settles back. Drawn up again, it comes up before the words scroll.
    val pull = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < 0f && drag > 0f) {
                    val used = maxOf(available.y, -drag)
                    drag += used
                    return Offset(0f, used)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y > 0f && source == NestedScrollSource.UserInput) {
                    drag += available.y
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (drag <= 0f) return Velocity.Zero
                if (drag > far || available.y > CARD_FLING_CLOSE) {
                    closeNow()
                } else {
                    animate(drag, 0f, animationSpec = beat()) { v, _ -> drag = v }
                }
                return available
            }
        }
    }
    val closeLabel = stringResource(R.string.pond_card_close)
    val open01 = grow.value
    val back01 = back.value
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = open01 * (1f - back01 * 0.5f) }
                .background(Color.Black.copy(alpha = CARD_SCRIM))
                .pointerInput(Unit) { detectTapGestures { closeNow() } }
                .semantics { contentDescription = closeLabel },
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = maxHeight * 0.92f)
                .onGloballyPositioned { bounds = it.boundsInRoot() }
                .graphicsLayer {
                    val s = (CARD_FROM + (1f - CARD_FROM) * open01) * (1f - back01 * 0.06f)
                    scaleX = s
                    scaleY = s
                    alpha = (open01 * 1.6f).coerceAtMost(1f)
                    translationY = drag + back01 * 20.dp.toPx()
                    transformOrigin = if (from.isSpecified && bounds.width > 0f && bounds.height > 0f) {
                        TransformOrigin((from.x - bounds.left) / bounds.width, (from.y - bounds.top) / bounds.height)
                    } else {
                        TransformOrigin(0.5f, 1f)
                    }
                }
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .nestedScroll(pull)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The grip a sheet has, saying it can be drawn down.
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(32.dp, 4.dp).clip(CircleShape).background(Lotus.colors.inkFaint.copy(alpha = 0.4f)))
            content()
        }
    }
}

/** The card's one movement out of what was touched (a beat and a half), and back into it in a beat. */
internal const val CARD_OPEN_MS = BEAT_MS * 3 / 2
private const val CARD_CLOSE_MS = BEAT_MS

/** How small a card is as it starts, how dark the page behind it, how far a drag down closes it. */
private const val CARD_FROM = 0.35f
private const val CARD_SCRIM = 0.32f
private const val CARD_DRAG_CLOSE = 96

/** A flick down at least this quick (px a second) closes the card however far it was drawn. */
private const val CARD_FLING_CLOSE = 1800f
