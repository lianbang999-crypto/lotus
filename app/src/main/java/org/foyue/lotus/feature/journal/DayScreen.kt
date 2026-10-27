package org.foyue.lotus.feature.journal

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.today
import org.foyue.lotus.data.Category
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import java.time.LocalDate
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.core.FastDays
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.padding
import org.foyue.lotus.ui.theme.Lotus

class DayViewModel(private val c: AppContainer, val day: LocalDate) : ViewModel() {
    val detail: StateFlow<DayDetail?> = c.agenda.day(day).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val categories: StateFlow<Map<String, Category>> = c.agenda.categories()
        .map { list -> list.associateBy { it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val isToday: Boolean get() = day == c.time.today()

    fun setDone(o: Occurrence, done: Boolean) = c.agenda.setDone(o, done)
}

/** One day on a page of its own, for reminders and links from chat; the month shows the same list in its drawer. */
@Composable
fun DayScreen(
    date: String,
    onBack: () -> Unit,
    onOpen: (Route) -> Unit,
    onGoToDay: (LocalDate) -> Unit,
    onSelectTab: (Tab) -> Unit,
) {
    val day = LocalDate.parse(date)
    val vm = lotusViewModel(key = "day-$date") { DayViewModel(it, day) }
    val detail by vm.detail.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val settings = LocalAppContainer.current.settings
    val lunar by settings.calendarLunar.collectAsStateWithLifecycle(initialValue = true)
    val fast by settings.fastDays.collectAsStateWithLifecycle(initialValue = FastDays.None)

    Column(Modifier.fillMaxSize()) {
        TopBar(dayTitle(day), onBack = onBack) {
            IconButton(onClick = { onOpen(Route.JournalItem(null, date)) }) {
                Icon(LotusIcons.Plus, stringResource(R.string.journal_add_on_day))
            }
            IconButton(onClick = { onGoToDay(day.minusDays(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, stringResource(R.string.journal_previous_day))
            }
            IconButton(onClick = { onGoToDay(day.plusDays(1)) }) {
                Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, stringResource(R.string.journal_next_day))
            }
        }
        if (lunar) {
            lunarLine(day, fast)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft, modifier = Modifier.padding(start = 20.dp, end = 16.dp, bottom = 8.dp))
            }
        }
        Hairline()
        val d = detail
        if (d == null) {
            Loading()
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
                dayEntries(day, d, vm.isToday, categories, vm::setDone, onOpen, onSelectTab)
            }
        }
    }
}
