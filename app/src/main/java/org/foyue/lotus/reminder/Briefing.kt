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
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.core.today
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.FAST_EVE_DEFAULT
import org.foyue.lotus.data.Settings
import org.foyue.lotus.feature.home.isPractice
import org.foyue.lotus.feature.journal.Agenda
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.dayLabel
import java.time.LocalDate
import java.time.LocalTime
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

/**
 * What [day] is kept as: its holy day, its fast day of [fast] with the lunar day (十齋日（初八）),
 * or both; null on an ordinary day. [format] puts them into words: the holy day's name, the fast
 * kind if it is a fast day, and the lunar day.
 */
fun dayMark(day: LocalDate, fast: FastDays, format: (holy: String?, fast: FastDays?, lunarDay: String) -> String): String? {
    val lunar = Lunar.of(day) ?: return null
    val holy = HolyDays.on(day)?.name
    val kind = HolyDays.fastKind(day, fast)
    if (holy == null && kind == null) return null
    return format(holy, kind, lunar.dayName)
}

/**
 * 大安法師's answer that speaks to [day] (the 600問, carried in the APK): the day's own where he
 * speaks of it (阿彌陀佛聖誕 and why it is kept on 十一月十七, 地藏菩薩聖誕 and reciting on it),
 * else the fast days' meaning, the ten's or the six's as [fast] marks them; null on a holy day he
 * says nothing of, as nothing is offered that is not his.
 */
fun eveTalk(day: LocalDate, fast: FastDays): String? {
    // HolyDays.on keeps no holy day in a leap month, and the 30th's on the 29th of a short month.
    val holy = HolyDays.on(day)?.name.orEmpty()
    val own = when {
        holy.startsWith("阿彌陀佛") -> "da-qa-179"
        holy.startsWith("地藏") -> "da-qa-220"
        else -> null
    }
    if (own != null) return own
    return when {
        !HolyDays.isFastDay(day, fast) -> null
        fast == FastDays.Six -> "da-qa-466"
        else -> "da-qa-552"
    }
}

/**
 * The next time the note is due after [now]: today at the clock time [minutes] past midnight if
 * still ahead, else tomorrow. It is the time on the clock that counts, also on a day the clocks
 * change: a time the change skips comes as much later as was skipped, a time that comes twice
 * comes the first time only.
 */
fun nextBriefing(now: ZonedDateTime, minutes: Int): ZonedDateTime {
    val at = LocalTime.of(minutes / 60, minutes % 60)
    val today = now.toLocalDate().atTime(at).atZone(now.zone)
    return if (today.isAfter(now)) today else now.toLocalDate().plusDays(1).atTime(at).atZone(now.zone)
}

/**
 * 每日一覽, Muse's daily note done 蓮寶's way: once a day, at the time the user chose, a quiet
 * notification of what today holds, made on the phone from the journal with no model. It is
 * off until the user turns it on, and a day with nothing in it gets no note at all.
 *
 * It also keeps 齋日提醒, the evening before a fast or holy day, on an alarm and channel of its
 * own: on at 20:00 until the user turns it off (the user, 11-26), and silent on every other
 * evening. Its note reads one line of 印光大師's or 大安法師's own for the day, a different one each
 * time (`daily/eve.txt`, `eveLine`), offers the whole of where it stands (開示), and a tap opens
 * tomorrow in the journal.
 */
