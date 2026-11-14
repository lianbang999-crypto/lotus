package org.foyue.lotus.feature.pond

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R

/**
 * The 佛號 sung for the fish while the 放生池 is open: as 大安法師 says to recite for them as they are let go, so that
 * they hear the name. It is one sound that goes on, never a sound for a tap, so the name is never made a game's
 * chime; the water's drops lie softly under it. It is not recitation and nothing of it is kept or counted.
 *
 * The pond, its market and its map hold it together ([hold]), so it runs on as one walks among them and fades only once
 * none of them is on screen. 聽 speaks first: while a recording plays, the chant does not start, and one starting takes
 * the sound from it (audio focus). The loops are cut from whole sung cycles by `tools/sound/chant_loop.py`.
 */
enum class Chant(val key: String, @RawRes val raw: Int, val label: Int) {
    Amituofo("amituofo", R.raw.chant_amituofo, R.string.pond_chant_amituofo),
    Guanyin("guanyin", R.raw.chant_guanyin, R.string.pond_chant_guanyin);

    val other: Chant get() = if (this == Amituofo) Guanyin else Amituofo

    companion object {
        fun of(key: String?): Chant = entries.firstOrNull { it.key == key } ?: Amituofo
    }
}

class PondChant(private val context: Context, private val listening: () -> Boolean) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: ExoPlayer? = null
    private var loaded: Chant? = null
    private var holders = 0
    private var wanted: Chant? = null
    private var work: Job? = null

    /** A page of the pond is on screen and asks for [chant] (null: the sound is off). */
    fun hold(chant: Chant?) {
        holders++
        wanted = chant
        settle()
    }

    /** That page has gone. The others may still be holding it; if none is, it fades after a breath. */
    fun release() {
        holders = (holders - 1).coerceAtLeast(0)
        settle()
    }

    /** The sound turned on or off, or the other name chosen, on a page that is holding it. */
    fun want(chant: Chant?) {
        wanted = chant
        settle()
    }

    private fun settle() {
        work?.cancel()
        work = scope.launch {
            val chant = wanted
            if (holders == 0 || chant == null) {
                // Going from one of the pond's pages to another leaves it held for a moment only.
                if (holders == 0) delay(GRACE_MS)
                fadeTo(0f, FADE_OUT_MS)
                player?.pause()
                if (holders == 0) {
                    delay(LET_GO_MS)
                    player?.release()
                    player = null
                    loaded = null
                }
                return@launch
            }
            if (listening()) return@launch
            val p = player ?: build().also { player = it }
            if (loaded != chant) {
                if (p.isPlaying) fadeTo(0f, FADE_OUT_MS)
                p.setMediaItem(MediaItem.fromUri(uriOf(chant.raw)))
                p.prepare()
                p.volume = 0f
                loaded = chant
            }
            p.play()
            fadeTo(VOLUME, FADE_IN_MS)
        }
    }

    private suspend fun fadeTo(target: Float, ms: Long) {
        val p = player ?: return
        val from = p.volume
        val steps = (ms / STEP_MS).toInt().coerceAtLeast(1)
        for (i in 1..steps) {
            p.volume = from + (target - from) * i / steps
            delay(STEP_MS)
        }
    }

    private fun build(): ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_GAME).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply { repeatMode = Player.REPEAT_MODE_ONE }

    private fun uriOf(@RawRes id: Int): Uri =
        Uri.Builder().scheme(ContentResolver.SCHEME_ANDROID_RESOURCE).authority(context.packageName).path(id.toString()).build()

    private companion object {
        /** Under the drops, never over them or over anyone nearby. */
        const val VOLUME = 0.5f
        const val FADE_IN_MS = 1800L
        const val FADE_OUT_MS = 700L
        const val STEP_MS = 40L
        const val GRACE_MS = 900L
        /** How long a paused chant is kept ready before it is let go. */
        const val LET_GO_MS = 30_000L
    }
}

/** What the pond asks for: nothing with the sound off; by the 七寶池 only 阿彌陀佛, where all who hear its birds 念佛、念法、念僧. */
internal fun chantOf(s: org.foyue.lotus.data.PondSettings?): Chant? {
    if (s == null || !s.sound) return null
    val place = Place.of(s.place).takeIf { it.open(s.day.released) } ?: Place.Pond
    return if (place == Place.Jewel) Chant.Amituofo else Chant.of(s.chant)
}

/** A page of the 放生池 holds the chant while it is on screen and resumed. */
@Composable
internal fun HoldChant() {
    val c = LocalAppContainer.current
    val pond = c.pondChant
    val settings by c.settings.pond.collectAsStateWithLifecycle(initialValue = null)
    val chant = chantOf(settings)
    val now = rememberUpdatedState(chant)
    LifecycleResumeEffect(pond) {
        pond.hold(now.value)
        onPauseOrDispose { pond.release() }
    }
    LaunchedEffect(chant) { pond.want(chant) }
}
