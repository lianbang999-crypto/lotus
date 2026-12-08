package org.foyue.lotus.feature.journal

import androidx.compose.runtime.Composable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.foyue.lotus.ui.components.rememberWholeCut
import org.foyue.lotus.ui.components.wholeCut
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.res.stringResource
import org.foyue.lotus.R
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.Lunar
import org.foyue.lotus.core.SolarTerms
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.data.Record
import org.foyue.lotus.ui.theme.Lotus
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

    /** The day at place [index], counting as [dayIndex] does. */
    fun dayAt(index: Int): LocalDate = base.plusDays(index.toLong())

    /** How many days there are, as [dayIndex] counts them. */
    val days: Int get() = count * 7

    /** The first day of row [row]. */
    fun first(row: Int): LocalDate = base.plusWeeks(row.toLong())

    fun week(row: Int): List<LocalDate> {
        val first = first(row)
        return List(7) { first.plusDays(it.toLong()) }
    }

    /** The day in row [row] that falls on the same weekday as [day]: where the frame stays as the weeks turn. */
    fun sameWeekday(day: LocalDate, row: Int): LocalDate = day.plusWeeks((row - indexOf(day)).toLong())

    /**
     * Where the month should rest behind [day]'s week: where it is, [first], if the week is among
     * the [shown] rows from there, so that going back to the month lands where it was left; otherwise
     * at the first week of the day's own month.
     */
    fun restingRow(day: LocalDate, first: Int, shown: Int = MONTH_ROWS): Int =
        if (indexOf(day) - first in 0 until shown) first else indexOf(day.withDayOfMonth(1))
}

/** What the journal shows: its month, a week of seven columns, or one day's column. */
enum class JournalView(val key: String) {
    Month("month"), Week("week"), Day("day");

    companion object {
        fun of(key: String): JournalView = entries.firstOrNull { it.key == key } ?: Month
    }
}

/** How many week rows the month shows at once. */
const val MONTH_ROWS = 6

/** The month the screen is showing: the one with the most days among the [weeks] in view. */
fun monthInView(weeks: List<List<LocalDate>>): YearMonth? =
    weeks.flatten().groupingBy { YearMonth.from(it) }.eachCount().maxWithOrNull(compareBy<Map.Entry<YearMonth, Int>> { it.value }.thenBy { it.key })?.key

/**
 * Which line each event of several days stands on, so that its bar runs straight across the days: the
 * earliest first, each on the first line free by then.
 */
internal fun spanLanes(items: List<Record>): Map<String, Int> {
    val ends = ArrayList<String>()
    return items.filter { it.endDate != null }.distinctBy { it.id }.sortedWith(compareBy({ it.date }, { it.createdAt })).associate { r ->
        val free = ends.indexOfFirst { it < r.date }
        val lane = if (free >= 0) free else ends.size
        if (free >= 0) ends[free] = r.endDate!! else ends += r.endDate!!
        r.id to lane
    }
}

/** A day's lines in order: its stretches each on their own line (null where another day's stands), then the rest. */
internal fun cellLines(day: List<Occurrence>, lanes: Map<String, Int>): List<Occurrence?> {
    val (spans, rest) = day.partition { it.item.endDate != null }
    val last = spans.maxOfOrNull { lanes[it.item.id] ?: 0 } ?: -1
    return (0..last).map { lane -> spans.firstOrNull { (lanes[it.item.id] ?: 0) == lane } } + rest
}

/** Months take turns on white and on grey, so where one ends and the next begins shows at a glance. */
fun shadedMonth(day: LocalDate): Boolean = day.monthValue % 2 == 1

/**
 * What a month cell shows by its number: a holy day's short name, else the 節氣, else the lunar
 * month on its first day, else the lunar day. [fast] is the fast day it is (六齋 or 十齋, `HolyDays.fastKind`),
 * marked apart from the words, so a 節氣 or a holy day never hides it; [plain] says the words are only the lunar
 * day (or nothing), which the fast day's mark may stand in place of.
 */
data class LunarLabel(val text: String?, val holy: Boolean, val fast: FastDays? = null, val plain: Boolean = false)

/**
 * The lunar label for [day], or null outside the lunar table. Unless [everyDay], a quiet month
 * marks only what a practitioner looks for: 初一, 十五, the 節氣, fast days and holy days; a fast
 * day of a quiet month is its mark alone.
 */
fun lunarLabel(day: LocalDate, fast: FastDays, everyDay: Boolean = true): LunarLabel? {
    val l = Lunar.of(day) ?: return null
    val length = Lunar.monthLength(day) ?: 30
    val kind = HolyDays.fastKind(l, length, fast)
    val holy = HolyDays.on(l, length)
    val term = SolarTerms.on(day)
    return when {
        holy != null -> LunarLabel(holy.short, holy = true, fast = kind)
        term != null -> LunarLabel(term, holy = false, fast = kind)
        l.day == 1 -> LunarLabel(l.monthName, holy = false, fast = kind)
        everyDay || l.day == 15 -> LunarLabel(l.dayName, holy = false, fast = kind, plain = true)
        kind != null -> LunarLabel(null, holy = false, fast = kind, plain = true)
        else -> null
    }
}

