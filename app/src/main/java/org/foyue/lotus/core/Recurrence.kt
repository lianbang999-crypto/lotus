package org.foyue.lotus.core

import org.foyue.lotus.data.Record
import org.foyue.lotus.data.Repeat
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

/**
 * When a to-do or event occurs. A monthly item on the 31st skips months without a
 * 31st, and a yearly item on 29 February occurs only in leap years, rather than
 * drifting to another day the user did not choose.
 *
 * Lunar items follow the custom instead: one kept on the 30th of a lunar month is kept on
 * the 29th when the month has no 30th, as 地藏菩薩聖誕 is. A lunar-monthly item comes in leap
 * months too (初一、十五 are kept every month); a lunar-yearly one only in the regular month.
 * 初一十五 ([Repeat.LunarTwiceMonthly]) names its own two days rather than the day it was
 * written on, so it falls on the 1st and the 15th of every lunar month from its first day on.
 */
data class Schedule(val start: LocalDate, val repeat: Repeat, val until: LocalDate? = null) {

    /** The first occurrence on or after [day], or null if there is none. */
    fun nextOnOrAfter(day: LocalDate): LocalDate? {
        val from = maxOf(day, start)
        val next = when (repeat) {
            Repeat.None -> start.takeIf { it >= from }
            Repeat.Daily -> from
            Repeat.Weekly -> from.plusDays(((start.dayOfWeek.value - from.dayOfWeek.value + 7) % 7).toLong())
            Repeat.Monthly -> {
                var month = from.withDayOfMonth(1)
                var found: LocalDate? = null
                // Any day of the month turns up within a year (the 31st within two months).
                repeat(13) {
                    if (found == null && start.dayOfMonth <= month.lengthOfMonth()) {
                        val d = month.withDayOfMonth(start.dayOfMonth)
                        if (d >= from) found = d
                    }
                    month = month.plusMonths(1)
                }
                found
            }
            Repeat.Yearly -> {
                var found: LocalDate? = null
                // 29 February comes round at least once in any eight years.
                for (year in from.year..from.year + 8) {
                    if (start.monthValue == 2 && start.dayOfMonth == 29 && !java.time.Year.isLeap(year.toLong())) continue
                    val d = LocalDate.of(year, start.monthValue, start.dayOfMonth)
                    if (d >= from) {
                        found = d
                        break
                    }
                }
                found
            }
            Repeat.LunarMonthly -> Lunar.of(start)?.let { s ->
                lunarMonthsFrom(from).take(3).map { it.first.plusDays((minOf(s.day, it.length) - 1).toLong()) }.firstOrNull { it >= from }
            }
            // 初一十五 keeps the two days themselves, whatever day of the month it was written on.
            Repeat.LunarTwiceMonthly -> lunarMonthsFrom(from).take(3)
                .flatMap { sequenceOf(it.first, it.first.plusDays(14)) }
                .firstOrNull { it >= from }
            Repeat.LunarYearly -> Lunar.of(start)?.let { s ->
                val year = Lunar.of(from)?.year ?: return@let null
                (year..year + 1).firstNotNullOfOrNull { y -> Lunar.toDate(y, s.month, s.day)?.takeIf { it >= from } }
            }
        }
        return next?.takeIf { until == null || it <= until }
    }

    fun occursOn(day: LocalDate): Boolean = nextOnOrAfter(day) == day

    /** Lunar months in order from the one holding [day], leap months included. */
    private fun lunarMonthsFrom(day: LocalDate): Sequence<LunarMonth> {
        val year = Lunar.of(day)?.year ?: return emptySequence()
        return generateSequence(year) { it + 1 }.takeWhile { it <= Lunar.LAST_YEAR }
            .flatMap { Lunar.months(it).asSequence() }
            .filter { !it.first.plusDays((it.length - 1).toLong()).isBefore(day) }
    }

    /** Every occurrence between [from] and [to], inclusive. */
    fun occurrences(from: LocalDate, to: LocalDate): List<LocalDate> {
        val out = ArrayList<LocalDate>()
        var d = nextOnOrAfter(from)
        while (d != null && d <= to) {
            out.add(d)
            d = nextOnOrAfter(d.plusDays(1))
        }
        return out
    }
}

val Record.schedule: Schedule
    get() = Schedule(LocalDate.parse(date), repeat, repeatUntil?.let(LocalDate::parse))

/** The last day of an event of several whole days; null for anything else. */
val Record.lastDay: LocalDate? get() = endDate?.let(LocalDate::parse)

/** The local time of a record's occurrences, if it has one. */
val Record.localTime: LocalTime? get() = time?.let { LocalTime.of(it / 60, it % 60) }

/** One reminder to deliver: for the occurrence on [day], at [at]. */
data class Reminder(val day: LocalDate, val at: ZonedDateTime)

/**
 * The next reminder for [item] strictly after [after], skipping occurrences of a
 * to-do already marked done. Null when the item has no time, no reminder, or no
 * further occurrence.
 *
 * Where the minutes ahead have already run out but the occurrence itself is still to come — a
 * thing written down just before it happens, 22:43 set down at 22:39 and reminded half an hour
 * ahead — the reminder comes on time instead of not at all ([leadHasPassed], which is how the
 * page says so before it is kept).
 */
fun nextReminder(item: Record, after: ZonedDateTime, isDone: (LocalDate) -> Boolean = { false }): Reminder? {
    val time = item.localTime ?: return null
    val before = item.remindBefore ?: return null
    val schedule = item.schedule
    // A reminder never comes after its occurrence, so nothing before today can be next.
    var day = schedule.nextOnOrAfter(after.toLocalDate())
    var guard = 0
    while (day != null && guard++ < 2_000) {
        val on = ZonedDateTime.of(day, time, after.zone)
        val ahead = on.minus(before.toLong(), ChronoUnit.MINUTES)
        val at = if (ahead.isAfter(after)) ahead else on
        if (at.isAfter(after) && !isDone(day)) return Reminder(day, at)
        day = schedule.nextOnOrAfter(day.plusDays(1))
    }
    return null
}

/**
 * Whether a reminder [before] minutes ahead of an occurrence at [at] has already gone by at [now]
 * while the occurrence itself is still to come, so that [nextReminder] sets it for [at] itself.
 * Quick add and the editor say it in a quiet line, so what is read is what will happen.
 */
fun leadHasPassed(at: ZonedDateTime, before: Int, now: ZonedDateTime): Boolean =
    before > 0 && at.isAfter(now) && !at.minus(before.toLong(), ChronoUnit.MINUTES).isAfter(now)
