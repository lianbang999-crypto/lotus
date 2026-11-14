package org.foyue.lotus.feature.nianfo

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.foyue.lotus.R
import kotlin.math.min

/**
 * A sitting given a length, for those who recite by the incense stick rather than by number: one soft
 * bell when it is over, and nothing kept or counted. It lives with the app, so the bell comes on time
 * whatever page is open or whether the screen is on; the counter's page ends it when it is left.
 */
class SittingTimer(private val scope: CoroutineScope, private val ring: suspend () -> Unit, private val now: () -> Long = System::currentTimeMillis) {
    private val _endsAt = MutableStateFlow<Long?>(null)

    /** When the sitting running now ends, as the wall clock has it; null when none is running. */
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()

    private val _length = MutableStateFlow<Long?>(null)

    /** How long the sitting running now was given, in milliseconds, so its incense can be drawn burning down. */
    val length: StateFlow<Long?> = _length.asStateFlow()

    private val _rung = MutableStateFlow(0)

    /** How many sittings have run their length since the app started, so a page can tell one has just ended. */
    val rung: StateFlow<Int> = _rung.asStateFlow()

    private var job: Job? = null

    fun start(minutes: Int) {
        require(minutes > 0)
        cancel()
        val end = now() + minutes * 60_000L
        _length.value = minutes * 60_000L
        _endsAt.value = end
        job = scope.launch {
            // Read against the wall clock in short steps, so that a phone that slept a while still rings on time.
            while (now() < end) delay(min(STEP_MS, end - now()))
            _endsAt.value = null
            _length.value = null
            _rung.value++
            ring()
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        _endsAt.value = null
        _length.value = null
    }

    companion object {
        private const val STEP_MS = 1_000L

        /** The three sticks the counter's censer offers, short, middling and long: an incense stick is about half an hour. */
        val STICKS = listOf(15, 30, 60)

        /** Whole minutes left, never 0 while any time is: "還有 1 分" until the bell. */
        fun minutesLeft(endsAt: Long, now: Long): Int = ((endsAt - now + 59_999L) / 60_000L).toInt().coerceAtLeast(1)
    }
}

/** The bell ringing now, held until it has rung out: a player no one holds is collected and falls silent mid-ring. */
private var ringing: MediaPlayer? = null

/**
 * The 引磬 struck once, and a slow pulse in the hand for one who has the sound low or the phone in a pocket. A phone
 * set to silent or vibrate, as in a hall or in company, is not made to sound: the pulse alone says the time is up,
 * whatever the 震動 switch, as the sitting asked for a sign.
 */
internal fun ringBell(context: Context, vibrate: Boolean) {
    val app = context.applicationContext
    val audio = app.getSystemService(android.media.AudioManager::class.java)
    val quiet = audio.ringerMode != android.media.AudioManager.RINGER_MODE_NORMAL
    if (!quiet) runCatching {
        val player = MediaPlayer.create(
            app,
            R.raw.bell,
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            audio.generateAudioSessionId(),
        ) ?: return@runCatching
        synchronized(BELL_LOCK) {
            ringing?.release()
            ringing = player
        }
        player.setOnCompletionListener { done ->
            synchronized(BELL_LOCK) { if (ringing === done) ringing = null }
            done.release()
        }
        player.start()
    }
    if (vibrate || quiet) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) app.getSystemService(VibratorManager::class.java).defaultVibrator
            else @Suppress("DEPRECATION") app.getSystemService(Vibrator::class.java)
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 140, 260, 140), -1))
        }
    }
}

private val BELL_LOCK = Any()
