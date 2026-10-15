package org.foyue.lotus.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

/** Wall-clock source. Reads the zone on every call so travel and zone changes take effect. */
fun interface TimeSource {
    fun now(): ZonedDateTime

    companion object {
        val System = TimeSource { ZonedDateTime.now() }
    }
}

fun TimeSource.today(): LocalDate = now().toLocalDate()

/** Emits today's date now and again just after each local midnight. */
fun TimeSource.dates(): Flow<LocalDate> = flow {
    while (true) {
        val now = now()
        emit(now.toLocalDate())
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        // Re-check at least hourly so a zone change or clock jump is picked up.
        delay(Duration.between(now, midnight).toMillis().coerceIn(1_000, 3_600_000) + 50)
    }
}.distinctUntilChanged()