class Briefing(
    private val context: Context,
    private val settings: Settings,
    private val agenda: Agenda,
    private val time: TimeSource,
    /** Holy-day and lunar names, lettered as the interface is. */
    private val letter: suspend () -> ScriptDisplay = { ScriptDisplay.Source },
    /** 齋日提醒's line of the books, with where it stands: null where there is no corpus (tests). */
    private val corpus: CorpusStore? = null,
    /** The books' words, lettered as the user reads them (經文繁簡). */
    private val scripture: suspend () -> ScriptDisplay = { ScriptDisplay.Source },
    /**
     * What the user keeps on the phone that a line may speak to, in 簡體 (their 功課 and 定課, 關於我,
     * what they read lately, the 放生池 in use; never the 功過格 or a diary): read here only, never sent.
     */
    private val kept: suspend () -> String = { "" },
) {
    private val alarms: AlarmManager = context.getSystemService(AlarmManager::class.java)

    /** Sets the next note and the next 齋日提醒, or clears each that is off. Call after either setting changes, and on boot. */
    suspend fun reschedule() {
        schedule(0, null, settings.briefingAt.first())
        schedule(2, ACTION_EVE, settings.fastEveAt.first())
    }

    private fun schedule(code: Int, action: String?, at: Int?) {
        val intent = Intent(context, BriefingReceiver::class.java).setAction(action)
        if (at == null) {
            PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let(alarms::cancel)
            return
        }
        val pending = PendingIntent.getBroadcast(context, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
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
        val holy = if (settings.calendarLunar.first()) dayMark(today, settings.fastDays.first(), ::words)?.let(letter()::invoke) else null
        dayNote(agenda.occurrences(today, today).first(), holy)?.let(::show)
        reschedule()
    }

    /** 齋日提醒: tomorrow's fast or holy day, if it is one. */
    suspend fun fireEve() {
        if (settings.fastEveAt.first() == null) return
        val day = time.today().plusDays(1)
        val fast = settings.fastDays.first()
        dayMark(day, fast, ::words)?.let(letter()::invoke)?.let { mark ->
            val text = context.getString(R.string.fast_eve_text, mark)
            // One line of 印光大師's or 大安法師's own on the day, a different one each time (`eveLine`);
            // where none can be read, his answer that fits the day as before, with no line.
            val line = eveLine(day, fast)
            val long = line?.let { (ref, book) ->
                val shown = scripture()
                text + "\n" + shown(ref.words) + "\n——" + shown(book)
            }
            val talkAt = line?.let { it.first.articleId to it.first.paragraph } ?: eveTalk(day, fast)?.let { it to null }
            val talk = talkAt?.let { (id, paragraph) ->
                val read = Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_ARTICLE, id)
                    .apply { if (paragraph != null) putExtra(MainActivity.EXTRA_OPEN_PARAGRAPH, paragraph) }
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                PendingIntent.getActivity(context, EVE_TALK_REQUEST, read, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            // 問蓮寶: the line taken into 蓮寶's conversation, for it to speak of only once the user asks.
            val ask = line?.let { (ref, _) ->
                val asking = Intent(context, MainActivity::class.java)
                    .putExtra(MainActivity.EXTRA_OPEN_ARTICLE, ref.articleId)
                    .putExtra(MainActivity.EXTRA_OPEN_PARAGRAPH, ref.paragraph)
                    .putExtra(MainActivity.EXTRA_ASK_WORDS, ref.words)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                PendingIntent.getActivity(context, EVE_ASK_REQUEST, asking, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }
            val open = Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_DAY, day.toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            notify(
                EVE_CHANNEL, EVE_NOTIFICATION_ID, context.getString(R.string.fast_eve_title), text, long,
                open = PendingIntent.getActivity(context, EVE_OPEN_REQUEST, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                actions = listOfNotNull(
                    talk?.let { context.getString(R.string.fast_eve_talk) to it },
                    ask?.let { context.getString(R.string.ask_lotus) to it },
                ),
            )
        }
        reschedule()
    }

    /**
     * Tonight's line from `daily/eve.txt` for [day], found word for word in its book on the phone, with
     * the book's title: one not yet read in its kind's cycle, and of those first one that speaks to
     * what the user keeps ([kept]), so the next such evening reads another.
     */
    private suspend fun eveLine(day: LocalDate, fast: FastDays): Pair<EveRef, String>? {
        val corpus = corpus ?: return null
        val refs = corpus.eveList()
        val found = mutableMapOf<EveRef, Boolean>()
        for (ref in refs) found[ref] = corpus.holds(ref.articleId, ref.paragraph, ref.words)
        val kinds = eveKinds(day, fast, refs.map { it.kind }.toSet())
        if (kinds.isEmpty()) return null
        val read = kinds.associateWith { settings.eveRead(it) }
        val mine = kept()
        val pick = pickEve(refs, kinds, { read[it].orEmpty() }, { found[it] == true }, { speaksTo(it, mine) }) ?: return null
        settings.setEveRead(pick.kind, pick.read)
        val ref = pick.ref
        val book = corpus.titles(listOf(ref.articleId))[ref.articleId]?.second.orEmpty()
        return ref to book
    }

    private fun words(holy: String?, fast: FastDays?, lunarDay: String): String {
        val kept = fast?.let { context.getString(R.string.day_mark_fast, context.getString(it.dayLabel()), lunarDay) }
        return if (holy != null && kept != null) context.getString(R.string.day_mark_both, holy, kept) else holy ?: kept!!
    }

    private fun show(note: DayNote) {
        val parts = buildList {
            note.holyDay?.let { add(context.getString(R.string.briefing_holy_day, it)) }
            if (note.events.isNotEmpty()) add(note.events.joinToString("、") { (m, title) -> "%02d:%02d %s".format(m / 60, m % 60, title) })
            if (note.todos > 0) add(context.getString(R.string.briefing_todos, note.todos))
            if (note.practices.isNotEmpty()) add(context.getString(R.string.briefing_practices, note.practices.joinToString("、")))
        }
        notify(CHANNEL, NOTIFICATION_ID, context.getString(R.string.briefing_title), parts.first(), parts.joinToString("\n"))
    }

    private fun notify(
        channel: String,
        id: Int,
        title: String,
        text: String,
        long: String?,
        open: PendingIntent = PendingIntent.getActivity(
            context,
            1,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ),
        actions: List<Pair<String, PendingIntent>> = emptyList(),
    ) {
        val notification = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_lotus)
            .setContentTitle(title)
            .setContentText(text)
            .apply { if (long != null) setStyle(NotificationCompat.BigTextStyle().bigText(long)) }
            .setContentIntent(open)
            .apply { actions.forEach { (label, intent) -> addAction(0, label, intent) } }
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission withdrawn", e)
        }
    }

    companion object {
        private const val TAG = "Briefing"
        const val CHANNEL = "briefing"
        private const val NOTIFICATION_ID = 0x1ea5
        const val EVE_CHANNEL = "fast_eve"
        private const val EVE_NOTIFICATION_ID = 0x1ea6
        const val ACTION_EVE = "org.foyue.lotus.FAST_EVE"
        private const val EVE_OPEN_REQUEST = 3
        private const val EVE_TALK_REQUEST = 4
        private const val EVE_ASK_REQUEST = 5

        /** 20:00, the time 齋日提醒 comes until another is chosen, and offered when it is turned on again. */
        const val DEFAULT_EVE_AT = FAST_EVE_DEFAULT

        /** 07:00, the time offered when the note is first turned on. */
        const val DEFAULT_AT = 7 * 60

        fun createChannel(context: Context) {
            val channel = NotificationChannel(CHANNEL, context.getString(R.string.briefing_channel), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.briefing_channel_hint) }
            val eve = NotificationChannel(EVE_CHANNEL, context.getString(R.string.fast_eve_channel), NotificationManager.IMPORTANCE_DEFAULT)
                .apply { description = context.getString(R.string.fast_eve_channel_hint) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(channel, eve))
        }
    }
}

class BriefingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = (context.applicationContext as LotusApp).container
        val pending = goAsync()
        container.appScope.launch {
            try {
                if (intent.action == Briefing.ACTION_EVE) container.briefing.fireEve() else container.briefing.fire()
            } catch (e: Exception) {
                Log.e("BriefingReceiver", "Could not show the day's note", e)
            } finally {
                pending.finish()
            }
        }
    }
}
