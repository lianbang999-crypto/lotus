package org.foyue.lotus.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus

/**
 * The microphone, the same in every box that offers it (the chat's and the journal's quick add). A tap starts or ends
 * listening. A press held for a moment listens as long as it is held and [onRelease] says whether to go on to send or
 * save: let go over the button, yes; drawn well off it, no, and the words stay in the box. TalkBack has the tap.
 */
@Composable
fun HoldToTalk(listening: Boolean, level: Float, onTap: () -> Unit, onHold: () -> Unit, onRelease: (keep: Boolean) -> Unit) {
    val tap by rememberUpdatedState(onTap)
    val hold by rememberUpdatedState(onHold)
    val release by rememberUpdatedState(onRelease)
    val haptic = LocalHapticFeedback.current
    val label = stringResource(if (listening) R.string.voice_stop_listening else R.string.voice_input)
    val off = with(LocalDensity.current) { 72.dp.toPx() }
    val ring = Lotus.colors.inkFaint
    val heard by rememberUpdatedState(level)
    Box(
        Modifier
            .size(48.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    var up: PointerInputChange? = null
                    val ended = withTimeoutOrNull(HOLD_MS) {
                        up = waitForUpOrCancellation()
                        true
                    } ?: false
                    if (ended) {
                        up?.let { it.consume(); tap() }
                        return@awaitEachGesture
                    }
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    hold()
                    var at = down.position
                    var stillHere = true
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        at = change.position
                        change.consume()
                        if (!change.pressed) break
                    }
                    if ((at - Offset(size.width / 2f, size.height / 2f)).getDistance() > off) stillHere = false
                    release(stillHere)
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = label
                role = Role.Button
                onClick { tap(); true }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(36.dp)
                // The voice as it comes: a ring that breathes with it, still when nothing is heard.
                .drawBehind {
                    if (listening && heard > 0f) drawCircle(ring.copy(alpha = 0.35f), radius = size.minDimension / 2f + 9.dp.toPx() * heard.coerceIn(0f, 1f))
                }
                .clip(CircleShape)
                .background(if (listening) Lotus.colors.accent else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(LotusIcons.Microphone, null, tint = if (listening) Lotus.colors.paper else Lotus.colors.inkSoft, modifier = Modifier.size(if (listening) 20.dp else 24.dp))
        }
    }
}

/** How long the microphone is pressed before it is a held take; a little quicker than the system's long press. */
private const val HOLD_MS = 300L
