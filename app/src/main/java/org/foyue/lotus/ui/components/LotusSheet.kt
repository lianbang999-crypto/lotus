package org.foyue.lotus.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.launch
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.Decelerate

/**
 * A sheet from the foot as Lifebear's are (its view sheet and date sheet, measured 11-28): square across the top with
 * no handle, up in a beat, decelerating, and back down quicker still, over a page dimmed a little. A tap on the page, a
 * drag down or Back lets it go; the drag follows the finger. Material's own sheet took twice as long to rise.
 * Under "remove animations" it is simply there and simply gone.
 */
@Composable
fun LotusSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val still = rememberAnimationsOff()
    val shown = remember { Animatable(if (still) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val dismiss by rememberUpdatedState(onDismiss)
    var closing by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(0) }
    var drag by remember { mutableFloatStateOf(0f) }
    fun close() {
        if (closing) return
        closing = true
        scope.launch {
            if (!still) shown.animateTo(0f, tween(SHEET_CLOSE_MS, easing = LinearOutSlowInEasing))
            dismiss()
        }
    }
    Dialog(onDismissRequest = ::close, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // The sheet moves itself and dims the page itself, so the window neither animates nor dims.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }
        // Begun once the window is up and the sheet measured: begun before, most of the way is gone by the first frame seen.
        LaunchedEffect(Unit) {
            if (still) return@LaunchedEffect
            while (height == 0) withFrameNanos { }
            withFrameNanos { }
            shown.animateTo(1f, tween(BEAT_MS, easing = Decelerate))
        }
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = shown.value }
                    .background(Color.Black.copy(alpha = SCRIM))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = ::close),
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .statusBarsPadding()
                    .fillMaxWidth()
                    .onSizeChanged { height = it.height }
                    .graphicsLayer { translationY = (1f - shown.value) * height + drag }
                    .background(MaterialTheme.colorScheme.background)
                    .draggable(
                        rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) },
                        Orientation.Vertical,
                        onDragStopped = { v ->
                            if (drag > height / 3f || v > FLING_DOWN) {
                                close()
                            } else {
                                launch { animate(drag, 0f, animationSpec = tween(SHEET_CLOSE_MS)) { x, _ -> drag = x } }
                            }
                        },
                    )
                    .navigationBarsPadding()
                    .imePadding(),
                content = content,
            )
        }
    }
}

/** Lifebear's sheets go down in about 120 ms. */
const val SHEET_CLOSE_MS = 120

private const val SCRIM = 0.4f

/** A throw down faster than this (px/s) lets the sheet go. */
private const val FLING_DOWN = 1200f
