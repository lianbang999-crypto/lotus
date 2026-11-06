package org.foyue.lotus.feature.nianfo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.TapSound
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.DateDialog
import org.foyue.lotus.feature.journal.shortDate
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/**
 * Today's beans in their bowl or pond, and the month's in the 琉璃甕 at its foot. The day shown follows the
 * date, so a page left open over midnight pours its bowl into the jar in the morning. A bean is in the air the moment it is let go and written at the same
 * time; if the write fails it never lands and the page says so.
 */
class LedgerViewModel(private val c: AppContainer, private val start: LocalDate? = null) : ViewModel() {
    internal val stage = LedgerStage()

    /** The earlier day being added to, if not today. */
    private val picked = MutableStateFlow(start)

    /** The earlier day on the page; null is today, whichever day that has become. */
    val earlier: StateFlow<LocalDate?> = combine(picked, c.time.dates()) { p, today -> p?.takeIf { it.isBefore(today) } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, start)

    @OptIn(ExperimentalCoroutinesApi::class)
    val deeds: StateFlow<List<Record>> = combine(picked, c.time.dates()) { p, today -> p?.takeIf { it.isBefore(today) } ?: today }
        .distinctUntilChanged()
        .flatMapLatest { c.agenda.deeds(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val vow: StateFlow<String> = c.settings.ledgerVow.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val soundOn: StateFlow<Boolean> = c.settings.ledgerSound.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val hapticsOn: StateFlow<Boolean> = c.settings.ledgerHaptics.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setSound(on: Boolean) {
        c.appScope.launch { c.settings.setLedgerSound(on) }
    }

    fun setHaptics(on: Boolean) {
        c.appScope.launch { c.settings.setLedgerHaptics(on) }
    }

    /** The jar of another month the user has turned to; null is the one the days are going into. */
    private val chosenMonth = MutableStateFlow<YearMonth?>(null)
    private val _month = MutableStateFlow(YearMonth.from(c.time.now()))
    private val _months = MutableStateFlow(listOf(_month.value))
    val month: StateFlow<YearMonth> = _month
    val months: StateFlow<List<YearMonth>> = _months
    private var pourIsFor: LocalDate? = null

    private class Scene(
        val all: List<Record>,
        val pouredAt: Long,
        val seen: LocalDate?,
        val earlier: LocalDate?,
        val today: LocalDate,
        val chosen: YearMonth?,
    )

    init {
        stage.onHandPour = { pour(today()) }
        val poured = combine(c.agenda.allDeeds(), c.settings.ledgerPouredAt, c.settings.ledgerSeen) { all, at, seen ->
            Triple(all, at, seen?.let { runCatching { LocalDate.parse(it) }.getOrNull() })
        }
        val day = combine(picked, c.time.dates(), chosenMonth) { p, today, chosen -> Triple(p?.takeIf { it.isBefore(today) }, today, chosen) }
        viewModelScope.launch {
            combine(poured, day) { (all, at, seen), (earlier, today, chosen) -> Scene(all, at, seen, earlier, today, chosen) }
                .collect(::show)
        }
    }

    /** Everything on the page follows from the records and the two things kept in 設定. */
    private suspend fun show(s: Scene) {
        val now = c.time.now().toInstant().toEpochMilli()
        // A clock put back must not leave new beans older than the last pouring.
        if (s.pouredAt > now) c.settings.setLedgerPoured(now, s.today.toString())
        val current = YearMonth.from(s.today)
        var month = s.chosen ?: current
        var view = ledgerView(s.all, s.today, s.pouredAt, s.seen, s.earlier, month)
        // What is about to be poured goes into its own month's jar, which is then changed for the new one.
        val pourMonth = view.toPour.firstOrNull()?.let { YearMonth.parse(it.date.take(7)) }
        if (s.chosen == null && pourMonth != null && pourMonth != month) {
            month = pourMonth
            view = ledgerView(s.all, s.today, s.pouredAt, s.seen, s.earlier, month)
        }
        stage.showJar = s.earlier == null
        stage.sync(view.bowl + view.toPour, LedgerStage.rests)
        val beans = view.jar.map { it.toJarBean() }
        if (month != _month.value) stage.anotherJar(beans) else stage.setJar(beans)
        _month.value = month
        _months.value = (s.all.map { YearMonth.parse(it.date.take(7)) } + current + month).distinct().sorted()
        if (s.earlier != null) return
        when {
            view.toPour.isNotEmpty() -> if (pourIsFor != s.today) {
                pourIsFor = s.today
                viewModelScope.launch {
                    stage.setVessel(vessel.filterNotNull().first())
                    delay(POUR_AFTER_MS)
                    pour(s.today)
                }
            }
            s.seen != s.today -> c.settings.setLedgerSeen(s.today.toString())
        }
    }

    /** The day's beans go into the jar, and only when the last is in is it kept that they did. */
    private fun pour(day: LocalDate) {
        val at = c.time.now().toInstant().toEpochMilli()
        stage.pourBowl { c.appScope.launch { c.settings.setLedgerPoured(at, day.toString()) } }
    }

    fun closeJar() = stage.closeJar { chosenMonth.value = null }

    /** A month's jar, one at a time. Whatever the last one lent the bowl goes back with it. */
    fun showMonth(m: YearMonth) {
        chosenMonth.value = m
    }

    fun today(): LocalDate = c.time.now().toLocalDate()

    fun show(day: LocalDate?) {
        if (day == picked.value) return
        stage.shutJarAtOnce()
        chosenMonth.value = null
        stage.clearDay()
        picked.value = day
    }

    /** Back on this page goes first to the day it opened on. */
    fun returnToStart(): Boolean {
        if (picked.value == start) return false
        show(start)
        return true
    }

    fun setVow(line: String) {
        c.appScope.launch { c.settings.setLedgerVow(line.trim().take(60)) }
    }

    /** Null until 設定 has been read, so a page never opens on the wrong one and turns. */
    val vessel: StateFlow<Vessel?> = c.settings.ledgerVessel
        .map<String?, Vessel?> { Vessel.of(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun turnTo(v: Vessel) {
        closeJar()
        c.appScope.launch { c.settings.setLedgerVessel(v.key) }
    }

    internal fun put(white: Boolean, from: Offset, to: Offset?, floor: Offset?, onKept: (Record) -> Unit, onFailed: () -> Unit) {
        val day = picked.value?.takeIf { it.isBefore(today()) } ?: today()
        val bean = c.agenda.create(if (white) RecordType.Merit else RecordType.Fault, day)
        val where = floor ?: stage.landingOf(bean.id)
        stage.launch(bean.id, white, from, to, where.x, where.y)
        viewModelScope.launch {
            try {
                // The write belongs to the app, so leaving the page does not stop it.
                c.appScope.async { c.agenda.save(bean) }.await()
                onKept(bean)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stage.cancel(bean.id)
                onFailed()
            }
        }
    }

    fun setWords(id: String, words: String) {
        c.appScope.launch {
            val bean = c.agenda.get(id) ?: return@launch
            val line = words.trim().take(200)
            if (bean.title != line) c.agenda.save(bean.copy(title = line))
        }
    }

    fun remove(bean: Record) {
        // Its place is kept, so that a bean taken back by 撤銷 returns to where it lay.
        stage.pile.beans.firstOrNull { it.id == bean.id }?.let { LedgerStage.rests[it.id] = stage.pile.restOf(it) }
        stage.takeOut(bean.id)
        c.appScope.launch { c.agenda.delete(bean) }
    }

    fun restore(bean: Record) {
        stage.comeBack(bean.id)
        c.appScope.launch { c.agenda.save(bean) }
    }

    override fun onCleared() {
        stage.pile.beans.filterNot { it.id.startsWith("jar:") }.forEach { LedgerStage.rests[it.id] = stage.pile.restOf(it) }
    }
}

/** The line under the bowl: empty, or what can be done with the bean just put down or just touched. */
private sealed interface Under {
    data object Nothing : Under
    data class JustPut(val id: String, val white: Boolean) : Under
    data class Touched(val id: String) : Under
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LedgerScreen(
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenCounter: () -> Unit,
    /** An earlier day to open on; null is today. */
    day: LocalDate? = null,
    animate: Boolean = !rememberAnimationsOff(),
) {
    val vm = lotusViewModel { LedgerViewModel(it, day) }
    val stage = vm.stage
    val deeds by vm.deeds.collectAsStateWithLifecycle()
    val vessel by vm.vessel.collectAsStateWithLifecycle()
    val earlier by vm.earlier.collectAsStateWithLifecycle()
    val vow by vm.vow.collectAsStateWithLifecycle()
    val soundOn by vm.soundOn.collectAsStateWithLifecycle()
    val hapticsOn by vm.hapticsOn.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val months by vm.months.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    var under by remember { mutableStateOf<Under>(Under.Nothing) }
    var writingId by rememberSaveable { mutableStateOf<String?>(null) }
    var writing by rememberSaveable { mutableStateOf("") }
    var listing by rememberSaveable { mutableStateOf(false) }
    var dedicating by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Only once it is asked for, so nothing is loaded for anyone else: a bean on glaze, or a drop on the water.
    val soundFor = vessel?.takeIf { soundOn }
    val sound = remember(soundFor) { soundFor?.let { TapSound(context, if (it == Vessel.Water) R.raw.drop else R.raw.bean) } }
    DisposableEffect(sound) { onDispose { sound?.release() } }

    LaunchedEffect(vessel) { vessel?.let(stage::setVessel) }
    // What it offers is not pressed on anyone: it goes by itself.
    LaunchedEffect(under) {
        if (under is Under.JustPut) {
            delay(7_000)
            under = Under.Nothing
        }
    }

    fun write(bean: Record) {
        writing = bean.title
        writingId = bean.id
        under = Under.Nothing
    }

    fun writeVow() {
        writing = vow
        writingId = VOW
        under = Under.Nothing
    }

    fun doneWriting() {
        when (val id = writingId) {
            null -> Unit
            VOW -> vm.setVow(writing)
            else -> vm.setWords(id, writing)
        }
        writingId = null
    }

    fun leave() {
        doneWriting()
        under = Under.Nothing
        if (stage.viewing) {
            vm.closeJar()
            return
        }
        if (!vm.returnToStart()) onBack()
    }

    fun remove(bean: Record) {
        vm.remove(bean)
        under = Under.Nothing
        scope.launch {
            val result = snackbar.showSnackbar(
                context.getString(if (bean.white) R.string.ledger_taken_white else R.string.ledger_taken_black),
                context.getString(R.string.ledger_undo),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.restore(bean)
        }
    }

    BackHandler(enabled = writingId != null) { doneWriting() }
    BackHandler(enabled = writingId == null && (earlier != null || day != null || stage.viewing)) { leave() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            val water = vessel == Vessel.Water
            StageBar(
                onBack = ::leave,
                items = buildList {
                    add(
                        StageItem(if (water) LotusIcons.Bowl else LotusIcons.Ripple, stringResource(if (water) R.string.ledger_to_bowl else R.string.ledger_to_water)) {
                            vm.turnTo(if (water) Vessel.Bowl else Vessel.Water)
                        },
                    )
                    add(
                        StageItem(LotusIcons.ListLines, stringResource(if (earlier == null) R.string.ledger_today else R.string.ledger_that_day)) {
                            doneWriting()
                            listing = true
                        },
                    )
                    add(
                        StageItem(LotusIcons.Calendar, stringResource(R.string.ledger_backfill)) {
                            doneWriting()
                            picking = true
                        },
                    )
                    if (vow.isBlank()) add(StageItem(LotusIcons.Pencil, stringResource(R.string.ledger_vow_add), onClick = ::writeVow))
                    add(StageItem(LotusIcons.Volume, stringResource(R.string.nianfo_sound), checked = soundOn) { vm.setSound(!soundOn) })
                    add(StageItem(LotusIcons.Vibrate, stringResource(R.string.nianfo_haptics), checked = hapticsOn) { vm.setHaptics(!hapticsOn) })
                },
            ) {
                Text(
                    earlier?.let { stringResource(R.string.reflection_title, shortDate(it)) } ?: stringResource(R.string.journal_section_reflection),
                    style = MaterialTheme.typography.titleMedium,
                    color = Lotus.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (vow.isNotBlank() && writingId != VOW) {
                Text(
                    vow,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ReadingFont),
                    color = Lotus.colors.inkSoft,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = ::writeVow)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 32.dp, vertical = 12.dp),
                )
            }
            if (vessel != null) {
                LedgerCanvas(
                    stage = stage,
                    animate = animate,
                    onPut = { white, from, to, floor ->
                        doneWriting()
                        vm.put(
                            white, from, to, floor,
                            onKept = { under = Under.JustPut(it.id, white) },
                            onFailed = {
                                under = Under.Nothing
                                scope.launch { snackbar.showSnackbar(context.getString(R.string.ledger_put_failed)) }
                            },
                        )
                    },
                    onTouched = { bean ->
                        doneWriting()
                        under = bean?.let { Under.Touched(it.id) } ?: Under.Nothing
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    jarShown = vessel == Vessel.Bowl && earlier == null,
                    haptics = hapticsOn,
                    sound = sound,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            val writingNow = writingId
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(min = 72.dp)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                val pickedNow = stage.picked
                if (stage.viewing) {
                    if (pickedNow != null) {
                        PickedRow(pickedNow)
                    } else {
                        JarRow(month, months, onMonth = vm::showMonth, onBack = { vm.closeJar() })
                    }
                } else if (writingNow != null) {
                    val isVow = writingNow == VOW
                    WordsField(
                        writing,
                        { writing = it.take(if (isVow) 60 else 200) },
                        ::doneWriting,
                        stringResource(if (isVow) R.string.ledger_vow_hint else R.string.ledger_words_hint),
                    )
                } else {
                    AnimatedContent(
                        under,
                        transitionSpec = {
                            if (animate) fadeIn(tween(240)) togetherWith fadeOut(tween(160)) else fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        },
                        label = "under",
                    ) { u ->
                        when (u) {
                            Under.Nothing -> Spacer(Modifier.fillMaxWidth().height(48.dp))
                            is Under.JustPut -> JustPutRow(
                                white = u.white,
                                sayIt = !animate,
                                animate = animate,
                                onUndo = { deeds.firstOrNull { it.id == u.id }?.let(::remove) },
                                onWords = {
                                    deeds.firstOrNull { it.id == u.id }?.let(::write)
                                },
                                onDedicate = {
                                    under = Under.Nothing
                                    dedicating = true
                                },
                                onRecite = {
                                    under = Under.Nothing
                                    onOpenCounter()
                                },
                            )
                            is Under.Touched -> deeds.firstOrNull { it.id == u.id }?.let { bean ->
                                BeanRow(bean, onWords = { write(bean) }, onRemove = { remove(bean) })
                            } ?: Spacer(Modifier.fillMaxWidth().height(48.dp))
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
    }

    if (listing) {
        ModalBottomSheet(onDismissRequest = { listing = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
                if (deeds.isEmpty()) {
                    item {
                        Text(
                            stringResource(if (earlier == null) R.string.ledger_empty else R.string.ledger_that_day_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = Lotus.colors.inkFaint,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 4.dp),
                        )
                    }
                } else {
                    // The newest first: it is the one a line is most often wanted for.
                    items(deeds.sortedByDescending { it.createdAt }, key = { it.id }) { bean ->
                        BeanRow(
                            bean,
                            onWords = {
                                listing = false
                                write(bean)
                            },
                            onRemove = {
                                // The sheet would cover what offers 撤銷, and the bowl shows it leave.
                                listing = false
                                remove(bean)
                            },
                        )
                    }
                }
            }
        }
    }

    if (picking) {
        val today = vm.today()
        DateDialog(
            initial = earlier ?: today.minusDays(1),
            latest = today,
            onPick = {
                picking = false
                under = Under.Nothing
                vm.show(it.takeIf { d -> d.isBefore(today) })
            },
            onDismiss = { picking = false },
        )
    }

    if (dedicating) {
        VowSheet(
            onOpenArticle = {
                dedicating = false
                onOpenArticle(it)
            },
            onDismiss = { dedicating = false },
        )
    }
}

/** What follows a bean just put down: a line if the user likes, and for a white one 回向. Both go by themselves. */
@Composable
private fun JustPutRow(white: Boolean, sayIt: Boolean, animate: Boolean, onUndo: () -> Unit, onWords: () -> Unit, onDedicate: () -> Unit, onRecite: () -> Unit) {
    val said = stringResource(if (white) R.string.ledger_put_white else R.string.ledger_put_black)
    Row(
        Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                // Where the words are on the page they speak for themselves; said twice they would be read twice.
                if (!sayIt) contentDescription = said
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageUndo(true, stringResource(R.string.ledger_undo), animate, onUndo)
        // With nothing moving on the page, the words are what say it is down.
        if (sayIt) {
            Text(said, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
            Spacer(Modifier.width(8.dp))
        }
        TextButton(onClick = onWords) { Text(stringResource(R.string.ledger_add_words), color = Lotus.colors.inkSoft) }
        if (white) {
            TextButton(onClick = onDedicate) { Text(stringResource(R.string.ledger_dedicate), color = Lotus.colors.inkSoft) }
        } else {
            // 改過 has somewhere to go, and it goes to the 佛號, with no word of blame.
            TextButton(onClick = onRecite) { Text(stringResource(R.string.ledger_recite), color = Lotus.colors.inkSoft) }
        }
    }
}

/** Under the open jar: how to use it, which month it is, and the way out. */
@Composable
private fun JarRow(month: YearMonth, months: List<YearMonth>, onMonth: (YearMonth) -> Unit, onBack: () -> Unit) {
    val at = months.indexOf(month)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            stringResource(R.string.ledger_jar_hint),
            style = MaterialTheme.typography.labelMedium,
            color = Lotus.colors.inkFaint,
            textAlign = TextAlign.Center,
        )
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            months.getOrNull(at - 1)?.let { m ->
                TipIconButton(LotusIcons.ChevronLeft, stringResource(R.string.ledger_prev_month), onClick = { onMonth(m) }, tint = Lotus.colors.inkSoft)
            } ?: Spacer(Modifier.size(48.dp))
            Text(
                stringResource(R.string.ledger_month, month.year, month.monthValue),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkSoft,
            )
            months.getOrNull(at + 1)?.let { m ->
                TipIconButton(LotusIcons.ChevronRight, stringResource(R.string.ledger_next_month), onClick = { onMonth(m) }, tint = Lotus.colors.inkSoft)
            } ?: Spacer(Modifier.size(48.dp))
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onBack) { Text(stringResource(R.string.ledger_pour_back), color = Lotus.colors.inkSoft) }
        }
    }
}

/** A bean picked out of the jar: its day, and what was said of it, if anything. */
@Composable
private fun PickedRow(bean: JarBean) {
    Column(
        Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            shortDate(LocalDate.parse(bean.date)),
            style = MaterialTheme.typography.labelMedium,
            color = Lotus.colors.inkFaint,
        )
        Text(
            bean.words.ifBlank { stringResource(R.string.ledger_no_words) },
            style = MaterialTheme.typography.bodyMedium,
            color = if (bean.words.isBlank()) Lotus.colors.inkFaint else Lotus.colors.ink,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** How long a new day's page rests before yesterday's bowl goes over. */
private const val POUR_AFTER_MS = 700L

/** What writingId holds while the vow, not a bean's line, is being written. */
private const val VOW = "vow"

/** One bean: its line, or when it was put down; a tap writes, and it can be taken back. */
@Composable
private fun BeanRow(bean: Record, onWords: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onWords).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Bean(bean.white, 14.dp, named = true)
            Spacer(Modifier.width(12.dp))
            Text(
                bean.title.ifBlank { stringResource(R.string.ledger_time_and_words, bean.whenPut(), stringResource(R.string.ledger_add_words)) },
                style = MaterialTheme.typography.bodyMedium,
                color = if (bean.title.isBlank()) Lotus.colors.inkFaint else Lotus.colors.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onRemove) { Text(stringResource(R.string.ledger_remove), color = Lotus.colors.inkSoft) }
    }
}

@Composable
private fun WordsField(value: String, onChange: (String) -> Unit, onDone: () -> Unit, hint: String) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                // A line, as the box says: Enter on a keyboard that has one finishes it, and a pasted break is a space.
                if (it.endsWith('\n')) {
                    onChange(it.trimEnd('\n').replace('\n', ' '))
                    onDone()
                } else {
                    onChange(it.replace('\n', ' '))
                }
            },
            placeholder = { Text(hint) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        TipIconButton(LotusIcons.Check, stringResource(R.string.ledger_words_done), onClick = onDone)
    }
}
