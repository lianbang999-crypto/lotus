package org.foyue.lotus.feature.journal

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.WeekFields
import java.util.Locale
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.today
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus

/** A month's days in rows of seven from [weekStart], with nulls before its first day. */
internal fun monthCells(month: YearMonth, weekStart: DayOfWeek): List<LocalDate?> {
    val lead = (month.atDay(1).dayOfWeek.value - weekStart.value + 7) % 7
    return List(lead) { null } + (1..month.lengthOfMonth()).map(month::atDay)
}

/** Every half hour of the day, and [initial] in its place if it is not on one. */
internal fun halfHours(initial: Int?): List<Int> =
    ((0 until 48).map { it * 30 } + listOfNotNull(initial?.takeIf { it in 0 until 24 * 60 })).distinct().sorted()

/**
 * A day in one tap: the month as a small grid in a sheet, ‹ › to another month, the chosen day in ink and today
 * ringed. No 確定: a tap is the choice, and a swipe down or Back is no choice. Days after [latest] cannot be chosen.
 */
@Composable
internal fun DateDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit, latest: LocalDate? = null) {
    val today = LocalAppContainer.current.time.today()
    val weekStart = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    var month by remember { mutableStateOf(YearMonth.from(initial)) }
    EditorBottomSheet(stringResource(R.string.item_date), onDismiss) {
        Column(Modifier.padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TipIconButton(LotusIcons.ChevronLeft, stringResource(R.string.journal_previous_month), { month = month.minusMonths(1) }, tint = Lotus.colors.inkSoft)
                Text(
                    stringResource(R.string.journal_year_month, month.year, month.monthValue),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                val later = latest == null || month < YearMonth.from(latest)
                TipIconButton(LotusIcons.ChevronRight, stringResource(R.string.journal_next_month), { if (later) month = month.plusMonths(1) }, tint = if (later) Lotus.colors.inkSoft else Lotus.colors.hairline)
            }
            Row(Modifier.fillMaxWidth()) {
                (0 until 7).forEach { i ->
                    Text(
                        weekdayNarrow(weekStart.plus(i.toLong())),
                        style = MaterialTheme.typography.labelSmall,
                        color = Lotus.colors.inkFaint,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    )
                }
            }
            val cells = remember(month, weekStart) { monthCells(month, weekStart) }
            Column(Modifier.selectableGroup()) {
                cells.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth()) {
                        (0 until 7).forEach { i ->
                            val d = week.getOrNull(i)
                            Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                                if (d != null) {
                                    val on = d == initial
                                    val open = latest == null || !d.isAfter(latest)
                                    val said = dayTitle(d)
                                    Box(
                                        Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(if (on) Lotus.colors.accent else Color.Transparent)
                                            .then(if (d == today && !on) Modifier.border(1.5.dp, Lotus.colors.accent, CircleShape) else Modifier)
                                            .selectable(selected = on, enabled = open, role = Role.RadioButton) { onPick(d) }
                                            .semantics { contentDescription = said },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            d.dayOfMonth.toString(),
                                            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Normal),
                                            color = when {
                                                on -> Lotus.colors.paper
                                                !open -> Lotus.colors.hairline
                                                else -> Lotus.colors.ink
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A time in one tap: the half hours of the day in a list that opens at the one shown, the chosen one ticked. A minute
 * between them is 「其他時間…」, the clock, or simply said in words.
 */
@Composable
internal fun TimeDialog(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit, title: String = stringResource(R.string.quick_time)) {
    var exact by remember { mutableStateOf(false) }
    if (exact) {
        ExactTime(initial, onPick, onDismiss = { exact = false })
        return
    }
    val times = remember(initial) { halfHours(initial) }
    val list = rememberLazyListState((times.indexOf(initial) - 2).coerceAtLeast(0))
    EditorBottomSheet(title, onDismiss) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp).selectableGroup(), state = list) {
            item(key = "exact") {
                Text(
                    stringResource(R.string.item_time_other),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = false, role = Role.Button) { exact = true }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
            items(times, key = { it }) { t ->
                val on = t == initial
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(selected = on, role = Role.RadioButton) { onPick(t) }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(clock(t), style = MaterialTheme.typography.bodyLarge, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                    if (on) Icon(LotusIcons.Check, null)
                }
            }
        }
    }
}

/** The clock, for a minute between the half hours. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExactTime(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(initialHour = initial / 60, initialMinute = initial % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        text = { TimePicker(state = state) },
    )
}
