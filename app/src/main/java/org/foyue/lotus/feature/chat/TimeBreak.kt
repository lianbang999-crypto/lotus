package org.foyue.lotus.feature.chat

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Quiet this long, and the conversation shows the day and time again (Muse's date line). */
const val BREAK_HOURS = 3L

/**
 * Whether a user message at [at] opens with a line of its day and time: the first of the
 * conversation, the first of a new day, or the first after [BREAK_HOURS] of quiet since [prev].
 */
fun opensTalk(prev: Long?, at: Long, zone: ZoneId): Boolean {
    if (prev == null) return true
    val p = Instant.ofEpochMilli(prev).atZone(zone)
    val t = Instant.ofEpochMilli(at).atZone(zone)
    return p.toLocalDate() != t.toLocalDate() || Duration.between(p, t).toHours() >= BREAK_HOURS
}
