package org.foyue.lotus.feature.journal

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import org.foyue.lotus.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** The first day of the week containing [day], for a week starting on [weekStart]. */
fun weekStartOf(day: LocalDate, weekStart: DayOfWeek): LocalDate = day.with(TemporalAdjusters.previousOrSame(weekStart))

fun weekOf(day: LocalDate, weekStart: DayOfWeek): List<LocalDate> {
    val first = weekStartOf(day, weekStart)
    return List(7) { first.plusDays(it.toLong()) }
}

/** The whole weeks that cover [month]: four to six rows, padded with neighbouring days. */
fun monthWeeks(month: YearMonth, weekStart: DayOfWeek): List<List<LocalDate>> {
    val first = weekStartOf(month.atDay(1), weekStart)
    val last = month.atEndOfMonth()
    val weeks = ArrayList<List<LocalDate>>()
    var start = first
    while (start <= last) {
        weeks.add(List(7) { start.plusDays(it.toLong()) })
        start = start.plusWeeks(1)
    }
    return weeks
}

/**
 * Every week from 1900 to 2199 as one long list, as Lifebear's month scrolls: row [indexOf]
 * holds the week containing a day, [week] gives a row's seven days.
 */
class WeekRows(private val weekStart: DayOfWeek) {
    private val base: LocalDate = weekStartOf(LocalDate.of(1900, 1, 1), weekStart)
    val count: Int = indexOf(LocalDate.of(2199, 12, 31)) + 1

    fun indexOf(day: LocalDate): Int = ChronoUnit.WEEKS.between(base, weekStartOf(day, weekStart)).toInt()

    fun week(row: Int): List<LocalDate> {
        val first = base.plusWeeks(row.toLong())
        return List(7) { first.plusDays(it.toLong()) }
    }
}

/** The month the screen is showing: the one with the most days among the [weeks] in view. */
fun monthInView(weeks: List<List<LocalDate>>): YearMonth? =
    weeks.flatten().groupingBy { YearMonth.from(it) }.eachCount().maxWithOrNull(compareBy<Map.Entry<YearMonth, Int>> { it.value }.thenBy { it.key })?.key

/** Months take turns on white and on grey, so where one ends and the next begins shows at a glance. */
fun shadedMonth(day: LocalDate): Boolean = day.monthValue % 2 == 1

/** Compact counts for small spaces: 1080, 1.2萬. */
fun compactCount(n: Int, tenThousand: String): String = when {
    n < 10_000 -> n.toString()
    else -> "%.1f".format(n / 10_000.0).removeSuffix(".0") + tenThousand
}

fun clock(minutes: Int): String = "%02d:%02d".format(minutes / 60, minutes % 60)

/** 週一 … 週日 */
@Composable
fun weekdayShort(day: DayOfWeek): String = stringArrayResource(R.array.weekday_short)[day.value - 1]

/** 一 … 日 */
@Composable
fun weekdayNarrow(day: DayOfWeek): String = stringArrayResource(R.array.weekday_narrow)[day.value - 1]

/** 10月25日 週日 */
@Composable
fun dayTitle(day: LocalDate): String =
    stringResource(R.string.journal_day_title, day.monthValue, day.dayOfMonth, weekdayShort(day.dayOfWeek))

/** 10月25日 */
@Composable
fun shortDate(day: LocalDate): String = stringResource(R.string.journal_date, day.monthValue, day.dayOfMonth)
