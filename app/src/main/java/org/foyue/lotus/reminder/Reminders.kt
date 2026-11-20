package org.foyue.lotus.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import kotlinx.coroutines.launch
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.core.localTime
import org.foyue.lotus.core.nextReminder
import org.foyue.lotus.core.schedule
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordDao
import org.foyue.lotus.data.RecordType
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * Keeps one alarm per to-do or event: the next reminder it is due. When that alarm
 * fires, the reminder is shown and the following one is set. Everything is
 * re-derived from the database, so a missed or stale alarm never shows a reminder
 * for an item that was changed, completed or deleted in the meantime.
 */
open class Reminders(
    private val context: Context,
    private val dao: RecordDao,
    private val time: TimeSource,
) {
    private val alarms: AlarmManager = context.getSystemService(AlarmManager::class.java)

    /** Whether reminders can be delivered on the minute; otherwise Android may delay them a little. */
    val exact: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    /** Whether the user lets this app post notifications at all. */
    val notificationsAllowed: Boolean
        get() = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    /** Sets (or clears) the alarm for [item]. Call after every change to the item or its completions. */
    open suspend fun update(item: Record) = schedule(item, time.now())

    fun cancel(itemId: String) {
        PendingIntent.getBroadcast(
            context, 0, alarmIntent(itemId), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )?.let(alarms::cancel)
    }

    /** After boot, an app update, a clock or time-zone change: alarms are lost or wrong, so set them all again. */
    suspend fun rescheduleAll() {
        val now = time.now()
        dao.withReminders(now.toLocalDate().toString()).forEach { schedule(it, now) }
    }

    /** The alarm for [itemId]'s occurrence on [day], set for [scheduledAt], has gone off. */
    suspend fun fire(itemId: String, day: LocalDate, scheduledAt: Long) {
        val item = dao.get(itemId)?.takeIf { it.kind?.scheduled == true } ?: return
        val done = doneDays(item)
        val due = item.localTime != null && item.remindBefore != null &&
            item.schedule.occursOn(day) && day !in done
        if (due) show(item, day)
        // Alarms may go off a moment early; never set the same reminder again.
        val now = time.now()
        val after = maxOf(now, Instant.ofEpochMilli(scheduledAt).atZone(now.zone))
        schedule(item, after, done)
    }

    /** The days an alarm has no reason to go off: a to-do done, and any item's skipped days. */
    private suspend fun doneDays(item: Record): Set<LocalDate> {
        val done = if (item.kind == RecordType.Todo) dao.doneDays(item.id).map(LocalDate::parse) else emptyList()
        return (done + dao.skipDays(item.id).map(LocalDate::parse)).toSet()
    }

    private suspend fun schedule(item: Record, after: ZonedDateTime, done: Set<LocalDate>? = null) {
        val skip = done ?: doneDays(item)
        val next = nextReminder(item, after) { it in skip }
        if (next == null) {
            cancel(item.id)
            return
        }
        val at = next.at.toInstant().toEpochMilli()
        val intent = alarmIntent(item.id)
            .putExtra(EXTRA_DAY, next.day.toString())
            .putExtra(EXTRA_AT, at)
        val pending = PendingIntent.getBroadcast(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        } catch (e: SecurityException) {
            // Exact alarms were revoked between the check and the call.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
        }
    }

    private fun show(item: Record, day: LocalDate) {
        if (!notificationsAllowed) return
        val clock = item.localTime?.let { "%02d:%02d".format(it.hour, it.minute) }.orEmpty()
        val today = time.today()
        val whenText = when (day) {
            today -> context.getString(R.string.reminder_today, clock)
            today.plusDays(1) -> context.getString(R.string.reminder_tomorrow, clock)
            else -> context.getString(R.string.reminder_on, day.monthValue, day.dayOfMonth, clock)
        }
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setData("lotus://journal/$day/${item.id}".toUri())
                .putExtra(MainActivity.EXTRA_OPEN_DAY, day.toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (item.body.isBlank()) whenText else "$whenText · ${item.body}"
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(item.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(item.id.hashCode(), notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission withdrawn", e)
        }
    }

    private fun alarmIntent(itemId: String): Intent =
        // The data URI makes each item's alarm distinct; extras do not.
        Intent(context, ReminderReceiver::class.java).setData("lotus://reminder/$itemId".toUri())

    companion object {
        private const val TAG = "Reminders"
        const val CHANNEL = "reminders"
        const val EXTRA_DAY = "day"
        const val EXTRA_AT = "at"

        fun createChannel(context: Context) {
            val channel = NotificationChannel(
                CHANNEL,
                context.getString(R.string.reminder_channel),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = context.getString(R.string.reminder_channel_hint) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val itemId = intent.data?.lastPathSegment ?: return
        val day = intent.getStringExtra(Reminders.EXTRA_DAY)?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return
        val at = intent.getLongExtra(Reminders.EXTRA_AT, 0L)
        val container = (context.applicationContext as LotusApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                container.reminders.fire(itemId, day, at)
            } catch (e: Exception) {
                Log.e("ReminderReceiver", "Could not deliver reminder", e)
            } finally {
                pending.finish()
            }
        }
    }
}

/**
 * The five the manifest's filter names, and no other: what the system sends when the alarms must be
 * worked out again. Written out rather than read from AlarmManager, whose constant is Android 12 and up.
 */
private val RESCHEDULE_ON = setOf(
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
)

/** Boot, app update, clock and time-zone changes, exact-alarm permission changes. */
class RescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // The receiver is exported, as only the system sends these; anything else that reaches it,
        // with another action or none, is let go rather than acted on.
        if (intent.action !in RESCHEDULE_ON) return
        val container = (context.applicationContext as LotusApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                container.reminders.rescheduleAll()
                container.briefing.reschedule()
            } catch (e: Exception) {
                Log.e("RescheduleReceiver", "Could not reschedule reminders", e)
            } finally {
                pending.finish()
            }
        }
    }
}
