package org.foyue.lotus.feature.reader

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R

/**
 * 朗讀 with the screen off. The voice is the phone's own engine, in its own process, but what reads
 * on into the next article is this app: without a foreground service Android may freeze or end it
 * once the screen is off, and the reading then stops at the end of an article with nothing said.
 * So while an article is read this keeps one quiet note up (停止 in it), and nothing else: it reads,
 * counts and keeps nothing itself.
 */
class ReadAloudService : Service() {
    /** The note is in the language chosen in 設定 › 顯示 › 語言. */
    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(org.foyue.lotus.core.AppLocale.wrap(base))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val reader = (applicationContext as LotusApp).container.readAloud
        if (intent?.action == ACTION_STOP) {
            reader.stop()
            stopSelf()
            return START_NOT_STICKY
        }
        createChannel(this)
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(this, 1, Intent(this, ReadAloudService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val note = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(getString(R.string.read_aloud_note))
            .setContentIntent(open)
            .addAction(0, getString(R.string.read_aloud_stop), stop)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
        ServiceCompat.startForeground(this, NOTE_ID, note, if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0)
        return START_NOT_STICKY
    }

    companion object {
        private const val TAG = "ReadAloudService"
        private const val CHANNEL = "read-aloud"
        private const val NOTE_ID = 109
        private const val ACTION_STOP = "org.foyue.lotus.READ_ALOUD_STOP"

        /** The time between one article ending and the next beginning, with nothing read: the note is not let go for it. */
        private const val LET_GO_AFTER_MS = 5_000L

        private fun createChannel(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.read_aloud_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
            )
        }

        /**
         * Keeps the service and the sound with [reader] for the run of the app: up as soon as it reads, let go a few
         * seconds after it stops (so the step into the next article, done with the screen off, keeps it), and the
         * sound given way to whatever takes it, a call or another app's player, by pausing where it was.
         */
        fun follow(context: Context, reader: ReadAloud, scope: CoroutineScope) {
            val app = context.applicationContext
            val focus = ReadFocus(app) { scope.launch { reader.pause() } }
            scope.launch {
                reader.reading.collectLatest { on ->
                    if (on) {
                        focus.take()
                        // Started only from the reader's own button or the step into the next article while it is already up.
                        runCatching { ContextCompat.startForegroundService(app, Intent(app, ReadAloudService::class.java)) }
                            .onFailure { Log.w(TAG, "Could not keep reading in the background", it) }
                    } else {
                        delay(LET_GO_AFTER_MS)
                        focus.giveBack()
                        app.stopService(Intent(app, ReadAloudService::class.java))
                    }
                }
            }
        }
    }
}

/** The sound while an article is read: taken as a player takes it, and a loss of it (a call, another app's sound) pauses the reading. */
private class ReadFocus(context: Context, private val lost: () -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private var held = false
    private val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setOnAudioFocusChangeListener { change ->
            // A moment's ducking (a navigation word) the system does by itself; anything more stops the voice where it is.
            if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                held = false
                lost()
            }
        }
        .build()

    fun take() {
        if (held) return
        held = audio?.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    fun giveBack() {
        if (!held) return
        audio?.abandonAudioFocusRequest(request)
        held = false
    }
}
