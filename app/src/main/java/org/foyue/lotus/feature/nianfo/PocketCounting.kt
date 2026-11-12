package org.foyue.lotus.feature.nianfo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.text.NumberFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.PracticeUnit

/**
 * Counting with the screen off: the phone in a pocket on a walk (經行), the volume keys still counting. It runs only
 * from the moment the screen goes off on the counter's page, when its key counting is on or a timed sitting is
 * running, until the phone is unlocked, the page comes back, 停止 in its note, or 15 minutes pass with no press. The note says the count as it goes.
 *
 * With the screen off Android gives the volume keys to the media session it thinks is playing, so this one says it
 * is playing (it plays nothing) and takes a press of either key as one tap of the page. Each press is felt in the
 * hand, a longer pulse at the end of a string of 108; nothing sounds. A held key counts once.
 */
class PocketCounting : Service() {
    private val c by lazy { (applicationContext as LotusApp).container }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false
    private var session: MediaSession? = null
    private var settings = CounterSettings()
    private var today = 0
    private var endsAt: Long? = null
    private var held = false
    private var lastPress = 0L

    /** When it began or was last pressed, on a clock that runs on while the phone sleeps. */
    private var lastUsed = SystemClock.elapsedRealtime()
    private val number = NumberFormat.getIntegerInstance()
    private var script: ScriptDisplay = ScriptDisplay.Source

    private val power by lazy { getSystemService(PowerManager::class.java) }

    /** Held through a timed sitting, so that the phone does not sleep through its bell. */
    private val timing by lazy { power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lotus:sitting").apply { setReferenceCounted(false) } }

    /** Held a moment after each press, until its count is written. */
    private val writing by lazy { power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lotus:count").apply { setReferenceCounted(false) } }

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        started = true
        createChannel(this)
        ServiceCompat.startForeground(this, NOTE_ID, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        // Unlocked, the phone is in the hand again: the page, or whatever else is opened, has the keys.
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            script = c.interfaceScript()
            combine(c.settings.counter, c.counter.todayByPhrase, c.sittingTimer.endsAt) { s, counts, end -> Triple(s, counts[s.phrase] ?: 0, end) }
                .collect { (s, count, end) ->
                    settings = s
                    today = count
                    endsAt = end
                    if (end != null) timing.acquire(end - System.currentTimeMillis() + 60_000L) else if (timing.isHeld) timing.release()
                    // Nothing left to do with the screen off: no keys to take, and no bell to wait for.
                    if (!s.volumeKeys && end == null) {
                        stopSelf()
                        return@collect
                    }
                    if (s.volumeKeys && session == null) session = keySession()
                    if (!s.volumeKeys) dropSession()
                    show()
                }
        }
        // The minutes left move on in the note while a sitting is timed; left alone, it ends itself.
        scope.launch {
            while (true) {
                delay(30_000L)
                if (leftAlone()) {
                    stopSelf()
                    break
                }
                if (endsAt != null) show()
            }
        }
        return START_NOT_STICKY
    }

    private fun keySession(): MediaSession = MediaSession(this, "lotus-counting").apply {
        // The session hands the volume provider its presses through the callback's handler: with none set they are dropped.
        setCallback(object : MediaSession.Callback() {})
        setPlaybackToRemote(
            object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 100, 50) {
                override fun onAdjustVolume(direction: Int) {
                    scope.launch { press(direction) }
                }
            },
        )
        setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0L, 0f).build())
        isActive = true
    }

    private fun dropSession() {
        session?.release()
        session = null
    }

    /**
     * Left a long while with no press and no timed sitting, the phone was put away rather than counted on: the keys go
     * back to the phone, so that a volume key pressed hours later sets the volume, as anyone would expect.
     */
    private fun leftAlone(): Boolean = endsAt == null && SystemClock.elapsedRealtime() - lastUsed > LEFT_ALONE_MS

    /** Android says a key going down as ±1, a key held as the same again and again, and its release as 0. */
    private fun press(direction: Int) {
        val at = SystemClock.uptimeMillis()
        if (direction == 0) {
            held = false
            return
        }
        // The loop above may not have woken while the phone slept: the first press after so long ends it, uncounted.
        if (leftAlone()) {
            stopSelf()
            return
        }
        lastUsed = SystemClock.elapsedRealtime()
        // A release that never came is not waited on for long.
        val repeat = held && at - lastPress < RELEASE_LOST_MS
        held = true
        lastPress = at
        if (repeat) return
        writing.acquire(WRITE_MS)
        val amount = settings.tapCounts
        val ends = settings.unit == PracticeUnit.Sheng && finishesString(today, amount)
        c.counter.recite(settings.phrase, amount)
        if (settings.haptics) feel(ends)
    }

    private fun feel(endOfString: Boolean) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= 31) getSystemService(VibratorManager::class.java).defaultVibrator
            else @Suppress("DEPRECATION") getSystemService(Vibrator::class.java)
            // Through cloth a tick must be plain; the end of a string is two, as a thumb meets the guru bead.
            vibrator.vibrate(
                if (endOfString) VibrationEffect.createWaveform(longArrayOf(0, 60, 90, 60), -1)
                else VibrationEffect.createOneShot(35L, VibrationEffect.DEFAULT_AMPLITUDE),
            )
        }
    }

    private fun show() {
        getSystemService(NotificationManager::class.java).notify(NOTE_ID, note())
    }

    private fun note(): Notification {
        val unit = getString(settings.unit.label())
        val counted = number.format(today) + " " + unit
        val text = endsAt?.let { counted + " · " + getString(R.string.nianfo_timer_left, SittingTimer.minutesLeft(it, System.currentTimeMillis())) } ?: counted
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_COUNTER, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(this, 1, Intent(this, PocketCounting::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        // On a lock screen that hides what is private, only that it is counting.
        val public = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(getString(R.string.pocket_public))
            .build()
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(script(settings.phrase))
            .setContentText(text)
            .setContentIntent(open)
            .addAction(0, getString(R.string.pocket_stop), stop)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    override fun onDestroy() {
        if (started) runCatching { unregisterReceiver(unlocked) }
        dropSession()
        if (timing.isHeld) timing.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "pocket-counting"
        private const val NOTE_ID = 108
        private const val ACTION_STOP = "org.foyue.lotus.POCKET_STOP"
        private const val RELEASE_LOST_MS = 1_500L
        private const val WRITE_MS = 3_000L
        private const val LEFT_ALONE_MS = 15 * 60_000L

        private fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.pocket_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        /** From the counter's page, as its screen goes off; the page is still visible then, so Android allows it. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, PocketCounting::class.java)) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PocketCounting::class.java))
        }
    }
}
