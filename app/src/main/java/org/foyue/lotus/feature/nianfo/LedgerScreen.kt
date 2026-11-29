package org.foyue.lotus.feature.nianfo

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.Canvas
import org.foyue.lotus.ui.Decelerate
import org.foyue.lotus.ui.BREATH_MS
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.produceState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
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
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.TapSound
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.DateDialog
import org.foyue.lotus.feature.journal.OldReflection
import org.foyue.lotus.feature.journal.shortDate
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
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

    /** The day on the page, today or the earlier one. */
    private val shownDay = combine(picked, c.time.dates()) { p, today -> p?.takeIf { it.isBefore(today) } ?: today }
        .distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    val deeds: StateFlow<List<Record>> = shownDay
        .flatMapLatest { c.agenda.deeds(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Whether the day shown has been read yet: until it has, its list says nothing rather than something wrong. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val dayRead: StateFlow<Boolean> = shownDay
        .flatMapLatest { d -> c.agenda.deeds(d).map { true }.onStart { emit(false) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** The ten-deed marks and words of a day from before the beans, shown as they were. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val reflection: StateFlow<Record?> = shownDay
        .flatMapLatest { c.agenda.reflection(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setReflectionReadable(on: Boolean) {
        val r = reflection.value ?: return
        c.appScope.launch { c.agenda.setAiReadable(r, on) }
    }

    /** The days that hold a bean, for the calendar's dots: only that they do. */
    private val _days = MutableStateFlow<Set<LocalDate>>(emptySet())
    val days: StateFlow<Set<LocalDate>> = _days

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

    /** The day's beans just poured by hand, for a little while, and how things stood before. */
    class HandPour(val before: Long, val ids: List<String>)

    private val _poured = MutableStateFlow<HandPour?>(null)
    val poured: StateFlow<HandPour?> = _poured
    private var pouredBefore = 0L

    private class Scene(
        val all: List<Record>,
        val pouredAt: Long,
        val seen: LocalDate?,
        val earlier: LocalDate?,
        val today: LocalDate,
        val chosen: YearMonth?,
    )

    init {
        stage.onHandPour = {
            val pour = HandPour(pouredBefore, stage.pile.beans.map { it.id }.filterNot { it.startsWith("jar:") })
            pour(today()) { _poured.value = pour }
        }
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
        pouredBefore = s.pouredAt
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
        stage.sealed = month < current && view.toPour.isEmpty()
        if (month != _month.value) stage.anotherJar(beans) else stage.setJar(beans)
        _month.value = month
        _months.value = (s.all.map { YearMonth.parse(it.date.take(7)) } + current + month).distinct().sorted()
        val dates = s.all.mapTo(HashSet()) { it.date }
        if (dates.size != _days.value.size || _days.value.any { it.toString() !in dates }) {
            _days.value = dates.mapNotNullTo(HashSet()) { runCatching { LocalDate.parse(it) }.getOrNull() }
        }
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
    private fun pour(day: LocalDate, then: () -> Unit = {}) {
        val at = c.time.now().toInstant().toEpochMilli()
        stage.pourBowl {
            c.appScope.launch { c.settings.setLedgerPoured(at, day.toString()) }
            then()
        }
    }

    /** Back into the bowl, as a tipped phone or a finger is easily mistaken. Nothing was ever changed but the one mark. */
    fun takeBackPour() {
        val pour = _poured.value ?: return
        _poured.value = null
        stage.takeBackPour(pour.ids)
        c.appScope.launch { c.settings.setLedgerPoured(pour.before, today().toString()) }
    }

    fun forgetPour() {
        _poured.value = null
    }

    fun closeJar() = stage.closeJar { chosenMonth.value = null }

    /** A month's jar, one at a time. Whatever the last one lent the bowl goes back with it. */
    fun showMonth(m: YearMonth) {
        chosenMonth.value = m
    }

    /** Every bean there is, for the shelf and a month's scroll. */
    // Read from the start, so that a month's record opens on its beans, never first on an empty jar. Null until read.
    val all: StateFlow<List<Record>?> = c.agenda.allDeeds().stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun today(): LocalDate = c.time.now().toLocalDate()

    fun minuteNow(): Int = c.time.now().let { it.hour * 60 + it.minute }

    fun show(day: LocalDate?) {
        if (day == picked.value) return
        stage.shutJarAtOnce()
        chosenMonth.value = null
        stage.clearDay()
        // A pouring cut short by turning away is still owed when the page comes back to today.
        pourIsFor = null
        _poured.value = null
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
        stage.putDown()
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
        c.appScope.launch { c.agenda.setBeanWords(id, words) }
    }

    /** White to black or black to white, where it lies. */
    fun turnOver(bean: Record) {
        c.appScope.launch { c.agenda.turnBean(bean.id) }
    }

    /**
     * Every bean of the day shown taken out together; [then] is given the way back once they are gone. Asked
     * first on the page, as it is many at once.
     */
    fun clearDay(beans: List<Record>, then: (suspend () -> Unit) -> Unit) {
        if (beans.isEmpty()) return
        beans.forEach { bean ->
            stage.pile.beans.firstOrNull { it.id == bean.id }?.let { LedgerStage.rests[it.id] = stage.pile.restOf(it) }
            stage.takeOut(bean.id)
        }
        viewModelScope.launch { then(c.appScope.async { c.agenda.deleteBeans(beans) }.await()) }
    }

    /**
     * A bean put down on the wrong day goes to [to]: out of this bowl as one taken out does, its colour, line and
     * hour kept. Brought to today it goes into today's bowl, so it is put down now; [then] is given the way back.
     */
    fun move(id: String, to: LocalDate, words: String?, then: (suspend () -> Unit) -> Unit) {
        val bean = deeds.value.firstOrNull { it.id == id }
        if (bean != null && bean.date != to.toString()) {
            stage.pile.beans.firstOrNull { it.id == id }?.let { LedgerStage.rests[it.id] = stage.pile.restOf(it) }
            stage.takeOut(id)
        }
        val now = c.time.now().toInstant().toEpochMilli()
        viewModelScope.launch {
            val back = c.appScope.async { c.agenda.moveBean(id, to, words, today(), now) }.await() ?: return@launch
            then(back)
        }
    }

    /** The bean moved goes back to its day, falling into this bowl again if that is the day shown. */
    fun undoMove(id: String, back: suspend () -> Unit) {
        stage.comeBack(id)
        c.appScope.launch { back() }
    }

    fun putBackDay(beans: List<Record>, back: suspend () -> Unit) {
        beans.forEach { stage.comeBack(it.id) }
        c.appScope.launch { back() }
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
    data class JustPut(val bean: Record) : Under
    data class Touched(val id: String) : Under

    /** A bean just taken back out, which can yet be put back. */
    data class Taken(val bean: Record) : Under

    /** The bowl just poured by hand, which can yet be taken back. */
    data object Poured : Under

    /** A bean just moved to another day, which can yet go back. */
    class Moved(val id: String, val to: LocalDate, val back: suspend () -> Unit) : Under

    /** The whole day just cleared, which can yet be put back. */
    class Cleared(val beans: List<Record>, val back: suspend () -> Unit) : Under
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LedgerScreen(
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenCounter: () -> Unit,
    /** An earlier day to open on; null is today. */
    day: LocalDate? = null,
    /** Opened to look the day up, from the journal or a search: its list comes up at once. */
    lookUp: Boolean = false,
    animate: Boolean = !rememberAnimationsOff(),
) {
    val vm = lotusViewModel { LedgerViewModel(it, day) }
    val stage = vm.stage
    val deeds by vm.deeds.collectAsStateWithLifecycle()
    val vessel by vm.vessel.collectAsStateWithLifecycle()
    val earlier by vm.earlier.collectAsStateWithLifecycle()
    val vow by vm.vow.collectAsStateWithLifecycle()
    val soundOn by vm.soundOn.collectAsStateWithLifecycle()
    val month by vm.month.collectAsStateWithLifecycle()
    val months by vm.months.collectAsStateWithLifecycle()
    val poured by vm.poured.collectAsStateWithLifecycle()
    val reflection by vm.reflection.collectAsStateWithLifecycle()
    val days by vm.days.collectAsStateWithLifecycle()
    val dayRead by vm.dayRead.collectAsStateWithLifecycle()
    var picking by rememberSaveable { mutableStateOf(false) }
    // The day of the bean whose line is being written, and whether another is being chosen for it.
    var writingDay by rememberSaveable { mutableStateOf<String?>(null) }
    var moving by rememberSaveable { mutableStateOf(false) }
    var under by remember { mutableStateOf<Under>(Under.Nothing) }
    var writingId by rememberSaveable { mutableStateOf<String?>(null) }
    var writing by rememberSaveable { mutableStateOf("") }
    var listing by rememberSaveable { mutableStateOf(lookUp) }
    var dedicating by rememberSaveable { mutableStateOf(false) }
    // Looking back: a month's scroll ("m:2026-10") or a year's shelf ("y:2026").
    var looking by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    // Read through LocalResources, so what is said follows a change of locale or script.
    val resources = LocalResources.current
    // Only once it is asked for, so nothing is loaded for anyone else: a bean on glaze, or a drop on the water.
    val soundFor = vessel?.takeIf { soundOn }
    val sound = remember(soundFor) { soundFor?.let { TapSound(context, if (it == Vessel.Water) R.raw.drop else R.raw.bean) } }
    DisposableEffect(sound) { onDispose { sound?.release() } }

    LaunchedEffect(vessel) { vessel?.let(stage::setVessel) }
    // What it offers is not pressed on anyone: it goes by itself.
    LaunchedEffect(under) {
        if (under is Under.JustPut || under is Under.Taken || under is Under.Poured || under is Under.Cleared || under is Under.Moved) {
            delay(7_000)
            if (under is Under.Poured) vm.forgetPour()
            under = Under.Nothing
        }
    }
    LaunchedEffect(poured) { if (poured != null) under = Under.Poured }
    // Its slip gone, a bean taken up goes back down where it lies.
    LaunchedEffect(under) { if (under !is Under.Touched) stage.putDown() }

    fun write(bean: Record) {
        vm.closeJar()
        writing = bean.title
        writingId = bean.id
        writingDay = bean.date
        under = Under.Nothing
    }

    fun writeVow() {
        vm.closeJar()
        writing = vow
        writingId = VOW
        writingDay = null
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
        under = Under.Taken(bean)
    }

    // Leaving the app with a line half written keeps what is written, and the box stays open for coming back.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        when (val id = writingId) {
            null -> Unit
            VOW -> vm.setVow(writing)
            else -> vm.setWords(id, writing)
        }
    }
    BackHandler(enabled = writingId != null) { doneWriting() }
    BackHandler(enabled = writingId == null && (earlier != null || day != null || stage.viewing)) { leave() }

    // The light the page lies in follows the hour, looked at again every few minutes.
    val minute by produceState(vm.minuteNow()) {
        while (true) {
            delay(LIGHT_EVERY_MS)
            value = vm.minuteNow()
        }
    }
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val light = remember(minute, dark) { hourLight(minute, dark) }
    val drift = remember { Drift.of(vm.today().monthValue) }
    // The page's own paper under its light: without it, the 功課 page showed through as this one grew out of its window.
    Box(Modifier.fillMaxSize().background(Lotus.colors.paper).drawBehind { paintHourLight(light) }) {
        // The page does not move for the keyboard: the line being written lies over the foot, above the keys.
        Column(Modifier.fillMaxSize()) {
            val water = vessel == Vessel.Water
            val turnOver = {
                // A bean taken up goes back down first: the water has no rim to hold it over.
                if (under is Under.Touched) under = Under.Nothing
                vm.turnTo(if (water) Vessel.Bowl else Vessel.Water)
            }
            StageBar(
                onBack = ::leave,
                action = StageItem(if (water) SmallBowl else SmallWater, stringResource(if (water) R.string.ledger_to_bowl else R.string.ledger_to_water), onClick = turnOver),
                // No menu: the vow is its slip over the bowl, touch answers as the phone's own setting says, and the
                // sound is a drop in the corner, its rings there while it is on.
                items = emptyList(),
                end = { PaperButton(stringResource(R.string.nianfo_sound), { vm.setSound(!soundOn) }, on = soundOn, picture = Sound) },
            ) {
                // The day's name opens the day: its beans, and from there any other day.
                StageSlip(stringResource(if (earlier == null) R.string.ledger_today else R.string.ledger_that_day), {
                    doneWriting()
                    vm.closeJar()
                    listing = true
                }) {
                    Text(
                        earlier?.let { shortDate(it) } ?: stringResource(R.string.journal_section_reflection),
                        style = MaterialTheme.typography.titleMedium,
                        color = Lotus.colors.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
            }
            // The user's own vow on a slip of paper hung over the bowl; with none yet, the slip is blank but for a brush.
            if (writingId != VOW && earlier == null) VowSlip(vow, ::writeVow)
            if (vessel != null) {
                LedgerCanvas(
                    stage = stage,
                    animate = animate,
                    onPut = { white, from, to, floor ->
                        doneWriting()
                        vm.put(
                            white, from, to, floor,
                            onKept = { under = Under.JustPut(it) },
                            onFailed = {
                                under = Under.Nothing
                                scope.launch { snackbar.showSnackbar(resources.getString(R.string.ledger_put_failed)) }
                            },
                        )
                    },
                    onTouched = { bean ->
                        doneWriting()
                        // A bean tapped in the bowl is taken up to be looked at; its slip comes under the bowl.
                        bean?.let { stage.takeUp(it.id) }
                        under = bean?.let { Under.Touched(it.id) } ?: Under.Nothing
                    },
                    onCloseJar = vm::closeJar,
                    onJar = { looking = "m:$month" },
                    onLook = {
                        under = Under.Nothing
                        listing = true
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    jarShown = vessel == Vessel.Bowl && earlier == null,
                    sound = sound,
                    drift = drift,
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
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
                        // Its day opens from it: the jar is where a day long gone is found again.
                        PickedRow(pickedNow) {
                            val d = LocalDate.parse(pickedNow.date)
                            under = Under.Nothing
                            if (d.isBefore(vm.today())) vm.show(d) else vm.closeJar()
                            listing = true
                        }
                    } else {
                        JarRow(month, months, onMonth = vm::showMonth, onScroll = { looking = "m:$month" })
                    }
                } else {
                    AnimatedContent(
                        under,
                        transitionSpec = {
                            if (animate) fadeIn(tween(240)) togetherWith fadeOut(tween(160)) else fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        },
                        // Bean after bean of a colour, the row stays where it is under the thumb.
                        contentKey = { if (it is Under.JustPut) it.bean.white else it::class },
                        label = "under",
                    ) { u ->
                        when (u) {
                            Under.Nothing -> Spacer(Modifier.fillMaxWidth().height(48.dp))
                            is Under.JustPut -> JustPutRow(
                                white = u.bean.white,
                                sayIt = !animate,
                                animate = animate,
                                // The bean itself, as kept: the list may not have caught up with it yet.
                                onUndo = { remove(u.bean) },
                                onWords = { write(u.bean) },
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
                                BeanRow(bean, animate, onWords = { write(bean) }, onTurn = { vm.turnOver(bean) }, onRemove = { remove(bean) }, slip = true)
                            } ?: Spacer(Modifier.fillMaxWidth().height(48.dp))
                            is Under.Taken -> UndoRow(
                                stringResource(if (u.bean.white) R.string.ledger_taken_white else R.string.ledger_taken_black),
                                sayIt = !animate,
                                animate = animate,
                            ) {
                                vm.restore(u.bean)
                                under = Under.Nothing
                            }
                            Under.Poured -> UndoRow(stringResource(R.string.ledger_poured), sayIt = !animate, animate = animate) {
                                vm.takeBackPour()
                                under = Under.Nothing
                            }
                            // Many beans at once: said in words whatever the page is doing.
                            is Under.Cleared -> UndoRow(stringResource(R.string.ledger_cleared), sayIt = true, animate = animate) {
                                vm.putBackDay(u.beans, u.back)
                                under = Under.Nothing
                            }
                            is Under.Moved -> UndoRow(stringResource(R.string.ledger_moved, dayName(u.to, vm.today())), sayIt = true, animate = animate) {
                                vm.undoMove(u.id, u.back)
                                under = Under.Nothing
                            }
                        }
                    }
                }
            }
        }
        writingId?.let { now ->
            val isVow = now == VOW
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(Lotus.colors.paper)
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                WordsField(
                    writing,
                    { writing = it.take(if (isVow) 60 else 200) },
                    ::doneWriting,
                    stringResource(if (isVow) R.string.ledger_vow_hint else R.string.ledger_words_hint),
                    // A bean's day stands at the head of its line, where a wrong one is put right.
                    lead = writingDay?.takeIf { !isVow }?.let { d -> { DayChip(LocalDate.parse(d), vm.today()) { moving = true } } },
                    white = if (isVow) null else deeds.firstOrNull { it.id == now }?.white,
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
    }

    // Tidying several beans: the list stays up as each is taken away, the last one's ↶ in the list itself;
    // once the list is put down, that ↶ waits under the bowl for its little while, as any other.
    var takenInList by remember { mutableStateOf<Record?>(null) }
    var clearing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(listing) {
        if (!listing) takenInList?.let {
            under = Under.Taken(it)
            takenInList = null
        }
    }
    if (listing) {
        ModalBottomSheet(onDismissRequest = { listing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = paperOf(stageTones()), dragHandle = { PaperHandle() }) {
            // Opened to read a day, Back goes back the way the reader came: to the day it opened on, then away,
            // not first to a bowl that was never asked for. A finger drawing the list down still shows the bowl.
            BackHandler(enabled = lookUp) { leave() }
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            earlier?.let { shortDate(it) } ?: stringResource(R.string.journal_today),
                            style = MaterialTheme.typography.titleMedium,
                            color = Lotus.colors.ink,
                            modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                        )
                        if (deeds.isNotEmpty() || reflection != null) {
                            MarkButton(stringResource(R.string.ledger_clear_day), { clearing = true }, Broom)
                        }
                        // Any other day, to look it up or add to it; the list follows to it.
                        MarkButton(stringResource(R.string.ledger_other_day), {
                            listing = false
                            picking = true
                        }, DayLeaf)
                    }
                }
                takenInList?.let { taken ->
                    item(key = "taken") {
                        UndoRow(
                            stringResource(if (taken.white) R.string.ledger_taken_white else R.string.ledger_taken_black),
                            sayIt = true,
                            animate = animate,
                        ) {
                            vm.restore(taken)
                            takenInList = null
                        }
                    }
                }
                if (!dayRead) {
                    // The day is being read: nothing, rather than the day before's or a word that it is empty.
                    item { Spacer(Modifier.height(48.dp)) }
                } else if (deeds.isEmpty() && reflection == null) {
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
                            animate,
                            onWords = {
                                listing = false
                                write(bean)
                            },
                            onTurn = { vm.turnOver(bean) },
                            onRemove = {
                                vm.remove(bean)
                                under = Under.Nothing
                                takenInList = bean
                            },
                        )
                    }
                }
                // A day from before the beans keeps its ten-deed marks and words, as they were.
                reflection?.let { r -> item(key = "reflection") { OldReflection(r, vm::setReflectionReadable) } }
                item(key = "talks") {
                    LedgerTalks {
                        listing = false
                        onOpenArticle(it)
                    }
                }
            }
        }
    }

    if (clearing) {
        PaperDialog(
            onDismissRequest = { clearing = false },
            title = { Text(stringResource(if (reflection != null) R.string.reflection_delete_title else R.string.ledger_clear_day_title)) },
            text = { Text(stringResource(R.string.ledger_clear_day_text)) },
            confirmButton = {
                PaperWord(onClick = {
                    clearing = false
                    listing = false
                    takenInList = null
                    val beans = deeds + listOfNotNull(reflection)
                    vm.clearDay(beans) { back -> under = Under.Cleared(beans, back) }
                }) { Text(stringResource(R.string.ledger_clear), color = Lotus.colors.fault) }
            },
            dismissButton = { PaperWord(onClick = { clearing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (picking) {
        val today = vm.today()
        DateDialog(
            initial = earlier ?: today,
            latest = today,
            title = stringResource(R.string.ledger_other_day),
            marked = days,
            onPick = {
                picking = false
                under = Under.Nothing
                vm.show(it.takeIf { d -> d.isBefore(today) })
                listing = true
            },
            onDismiss = {
                picking = false
                listing = true
            },
        )
    }

    if (moving) {
        val today = vm.today()
        val from = writingDay?.let { LocalDate.parse(it) } ?: today
        DateDialog(
            initial = from,
            latest = today,
            title = stringResource(R.string.ledger_move_to),
            marked = days,
            onPick = { to ->
                moving = false
                val id = writingId
                if (id == null || id == VOW || to == from) {
                    doneWriting()
                } else {
                    // The line and the day in one write, so that neither is lost to the other.
                    writingId = null
                    vm.move(id, to, writing) { back -> under = Under.Moved(id, to, back) }
                }
            },
            onDismiss = { moving = false },
        )
    }

    looking?.let { l ->
        // Whole at once: a record is read down, and a sheet stopping halfway only asks for a second gesture.
        val record = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { looking = null },
            sheetState = record,
            containerColor = paperOf(stageTones()),
            dragHandle = { PaperHandle() },
        ) {
            val all = vm.all.collectAsStateWithLifecycle().value ?: return@ModalBottomSheet
            val today = vm.today()
            if (l.startsWith("m:")) {
                val m = YearMonth.parse(l.drop(2))
                MonthScroll(
                    m,
                    all.filter { it.date.startsWith(m.toString()) },
                    months = (months + m).distinct().sorted(),
                    onMonth = { looking = "m:$it" },
                    onDay = { d ->
                        // One sheet after the other: the record goes down, then the day's list comes up.
                        scope.launch { record.hide() }.invokeOnCompletion {
                            looking = null
                            under = Under.Nothing
                            if (d.isBefore(today)) vm.show(d) else vm.closeJar()
                            listing = true
                        }
                    },
                    onShelf = { looking = "y:${m.year}" },
                )
            } else {
                val current = YearMonth.from(today)
                // As the jars on the page hold them: today's beans are still in the bowl.
                val jars = remember(all, today) {
                    all.filter { it.date != today.toString() }
                        .groupBy { YearMonth.parse(it.date.take(7)) }
                        .mapValues { (_, v) -> v.map { it.toJarBean() } }
                }
                val years = remember(jars) { (jars.keys.map { it.year } + current.year).distinct().sorted() }
                JarShelf(
                    l.drop(2).toInt(),
                    years,
                    jars,
                    current,
                    onYear = { looking = "y:$it" },
                    // Only the record: the jar on the page stays the month it is.
                    onMonth = { m -> looking = "m:$m" },
                )
            }
        }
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
        PaperButton(stringResource(R.string.ledger_add_words), onWords, size = 48.dp, picture = WritingBrush)
        Spacer(Modifier.width(4.dp))
        if (white) {
            // A lotus that opens where it comes: 回向, for whoever likes.
            val open = remember { Animatable(if (animate) 0f else 1f) }
            LaunchedEffect(Unit) { if (animate) open.animateTo(1f, tween(BREATH_MS * 3, easing = Decelerate)) }
            PaperButton(stringResource(R.string.ledger_dedicate), onDedicate, size = 48.dp, picture = { t, _ -> paintOpening(t, open.value) })
        } else {
            // 改過 has somewhere to go, and it goes to the 佛號, with no word of blame: a string of beads opens the counter.
            PaperButton(stringResource(R.string.ledger_recite), onRecite, size = 48.dp, picture = Mala)
        }
    }
}

/** Under the open jar: which month it is, and the others if there are any. */
@Composable
private fun JarRow(month: YearMonth, months: List<YearMonth>, onMonth: (YearMonth) -> Unit, onScroll: () -> Unit) {
    val at = months.indexOf(month)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        months.getOrNull(at - 1)?.let { m ->
            MarkButton(stringResource(R.string.ledger_prev_month), { onMonth(m) }, Leftward)
        } ?: Spacer(Modifier.size(48.dp))
        // The month's name opens its scroll, and from the scroll the year's shelf.
        val scrollLabel = stringResource(R.string.ledger_scroll)
        Row(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClickLabel = scrollLabel, onClick = onScroll)
                .heightIn(min = 48.dp)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.ledger_month, month.year, month.monthValue),
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = ReadingFont,
                color = Lotus.colors.inkSoft,
            )
            Spacer(Modifier.width(6.dp))
            StageMark(ScrollPicture, size = 20.dp)
        }
        months.getOrNull(at + 1)?.let { m ->
            MarkButton(stringResource(R.string.ledger_next_month), { onMonth(m) }, Rightward)
        } ?: Spacer(Modifier.size(48.dp))
    }
}

/** A bean picked out of the jar: its day, and what was said of it, if anything; a tap opens that day. */
@Composable
private fun PickedRow(bean: JarBean, onOpenDay: () -> Unit) {
    val tones = stageTones()
    Column(
        Modifier
            .fillMaxWidth()
            // The same slip a bean taken up out of the bowl brings.
            .drawBehind { paintSlip(tones, size, 0f) }
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.ledger_open_day), onClick = onOpenDay)
            .heightIn(min = 48.dp)
            .padding(vertical = 4.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // The day leads on to itself, as a row in a list does.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Bean(bean.white, 12.dp, Modifier.padding(end = 6.dp))
            Text(
                shortDate(LocalDate.parse(bean.date)),
                style = MaterialTheme.typography.labelMedium,
                color = Lotus.colors.inkSoft,
            )
            StageMark(Rightward, size = 16.dp)
        }
        if (bean.words.isNotBlank()) {
            Text(
                bean.words,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ReadingFont),
                color = Lotus.colors.ink,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A day as the page says it: 今天, or its short date. */
@Composable
private fun dayName(day: LocalDate, today: LocalDate): String = if (day == today) stringResource(R.string.journal_today) else shortDate(day)

/** The day a bean is on, at the head of its line; a tap chooses another. */
@Composable
private fun DayChip(day: LocalDate, today: LocalDate, onClick: () -> Unit) {
    val name = dayName(day, today)
    val action = stringResource(R.string.ledger_move_to)
    Tip(action) {
        Row(
            Modifier
                .padding(end = 8.dp)
                .heightIn(min = 48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = action, onClick = onClick)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageMark(DayLeaf, size = 20.dp)
            Spacer(Modifier.width(4.dp))
            Text(name, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        }
    }
}

/**
 * The user's own vow, on a slip of paper hung by a cord over the bowl: written in the reading face, a tap writes it
 * again. With none, the slip is small and blank but for a brush, and a tap writes one; it asks nothing.
 */
@Composable
private fun VowSlip(vow: String, onClick: () -> Unit) {
    val tones = stageTones()
    val blank = vow.isBlank()
    val label = stringResource(R.string.ledger_vow_add)
    Column(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // The cord it hangs by.
        Canvas(Modifier.size(width = 12.dp, height = 10.dp)) {
            brush(listOf(Offset(size.width / 2f, 0f), Offset(size.width / 2f + 0.4f * density, size.height)), 1f * density, tones.line, alpha = 0.5f, taper = 20f)
        }
        Box(
            Modifier
                .widthIn(max = 320.dp)
                .drawBehind { paintSlip(tones, size, 0f) }
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClickLabel = if (blank) label else null, onClick = onClick)
                .then(if (blank) Modifier.semantics { contentDescription = label } else Modifier)
                .heightIn(min = 44.dp)
                .padding(horizontal = if (blank) 14.dp else 20.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (blank) {
                StageMark(WritingBrush, size = 26.dp, modifier = Modifier.graphicsLayer { alpha = 0.85f })
            } else {
                Text(
                    vow,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ReadingFont),
                    color = Lotus.colors.inkSoft,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** How often the page's light is looked at again. */
private const val LIGHT_EVERY_MS = 5 * 60_000L

/** How long a new day's page rests before yesterday's bowl goes over. */
private const val POUR_AFTER_MS = 700L

/** What writingId holds while the vow, not a bean's line, is being written. */
private const val VOW = "vow"
