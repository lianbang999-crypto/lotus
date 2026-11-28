package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import org.foyue.lotus.AppContainer
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.R
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.DayCount
import org.foyue.lotus.data.PracticeDayTotal
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.feature.home.isPractice
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.dayTitle
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus

/** One 功課's count, in its own unit, under the name it is shown by. */
data class PracticeCount(val name: String, val count: Long, val unit: PracticeUnit, val word: String? = null)

/** A day of the record: what was counted, the 定課 done, and how many articles were read. */
data class RecordDay(val day: LocalDate, val counts: List<PracticeCount>, val routines: List<String>, val read: Int = 0)

/** A month of the record: each 功課's total, then the days that hold anything, newest first. */
data class RecordMonth(val totals: List<PracticeCount>, val days: List<RecordDay>)

/**
 * Puts a month together from the counts and the 定課 done. Each 功課 keeps its own unit; counts
 * of different units are never added together. Nothing here is a score or a run of days.
 */
fun recordMonth(rows: List<PracticeDayTotal>, done: List<Occurrence>, settings: CounterSettings, read: List<DayCount> = emptyList()): RecordMonth {
    val totals = rows.groupBy { it.practice }
        .map { (p, l) -> PracticeCount(settings.nameOf(p), l.sumOf { it.total.toLong() }, settings.unitOf(p), settings.unitWordOf(p)) }
        .sortedByDescending { it.count }
    val counts = rows.groupBy { LocalDate.parse(it.day) }
    val routines = done.filter { it.done && isPractice(it.item) }.groupBy { it.day }
    val reads = read.filter { it.n > 0 }.associate { LocalDate.parse(it.day) to it.n }
    val days = (counts.keys + routines.keys + reads.keys).sortedDescending().map { d ->
        RecordDay(
            d,
            counts[d].orEmpty().map { PracticeCount(settings.nameOf(it.practice), it.total.toLong(), settings.unitOf(it.practice), settings.unitWordOf(it.practice)) }.sortedByDescending { it.count },
            routines[d].orEmpty().map { it.item.title },
            reads[d] ?: 0,
        )
    }
    return RecordMonth(totals, days)
}

class PracticeRecordsViewModel(private val c: AppContainer) : ViewModel() {
    val thisMonth: YearMonth = YearMonth.from(c.time.now())
    val month = MutableStateFlow(thisMonth)

    @OptIn(ExperimentalCoroutinesApi::class)
    val record: StateFlow<RecordMonth?> = month.flatMapLatest { m ->
        val from = m.atDay(1)
        val to = m.atEndOfMonth()
        combine(
            c.database.recitation().practiceTotalsBetween(from.toString(), to.toString()),
            c.agenda.occurrences(from, minOf(to, c.time.now().toLocalDate())),
            c.settings.counter,
            c.database.reading().readCounts(from.toString(), to.toString()),
        ) { rows, occ, settings, read -> recordMonth(rows, occ, settings, read) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 打卡's days, for the month at the head of the page. */
    val checkIns: StateFlow<CheckIns?> = c.checkIns().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun step(by: Long) {
        month.value = month.value.plusMonths(by).coerceAtMost(thisMonth)
    }
}

/**
 * 打卡: a month at a time, its days with a lotus on each practised and how many there were, then each 功課's total
 * in its own unit, then each day that holds anything. A day opens in the journal. No chart, no run of days, nothing
 * to compare.
 */
@Composable
fun PracticeRecordsScreen(onOpen: (Route) -> Unit, onBack: () -> Unit) {
    val vm = lotusViewModel { PracticeRecordsViewModel(it) }
    val month by vm.month.collectAsStateWithLifecycle()
    val record by vm.record.collectAsStateWithLifecycle()
    val checkIns by vm.checkIns.collectAsStateWithLifecycle()
    val number = NumberFormat.getIntegerInstance()

    @Composable
    fun line(counts: List<PracticeCount>): String =
        counts.map { it.name + " " + number.format(it.count) + " " + labelOf(it.unit, it.word) }.joinToString(" · ")

    Column(Modifier.fillMaxSize()) {
        TopBar(stringResource(R.string.checkin_title), onBack = onBack)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TipIconButton(LotusIcons.ChevronLeft, stringResource(R.string.records_prev), onClick = { vm.step(-1) })
            Text(
                stringResource(R.string.records_month, month.year, month.monthValue),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TipIconButton(
                LotusIcons.ChevronRight,
                stringResource(R.string.records_next),
                onClick = { vm.step(1) },
                enabled = month < vm.thisMonth,
                tint = if (month < vm.thisMonth) Lotus.colors.ink else Lotus.colors.hairline,
            )
        }
        val r = record ?: return@Column
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            checkIns?.let { s ->
                item(key = "month") {
                    CheckInMonth(month, s, onDay = { onOpen(Route.JournalDay(it.toString())) })
                    Hairline(Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }
            }
            if (r.days.isEmpty()) {
                item(key = "empty") {
                    Text(
                        stringResource(R.string.records_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = Lotus.colors.inkFaint,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                    )
                }
            }
            if (r.totals.isNotEmpty()) {
                item {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.records_month_total), style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkFaint)
                        r.totals.forEach { t ->
                            Row {
                                Text(LocalInterfaceScript.current(t.name), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                Text(number.format(t.count) + " " + labelOf(t.unit, t.word), style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkSoft)
                            }
                        }
                    }
                    Hairline(Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }
            }
            items(r.days, key = { it.day.toString() }) { d ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable { onOpen(Route.JournalDay(d.day.toString())) }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(dayTitle(d.day), style = MaterialTheme.typography.titleSmall)
                    if (d.counts.isNotEmpty()) Text(line(d.counts), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                    if (d.routines.isNotEmpty()) {
                        Text(stringResource(R.string.records_routines_done, d.routines.joinToString("、")), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                    }
                    if (d.read > 0) {
                        Text(stringResource(R.string.records_read, d.read), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                    }
                }
            }
        }
    }
}
