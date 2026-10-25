package org.foyue.lotus.feature.journal

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import org.foyue.lotus.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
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
