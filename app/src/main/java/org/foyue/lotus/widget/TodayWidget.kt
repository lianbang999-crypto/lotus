package org.foyue.lotus.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.net.toUri
import androidx.room.InvalidationTracker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LotusApp
import org.foyue.lotus.MainActivity
import org.foyue.lotus.R
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.feature.journal.dayLabel
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.core.SolarTerms
import org.foyue.lotus.core.today
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.ui.theme.CategoryColor
import org.foyue.lotus.ui.theme.onShade
import org.foyue.lotus.ui.theme.outlineOn
import java.time.LocalDate

/**
 * 今天 on the home screen: the date and its lunar day over what today holds, as the journal's drawer lists it (a few
 * lines, the rest one quiet "+N"). A to-do is ticked on its ring there and then, as in the journal; anything else
 * opens today in the journal, where everything else is done. It shows only to-dos and events (never a diary, a
 * 功過格 or what was recited), adds nothing by itself and counts nothing; it follows the database as the
 * journal does, and turns to the new day at midnight.
 */
class TodayWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refreshAsync(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) = refreshAsync(context)

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(midnight(context))
    }

    private fun refreshAsync(context: Context) = later(context) { container -> refresh(context, container) }

    /**
     * What the widget's own taps and its midnight ask for. Apart from the provider, which the launcher must be able to
     * reach and so is exported: this one is not, so nothing but the widget's own taps and alarm can tick a to-do.
     */
    class Actions : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_TICK -> tick(context, intent)
                ACTION_MIDNIGHT -> later(context) { container -> refresh(context, container) }
            }
        }

        /** A to-do's ring tapped: ticked (or unticked) on that day, as the journal's tick does, reminders and all. */
        private fun tick(context: Context, intent: Intent) {
            val id = intent.getStringExtra(EXTRA_ITEM) ?: return
            val day = intent.getStringExtra(EXTRA_DAY)?.let(LocalDate::parse) ?: return
            later(context) { container ->
                val o = container.agenda.occurrences(day, day).first().firstOrNull { it.item.id == id && it.item.kind == RecordType.Todo }
                if (o != null) container.agenda.setDoneNow(o.item, day, !o.done)
                refresh(context, container)
            }
        }
    }

    companion object {
        private const val ACTION_TICK = "org.foyue.lotus.widget.TICK"
        private const val ACTION_MIDNIGHT = "org.foyue.lotus.widget.MIDNIGHT"
        private const val EXTRA_ITEM = "org.foyue.lotus.widget.ITEM"
        private const val EXTRA_DAY = "org.foyue.lotus.widget.DAY"

        /** Each line is a 48dp place to tap, under a head; what does not fit is one quiet "+N" line. */
        private const val ROW_DP = 48
        private const val HEAD_DP = 54
        private const val MORE_DP = 24

        /**
         * How many of [count] lines a widget [heightDp] tall shows: all that fit, or, when some must wait, as many as
         * leave room for the "+N" under them; at least one, and three where the height is not known.
         */
        internal fun rowsFor(heightDp: Int, count: Int): Int {
            if (heightDp <= 0) return minOf(count, if (count > 3) 2 else 3)
            val room = heightDp - HEAD_DP
            if (count * ROW_DP <= room) return count
            return ((room - MORE_DP) / ROW_DP).coerceIn(1, count)
        }

        /** [work] off the main thread, with the broadcast kept alive until it is done. */
        private fun BroadcastReceiver.later(context: Context, work: suspend (AppContainer) -> Unit) {
            val container = (context.applicationContext as LotusApp).container
            val pending = goAsync()
            container.appScope.launch {
                try {
                    work(container)
                } catch (e: Exception) {
                    Log.e("TodayWidget", "Could not draw today", e)
                } finally {
                    pending.finish()
                }
            }
        }

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, TodayWidget::class.java))

        /**
         * Redraws every 今天 on the home screen from the database, whenever the journal's records change while the app
         * is running; nothing at all is done while there is none. Changes in quick succession are drawn once.
         */
        fun watch(container: AppContainer, context: Context, scope: CoroutineScope) {
            val changes = Channel<Unit>(Channel.CONFLATED)
            scope.launch {
                // Off the main thread: building the database and registering with it took 25 to 55 ms of the app's
                // start there, before the first page could be drawn.
                container.database.invalidationTracker.addObserver(object : InvalidationTracker.Observer("record", "record_done", "record_skip", "category") {
                    override fun onInvalidated(tables: Set<String>) {
                        changes.trySend(Unit)
                    }
                })
                changes.receiveAsFlow().collect {
                    delay(300)
                    if (ids(context).isNotEmpty()) runCatching { refresh(context, container) }.onFailure { Log.e("TodayWidget", "Could not redraw", it) }
                }
            }
        }

        /** Draws today on every widget there is, and sets the redraw for the next midnight. */
        suspend fun refresh(base: Context, container: AppContainer) {
            // The widget's words are in the language chosen in 設定 › 顯示 › 語言, as the app's own pages are.
            val context = container.locale.strings()
            val ids = ids(base)
            if (ids.isEmpty()) return
            val day = container.time.today()
            val items = todayOrder(container.agenda.occurrences(day, day).first())
            val categories = container.agenda.categoriesNow().associateBy { it.id }
            val letter = container.interfaceScript()
            val lunar = if (container.settings.calendarLunar.first()) lunarLine(context, day, container) else null
            val manager = AppWidgetManager.getInstance(context)
            ids.forEach { id ->
                val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
                val views = draw(context, day, lunar?.let { letter(it) }, items, rowsFor(height, items.size)) { o -> CategoryColor.of(categories[o.item.category]?.color).color }
                manager.updateAppWidget(id, views)
            }
            val alarms = context.getSystemService(AlarmManager::class.java)
            val next = day.plusDays(1).atStartOfDay(container.time.now().zone).plusMinutes(1).toInstant().toEpochMilli()
            alarms.set(AlarmManager.RTC, next, midnight(context))
        }

        /** The drawer's order: what has no hour first, then by the hour; one occurrence each. */
        internal fun todayOrder(items: List<Occurrence>): List<Occurrence> =
            items.distinctBy { it.item.id }.sortedWith(compareBy<Occurrence>({ it.item.time ?: -1 }, { it.item.createdAt }))

        /** 十月十九, and the 節氣, holy day or 齋日 it is, as the journal's day head says. */
        private suspend fun lunarLine(context: Context, day: LocalDate, container: AppContainer): String? {
            val l = Lunar.of(day) ?: return null
            val length = Lunar.monthLength(day) ?: 30
            val parts = mutableListOf(l.name)
            SolarTerms.on(day)?.let { parts += it }
            HolyDays.on(l, length)?.let { parts += it.short }
            HolyDays.fastKind(l, length, container.settings.fastDays.first())?.let { parts += context.getString(it.dayLabel()) }
            return parts.joinToString(" · ")
        }

        private fun draw(context: Context, day: LocalDate, lunar: String?, items: List<Occurrence>, shown: Int, colorOf: (Occurrence) -> Color): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_today)
            val weekday = context.resources.getStringArray(R.array.weekday_short)[day.dayOfWeek.value - 1]
            views.setTextViewText(R.id.widget_date, context.getString(R.string.journal_day_title, day.monthValue, day.dayOfMonth, weekday))
            if (lunar != null) {
                views.setTextViewText(R.id.widget_lunar, lunar)
                views.setViewVisibility(R.id.widget_lunar, View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_lunar, View.GONE)
            }
            val openToday = openDay(context, day)
            views.setOnClickPendingIntent(R.id.widget_root, openToday)
            views.setOnClickPendingIntent(R.id.widget_header, openToday)

            views.removeAllViews(R.id.widget_rows)
            val paper = Color(context.getColor(R.color.widget_paper))
            val ink = Color(context.getColor(R.color.widget_ink))
            val timed = items.any { it.item.time != null || it.item.kind == RecordType.Event }
            items.take(shown).forEachIndexed { i, o ->
                val row = RemoteViews(context.packageName, R.layout.widget_today_row)
                val shade = colorOf(o)
                val ring = outlineOn(shade, paper, ink).toArgb()
                val time = o.item.time?.let(::clock) ?: if (o.item.kind == RecordType.Event) context.getString(R.string.journal_all_day) else ""
                row.setTextViewText(R.id.widget_row_time, time)
                row.setViewVisibility(R.id.widget_row_time, if (timed) View.VISIBLE else View.GONE)
                if (o.done) {
                    val struck = SpannableString(o.item.title).apply { setSpan(StrikethroughSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                    row.setTextViewText(R.id.widget_row_title_done, struck)
                    row.setViewVisibility(R.id.widget_row_title_done, View.VISIBLE)
                    row.setViewVisibility(R.id.widget_row_title, View.GONE)
                } else {
                    row.setTextViewText(R.id.widget_row_title, o.item.title)
                }
                if (o.item.kind == RecordType.Todo) {
                    row.setImageViewResource(R.id.widget_row_mark, if (o.done) R.drawable.widget_fill else R.drawable.widget_ring)
                    row.setInt(R.id.widget_row_mark, "setColorFilter", if (o.done) shade.toArgb() else ring)
                    row.setViewVisibility(R.id.widget_row_tick, if (o.done) View.VISIBLE else View.GONE)
                    row.setInt(R.id.widget_row_tick, "setColorFilter", onShade(shade).toArgb())
                    val state = context.getString(if (o.done) R.string.journal_done else R.string.journal_not_done)
                    row.setContentDescription(R.id.widget_row_mark_box, o.item.title + "，" + state)
                    row.setOnClickPendingIntent(R.id.widget_row_mark_box, tickIntent(context, o, i))
                } else {
                    row.setImageViewResource(R.id.widget_row_mark, R.drawable.widget_dot)
                    row.setInt(R.id.widget_row_mark, "setColorFilter", ring)
                    row.setViewVisibility(R.id.widget_row_tick, View.GONE)
                    row.setContentDescription(R.id.widget_row_mark_box, null)
                    row.setOnClickPendingIntent(R.id.widget_row_mark_box, openToday)
                }
                row.setOnClickPendingIntent(R.id.widget_row, openToday)
                views.addView(R.id.widget_rows, row)
            }
            val more = items.size - shown
            views.setViewVisibility(R.id.widget_more, if (more > 0) View.VISIBLE else View.GONE)
            if (more > 0) views.setTextViewText(R.id.widget_more, context.getString(R.string.widget_more, more))
            views.setViewVisibility(R.id.widget_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            return views
        }

        /** Today in the journal's drawer, as a reminder opens it. */
        private fun openDay(context: Context, day: LocalDate): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setData("lotus://journal/$day".toUri())
                .putExtra(MainActivity.EXTRA_OPEN_DAY, day.toString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun tickIntent(context: Context, o: Occurrence, row: Int): PendingIntent = PendingIntent.getBroadcast(
            context,
            row,
            Intent(context, Actions::class.java)
                .setAction(ACTION_TICK)
                .setData("lotus://widget/tick/${o.item.id}/${o.day}".toUri())
                .putExtra(EXTRA_ITEM, o.item.id)
                .putExtra(EXTRA_DAY, o.day.toString()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun midnight(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, Actions::class.java).setAction(ACTION_MIDNIGHT),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
