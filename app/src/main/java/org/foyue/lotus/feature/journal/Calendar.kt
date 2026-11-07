package org.foyue.lotus.feature.journal

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import org.foyue.lotus.R
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.core.SolarTerms
import org.foyue.lotus.data.Repeat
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

    /** The place of [day] counting days from the first row's first day; seven to a row. */
    fun dayIndex(day: LocalDate): Int = ChronoUnit.DAYS.between(base, day).toInt()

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

/**
 * What a month cell shows by its number: a holy day's short name, else the 節氣, else the lunar
 * month on its first day, else the lunar day. [fast] marks a fast day apart from the words, so a
 * 節氣 or a holy day never hides it.
 */
data class LunarLabel(val text: String?, val holy: Boolean, val fast: Boolean)

/**
 * The lunar label for [day], or null outside the lunar table. Unless [everyDay], a quiet month
 * marks only what a practitioner looks for: 初一, 十五, the 節氣, fast days and holy days; a fast
 * day of a quiet month is its mark alone.
 */
fun lunarLabel(day: LocalDate, fast: FastDays, everyDay: Boolean = true): LunarLabel? {
    val l = Lunar.of(day) ?: return null
    val length = Lunar.monthLength(day) ?: 30
    val isFast = HolyDays.isFastDay(l, length, fast)
    val holy = HolyDays.on(l, length)
    val term = SolarTerms.on(day)
    return when {
        holy != null -> LunarLabel(holy.short, holy = true, fast = isFast)
        term != null -> LunarLabel(term, holy = false, fast = isFast)
        l.day == 1 -> LunarLabel(l.monthName, holy = false, fast = isFast)
        everyDay || l.day == 15 -> LunarLabel(l.dayName, holy = false, fast = isFast)
        isFast -> LunarLabel(null, holy = false, fast = true)
        else -> null
    }
}

/** 丙午年 九月十九 · 霜降 · 觀世音菩薩出家日 · 齋日, with the fast days of [fast] marked. */
@Composable
fun lunarLine(day: LocalDate, fast: FastDays): String? {
    val l = Lunar.of(day) ?: return null
    return lunarLine(day, HolyDays.isFastDay(l, Lunar.monthLength(day) ?: 30, fast))
}

/** 丙午年 九月十九 · 霜降 · 觀世音菩薩出家日, and 齋日 when [fast]; the 干支 year only with [year]. */
@Composable
fun lunarLine(day: LocalDate, fast: Boolean, year: Boolean = true): String? {
    val l = Lunar.of(day) ?: return null
    val parts = mutableListOf(if (year) stringResource(R.string.lunar_line, l.yearName, l.name) else l.name)
    SolarTerms.on(day)?.let { parts += it }
    HolyDays.on(l, Lunar.monthLength(day) ?: 30)?.let { parts += it.name }
    if (fast) parts += stringResource(R.string.fast_day)
    return LocalInterfaceScript.current(parts.joinToString(" · "))
}

/** 不標示、六齋日、十齋日 */
fun FastDays.label(): Int = when (this) {
    FastDays.None -> R.string.fast_none
    FastDays.Six -> R.string.fast_six
    FastDays.Ten -> R.string.fast_ten
}

/** 每天、每月、每農曆月… */
fun Repeat.label(): Int = when (this) {
    Repeat.None -> R.string.repeat_none
    Repeat.Daily -> R.string.repeat_daily
    Repeat.Weekly -> R.string.repeat_weekly
    Repeat.Monthly -> R.string.repeat_monthly
    Repeat.Yearly -> R.string.repeat_yearly
    Repeat.LunarMonthly -> R.string.repeat_lunar_monthly
    Repeat.LunarYearly -> R.string.repeat_lunar_yearly
}

/** The repeat as a line says it; a lunar one names the lunar day it keeps (每農曆月 · 十五). */
@Composable
fun repeatText(repeat: Repeat, date: LocalDate?): String {
    val lunar = date?.let(Lunar::of)
    return LocalInterfaceScript.current(when {
        repeat == Repeat.LunarMonthly && lunar != null -> stringResource(R.string.repeat_lunar_on, stringResource(repeat.label()), lunar.dayName)
        repeat == Repeat.LunarYearly && lunar != null -> stringResource(R.string.repeat_lunar_on, stringResource(repeat.label()), lunar.copy(leap = false).name)
        else -> stringResource(repeat.label())
    })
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
