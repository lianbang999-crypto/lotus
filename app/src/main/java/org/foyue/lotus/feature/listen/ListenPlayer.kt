package org.foyue.lotus.feature.listen

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.data.Settings
import java.util.concurrent.ExecutionException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** What is on: nothing, while [series] is null. */
data class ListenState(
    val series: ListenSeries? = null,
    val index: Int = 0,
    val playing: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
    /** When the sleep timer ends, on the elapsed-time clock; null while it is off. */
    val sleepEnds: Long? = null,
    val failed: Boolean = false,
    val ended: Boolean = false,
) {
    val episode: ListenEpisode? get() = series?.episodes?.getOrNull(index)
    val hasNext: Boolean get() = series != null && index < series.episodes.lastIndex
    val hasPrevious: Boolean get() = series != null && index > 0
}

/** About to play over mobile data: asked once a run, with how much the recording is. */
data class MeteredAsk(val series: ListenSeries, val index: Int, val startAtMs: Long, val size: Long)

/** The speeds offered. */
val LISTEN_SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/** The sleep timer's choices, in minutes. */
val LISTEN_SLEEP = listOf(15, 30, 60)

/** A place kept near the end of a recording is its start: the next time, it begins again. */
internal fun placeToKeep(positionMs: Long, durationMs: Long): Long =
    if (durationMs > 0 && positionMs >= durationMs - NEAR_END_MS) 0 else positionMs.coerceAtLeast(0)

/** Going back to a place, a few seconds before it, so the sentence is heard whole. */
internal fun resumeFrom(placeMs: Long): Long = (placeMs - RESUME_BACK_MS).coerceAtLeast(0)

private const val NEAR_END_MS = 5_000L
private const val RESUME_BACK_MS = 3_000L
private const val KEEP_EVERY_TICKS = 15
private const val FADE_STEPS = 15
private const val FADE_STEP_MS = 1_000L

/**
 * The one player of the 聽 tab, for the whole run of the app: it speaks to [ListenService], which
 * holds the real player and keeps playing with the screen off or the app in the background. Its
 * place in each series is kept in [Settings]. Listening is never counted as recitation: nothing
 * here touches `RecitationCounter`, and no totals or percentages are kept.
 */
