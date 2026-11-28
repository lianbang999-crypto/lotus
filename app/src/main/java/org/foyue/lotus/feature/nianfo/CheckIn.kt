package org.foyue.lotus.feature.nianfo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.dates
import org.foyue.lotus.feature.home.PRACTICE_CATEGORY
import org.foyue.lotus.feature.journal.dayTitle
import org.foyue.lotus.feature.journal.weekdayNarrow
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.Decelerate
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

/*
 * 打卡 (the user, 11-27: 「我們這個是幫助大家每天來打卡學習的，培養修行的良好習慣」). A day is marked by itself when
 * anything of practice was done on it: a count of any 功課 in any unit, a 定課 done, an article read in the reader. There
 * is nothing more to tap, so a day practised is never lost to a check-in forgotten. Each such day is one lotus, in the
 * hand of the 回向 lotus (`paintOpening`); a day not practised is plain paper, never a bud waiting, never red. The days
 * are told only as how many in all, a number that only grows: no run of days, nothing that breaks or starts again at
 * nought, no reward, no rank, nothing set beside another month or another person. The 功過格 is not among them (it is
 * the user's own and is shown nowhere else), nor the 放生池 (a toy), nor 聽 (listening is never counted).
 */

/** The days practised on, worked out from what is kept; nothing of its own is stored. */
data class CheckIns(val today: LocalDate, val days: Set<LocalDate>) {
    /** Every day practised on, all told. */
    val all: Int get() = days.size
    val todayDone: Boolean get() = today in days
}

/** The days practised on, up to [today]: those something was counted on, a 定課 done on, an article read on. */
fun checkInDays(counted: List<String>, routines: List<String>, read: List<String>, today: LocalDate): Set<LocalDate> =
    (counted.asSequence() + routines + read)
        .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        .filter { !it.isAfter(today) }
        .toSet()

/** The last seven days, today last, each with whether it was practised on. */
fun lastWeek(c: CheckIns): List<Pair<LocalDate, Boolean>> =
    (6L downTo 0L).map { c.today.minusDays(it) }.map { it to (it in c.days) }

/** How many days of [month] were practised on. */
fun daysIn(c: CheckIns, month: YearMonth): Int = c.days.count { YearMonth.from(it) == month }

/** [CheckIns], kept current as anything is counted, done or read, and across midnight. */
fun AppContainer.checkIns(): Flow<CheckIns> = combine(
    time.dates(),
    database.recitation().countedDays(),
    database.records().practiceDoneDays(PRACTICE_CATEGORY),
    database.reading().readDays(),
) { today, counted, routines, read -> CheckIns(today, checkInDays(counted, routines, read, today)) }

/** About three beats, as a flower opens: slower than anything a finger asks for. */
private const val OPEN_MS = 1_100

/**
 * The 功課 page's 打卡: the last seven days as seven places, today's at the right, a lotus on each day practised; under
 * them how many days in all. The first time today is seen practised on this page, its lotus opens from the bud, with a
 * light touch as it comes full, and after that it is simply open ([opened] is the last day that was seen; null until it
 * is read). A tap opens the month ([onOpen]).
 */
@Composable
internal fun CheckInStrip(state: CheckIns?, opened: String?, onOpened: (LocalDate) -> Unit, onOpen: () -> Unit) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val bloom = remember { Animatable(1f) }
    val still = rememberAnimationsOff()
    val haptic = LocalHapticFeedback.current
    LaunchedEffect(state?.today, state?.todayDone, opened) {
        val s = state ?: return@LaunchedEffect
        if (!s.todayDone || opened == null) return@LaunchedEffect
        if (opened == s.today.toString() || still) {
            bloom.snapTo(1f)
        } else {
            bloom.snapTo(0f)
            // The page settles first, so the opening is seen rather than passed.
            delay(BEAT_MS.toLong())
            bloom.animateTo(1f, tween(OPEN_MS, easing = Decelerate))
            haptic.performHapticFeedback(HapticFeedbackType.Confirm)
        }
        onOpened(s.today)
    }
    val week = state?.let { lastWeek(it) }
    val line = when {
        state == null -> " "
        state.all == 0 -> stringResource(R.string.checkin_first)
        else -> stringResource(R.string.checkin_days, number.format(state.all))
    }
    val said = if (state == null) "" else stringResource(R.string.checkin_strip, week.orEmpty().count { it.second }, number.format(state.all))
    val openLabel = stringResource(R.string.checkin_open)
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClickLabel = openLabel, role = Role.Button, onClick = onOpen)
            .clearAndSetSemantics {
                contentDescription = said
                role = Role.Button
                onClick(openLabel) { onOpen(); true }
            }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            (week ?: (6L downTo 0L).map { LocalDate.MIN to false }).forEach { (day, done) ->
                val isToday = state != null && day == state.today
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    DayLotus(
                        open = if (!done) null else if (isToday) ({ bloom.value }) else ({ 1f }),
                        place = isToday,
                        size = 36.dp,
                    )
                    Text(
                        when {
                            state == null -> " "
                            isToday -> stringResource(R.string.journal_today)
                            else -> weekdayNarrow(day.dayOfWeek)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isToday) Lotus.colors.ink else Lotus.colors.inkFaint,
                        maxLines = 1,
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(line, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.weight(1f))
            Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.size(18.dp))
        }
    }
}

