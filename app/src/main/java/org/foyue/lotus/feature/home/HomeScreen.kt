package org.foyue.lotus.feature.home

import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.Hairline
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import org.foyue.lotus.update.UpdateState
import org.foyue.lotus.AppContainer
import androidx.compose.runtime.saveable.rememberSaveable
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.feature.chat.ChatScreen
import org.foyue.lotus.ui.components.drawLeftRule
import org.foyue.lotus.ui.theme.AppLook
import org.foyue.lotus.ui.theme.LocalLook
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.LocalLaunchReady
import org.foyue.lotus.feature.journal.lunarLine
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.corpus.DailyRef
import org.foyue.lotus.corpus.Passage
import org.foyue.lotus.R
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.share.Poster
import org.foyue.lotus.share.PosterSheet
import org.foyue.lotus.share.passagePoster
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.routeOf
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.components.GREETING_MS
import org.foyue.lotus.ui.lotus.LotusArt
import org.foyue.lotus.ui.lotus.LotusBirth
import org.foyue.lotus.ui.lotus.LotusHero
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.foyue.lotus.feature.nianfo.label
import org.foyue.lotus.feature.nianfo.unitLabel

class HomeViewModel(private val c: AppContainer) : ViewModel() {
    /** Today's count of each 功課; the page shows the one being counted. */
    val today: StateFlow<Map<String, Int>> = c.counter.todayByPractice.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val counter: StateFlow<CounterSettings> =
        c.settings.counter.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CounterSettings())
    /** Today's journal items, following the date across midnight. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val agenda: StateFlow<List<Occurrence>> = c.time.dates()
        .flatMapLatest { c.agenda.occurrences(it, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val todayKey: String get() = c.time.now().toLocalDate().toString()

    /** A newer version, on the day's page once, until it is taken or put aside; downloading and failing are said there too. */
    val update: StateFlow<UpdateState> = combine(c.updates.state, c.settings.updateSetAside) { s, aside ->
        when {
            (s is UpdateState.Available && s.release.versionCode <= aside) || (s is UpdateState.Ready && s.release.versionCode <= aside) -> UpdateState.None
            // Coming down by itself on Wi-Fi: nothing to say here until it can be installed.
            s is UpdateState.Downloading && s.quiet -> UpdateState.None
            else -> s
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UpdateState.None)

    /** A version downloaded and ready, asked about once with what it fixes; after that it is only the line. */
    val offer: StateFlow<org.foyue.lotus.update.Release?> = combine(update, c.settings.updateOffered) { s, offered ->
        (s as? UpdateState.Ready)?.release?.takeIf { it.versionCode > offered }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun takeUpdate() = viewModelScope.launch { c.updates.update() }

    /** The offer answered, 安裝 or 以後: not asked again for this version. */
    fun offered(versionCode: Int, install: Boolean) = viewModelScope.launch {
        c.settings.setUpdateOffered(versionCode)
        if (install) c.updates.update()
    }

    /** The last time the app closed by itself, until the user sends it or puts it away. */

    fun setUpdateAside(versionCode: Int) = viewModelScope.launch { c.settings.setUpdateAside(versionCode) }

    private var dailyList: List<DailyRef>? = null

    /**
     * 今日一則: a passage from the hand-chosen list, the same all day, read from the book on the
     * phone. No model is asked, so the words and where they are from are always exact.
     */
    val passage: StateFlow<Passage?> = c.time.dates()
        .map { day -> c.corpus.dailyPassage(day, dailyList ?: c.corpus.dailyList().also { dailyList = it }) }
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
 * Each day is a new page: 蓮寶 and a greeting, 今日一則 and today's one line, then today's words, with the
 * days before folded above; they scroll away as the talk goes on, and 蓮寶 shrinks into the bar. The
 * first open of each day starts at the top of the page, other opens at the latest words.
 */
@Composable
fun HomeScreen(
    onOpen: (Route) -> Unit,
    onSelectTab: (Tab) -> Unit,
    onEditDraft: (AssistantDraft) -> Unit,
    openPanel: Boolean = false,
    onPanelOpened: () -> Unit = {},
) {
    val vm = lotusViewModel { HomeViewModel(it) }
    val today by vm.today.collectAsStateWithLifecycle()
    val counter by vm.counter.collectAsStateWithLifecycle()
    val passage by vm.passage.collectAsStateWithLifecycle()
    val agenda by vm.agenda.collectAsStateWithLifecycle()
    // A new version that came down by itself on Wi-Fi is asked about once, here on 蓮寶's page.
    val offer by vm.offer.collectAsStateWithLifecycle()
    offer?.let { r -> UpdateOffer(r, onAnswer = { install -> vm.offered(r.versionCode, install) }) }

    // The first open of all: the lotus birth over the whole screen (Muse's hatch). The first open
    // of a day: a small bow, as Muse waves. Otherwise 蓮寶 is simply at rest, or at work.
    var opening by remember { mutableStateOf<Opening?>(null) }
    var startAtTop by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        // 蓮寶's layers first, so that the launch screen gives way to the child and not to a gap.
        LotusArt.load(context)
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
    val thisDay = LocalAppContainer.current.time.now().toLocalDate()
    val lunarOn by LocalAppContainer.current.settings.calendarLunar.collectAsStateWithLifecycle(initialValue = true)
    val lotusName = stringResource(R.string.agent_lotus)
    if (opening == Opening.Birth) LotusBirth { opening = Opening.None }
    // 今日一則 as a poster, once its share mark is tapped.
    var poster by remember { mutableStateOf<Poster?>(null) }
    poster?.let { PosterSheet(it, onDismiss = { poster = null }) }
    ChatScreen(
        threadId = null,
        agent = Agent.Lotus,
        quote = null,
        onBack = {},
        onOpenSource = { id, p -> onOpen(Route.Reader(id, p, tab = Tab.Home)) },
        onLibrary = { onOpen(Route.Library) },
        onSettings = { onOpen(Route.Settings()) },
        onShop = { onOpen(Route.Shop()) },
        onOpenDay = { onOpen(Route.JournalDay(it)) },
        onOpenPage = { door -> onOpen(routeOf(door, Tab.Home, thisDay)) },
        onEditDraft = onEditDraft,
        onAboutMe = { onOpen(Route.AboutMe()) },
        openPanel = openPanel,
        onPanelOpened = onPanelOpened,
        main = true,
        startAtTop = top,
        // The big 蓮寶 stands on the day's page at its first open; come back the same day and it waits small in the bar.
        hero = top,
        greeting = opening == Opening.Greeting,
        headerItems = HEADER_ITEMS,
        header = { mood, tapLotus, holdLotus ->
            item(key = "lotus") {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    // The page's 蓮寶 is the conversation's: it greets, then works and waits with it.
                    val shown = if (opening == Opening.Greeting) LotusMood.Greeting else mood
                    if (top) {
                        LotusHero(
                            shown,
                            Modifier.semantics { contentDescription = lotusName },
                            onHold = holdLotus,
                            onOpen = tapLotus,
                        )
                        Spacer(Modifier.height(8.dp))
                    } else {
                        Spacer(Modifier.height(16.dp))
                    }
                    // The greeting and, as a Buddhist almanac shows it, today by the lunar calendar and its holy day: one line.
                    val lunar = if (lunarOn) lunarLine(LocalDate.parse(vm.todayKey), null) else null
                    val faint = Lotus.colors.inkFaint
                    val small = MaterialTheme.typography.bodySmall.fontSize
                    val greeting = stringResource(vm.greeting())
                    Text(
                        buildAnnotatedString {
                            append(greeting)
                            if (lunar != null) {
                                append("  ")
                                withStyle(SpanStyle(fontSize = small, fontWeight = FontWeight.Normal, color = faint)) { append(lunar) }
                            }
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            item(key = "daily") {
                passage?.let { p ->
                    val asker = agents.forCollection(p.collectionId)
                    val script = LocalScript.current
                    val day = LocalDate.parse(vm.todayKey)
                    val dayLine = dailyDayLine(day)
                    DailyPassage(
                        p,
                        onOpen = { onOpen(Route.Reader(p.articleId, p.paragraph, tab = Tab.Home)) },
                        // The question carries the source text, as the reader's 問這一段 does, so the answer's quotes stay checkable.
                        onAsk = asker?.let { a -> { onOpen(Route.Chat(null, a.agent, Quote(p.articleId, p.sourceRef, p.paragraph, p.articleTitle, p.text))) } },
                        onShare = {
                            poster = passagePoster(p.articleId, p.paragraph, p.collectionId, script(p.shown().first), script(p.bookTitle), script(p.articleTitle), day to dayLine)
                        },
                        modifier = Modifier.padding(horizontal = 8.dp),
                    )
                }
            }
            item(key = "today") { Column {
                val update by vm.update.collectAsStateWithLifecycle()
                UpdateLine(update, onTake = { vm.takeUpdate() }, onAside = { vm.setUpdateAside(it) }, modifier = Modifier.padding(horizontal = 8.dp))
                TodayLine(
                    counted = today[counter.practice] ?: 0,
                    counter = counter,
                    agenda = agenda,
                    onCounter = { onOpen(Route.Counter(tab = Tab.Home)) },
                    onAgenda = { onOpen(Route.JournalDay(vm.todayKey)) },
                    onPractice = { onSelectTab(Tab.Nianfo) },
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            } }
        },
    )
}

/**
 * A newer version of the app, said once on the day's page: 新版本 1.3 and 更新, as quiet as a line of today's. A tap takes it
 * (the same as 設定's row), ✕ puts this version aside for good; no notice, no dot here, never asked again.
 */
@Composable
private fun UpdateLine(state: UpdateState, onTake: () -> Unit, onAside: (Int) -> Unit, modifier: Modifier = Modifier) {
    val (release, action) = when (state) {
        UpdateState.None -> return
        is UpdateState.Available -> state.release to stringResource(R.string.update_action)
        is UpdateState.Downloading -> state.release to stringResource(R.string.update_downloading, (state.progress * 100).toInt())
        is UpdateState.Ready -> state.release to stringResource(R.string.update_install)
        is UpdateState.Failed -> state.release to stringResource(R.string.update_retry)
    }
    Row(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .clickable(enabled = state !is UpdateState.Downloading, role = Role.Button, onClick = onTake)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.update_title, release.version),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkSoft,
                modifier = Modifier.weight(1f),
            )
            Text(
                action,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = if (state is UpdateState.Failed) Lotus.colors.fault else Lotus.colors.ink,
            )
        }
        if (state is UpdateState.Available || state is UpdateState.Ready) {
            TipIconButton(LotusIcons.Close, stringResource(R.string.update_aside), onClick = { onAside(release.versionCode) }, tint = Lotus.colors.inkFaint)
        }
    }
}

/**
 * A new version already downloaded, asked about once: its number, the few lines of what it fixes and makes better,
 * and 安裝 or 以後. Android's own screen asks again before anything changes; 以後 leaves the line on the page.
 */
@Composable
private fun UpdateOffer(release: org.foyue.lotus.update.Release, onAnswer: (Boolean) -> Unit) {
    val say = org.foyue.lotus.core.LocalInterfaceScript.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { onAnswer(false) },
        title = { Text(stringResource(R.string.update_ready_title, release.version)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                release.notes.filter { it.isNotBlank() }.take(MAX_NOTES).forEach { line ->
                    Row {
                        Text("·  ", style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
                        Text(say(line), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.ink)
                    }
                }
                Text(
                    stringResource(R.string.update_ready_kept),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onAnswer(true) }) { Text(stringResource(R.string.update_install)) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = { onAnswer(false) }) { Text(stringResource(R.string.update_later)) } },
    )
}

/** The most lines of what a version fixes that the offer shows; more belong on the site. */
private const val MAX_NOTES = 6

/** The page's own items above the conversation: 蓮寶 and the greeting, 今日一則, today's one line. */
private const val HEADER_ITEMS = 3

/** What today's one line can hold. */
internal enum class TodayPart { Count, Practice, Things }

/** Only what is there: no count before the first recitation, nothing at all on an empty day. */
internal fun todayParts(counted: Int, practices: Int, things: Int): List<TodayPart> = buildList {
    if (counted > 0) add(TodayPart.Count)
    if (practices > 0) add(TodayPart.Practice)
    if (things > 0) add(TodayPart.Things)
}

/**
 * How today stands, in one line: 南無阿彌陀佛 300 聲 · 定課還有 1 項 · 2 件事. One thing opens where
 * it lives; more unfold into their rows. 繼續閱讀 lives on the 閱讀 tab, once.
 */
@Composable
private fun TodayLine(
    counted: Int,
    counter: CounterSettings,
    agenda: List<Occurrence>,
    onCounter: () -> Unit,
    onAgenda: () -> Unit,
    onPractice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val practices = agenda.filter { isPractice(it.item) }
    val others = agenda.filterNot { isPractice(it.item) }
    val todos = others.filter { it.item.kind == RecordType.Todo }
    val events = others.count { it.item.kind == RecordType.Event }
    val open = todos.count { !it.done }
    val left = practices.count { !it.done }
    val parts = todayParts(counted, practices.size, open + events)
    if (parts.isEmpty()) return

    val practice = LocalInterfaceScript.current(counter.name)
    val amount = NumberFormat.getIntegerInstance().format(counted) + " " + counter.unitLabel()
    val line = parts.map { part ->
        when (part) {
            TodayPart.Count -> "$practice $amount"
            TodayPart.Practice -> if (left == 0) stringResource(R.string.home_today_practice_done) else stringResource(R.string.home_today_practice_left, left)
            TodayPart.Things -> stringResource(R.string.home_today_things, open + events)
        }
    }.joinToString(" · ")

    var unfolded by rememberSaveable { mutableStateOf(false) }
    val single = parts.singleOrNull()
    val turn by animateFloatAsState(if (unfolded) 180f else 0f, tween(200), label = "today")
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    onClickLabel = if (single != null) null else stringResource(if (unfolded) R.string.home_today_fold else R.string.home_today_unfold),
                    onClick = {
                        when (single) {
                            TodayPart.Count -> onCounter()
                            TodayPart.Practice -> onPractice()
                            TodayPart.Things -> onAgenda()
                            null -> unfolded = !unfolded
                        }
                    },
                )
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(line, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.weight(1f))
            Icon(
                if (single != null) LotusIcons.ChevronRight else LotusIcons.ChevronDown,
                contentDescription = null,
                tint = Lotus.colors.inkFaint,
                modifier = Modifier.size(18.dp).rotate(turn),
            )
        }
        AnimatedVisibility(unfolded && single == null, enter = expandVertically(tween(200)), exit = shrinkVertically(tween(200))) {
            Column {
                if (TodayPart.Count in parts) {
                    Hairline()
                    TodayRow(
                        icon = LotusIcons.Mala,
                        title = practice,
                        value = amount,
                        progress = if (counter.goal > 0) (counted.toFloat() / counter.goal).coerceAtMost(1f) else null,
                        onClick = onCounter,
                    )
                }
                if (TodayPart.Things in parts) {
                    Hairline()
                    TodayRow(
                        icon = LotusIcons.CalendarPage,
                        title = stringResource(R.string.home_agenda),
                        value = stringResource(R.string.home_agenda_value, open, events),
                        caption = others.firstOrNull { !it.done }?.item?.title,
                        onClick = onAgenda,
                    )
                }
                if (TodayPart.Practice in parts) {
                    Hairline()
                    TodayRow(
                        icon = LotusIcons.Practice,
                        title = stringResource(R.string.practice_routines),
                        value = if (left == 0) stringResource(R.string.home_practice_all_done) else stringResource(R.string.home_practice_left, left),
                        caption = practices.firstOrNull { !it.done }?.item?.title,
                        onClick = onPractice,
                    )
                }
            }
        }
    }
}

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
 * 今日一則: the day's passage in the reading face, where it is from, a tap to read it in
 * place and a way to ask about it. No card behind it, only a thin rule at its side.
 */
