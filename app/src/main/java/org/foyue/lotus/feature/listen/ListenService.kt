package org.foyue.lotus.feature.listen

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R

/**
 * Holds the real player, so listening goes on with the screen off or the app in the background.
 * It gives way when another sound takes over, and pauses when the earphones come out.
 */
class ListenService : MediaSessionService() {
    private var session: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            // What was heard is read back from the phone, and only the rest is fetched (ListenCache).
            .setMediaSourceFactory(DefaultMediaSourceFactory(ListenCache.dataSource(this)))
            .build()
        val open = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_LISTEN, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(StopAtEnd(player)).build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelName(R.string.listen_channel)
                .build()
                .apply { setSmallIcon(R.drawable.ic_stat_lotus) },
        )
    }

    /** Lets the app ask the player to stop when the recording that is on comes to its end, not one word into the next. */
    @OptIn(UnstableApi::class)
    private class StopAtEnd(private val player: ExoPlayer) : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(STOP_AT_END).build())
                .build()

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == STOP_AT_END.customAction) {
                player.pauseAtEndOfMediaItems = args.getBoolean(STOP_AT_END_ON)
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /**
     * Swiped away from the recent apps while nothing plays: the note and the service go too, as nothing is left to hear.
     * The app's own controller holds the service bound, so stopping it alone does nothing (seen on an emulator, 11-27):
     * the app's player is closed, which keeps the place, lets the controller go and stops the service.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player != null && player.playWhenReady && player.mediaItemCount > 0) return
        (application as org.foyue.lotus.LotusApp).container.listenPlayer.close()
        stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}

/** Stop at the end of the recording that is on ([STOP_AT_END_ON] true), or go on through the series as usual. */
internal val STOP_AT_END = SessionCommand("org.foyue.lotus.listen.STOP_AT_END", Bundle.EMPTY)
internal const val STOP_AT_END_ON = "on"
