package org.foyue.lotus.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.foyue.lotus.R
import org.foyue.lotus.data.Chant

/**
 * Plays a 東林佛號 over and over for reciting along. It is only sound: nothing here counts,
 * and the counter never hears it. It gives way to a call or another app's sound and does not
 * start again by itself; the user starts it again when they are ready.
 */
class ChantPlayer(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)
    private var player: MediaPlayer? = null
    private var playing: Chant? = null
    private var volume = 0.6f

    private val _now = MutableStateFlow<Chant?>(null)

    /** The chant playing now, or null. */
    val now: StateFlow<Chant?> = _now.asStateFlow()

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    private val onFocus = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> stop()
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> player?.setVolume(volume * 0.3f, volume * 0.3f)
            AudioManager.AUDIOFOCUS_GAIN -> player?.setVolume(volume, volume)
        }
    }

    private val focus: AudioFocusRequest? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes).setOnAudioFocusChangeListener(onFocus).build()
    } else {
        null
    }

    fun play(chant: Chant, volume: Float) {
        if (playing == chant && player != null) return setVolume(volume)
        stop()
        val granted = if (focus != null) audio.requestAudioFocus(focus) else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(onFocus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
        }
        if (granted != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        val p = MediaPlayer.create(app, chant.sound(), attributes, audio.generateAudioSessionId()) ?: return
        this.volume = volume
        p.isLooping = true
        p.setVolume(volume, volume)
        p.start()
        player = p
        playing = chant
        _now.value = chant
    }

    fun setVolume(volume: Float) {
        this.volume = volume
        player?.setVolume(volume, volume)
    }

    fun stop() {
        player?.run { runCatching { stop() }; release() }
        player = null
        playing = null
        _now.value = null
        if (focus != null) audio.abandonAudioFocusRequest(focus) else {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(onFocus)
        }
    }

    private fun Chant.sound(): Int = when (this) {
        Chant.Standard -> R.raw.donglin_standard
        Chant.Together -> R.raw.donglin_together
    }
}