@Composable
private fun DailyPassage(p: Passage, onOpen: () -> Unit, onAsk: (() -> Unit)?, onShare: () -> Unit, modifier: Modifier = Modifier) {
    val script = LocalScript.current
    Column(modifier.fillMaxWidth()) {
        // Under 敦煌 the passage stands under the month's flower, as a card's words under its painting.
        if (LocalLook.current == AppLook.Dunhuang) {
            val day = remember(System.currentTimeMillis() / 3_600_000) { java.time.LocalDate.now() }
            MonthPainting(day, stringResource(R.string.home_daily))
        } else {
            Text(
                stringResource(R.string.home_daily),
                style = MaterialTheme.typography.labelLarge,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = stringResource(R.string.home_daily_open), onClick = onOpen)
                // Scripture wears the one thin grey rule it wears in answers, not a colour of its own.
                .drawLeftRule(Lotus.colors.inkFaint.copy(alpha = 0.4f))
                .padding(start = 16.dp, top = 2.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val (words, _) = p.shown()
            // With the type set large the passage would fill the page before a word is said: its opening lines stand
            // here, and the whole of it is a tap away in the reader, where it is read anyway.
            val large = LocalDensity.current.fontScale >= LARGE_TYPE
            Text(
                script(words),
                style = MaterialTheme.typography.bodyLarge,
                fontFamily = ReadingFont,
                color = Lotus.colors.ink,
                maxLines = if (large) LARGE_TYPE_LINES else Int.MAX_VALUE,
                overflow = TextOverflow.Ellipsis,
            )
            // Where it is from, and beside it the way to ask about it, rather than a row of its own.
            Row(verticalAlignment = Alignment.CenterVertically) {
                // One line: the book and the piece; the rest is a tap away in the reader.
                Text(
                    "《${script(p.bookTitle)}》〈${script(p.articleTitle)}〉",
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // As a poster, its QR code leading to the passage; only ever when tapped.
                TipIconButton(LotusIcons.Share, stringResource(R.string.share), onShare, tint = Lotus.colors.inkSoft)
                if (onAsk != null) {
                    TipIconButton(LotusIcons.MessageCircle, stringResource(R.string.reader_ask), onAsk, tint = Lotus.colors.inkSoft)
                }
            }
        }
    }
}

/** The day as a poster of 今日一則 says it: the date, then the lunar day, its 節氣 and its holy day, as the page has them. */
@Composable
private fun dailyDayLine(day: LocalDate): String {
    val locale = LocalConfiguration.current.locales[0]
    val date = remember(day, locale) { day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale)) }
    val lunar = lunarLine(day, null)?.text
    return listOfNotNull(date, lunar).joinToString("　")
}

/** From this font scale on, 今日一則 shows its opening lines only. */
private const val LARGE_TYPE = 1.15f
private const val LARGE_TYPE_LINES = 4

/** How 蓮寶 appears when the home page opens. */
enum class Opening { Birth, Greeting, None }

/** Born once on the first open of all; greets on the first open of each day after. */
fun openingOf(born: Boolean, greetedToday: Boolean): Opening = when {
    !born -> Opening.Birth
    !greetedToday -> Opening.Greeting
    else -> Opening.None
}
