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
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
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

/**
 * A timed sitting with the screen off: the phone laid down while reciting by the clock, its 引磬 still to come on
 * time. It runs only from the moment the screen goes off on the counter's page while a sitting is timed, until the
 * bell, the phone unlocked, the page coming back, or 停止 in its note, and holds the phone awake for the bell alone.
 * It counts nothing: the volume keys keep setting the volume.
 */
class TimedSitting : Service() {
    private val c by lazy { (applicationContext as LotusApp).container }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false
    private var settings = CounterSettings()
    private var today = 0
    private var endsAt: Long? = null
    private val number = NumberFormat.getIntegerInstance()
    private var script: ScriptDisplay = ScriptDisplay.Source

    /** Held through the sitting, so that the phone does not sleep through its bell. */
    private val timing by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "lotus:sitting").apply { setReferenceCounted(false) }
    }

    private val unlocked = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            c.sittingTimer.cancel()
            stopSelf()
            return START_NOT_STICKY
        }
        if (started) return START_NOT_STICKY
        started = true
        createChannel(this)
        ServiceCompat.startForeground(this, NOTE_ID, note(), if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        // Unlocked, the phone is in the hand again and the page has the sitting.
        ContextCompat.registerReceiver(this, unlocked, IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            script = c.interfaceScript()
            combine(c.settings.counter, c.counter.todayByPractice, c.sittingTimer.endsAt) { s, counts, end -> Triple(s, counts[s.practice] ?: 0, end) }
                .collect { (s, count, end) ->
                    settings = s
                    today = count
                    endsAt = end
                    // The bell has rung, or the sitting was ended: nothing is left to wait for.
                    if (end == null) {
                        stopSelf()
                        return@collect
                    }
                    timing.acquire(end - System.currentTimeMillis() + 60_000L)
                    show()
                }
        }
        // The minutes left move on in the note.
        scope.launch {
            while (true) {
                delay(30_000L)
                if (endsAt != null) show()
            }
        }
        return START_NOT_STICKY
    }

    private fun show() {
        getSystemService(NotificationManager::class.java).notify(NOTE_ID, note())
    }

    private fun note(): Notification {
        val counted = number.format(today) + " " + getString(settings.unit.label())
        val text = endsAt?.let { counted + " · " + getString(R.string.nianfo_timer_left, SittingTimer.minutesLeft(it, System.currentTimeMillis())) } ?: counted
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_COUNTER, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(this, 1, Intent(this, TimedSitting::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        // On a lock screen that hides what is private, only that a sitting is timed.
        val public = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(getString(R.string.pocket_public))
            .build()
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(script(settings.name))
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
        if (timing.isHeld) timing.release()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "timed-sitting"
        private const val OLD_CHANNEL = "pocket-counting"
        private const val NOTE_ID = 108
        private const val ACTION_STOP = "org.foyue.lotus.SITTING_STOP"

        private fun createChannel(context: Context) {
            val notes = context.getSystemService(NotificationManager::class.java)
            // The channel of the counting with the screen off, which is no more.
            notes.deleteNotificationChannel(OLD_CHANNEL)
            notes.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.pocket_channel), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
        }

        /** From the counter's page, as its screen goes off; the page is still visible then, so Android allows it. */
        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, TimedSitting::class.java)) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, TimedSitting::class.java))
        }
    }
}
