package org.foyue.lotus.feature.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.Lifecycle
import org.foyue.lotus.R
import org.foyue.lotus.core.Listener
import org.foyue.lotus.core.Speaker
import org.foyue.lotus.data.MessageStatus
import org.foyue.lotus.ui.components.LotusAvatar
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.theme.Lotus

/**
 * Runs [action] once the microphone may be used, asking the first time. A refusal does
 * nothing more: the box is still there to type in.
 */
@Composable
fun rememberMicrophone(): (action: () -> Unit) -> Unit {
    val context = LocalContext.current
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) then?.invoke()
        then = null
    }
    return { action ->
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) action()
        else {
            then = action
            ask.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}

/** Where the voice conversation stands. */
private enum class Phase { Listening, Thinking, Speaking, Card, Idle, Failed }

/**
 * The voice conversation (a long press on the microphone), as the first step of
 * `docs/MEMORY-VOICE.md`: in place of the box, 蓮寶, one line of what is heard or said, and an
 * end button. It listens, sends when the speaker pauses, reads the answer aloud sentence by
 * sentence while it streams, then listens again. A tap while 蓮寶 speaks stops it and listens;
 * a tap while idle listens again; it never listens on its own after a silence. A card is read out
 * and waits on screen for a tap: speaking never confirms a change. Leaving the app ends it.
 */
@Composable
fun VoiceBar(
    listener: Listener,
    speaker: Speaker,
    mood: LotusMood,
    messages: List<MessageUi>,
    streaming: Boolean,
    onSay: (String) -> Unit,
    onStopAnswer: () -> Unit,
    onEnd: () -> Unit,
) {
    var phase by remember { mutableStateOf(Phase.Listening) }
    var heard by remember { mutableStateOf("") }
    // Where this turn's messages begin, and how much of each answer has been read out.
    var turnStart by remember { mutableIntStateOf(messages.size) }
    val read = remember { mutableStateMapOf<String, Int>() }
    val announced = remember { mutableStateMapOf<String, Boolean>() }
    var turn by remember { mutableIntStateOf(0) }
    val speakingId by speaker.speaking.collectAsState()
    val latest by rememberUpdatedState(messages)

    fun listen() {
        speaker.stop()
        heard = ""
        phase = Phase.Listening
        listener.listen { h ->
            when (h) {
                is Listener.Heard.Partial -> heard = h.text
                is Listener.Heard.Final -> if (h.text.isBlank()) phase = Phase.Idle else {
                    heard = h.text
                    turn += 1
                    turnStart = latest.size
                    read.clear()
                    announced.clear()
                    phase = Phase.Thinking
                    onSay(h.text)
                }
                Listener.Heard.Failed -> phase = Phase.Failed
            }
        }
    }

    LaunchedEffect(Unit) { listen() }
    DisposableEffect(Unit) {
        onDispose {
            listener.cancel()
            speaker.stop()
        }
    }
    // Not in the background: leaving the app ends the conversation.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { onEnd() }

    val cardLine = stringResource(R.string.voice_card)
    val voiceId = "voice-$turn"
    val answers = messages.drop(turnStart).filter { !it.fromUser }
    // Read each answer of this turn as it streams, and each card once.
    LaunchedEffect(answers, phase) {
        if (phase != Phase.Thinking && phase != Phase.Speaking && phase != Phase.Card) return@LaunchedEffect
        answers.forEach { m ->
            val spoken = AnswerFormat.spoken(m.text)
            val (parts, next) = Speaker.sentences(spoken, read[m.id] ?: 0, done = m.status != MessageStatus.Streaming)
            if (parts.isNotEmpty()) {
                speaker.append(voiceId, parts)
                phase = Phase.Speaking
            }
            read[m.id] = next
            m.calls.filter { it.state == CallState.Pending && it.preview != null && announced[it.id] != true }.forEach { c ->
                announced[c.id] = true
                speaker.append(voiceId, listOf(cardLine.format(c.preview!!.title)))
                phase = Phase.Card
            }
        }
    }
    // The turn is over once the answer is in, no card waits and nothing is left to read: listen again.
    val pending = answers.any { m -> m.calls.any { it.state == CallState.Pending } }
    val answered = answers.isNotEmpty() && messages.lastOrNull()?.fromUser == false
    LaunchedEffect(phase, streaming, pending, speakingId, answered) {
        if (phase in setOf(Phase.Thinking, Phase.Speaking, Phase.Card) && answered && !streaming && !pending && speakingId == null) listen()
    }

    val line = when (phase) {
        Phase.Listening -> heard.ifEmpty { stringResource(R.string.voice_listening) }
        Phase.Thinking -> heard
        Phase.Speaking -> stringResource(R.string.voice_speaking)
        Phase.Card -> stringResource(R.string.voice_waiting_card)
        Phase.Idle -> stringResource(R.string.voice_idle)
        Phase.Failed -> stringResource(R.string.voice_failed)
    }
    val tap = stringResource(
        when (phase) {
            Phase.Listening -> R.string.voice_tap_done
            Phase.Thinking -> R.string.chat_stop
            else -> R.string.voice_tap_speak
        },
    )
    Row(
        Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .navigationBarsPadding()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClickLabel = tap) {
                when (phase) {
                    // Done speaking: what was heard is sent; nothing heard yet, it simply stops.
                    Phase.Listening -> if (heard.isEmpty()) { listener.cancel(); phase = Phase.Idle } else listener.stop()
                    Phase.Thinking -> { onStopAnswer(); phase = Phase.Idle }
                    Phase.Card -> {}
                    else -> listen()
                }
            }
            .heightIn(min = 56.dp)
            .padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LotusAvatar(if (phase == Phase.Listening) LotusMood.Idle else mood, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(
                line,
                style = MaterialTheme.typography.bodyLarge,
                color = if (phase == Phase.Listening && heard.isNotEmpty() || phase == Phase.Thinking) Lotus.colors.ink else Lotus.colors.inkSoft,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        IconButton(
            onClick = onEnd,
            modifier = Modifier.size(44.dp).clip(CircleShape).background(Lotus.colors.accent),
        ) {
            Icon(LotusIcons.Close, stringResource(R.string.voice_end), tint = Lotus.colors.paper)
        }
    }
}

