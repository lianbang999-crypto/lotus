package org.foyue.lotus.feature.listen

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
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
import kotlinx.coroutines.withContext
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
    /** It stops when the recording that is on comes to its end. */
    val stopAtEnd: Boolean = false,
    val failed: Boolean = false,
    /** It failed for want of a network, and will go on by itself once the phone has one again. */
    val waiting: Boolean = false,
    val ended: Boolean = false,
    /** The round-the-clock channel is on, in this watch (0 晨朝 … 5 後夜); null while a series the user chose is. */
    val live: Int? = null,
) {
    val episode: ListenEpisode? get() = series?.episodes?.getOrNull(index)
    val hasNext: Boolean get() = series != null && live == null && index < series.episodes.lastIndex
    val hasPrevious: Boolean get() = series != null && live == null && index > 0
}

/**
 * About to play over mobile data: asked once a run, with how much of the recording is still to come over it
 * ([size], what [ListenCache] does not hold), or that it is all on the phone already ([kept]) and only what
 * follows it would come over mobile data.
 */
data class MeteredAsk(
    val series: ListenSeries,
    val index: Int,
    val startAtMs: Long,
    val size: Long,
    val live: LiveSchedule? = null,
    val kept: Boolean = false,
)

/** The speeds offered. */
val LISTEN_SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

/** The sleep timer's choices, in minutes. */
val LISTEN_SLEEP = listOf(15, 30, 60)

/** A place kept near the end of a recording is its start: the next time, it begins again. */
internal fun placeToKeep(positionMs: Long, durationMs: Long): Long =
    if (nearEnd(positionMs, durationMs)) 0 else positionMs.coerceAtLeast(0)

/** Within the last seconds of a recording: heard to its end. */
internal fun nearEnd(positionMs: Long, durationMs: Long): Boolean = durationMs > 0 && positionMs >= durationMs - NEAR_END_MS

/** Going back to a place, a few seconds before it, so the sentence is heard whole. */
/**
 * A failure that is only the network gone (a lift, a tunnel, a temple's thick walls): it is waited out. A
 * recording the server cannot give is not, nor anything else, as trying again would only fail again.
 */
internal fun waitsForNetwork(errorCode: Int): Boolean = errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
    errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
    errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED

/** Whether a network that came back [elapsedMs] after the recording stopped for want of one should take it up again. */
internal fun resumesAfter(elapsedMs: Long): Boolean = elapsedMs in 0..RESUME_WITHIN_MS

/** Ten minutes: later than that, a talk starting up by itself would come as a surprise rather than a help. */
internal const val RESUME_WITHIN_MS = 10 * 60_000L

internal fun resumeFrom(placeMs: Long): Long = (placeMs - RESUME_BACK_MS).coerceAtLeast(0)

private const val NEAR_END_MS = 5_000L
private const val RESUME_BACK_MS = 3_000L
private const val NETWORK_SETTLE_MS = 1_500L

/** How long after 蓮寶 starts a recording its own voice goes over it rather than stopping it. */
private const val ASKED_WINDOW_MS = 90_000L
private const val DUCKED = 0.2f
private const val KEEP_EVERY_TICKS = 15
private const val FADE_STEPS = 15
private const val FADE_STEP_MS = 1_000L

/** How many recordings of the channel are lined up after the one that is on. */
private const val LIVE_AHEAD = 8

