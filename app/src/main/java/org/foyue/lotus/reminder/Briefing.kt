package org.foyue.lotus.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.core.today
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Settings
import org.foyue.lotus.feature.home.isPractice
import org.foyue.lotus.feature.journal.Agenda
import org.foyue.lotus.feature.journal.Occurrence
import java.time.ZonedDateTime

/** What a day's note holds: the holy day if it is one, timed events in order, to-dos still open, 定課 still to do. */
data class DayNote(val events: List<Pair<Int, String>>, val todos: Int, val practices: List<String>, val holyDay: String? = null)

/** Today's note from the day's items and its holy day, or null when there is nothing to say. */
fun dayNote(items: List<Occurrence>, holyDay: String? = null): DayNote? {
    val events = items.filter { it.item.kind == RecordType.Event && it.item.time != null }
        .sortedBy { it.item.time }
        .map { it.item.time!! to it.item.title }
    val open = items.filter { it.item.kind == RecordType.Todo && !it.done }
    val practices = open.filter { isPractice(it.item) }.map { it.item.title }
    val todos = open.size - practices.size
    if (events.isEmpty() && todos == 0 && practices.isEmpty() && holyDay == null) return null
    return DayNote(events, todos, practices, holyDay)
}

/** The next time the note is due after [now]: today at [minutes] past midnight if still ahead, else tomorrow. */
fun nextBriefing(now: ZonedDateTime, minutes: Int): ZonedDateTime {
    val today = now.toLocalDate().atStartOfDay(now.zone).plusMinutes(minutes.toLong())
    return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atStartOfDay(now.zone).plusMinutes(minutes.toLong())
}

/**
 * 每日一覽, Muse's daily note done 蓮寶's way: once a day, at the time the user chose, a quiet
 * notification of what today holds, made on the phone from the journal with no model. It is
 * off until the user turns it on, and a day with nothing in it gets no note at all.
 */
class Briefing(
    private val context: Context,
    private val settings: Settings,
    private val agenda: Agenda,
    private val time: TimeSource,
) {
    private val alarms: AlarmManager = context.getSystemService(AlarmManager::class.java)

    /** Sets the next note, or clears it when the note is off. Call after the setting changes, and on boot. */
    suspend fun reschedule() {
        val at = settings.briefingAt.first()
        val intent = Intent(context, BriefingReceiver::class.java)
        if (at == null) {
            PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let(alarms::cancel)
            return
        }
        val pending = PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val due = nextBriefing(time.now(), at).toInstant().toEpochMilli()
        // On the minute when the phone allows it, as journal reminders are; otherwise Android
        // may hold an inexact alarm for up to an hour, which is too late for a morning note.
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
        try {
            if (exact) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pending)
            else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pending)
        } catch (e: SecurityException) {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, due, pending)
        }
    }

    suspend fun fire() {
        if (settings.briefingAt.first() == null) return
        val today = time.today()
        val holy = if (settings.calendarLunar.first()) HolyDays.on(today)?.name else null
        dayNote(agenda.occurrences(today, today).first(), holy)?.let(::show)
        reschedule()
    }

    private fun show(note: DayNote) {
        val parts = buildList {
            note.holyDay?.let { add(context.getString(R.string.briefing_holy_day, it)) }
            if (note.events.isNotEmpty()) add(note.events.joinToString("、") { (m, title) -> "%02d:%02d %s".format(m / 60, m % 60, title) })
            if (note.todos > 0) add(context.getString(R.string.briefing_todos, note.todos))
            if (note.practices.isNotEmpty()) add(context.getString(R.string.briefing_practices, note.practices.joinToString("、")))
        }
        val text = parts.joinToString("\n")
        val open = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(context.getString(R.string.briefing_title))
            .setContentText(parts.first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission withdrawn", e)
        }
    }

    companion object {
        private const val TAG = "Briefing"
        const val CHANNEL = "briefing"
        private const val NOTIFICATION_ID = 0x1ea5

        /** 07:00, the time offered when the note is first turned on. */
        const val DEFAULT_AT = 7 * 60

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.briefing_channel), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.briefing_channel_hint) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class BriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as LotusApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                container.briefing.fire()
            } catch (e: Exception) {
                Log.e("BriefingReceiver", "Could not show the day's note", e)
            } finally {
                pending.finish()
            }
        }
    }
}
