package org.foyue.lotus.feature.home

import androidx.compose.foundation.Image
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.FloatingCircle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.data.Repeat
import org.foyue.lotus.feature.journal.clock
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.outlined.Check
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import androidx.compose.runtime.saveable.rememberSaveable
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.feature.chat.ChatScreen
import androidx.compose.material3.TextButton
import org.foyue.lotus.ui.components.drawLeftRule
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LocalLaunchReady
import org.foyue.lotus.feature.journal.lunarLine
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.corpus.dailyIndex
import org.foyue.lotus.corpus.dailyWorthy
import org.foyue.lotus.corpus.Passage
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.reader.RecentArticle
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.components.GREETING_MS
import org.foyue.lotus.ui.components.LotusAvatar
import org.foyue.lotus.ui.components.LotusBirth
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import java.text.NumberFormat
import java.time.LocalDate

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    val today: StateFlow<Int> = c.counter.today.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)
    val counter: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CounterSettings())
    val lastRead: StateFlow<RecentArticle?> = c.database.reading().recent(1)
        .map { list ->
            val p = list.firstOrNull() ?: return@map null
            c.corpus.titles(listOf(p.articleId))[p.articleId]?.let { RecentArticle(p.articleId, it.first, it.second) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Today's journal items, following the date across midnight. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val agenda: StateFlow<List<Occurrence>> = c.time.dates()
        .flatMapLatest { c.agenda.occurrences(it, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayKey: String get() = c.time.now().toLocalDate().toString()

    /** Marks a 定課 done for its day, or not; a tap on its ring. */
    fun toggle(o: Occurrence) {
        viewModelScope.launch { c.agenda.setDoneNow(o.item, o.day, !o.done) }
    }

    private var passages: List<Passage>? = null

    /**
     * 今日一則: a short passage of the 嘉言錄, the same all day, read from the book on the
     * phone. No model is asked, so the words and where they are from are always exact.
     */
    val passage: StateFlow<Passage?> = c.time.dates()
        .map { day ->
            val all = passages ?: runCatching { c.corpus.shortPassages(DAILY_BOOK, 24, 120).filter(::dailyWorthy) }
                .getOrDefault(emptyList()).also { passages = it }
            all.takeIf { it.isNotEmpty() }?.let { it[dailyIndex(day, it.size)] }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** How 蓮寶 appears as the page opens; noted at once, so it happens only the once. */
    suspend fun opening(): Opening {
        val day = todayKey
        val o = openingOf(born = c.settings.born.first(), greetedToday = c.settings.greetedOn.first() == day)
        if (o == Opening.Birth) c.settings.markBorn()
        if (o != Opening.None) c.settings.greeted(day)
        return o
    }

    fun greeting(): Int = when (c.time.now().hour) {
        in 4..5 -> R.string.greet_dawn
        in 6..10 -> R.string.greet_morning
        in 11..12 -> R.string.greet_noon
        in 13..17 -> R.string.greet_afternoon
        in 18..21 -> R.string.greet_evening
        else -> R.string.greet_night
    }
}

/**
 * The 蓮寶 tab: one long conversation with 蓮寶 (Muse's main chat), opening on today's page.
 * Above the talk: 蓮寶 and a greeting, 今日一則 and today's practice; they scroll away as
 * the conversation goes on, and 蓮寶 shrinks into the bar. The first open of each day starts
 * at the top of the page, other opens at the latest words.
 */
@Composable
fun HomeScreen(onOpen: (Route) -> Unit, onSelectTab: (Tab) -> Unit, onEditDraft: (AssistantDraft) -> Unit, onAdd: (() -> Unit)? = null) {
    val vm = lotusViewModel { HomeViewModel(it) }
    val today by vm.today.collectAsStateWithLifecycle()
    val counter by vm.counter.collectAsStateWithLifecycle()
    val lastRead by vm.lastRead.collectAsStateWithLifecycle()
    val passage by vm.passage.collectAsStateWithLifecycle()
    val agenda by vm.agenda.collectAsStateWithLifecycle()
    val script = LocalScript.current

    // The first open of all: the lotus birth (Muse's hatch). The first open of a day:
    // palms together, as Muse waves. Otherwise 蓮寶 is simply at rest, or at work.
    var opening by remember { mutableStateOf<Opening?>(null) }
    var startAtTop by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        val o = vm.opening()
        if (startAtTop == null) startAtTop = o != Opening.None
        opening = o
        if (o == Opening.Greeting) {
            delay(GREETING_MS)
            opening = Opening.None
        }
    }
    // The launch screen stays while the setting is read, rather than a flash of the wrong place.
    val top = startAtTop ?: return Box(Modifier.fillMaxSize())
    val launched = LocalLaunchReady.current
    LaunchedEffect(Unit) { launched() }

    val agents = LocalAppContainer.current.agents
    val lunarOn by LocalAppContainer.current.settings.calendarLunar.collectAsStateWithLifecycle(initialValue = true)
    val lotusName = stringResource(R.string.agent_lotus)
    val talkToLotus = stringResource(R.string.panel_open)
    ChatScreen(
        threadId = null,
        agent = Agent.Lotus,
        quote = null,
        onBack = {},
        onOpenSource = { id, p -> onOpen(Route.Reader(id, p, tab = Tab.Home)) },
        onHistory = { onOpen(Route.ChatHistory()) },
        onOpenThread = { id, agent -> onOpen(Route.Chat(id, agent)) },
        onSettings = { onOpen(Route.Settings()) },
        onOpenDay = { onOpen(Route.JournalDay(it)) },
        onEditDraft = onEditDraft,
        onAboutMe = { onOpen(Route.AboutMe()) },
        onAdd = onAdd,
        main = true,
        startAtTop = top,
        headerItems = HEADER_ITEMS,
        header = { mood, openPanel ->
            item(key = "lotus") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    when (opening) {
                        null -> Box(Modifier.size(128.dp))
                        Opening.Birth -> LotusBirth(Modifier.size(128.dp)) { opening = Opening.None }
                        else -> LotusAvatar(
                            // The page's 蓮寶 is the conversation's: it greets, then works and waits with it.
                            if (opening == Opening.Greeting) LotusMood.Greeting else mood,
                            Modifier
                                .size(128.dp)
                                .clip(CircleShape)
                                .clickable(onClickLabel = talkToLotus, role = Role.Button, onClick = openPanel)
                                .semantics { contentDescription = lotusName },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(vm.greeting()), style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(stringResource(R.string.home_subtitle), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                    // Today by the lunar calendar too, and its holy day, as a Buddhist almanac shows it.
                    if (lunarOn) {
                        lunarLine(LocalDate.parse(vm.todayKey), false)?.let {
                            Spacer(Modifier.height(2.dp))
                            Text(it, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                        }
                    }
                }
            }
            item(key = "daily") {
                passage?.let { p ->
                    val asker = agents.forCollection(p.collectionId)
                    DailyPassage(
                        p,
                        onOpen = { onOpen(Route.Reader(p.articleId, p.paragraph)) },
                        // The question carries the source text, as the reader's 問這一段 does, so the answer's quotes stay checkable.
                        onAsk = asker?.let { a -> { onOpen(Route.Chat(null, a.agent, Quote(p.articleId, p.sourceRef, p.paragraph, p.articleTitle, p.text))) } },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            item(key = "today") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    Text(
                        stringResource(R.string.home_today),
                        style = MaterialTheme.typography.labelLarge,
                        color = Lotus.colors.inkFaint,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                    )
                    TodayRow(
                        icon = LotusIcons.Mala,
                        title = stringResource(R.string.home_nianfo_today),
                        value = NumberFormat.getIntegerInstance().format(today) + " " + stringResource(R.string.home_nianfo_unit),
                        progress = if (counter.dailyGoal > 0) (today.toFloat() / counter.dailyGoal).coerceAtMost(1f) else null,
                        onClick = { onSelectTab(Tab.Nianfo) },
                    )
                    Hairline()
                    val read = lastRead
                    TodayRow(
                        icon = LotusIcons.Book,
                        title = stringResource(if (read != null) R.string.home_continue else R.string.home_start_reading),
                        caption = read?.title?.let { script(it) } ?: stringResource(R.string.home_start_reading_hint),
                        captionIsText = true,
                        onClick = { if (read != null) onOpen(Route.Reader(read.articleId)) else onSelectTab(Tab.Read) },
                    )
                    Hairline()
                    // 定課 have their own rows below; the day's other items are counted here.
                    val others = agenda.filterNot { isPractice(it.item) }
                    val todos = others.filter { it.item.kind == RecordType.Todo }
                    val events = others.count { it.item.kind == RecordType.Event }
                    val open = todos.count { !it.done }
                    TodayRow(
                        icon = LotusIcons.CalendarPage,
                        title = stringResource(R.string.home_agenda),
                        value = when {
                            others.isEmpty() -> null
                            open == 0 && events == 0 -> stringResource(R.string.home_agenda_done)
                            else -> stringResource(R.string.home_agenda_value, open, events)
                        },
                        caption = others.firstOrNull { !it.done }?.item?.title ?: stringResource(R.string.home_agenda_empty),
                        onClick = { onOpen(Route.JournalDay(vm.todayKey)) },
                    )
                    Hairline()
                    agenda.filter { isPractice(it.item) }.forEach { o ->
                        PracticeRow(
                            o,
                            onToggle = { vm.toggle(o) },
                            onOpen = { onOpen(Route.JournalItem(o.item.id, o.day.toString(), tab = Tab.Home)) },
                        )
                        Hairline()
                    }
                    TextButton(
                        onClick = {
                            onOpen(
                                Route.JournalItem(
                                    null,
                                    vm.todayKey,
                                    tab = Tab.Home,
                                    preset = Preview(Preview.Action.Create, type = RecordType.Todo.id, repeat = Repeat.Daily, category = PRACTICE_CATEGORY),
                                ),
                            )
                        },
                        modifier = Modifier.padding(top = 4.dp),
                    ) { Text(stringResource(R.string.home_practice_add), color = Lotus.colors.accent) }
                }
            }
        },
    )
}

/** The page's own items above the conversation: 蓮寶 and the greeting, 今日一則, today's practice. */
private const val HEADER_ITEMS = 3

/**
 * One line of today's practice: a thin icon, what it is, how far along. No card
 * behind it; rows are parted by hairlines, as in Muse's lists.
 */
@Composable
private fun TodayRow(
    icon: ImageVector,
    title: String,
    value: String? = null,
    caption: String? = null,
    captionIsText: Boolean = false,
    progress: Float? = null,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
            }
            if (caption != null) {
                Text(
                    caption,
                    style = MaterialTheme.typography.bodySmall,
                    // A title from the scripture reads in the reading face.
                    fontFamily = if (captionIsText) ReadingFont else null,
                    color = Lotus.colors.inkFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (progress != null) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(2.dp).clip(RoundedCornerShape(1.dp)),
                    color = Lotus.colors.accent,
                    trackColor = Lotus.colors.hairline,
                    strokeCap = StrokeCap.Round,
                    drawStopIndicator = {},
                )
            }
        }
    }
}

/**
 * One 定課: a ring to mark it done today (the calendar's sign for a to-do), its name and
 * time. Done is shown quietly; there is no tally of days.
 */
@Composable
private fun PracticeRow(o: Occurrence, onToggle: () -> Unit, onOpen: () -> Unit) {
    val name = o.item.title
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onOpen),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val state = stringResource(if (o.done) R.string.home_practice_done else R.string.home_practice_open)
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .toggleable(value = o.done, role = Role.Checkbox, onValueChange = { onToggle() })
                .semantics { contentDescription = name; stateDescription = state },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .then(
                        if (o.done) Modifier.background(Lotus.colors.accent)
                        else Modifier.border(1.5.dp, Lotus.colors.inkSoft, CircleShape),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (o.done) Icon(Icons.Outlined.Check, null, tint = Lotus.colors.paper, modifier = Modifier.size(14.dp))
            }
        }
        Text(
            name,
            style = MaterialTheme.typography.bodyLarge,
            color = if (o.done) Lotus.colors.inkFaint else Lotus.colors.ink,
            modifier = Modifier.weight(1f).padding(start = 4.dp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        o.item.time?.let { t -> Text(clock(t), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint) }
    }
}

/**
 * 今日一則: the day's passage in the reading face, where it is from, a tap to read it in
 * place and a way to ask about it. No card behind it, only a thin rule at its side.
 */
@Composable
private fun DailyPassage(p: Passage, onOpen: () -> Unit, onAsk: (() -> Unit)?, modifier: Modifier = Modifier) {
    val script = LocalScript.current
    Column(modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.home_daily),
            style = MaterialTheme.typography.labelLarge,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(R.string.home_daily_open), onClick = onOpen)
                .drawLeftRule(Lotus.colors.lotus)
                .padding(start = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val (words, origin) = p.shown()
            Text(script(words), style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont, color = Lotus.colors.ink)
            Text(
                "——《${script(p.bookTitle)}》〈${script(p.articleTitle)}〉" + (origin?.let { "\n" + script(it) } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
        }
        if (onAsk != null) {
            TextButton(onClick = onAsk, modifier = Modifier.padding(start = 4.dp)) {
                Text(stringResource(R.string.reader_ask), color = Lotus.colors.accent)
            }
        }
    }
}

/** How 蓮寶 appears when the home page opens. */
enum class Opening { Birth, Greeting, None }

/** Born once on the first open of all; greets on the first open of each day after. */
fun openingOf(born: Boolean, greetedToday: Boolean): Opening = when {
    !born -> Opening.Birth
    !greetedToday -> Opening.Greeting
    else -> Opening.None
}

/** The book 今日一則 is drawn from: 印光大師嘉言錄, which the app always carries. */
private const val DAILY_BOOK = "jy"
