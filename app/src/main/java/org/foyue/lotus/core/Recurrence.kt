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
        }
        return next?.takeIf { until == null || it <= until }
    }

    fun occursOn(day: LocalDate): Boolean = nextOnOrAfter(day) == day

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

/** The local time of a record's occurrences, if it has one. */
val Record.localTime: LocalTime? get() = time?.let { LocalTime.of(it / 60, it % 60) }

/** One reminder to deliver: for the occurrence on [day], at [at]. */
data class Reminder(val day: LocalDate, val at: ZonedDateTime)

/**
 * The next reminder for [item] strictly after [after], skipping occurrences of a
 * to-do already marked done. Null when the item has no time, no reminder, or no
 * further occurrence.
 */
fun nextReminder(item: Record, after: ZonedDateTime, isDone: (LocalDate) -> Boolean = { false }): Reminder? {
    val time = item.localTime ?: return null
    val before = item.remindBefore ?: return null
    val schedule = item.schedule
    // A reminder never comes after its occurrence, so nothing before today can be next.
    var day = schedule.nextOnOrAfter(after.toLocalDate())
    var guard = 0
    while (day != null && guard++ < 2_000) {
        val at = ZonedDateTime.of(day, time, after.zone).minus(before.toLong(), ChronoUnit.MINUTES)
        if (at.isAfter(after) && !isDone(day)) return Reminder(day, at)
        day = schedule.nextOnOrAfter(day.plusDays(1))
    }
    return null
}