/**
 * What a week's date head says under its number: as a month cell would, but never a holy day's name, which
 * the band under the heads already carries; on a holy day the 節氣, 初一 or 十五 it falls on, if any.
 */
fun headLunar(day: LocalDate, fast: FastDays, everyDay: Boolean): LunarLabel? {
    val label = lunarLabel(day, fast, everyDay) ?: return null
    if (!label.holy) return label
    val l = Lunar.of(day) ?: return null
    val term = SolarTerms.on(day)
    val text = term ?: when {
        l.day == 1 -> l.monthName
        everyDay || l.day == 15 -> l.dayName
        else -> null
    }
    return LunarLabel(text, holy = false, fast = label.fast, plain = term == null && l.day != 1)
}

/** 六齋日 or 十齋日, what one day is (where [label] names the set chosen in 設定). */
fun FastDays.dayLabel(): Int = when (this) {
    FastDays.Six -> R.string.fast_six_day
    else -> R.string.fast_ten_day
}

/** 六齋 or 十齋, the short mark a cell or a week's head carries. */
fun FastDays.short(): Int = when (this) {
    FastDays.Six -> R.string.fast_six_short
    else -> R.string.fast_ten_short
}

/** 十月十九 · 小雪 · 六齋日: a day's own line under its date in the day view, the holy day left to the band. */
@Composable
fun dayLunarLine(day: LocalDate, fast: FastDays): AnnotatedString? {
    val l = Lunar.of(day) ?: return null
    val letter = LocalInterfaceScript.current
    val kind = HolyDays.fastKind(l, Lunar.monthLength(day) ?: 30, fast)
    val kept = kind?.let { stringResource(it.dayLabel()) }
    return lunarWords(listOfNotNull(l.name, SolarTerms.on(day)).map(letter::invoke), listOfNotNull(kept))
}

/** 丙午年 九月十九 · 霜降 · 觀世音菩薩出家日 · 六齋日, with the fast days of [fast] marked. */
@Composable
fun lunarLine(day: LocalDate, fast: FastDays): AnnotatedString? {
    val l = Lunar.of(day) ?: return null
    return lunarLine(day, HolyDays.fastKind(l, Lunar.monthLength(day) ?: 30, fast))
}

/**
 * 丙午年 九月十九 · 霜降 · 觀世音菩薩出家日, and 六齋日 or 十齋日 as [fast] is; the 干支 year only with [year]. The holy day
 * and the fast day are in the lotus's colour, the rest in whatever colour the line is set in.
 */
@Composable
fun lunarLine(day: LocalDate, fast: FastDays?, year: Boolean = true): AnnotatedString? {
    val l = Lunar.of(day) ?: return null
    val letter = LocalInterfaceScript.current
    val plain = listOfNotNull(if (year) stringResource(R.string.lunar_line, l.yearName, l.name) else l.name, SolarTerms.on(day)).map(letter::invoke)
    val marked = listOfNotNull(HolyDays.on(l, Lunar.monthLength(day) ?: 30)?.name?.let(letter::invoke), fast?.let { stringResource(it.dayLabel()) })
    return lunarWords(plain, marked)
}

/** [plain] then [marked], joined by " · ", the marked words in a holy day's red. */
@Composable
private fun lunarWords(plain: List<String>, marked: List<String>): AnnotatedString {
    val lotus = Lotus.colors.holiday
    return buildAnnotatedString {
        (plain + marked).forEachIndexed { i, part ->
            if (i > 0) append(" · ")
            if (i >= plain.size) withStyle(SpanStyle(color = lotus)) { append(part) } else append(part)
        }
    }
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
    Repeat.LunarTwiceMonthly -> R.string.repeat_lunar_twice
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
/** A count too long for a day's cell, shortened by [step] (萬 is 10,000; English says k, 1,000) with [unit] after it. */
fun compactCount(n: Int, unit: String, step: Int = 10_000): String = when {
    n < 10_000 -> n.toString()
    else -> "%.1f".format(n / step.toDouble()).removeSuffix(".0") + unit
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

/**
 * A holy day's name as Lifebear marks a holiday (11-28): white words on a red bar across the cell ([across]), or just
 * round the words where a day has room, cut at its last whole character.
 */
@Composable
internal fun HolyBar(name: String, modifier: Modifier = Modifier, across: Boolean = true) {
    val cut = rememberWholeCut()
    Box(
        modifier
            .then(if (across) Modifier.fillMaxWidth().padding(horizontal = 1.dp) else Modifier)
            .clip(RoundedCornerShape(2.dp))
            .background(Lotus.colors.holiday)
            .padding(horizontal = 2.dp),
    ) {
        Text(
            name,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            onTextLayout = cut::measure,
            modifier = Modifier.wholeCut(cut),
        )
    }
}