/**
 * One day's place: a lotus [open] as far as it says (read only in drawing, so an opening asks for no new layout), or,
 * on a day not practised, plain paper: a small faint dot, and for today ([place]) a faint brush ring where its lotus
 * will be. [dot] false leaves a day not practised empty, as the month does, whose number already marks the place.
 */
@Composable
internal fun DayLotus(open: (() -> Float)?, place: Boolean, size: Dp, dot: Boolean = true) {
    val tones = stageTones()
    val faint = Lotus.colors.hairline
    Canvas(Modifier.size(size)) {
        val units = size.value
        scale(density, density, Offset.Zero) {
            translate(units / 2f, units / 2f) {
                val k = units / 24f
                scale(k, k, Offset.Zero) {
                    when {
                        open != null -> paintOpening(tones, open())
                        place -> brush(oval(0f, 0f, 8.5f, 8.5f, n = 40), 0.9f, tones.line, closed = true, alpha = 0.4f, breath = 4f)
                        dot -> wash(oval(0f, 0f, 1.6f, 1.6f, n = 12), faint)
                    }
                }
            }
        }
    }
}

/**
 * A month of 打卡 for the record page: the weekdays from the phone's own first, each day's number and, on a day
 * practised, its lotus; under it how many days of the month. A day up to today opens in the journal.
 */
@Composable
internal fun CheckInMonth(month: YearMonth, state: CheckIns, onDay: (LocalDate) -> Unit) {
    val weekStart = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val first = month.atDay(1)
    val lead = (first.dayOfWeek.value - weekStart.value + 7) % 7
    val length = month.lengthOfMonth()
    val rows = (lead + length + 6) / 7
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            for (i in 0 until 7) {
                Text(
                    weekdayNarrow(weekStart.plus(i.toLong())),
                    style = MaterialTheme.typography.labelSmall,
                    color = Lotus.colors.inkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                )
            }
        }
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val n = r * 7 + col - lead + 1
                    if (n < 1 || n > length) {
                        Spacer(Modifier.weight(1f))
                        continue
                    }
                    val day = month.atDay(n)
                    val done = day in state.days
                    val future = day.isAfter(state.today)
                    val said = if (done) stringResource(R.string.checkin_day_done, dayTitle(day)) else dayTitle(day)
                    Column(
                        Modifier
                            .weight(1f)
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .then(if (future) Modifier else Modifier.clickable(role = Role.Button) { onDay(day) })
                            .semantics { contentDescription = said },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            n.toString(),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (day == state.today) FontWeight.Bold else FontWeight.Normal),
                            color = when {
                                day == state.today -> Lotus.colors.ink
                                future -> Lotus.colors.hairline
                                else -> Lotus.colors.inkSoft
                            },
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        DayLotus(open = if (done) ({ 1f }) else null, place = false, size = 28.dp, dot = false)
                    }
                }
            }
        }
        Text(
            stringResource(R.string.checkin_month, daysIn(state, month)),
            style = MaterialTheme.typography.bodyMedium,
            color = Lotus.colors.inkSoft,
            modifier = Modifier.padding(start = 8.dp, top = 8.dp),
        )
    }
}
