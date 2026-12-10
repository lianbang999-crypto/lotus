package org.foyue.lotus.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.DictationText
import org.foyue.lotus.core.Ear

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

/** A box's dictation, as [rememberDictation] gives it. */
class Dictation(
    /** Listening, or making out what was said. */
    val listening: Boolean,
    /** The take is over and its words are on their way (a recorded take only). */
    val working: Boolean,
    /** How loud the voice is, 0 to 1. */
    val level: Float,
    /** Starts listening, or ends the take keeping what was said. */
    val toggle: () -> Unit,
    /** Ends the take here, the words so far staying in the box and no more coming; for when the box is sent. */
    val cancel: () -> Unit,
)

/**
 * Speaking instead of typing, the same in every box that offers it (the chat's and the journal's
 * quick add): a tap listens and the words come into the box after what is already there, as they
 * are heard or, where the phone cannot listen itself, once the speaker pauses ([Ear]); a second
 * tap ends the take. A take that hears nothing says so, unless the user ended it. What the user
 * types or deletes meanwhile stays theirs ([DictationText]). Leaving the app ends the take:
 * nothing listens in the background, and a recording not yet sent is not sent.
 */
@Composable
fun rememberDictation(text: () -> String, onText: (String) -> Unit): Dictation {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val ear = remember { Ear(context, scope, container::transcribe, container.recordingConsent::allowed, container.localVoice, container.listenPlayer::makeWay) }
    DisposableEffect(ear) { onDispose { ear.cancel() } }
    val microphone = rememberMicrophone()
    val current by rememberUpdatedState(text)
    val put by rememberUpdatedState(onText)
    var listening by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    val level by ear.level.collectAsState()
    val end = {
        ear.cancel()
        listening = false
        working = false
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (listening) end() }
    return Dictation(listening, working, level, toggle = {
        if (listening) {
            ended = true
            ear.stop()
        } else microphone {
            val box = DictationText(current())
            listening = true
            working = false
            ended = false
            ear.listen { h ->
                when (h) {
                    is Ear.Heard.Partial -> put(box.heard(h.text, current()))
                    Ear.Heard.Again -> {
                        put(box.restart(current()))
                        Toast.makeText(context, R.string.voice_say_again, Toast.LENGTH_SHORT).show()
                    }
                    Ear.Heard.Working -> working = true
                    is Ear.Heard.Final -> {
                        listening = false
                        working = false
                        put(box.heard(h.text, current()))
                        if (h.text.isBlank() && !ended) Toast.makeText(context, R.string.voice_not_heard, Toast.LENGTH_SHORT).show()
                    }
                    Ear.Heard.Declined -> {
                        listening = false
                        working = false
                        put(box.restart(current()))
                    }
                    is Ear.Heard.Failed -> {
                        listening = false
                        working = false
                        put(box.restart(current()))
                        Toast.makeText(context, if (h.offline) R.string.voice_offline else R.string.voice_unavailable, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }, cancel = end)
}