class ListenPlayer(
    private val context: Context,
    private val settings: Settings,
    private val script: suspend () -> ScriptDisplay,
    /** A recording has begun, from here, the notification or a headset: the app's own voice stops for it. */
    private val onPlaying: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(ListenState())
    val state: StateFlow<ListenState> = _state.asStateFlow()

    private val _metered = MutableStateFlow<MeteredAsk?>(null)
    val metered: StateFlow<MeteredAsk?> = _metered.asStateFlow()
    private var meteredAllowed = false

    private var controller: MediaController? = null
    private var ticking: Job? = null
    private var sleeping: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) onPlaying() else keepPlace()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            sync(controller ?: return)
            keepPlace()
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update { it.copy(failed = true, playing = false, buffering = false) }
        }
    }

    /** Plays [index] of [series] from [startAtMs]; the rest of the series follows on its own. */
    fun play(series: ListenSeries, index: Int, startAtMs: Long = 0) {
        val episode = series.episodes.getOrNull(index) ?: return
        if (!meteredAllowed && onMobileData()) {
            _metered.value = MeteredAsk(series, index, startAtMs, episode.size)
            return
        }
        scope.launch { start(series, index, startAtMs) }
    }

    fun meteredYes() {
        val ask = _metered.value ?: return
        _metered.value = null
        meteredAllowed = true
        play(ask.series, ask.index, ask.startAtMs)
    }

    fun meteredNo() {
        _metered.value = null
    }

    private fun onMobileData(): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.isActiveNetworkMetered == true

    private suspend fun start(series: ListenSeries, index: Int, startAtMs: Long) {
        val c = connect()
        if (c == null) {
            _state.update { it.copy(series = series, index = index, failed = true) }
            return
        }
        val same = _state.value.series?.id == series.id && c.mediaItemCount == series.episodes.size
        if (same) {
            c.seekTo(index, startAtMs)
        } else {
            val letters = script()
            c.setMediaItems(series.episodes.map { item(series, it, letters) }, index, startAtMs)
        }
        _state.update {
            it.copy(
                series = series,
                index = index,
                failed = false,
                ended = false,
                positionMs = startAtMs,
                durationMs = series.episodes[index].dur * 1_000,
            )
        }
        c.setPlaybackSpeed(settings.listenMemory.first().speed)
        c.prepare()
        c.play()
    }

    private fun item(series: ListenSeries, episode: ListenEpisode, letters: ScriptDisplay): MediaItem =
        MediaItem.Builder()
            .setMediaId(episode.key)
            .setUri(audioUrl(series.bucket, episode.key))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(letters(episode.title))
                    .setArtist(letters(series.title))
                    .setAlbumTitle(letters(series.title))
                    .build(),
            )
            .build()

    private suspend fun connect(): MediaController? {
        controller?.takeIf { it.isConnected }?.let { return it }
        val token = SessionToken(context, ComponentName(context, ListenService::class.java))
        val building = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) = gone()
            })
            .buildAsync()
        val c = runCatching { building.settled(context) }.getOrNull() ?: return null
        c.addListener(listener)
        controller = c
        ticking?.cancel()
        ticking = scope.launch {
            var ticks = 0
            while (true) {
                delay(1_000)
                val now = controller ?: break
                sync(now)
                if (++ticks % KEEP_EVERY_TICKS == 0 && now.isPlaying) keepPlace()
            }
        }
        return c
    }

    private fun sync(c: Player) {
        _state.update {
            if (it.series == null) return@update it
            it.copy(
                index = c.currentMediaItemIndex.coerceIn(0, it.series.episodes.lastIndex),
                playing = c.isPlaying,
                buffering = c.playbackState == Player.STATE_BUFFERING,
                positionMs = c.currentPosition.coerceAtLeast(0),
                durationMs = c.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                speed = c.playbackParameters.speed,
                ended = c.playbackState == Player.STATE_ENDED,
                failed = it.failed && c.playerError != null,
            )
        }
    }

    private fun keepPlace() {
        val c = controller ?: return
        val s = _state.value
        val series = s.series ?: return
        // The player's own item, since a move to the next recording may not have reached the state yet.
        val key = c.currentMediaItem?.mediaId ?: return
        val at = placeToKeep(c.currentPosition, c.duration)
        scope.launch { settings.setListenPlace(series.id, key, at) }
    }

    fun toggle() {
        val c = controller ?: return
        when {
            c.isPlaying -> {
                c.pause()
                setSleep(null)
            }
            c.playbackState == Player.STATE_ENDED -> {
                c.seekTo(0)
                c.play()
            }
            c.playbackState == Player.STATE_IDLE -> {
                _state.update { it.copy(failed = false) }
                c.prepare()
                c.play()
            }
            else -> c.play()
        }
    }

    /**
     * The app's own voice or microphone is starting, neither of which takes audio focus: the
     * recording stops for it, or the phone would hear itself. Going on is left to the user.
     */
    fun makeWay() {
        scope.launch { controller?.takeIf { it.isPlaying }?.pause() }
    }

    fun seekTo(ms: Long) {
        val c = controller ?: return
        c.seekTo(ms.coerceAtLeast(0))
        sync(c)
    }

    fun seekBy(ms: Long) {
        val c = controller ?: return
        val end = c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        c.seekTo((c.currentPosition + ms).coerceIn(0, end))
        sync(c)
    }

    fun next() {
        controller?.seekToNextMediaItem()
    }

    fun previous() {
        controller?.seekToPreviousMediaItem()
    }

    fun setSpeed(speed: Float) {
        controller?.setPlaybackSpeed(speed)
        _state.update { it.copy(speed = speed) }
        scope.launch { settings.setListenSpeed(speed) }
    }

    /** Stops after [minutes], the last seconds fading out; null turns it off. */
    fun setSleep(minutes: Int?) {
        sleeping?.cancel()
        if (minutes == null) {
            _state.update { it.copy(sleepEnds = null) }
            return
        }
        val total = minutes * 60_000L
        _state.update { it.copy(sleepEnds = SystemClock.elapsedRealtime() + total) }
        sleeping = scope.launch {
            delay(total - FADE_STEPS * FADE_STEP_MS)
            val c = controller ?: return@launch
            try {
                for (step in FADE_STEPS downTo 1) {
                    c.volume = step.toFloat() / FADE_STEPS
                    delay(FADE_STEP_MS)
                }
                c.pause()
            } finally {
                c.volume = 1f
                _state.update { it.copy(sleepEnds = null) }
            }
        }
    }

    /** Ends it: the place is kept, the notification goes, and the service with it. */
    fun close() {
        val c = controller
        if (c != null) {
            keepPlace()
            c.stop()
            c.clearMediaItems()
            c.release()
            context.stopService(Intent(context, ListenService::class.java))
        }
        gone()
    }

    private fun gone() {
        sleeping?.cancel()
        ticking?.cancel()
        controller = null
        _state.value = ListenState()
    }
}

/** A controller, once it has joined the service. */
private suspend fun <T> ListenableFuture<T>.settled(context: Context): T = suspendCancellableCoroutine { waiting ->
    addListener(
        {
            try {
                waiting.resume(get())
            } catch (e: ExecutionException) {
                waiting.resumeWithException(e.cause ?: e)
            }
        },
        ContextCompat.getMainExecutor(context),
    )
    waiting.invokeOnCancellation { cancel(false) }
}