/**
 * The one player of the 聽 tab, for the whole run of the app: it speaks to [ListenService], which
 * holds the real player and keeps playing with the screen off or the app in the background. Its
 * place in each series is kept in [Settings]. Listening is never counted as recitation: nothing
 * here touches `RecitationCounter`, and no totals or percentages are kept. The round-the-clock channel
 * ([playLive]) plays what its timetable says is on now; it keeps no place and moves none.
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

    /** The channel's timetable and what of it is lined up in the player, while it is on. */
    private var schedule: LiveSchedule? = null
    private var liveQueue: List<LiveSpot> = emptyList()

    /** When 蓮寶 last started a recording on the user's word, on the elapsed-time clock. */
    private var askedAt = Long.MIN_VALUE / 2
    private var ducked = false
    private var fading = false

    /** When the recording stopped for want of a network, on the elapsed-time clock; null while nothing waits. */
    private var waitingSince: Long? = null
    private var watchingNetwork = false

    /** Taking it up again asked about mobile data: the question that is open, should Wi-Fi make it needless. */
    private var resumeAsked: MeteredAsk? = null

    /** The one disc of the app, turning while something plays: the bar's small one and the player's large one are it. */
    internal val spin = DiscStage()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = sync(player)

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) onPlaying() else keepPlace()
            tick(isPlaying)
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // It stopped at the end of the recording as asked: once only, so the next play goes on as usual.
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                markHeard()
                keepPlace()
                setStopAtEnd(false)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val c = controller ?: return
            sync(c)
            when {
                // The channel cannot be skipped: the notification's or a headset's next or previous is let go,
                // and it is taken up again where the programme has got to.
                _state.value.live != null && reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> schedule?.let { scope.launch { tune(it) } }
                _state.value.live != null -> liveOn(c)
                else -> {
                    // Gone on to the next by itself: the one before was heard to its end.
                    if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && c.currentMediaItemIndex > 0) {
                        markHeard(c.getMediaItemAt(c.currentMediaItemIndex - 1).mediaId)
                    }
                    keepPlace()
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            // Only what was playing goes on again: a recording the user had stopped stays stopped.
            val waits = waitsForNetwork(error.errorCode) && controller?.playWhenReady == true
            waitingSince = if (waits) SystemClock.elapsedRealtime() else null
            _state.update { it.copy(failed = true, waiting = waits, playing = false, buffering = false) }
        }
    }

    /** Plays [index] of [series] from [startAtMs]; the rest of the series follows on its own. */
    fun play(series: ListenSeries, index: Int, startAtMs: Long = 0) {
        val episode = series.episodes.getOrNull(index) ?: return
        stopWaiting()
        if (!meteredAllowed && onMobileData()) {
            _metered.value = askFor(series, index, startAtMs, episode)
            return
        }
        scope.launch { start(series, index, startAtMs) }
    }

    fun meteredYes() {
        val ask = _metered.value ?: return
        _metered.value = null
        meteredAllowed = true
        if (ask.live != null) playLive(ask.live) else play(ask.series, ask.index, ask.startAtMs)
    }

    /** Tunes in to the round-the-clock channel: whatever [schedule] says is on at this moment, from where it has got to. */
    fun playLive(schedule: LiveSchedule) {
        val spot = schedule.at(System.currentTimeMillis()) ?: return
        stopWaiting()
        if (!meteredAllowed && onMobileData()) {
            _metered.value = askFor(spot.series, spot.index, spot.offsetMs, spot.episode, schedule)
            return
        }
        scope.launch { tune(schedule) }
    }

    private suspend fun tune(schedule: LiveSchedule) {
        val queue = schedule.from(System.currentTimeMillis(), LIVE_AHEAD)
        val first = queue.firstOrNull() ?: return
        val c = connect()
        if (c == null) {
            _state.update { it.copy(series = first.series, index = first.index, live = first.watch, failed = true) }
            return
        }
        // A series left for the channel keeps its place first; the channel itself keeps none.
        if (_state.value.live == null) keepPlace()
        val letters = script()
        this.schedule = schedule
        liveQueue = queue
        c.setMediaItems(queue.map { item(it.series, it.episode, letters, LIVE_RECORD) }, 0, first.offsetMs)
        _state.update {
            it.copy(
                series = first.series,
                index = first.index,
                live = first.watch,
                failed = false,
                ended = false,
                positionMs = first.offsetMs,
                durationMs = first.episode.dur * 1_000,
                speed = 1f,
            )
        }
        c.setPlaybackSpeed(1f)
        c.prepare()
        c.play()
    }

    /**
     * A recording of the channel has ended and the next begun. Within a watch the tape simply runs on, more
     * of it lined up when little is left; once the clock has gone into another watch, the channel is taken up
     * again from the timetable, as anyone tuning in then would find it.
     */
    private fun liveOn(c: MediaController) {
        val schedule = schedule ?: return
        val watch = watchOf(chinaHour(System.currentTimeMillis()))
        val last = liveQueue.lastOrNull() ?: return
        when {
            !sameLane(watch, last.watch) -> scope.launch { tune(schedule) }
            c.currentMediaItemIndex >= liveQueue.lastIndex - 1 -> scope.launch {
                val more = schedule.after(last, LIVE_AHEAD)
                val letters = script()
                if (controller === c && this@ListenPlayer.schedule === schedule && liveQueue.lastOrNull() === last) {
                    liveQueue = liveQueue + more
                    c.addMediaItems(more.map { item(it.series, it.episode, letters, LIVE_RECORD) })
                }
            }
        }
    }

    fun meteredNo() {
        _metered.value = null
        resumeAsked = null
    }

    /** The question about mobile data for [episode], saying only what would really come over it. */
    private fun askFor(series: ListenSeries, index: Int, startAtMs: Long, episode: ListenEpisode, live: LiveSchedule? = null): MeteredAsk {
        val toCome = runCatching { ListenCache.toCome(context, audioUrl(series.bucket, episode.key), episode.size) }.getOrDefault(episode.size)
        return MeteredAsk(series, index, startAtMs, toCome, live, kept = episode.size > 0 && toCome == 0L)
    }

    /**
     * On a metered network now. With no network at all Android calls it metered, but nothing would come over
     * mobile data then, and what [ListenCache] holds plays as it is, so there is nothing to ask.
     */
    private fun onMobileData(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return connectivity.activeNetwork != null && connectivity.isActiveNetworkMetered
    }

    private suspend fun start(series: ListenSeries, index: Int, startAtMs: Long) {
        val c = connect()
        if (c == null) {
            _state.update { it.copy(series = series, index = index, failed = true) }
            return
        }
        val same = _state.value.live == null && _state.value.series?.id == series.id && c.mediaItemCount == series.episodes.size
        schedule = null
        liveQueue = emptyList()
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
                live = null,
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

    /** A label's painting as it lies in the APK, read once, for the lock screen and the playing note. */
    private val artwork = HashMap<Label, ByteArray>()

    @SuppressLint("ResourceType")
    private fun artworkOf(record: RecordDesign): ByteArray? = artwork.getOrPut(record.label) {
        runCatching { context.resources.openRawResource(record.label.res).use { it.readBytes() } }.getOrNull() ?: return null
    }

    private fun item(series: ListenSeries, episode: ListenEpisode, letters: ScriptDisplay, record: RecordDesign = series.record()): MediaItem =
        MediaItem.Builder()
            .setMediaId(episode.key)
            .setUri(audioUrl(series.bucket, episode.key))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(letters(episode.title))
                    .setArtist(letters(series.title))
                    .setAlbumTitle(letters(series.title))
                    .apply { artworkOf(record)?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) } }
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
        watchNetwork()
        controller = c
        tick(c.isPlaying)
        return c
    }

    /**
     * The once-a-second look at where the recording has got to, only while it plays: paused or stopped,
     * the player's own events say all there is, and the phone is not woken each second for nothing.
     */
    private fun tick(playing: Boolean) {
        ticking?.cancel()
        ticking = null
        if (!playing) return
        ticking = scope.launch {
            var ticks = 0
            while (true) {
                delay(1_000)
                val now = controller ?: break
                sync(now)
                if (nearEnd(now.currentPosition, now.duration)) markHeard()
                if (++ticks % KEEP_EVERY_TICKS == 0 && now.isPlaying) keepPlace()
            }
        }
    }

    private fun sync(c: Player) {
        _state.update {
            if (it.series == null) return@update it
            if (it.live != null) {
                // The channel's recordings come from several series: what is on is read from its own line-up.
                val spot = liveQueue.getOrNull(c.currentMediaItemIndex)
                return@update it.copy(
                    series = spot?.series ?: it.series,
                    index = spot?.index ?: it.index,
                    live = watchOf(chinaHour(System.currentTimeMillis())),
                    playing = c.isPlaying,
                    buffering = c.playbackState == Player.STATE_BUFFERING,
                    positionMs = c.currentPosition.coerceAtLeast(0),
                    durationMs = c.duration.takeIf { d -> d > 0 } ?: spot?.let { s -> s.episode.dur * 1_000 } ?: it.durationMs,
                    speed = 1f,
                    ended = c.playbackState == Player.STATE_ENDED,
                    failed = it.failed && c.playerError != null,
                    waiting = it.waiting && it.failed && c.playerError != null,
                )
            }
            it.copy(
                index = c.currentMediaItemIndex.coerceIn(0, it.series.episodes.lastIndex),
                playing = c.isPlaying,
                buffering = c.playbackState == Player.STATE_BUFFERING,
                positionMs = c.currentPosition.coerceAtLeast(0),
                durationMs = c.duration.takeIf { d -> d > 0 } ?: it.durationMs,
                speed = c.playbackParameters.speed,
                ended = c.playbackState == Player.STATE_ENDED,
                failed = it.failed && c.playerError != null,
                waiting = it.waiting && it.failed && c.playerError != null,
            )
        }
    }

    /** The user has done something with the player: nothing goes on by itself behind it. */
    private fun stopWaiting() {
        // A hand on the player: what plays now is the user's own, and 蓮寶's voice stops it as any other.
        askedAt = Long.MIN_VALUE / 2
        waitingSince = null
        resumeAsked = null
        _state.update { if (it.waiting) it.copy(waiting = false) else it }
    }

    /** Hears, for the whole run, when the phone has a network again, so a recording stopped for want of one goes on. */
    private fun watchNetwork() {
        if (watchingNetwork) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        watchingNetwork = runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { networkBack() }
                }
            })
        }.isSuccess
    }

    private suspend fun networkBack() {
        val asked = resumeAsked
        if (asked != null) {
            // Back first on mobile data, which was asked about; Wi-Fi has come since: the question is needless now.
            delay(NETWORK_SETTLE_MS)
            when {
                // Answered meanwhile, either way: it is the user's now.
                _metered.value !== asked -> resumeAsked = null
                !onMobileData() -> {
                    _metered.value = null
                    resumeAsked = null
                    scope.launch { if (asked.live != null) tune(asked.live) else start(asked.series, asked.index, asked.startAtMs) }
                }
            }
            return
        }
        val since = waitingSince ?: return
        // A network just come up is often not yet carrying anything: a moment for it to settle.
        delay(NETWORK_SETTLE_MS)
        if (waitingSince != since) return
        val s = _state.value
        val series = s.series
        if (!s.waiting || series == null || !resumesAfter(SystemClock.elapsedRealtime() - since)) {
            stopWaiting()
            return
        }
        val live = schedule
        // Through the usual door, so a network that came back as mobile data is asked about as ever.
        if (s.live != null && live != null) playLive(live) else play(series, s.index, resumeFrom(s.positionMs))
        resumeAsked = _metered.value
    }

    private fun keepPlace() {
        val c = controller ?: return
        val s = _state.value
        if (s.live != null) return
        val series = s.series ?: return
        // The player's own item, since a move to the next recording may not have reached the state yet.
        val key = c.currentMediaItem?.mediaId ?: return
        val next = c.currentMediaItemIndex + 1
        // Heard to its end, the place is the next recording's start, where listening goes on.
        if (nearEnd(c.currentPosition, c.duration) && next < c.mediaItemCount) {
            val following = c.getMediaItemAt(next).mediaId
            scope.launch { settings.setListenPlace(series.id, following, 0) }
            return
        }
        val at = placeToKeep(c.currentPosition, c.duration)
        scope.launch { settings.setListenPlace(series.id, key, at) }
    }

    /** Recordings already marked this run, so a mark is written once. */
    private val marked = HashSet<String>()

    /**
     * The recording [key] (the one on, if null) was heard to its end: a pale mark by it in its series. The channel
     * marks nothing, as it keeps no place.
     */
    private fun markHeard(key: String? = null) {
        val c = controller ?: return
        val s = _state.value
        if (s.live != null) return
        val series = s.series ?: return
        val k = key ?: c.currentMediaItem?.mediaId ?: return
        if (!marked.add(series.id + "/" + k)) return
        scope.launch { settings.setListenHeard(series.id, k) }
    }

    fun toggle() {
        val c = controller ?: return
        stopWaiting()
        val live = schedule
        if (_state.value.live != null && live != null) {
            // The channel does not wait: stopped, it is taken up again at whatever is on by then.
            if (c.isPlaying) {
                c.pause()
                setSleep(null)
            } else {
                _state.update { it.copy(failed = false) }
                playLive(live)
            }
            return
        }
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

    /**
     * 蓮寶 plays this on the user's word ([series] from recording [index] at [startAtMs], or the channel when
     * [schedule] is given), and it has begun when this returns true. False: mobile data, and the usual question
     * now waits for the user. What it starts goes on under 蓮寶's voice for a little while, not instead of it.
     */
    suspend fun playAsked(series: ListenSeries?, index: Int, startAtMs: Long, schedule: LiveSchedule? = null): Boolean =
        withContext(Dispatchers.Main) {
            stopWaiting()
            if (!meteredAllowed && onMobileData()) {
                if (schedule != null) playLive(schedule) else if (series != null) play(series, index, startAtMs)
                return@withContext false
            }
            askedAt = SystemClock.elapsedRealtime()
            if (schedule != null) tune(schedule) else if (series != null) start(series, index, startAtMs)
            true
        }

    /** What plays was taken up by 蓮寶 on the user's word: its voice goes over it for a little while. */
    fun markAsked() {
        askedAt = SystemClock.elapsedRealtime()
    }

    /** As the user's own hand on the player would, for 蓮寶 asked to; on the main thread, as the player wants. */
    suspend fun <T> onPlayer(block: ListenPlayer.() -> T): T = withContext(Dispatchers.Main) { block() }

    /**
     * The app's own voice is starting. A recording 蓮寶 has just started on the user's word drops under it
     * and comes back up after; any other stops for it, as before ([makeWay]).
     */
    fun speakOver() {
        scope.launch {
            val c = controller?.takeIf { it.isPlaying } ?: return@launch
            if (SystemClock.elapsedRealtime() - askedAt < ASKED_WINDOW_MS) {
                ducked = true
                if (!fading) c.volume = DUCKED
            } else {
                c.pause()
            }
        }
    }

    /** The app's own voice has finished: a recording that went under it comes back up. */
    fun spoken() {
        scope.launch {
            if (!ducked) return@launch
            ducked = false
            if (!fading) controller?.volume = 1f
        }
    }

    fun seekTo(ms: Long) {
        if (_state.value.live != null) return
        val c = controller ?: return
        c.seekTo(ms.coerceAtLeast(0))
        sync(c)
    }

    fun seekBy(ms: Long) {
        if (_state.value.live != null) return
        val c = controller ?: return
        val end = c.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        c.seekTo((c.currentPosition + ms).coerceIn(0, end))
        sync(c)
    }

    fun next() {
        if (_state.value.live == null) controller?.seekToNextMediaItem()
    }

    fun previous() {
        if (_state.value.live == null) controller?.seekToPreviousMediaItem()
    }

    fun setSpeed(speed: Float) {
        if (_state.value.live != null) return
        controller?.setPlaybackSpeed(speed)
        _state.update { it.copy(speed = speed) }
        scope.launch { settings.setListenSpeed(speed) }
    }

    /**
     * Stops when the recording that is on comes to its end ([on]), or goes on through the series as usual. It
     * takes the place of a sleep timer, as either one is how it ends.
     */
    fun setStopAtEnd(on: Boolean) {
        val c = controller
        if (on) {
            sleeping?.cancel()
            c?.volume = 1f
        }
        _state.update { it.copy(stopAtEnd = on, sleepEnds = if (on) null else it.sleepEnds) }
        c?.sendCustomCommand(STOP_AT_END, Bundle().apply { putBoolean(STOP_AT_END_ON, on) })
    }

    /** Stops after [minutes], the last seconds fading out; null turns it off. */
    fun setSleep(minutes: Int?) {
        sleeping?.cancel()
        if (_state.value.stopAtEnd) setStopAtEnd(false)
        if (minutes == null) {
            _state.update { it.copy(sleepEnds = null) }
            return
        }
        val total = minutes * 60_000L
        _state.update { it.copy(sleepEnds = SystemClock.elapsedRealtime() + total) }
        sleeping = scope.launch {
            delay(total - FADE_STEPS * FADE_STEP_MS)
            val c = controller ?: return@launch
            fading = true
            try {
                for (step in FADE_STEPS downTo 1) {
                    c.volume = step.toFloat() / FADE_STEPS
                    delay(FADE_STEP_MS)
                }
                c.pause()
            } finally {
                fading = false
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
        schedule = null
        liveQueue = emptyList()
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
