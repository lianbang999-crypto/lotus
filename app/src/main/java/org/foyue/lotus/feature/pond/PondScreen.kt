package org.foyue.lotus.feature.pond

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ui.nav.SceneOrigin
import org.foyue.lotus.core.TapSound
import org.foyue.lotus.data.PondSettings
import org.foyue.lotus.feature.nianfo.VowSheet
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.oval
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

class PondViewModel(private val c: AppContainer) : ViewModel() {
    /** The pond itself, kept here so that turning the phone neither empties the pail nor fills it again. */
    val stage = PondStage()

    /** Null until read, so that the pond opens with its fish in it and not empty for a moment. */
    val settings: StateFlow<PondSettings?> = c.settings.pond.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    /** The month and hour it is, for the season and for dawn and night; read again while the page is open. */
    private val _now = MutableStateFlow(c.time.now())
    val now: StateFlow<java.time.ZonedDateTime> = _now

    /**
     * The hour has got on (or the day turned) while the page stood open: the light and the creatures follow it. Back
     * on the page after hours away, those at home in the water come to the bank to meet the user.
     */
    fun timePasses() {
        val at = c.time.now()
        if (at.toLocalDate() != _now.value.toLocalDate()) {
            stage.setToday(at.toLocalDate().toEpochDay())
            // A new day: in a full water, one may stay again; and perhaps another 候.
            stage.setHou(org.foyue.lotus.core.Hou.of(at.toLocalDate()))
            stayed.clear()
            stage.stayedToday = false
        }
        val millis = at.toInstant().toEpochMilli()
        if (_ready.value && seenAt > 0L && millis - seenAt >= AWAY_MS) welcomeSoon()
        seenAt = millis
        _now.value = at
    }

    /** A sign of the 候 to name in one quiet line, at most once a day for each 候. */
    private val _houSaid = MutableStateFlow<Sign?>(null)
    val houSaid: StateFlow<Sign?> = _houSaid

    fun houSeen(sign: Sign) {
        viewModelScope.launch {
            val key = "$epochToday:${sign.hou}"
            if (c.settings.pondHouSaid.first() == key) return@launch
            c.settings.setPondHouSaid(key)
            _houSaid.value = sign
        }
    }

    fun houDone() {
        _houSaid.value = null
    }

    /** When the page was last seen to be open, for the welcome after hours away. */
    private var seenAt = 0L

    /** The waters in which one stayed today (once a water is full, one a day stays), as the phone keeps them. */
    private val stayed = HashSet<String>()

    private val epochToday get() = _now.value.toLocalDate().toEpochDay()

    /** The fish at home in the water come to the bank before the pail, a moment after the page is there. */
    private fun welcomeSoon() {
        viewModelScope.launch {
            delay(WELCOME_AFTER_MS)
            stage.welcome()
        }
    }

    /** The day's fifteen just let go: once today, the water's fish go round it one behind another. */
    private var roundOn = ""

    override fun onCleared() {
        val millis = c.time.now().toInstant().toEpochMilli()
        c.appScope.launch { c.settings.pondOpenedNow(millis) }
    }

    private val today get() = c.pondSync.today()

    /** Today's pails and handfuls, as the phone knows them (the service's word, with what waits to be sent). */
    private val _day = MutableStateFlow(PondDay())
    val day: StateFlow<PondDay> = _day

    /** Where the water is now. */
    private val _place = MutableStateFlow(Place.Pond)
    val place: StateFlow<Place> = _place

    /** The market asked for by an empty pail or jar when today's are used; the page opens it. */
    private val _market = MutableStateFlow(false)
    val market: StateFlow<Boolean> = _market

    /** A place opened that the map has not yet shown: it waits, small, at the top of the pond. */
    /** The last of today's pails just let go: said once, in one quiet line, that today's are done. Nothing more. */

    private val _newPlace = MutableStateFlow<Place?>(null)
    val newPlace: StateFlow<Place?> = _newPlace

    /**
     * Something bought at the market is waiting and cannot go into the pail yet: said once, in one quiet line, so
     * that a creature paid for is never simply nowhere. It names the water when that is what keeps it away.
     */
    private val _waiting = MutableStateFlow<Place?>(null)
    val waiting: StateFlow<Place?> = _waiting
    fun waitingSaid() {
        _waiting.value = null
    }

    /** What was said to be waiting last, so that the same waiting is not said again and again. */
    private var toldWaiting = ""

    /** The next pail is on its way, after the last one emptied. */
    private var fetching = false

    init {
        // Once ever, a fingertip on the water shows what a finger does with the fish; kept as shown as it begins.
        stage.onGuide = { viewModelScope.launch { c.settings.setPondGuideShown() } }
        viewModelScope.launch { stage.guideWanted = !c.settings.pondGuideShown.first() }
        viewModelScope.launch {
            val kept = c.settings.pond.first()
            _day.value = kept.day.on(today)
            val place = Place.of(kept.place).takeIf { it.open(_day.value) } ?: Place.Pond
            _place.value = place
            stage.setGoods(kept.owned + kept.gifted)
            stage.setScene(place, _now.value.monthValue, _now.value.hour)
            // The 七十二候: what of today's is seen on water.
            stage.setHou(org.foyue.lotus.core.Hou.of(_now.value.toLocalDate()))
            // Each creature as its days in the water have made it.
            stage.setToday(epochToday)
            stayed += c.settings.pondStayed(epochToday)
            stage.stayedToday = place.key in stayed
            // Fish let go into the 七寶池 before it kept none (11-13) go back to the small pond, the eldest giving way.
            val jewelFish = kept.fish[Place.Jewel.key].orEmpty()
            if (jewelFish.isNotBlank()) {
                val back = (kept.fish[Place.Pond.key].orEmpty().split(',') + jewelFish.split(',')).filter { it.isNotBlank() }.takeLast(Place.Pond.room)
                c.settings.setPondFish(Place.Pond.key, back.joinToString(","))
                c.settings.setPondFish(Place.Jewel.key, "")
            }
            stage.restore(if (place.keepsCreatures) kept.fish[place.key].orEmpty() else "")
            // The day's first opening, or the first after hours away: those at home in the water come to meet the user.
            val nowMillis = _now.value.toInstant().toEpochMilli()
            val was = c.settings.pondOpenedNow(nowMillis)
            seenAt = nowMillis
            val wasDay = java.time.Instant.ofEpochMilli(was).atZone(_now.value.zone).toLocalDate()
            // (And one come down from the water above, not yet met here, comes to meet the user whenever.)
            if ((was > 0L && (wasDay != _now.value.toLocalDate() || nowMillis - was >= AWAY_MS)) || stage.meets) welcomeSoon()
            when {
                // By the 七寶池 the pail stands empty on the steps; what was in it waits, kept, for other water.
                !place.keepsCreatures -> Unit
                stage.restorePail(kept.pail) > 0 -> bringWaiting()
                // What was bought at the market comes first, then the day's first pail, the first of its three.
                bringWaiting() -> Unit
                _day.value.pails == 0 -> takePail()
            }
            sayWhatWaits()
            _ready.value = true
            if (!kept.shown) showOnce()
            c.settings.pond.collect { s ->
                stage.setGoods(s.owned + s.gifted)
                val was = _day.value
                _day.value = s.day.on(today)
                // What was bought at the market goes into the pail as it has room.
                bringWaiting()
                sayWhatWaits()
                // A pail bought at the market (an older app's way), with this one empty, is in it as the pond comes back.
                if (_day.value.boughtPails > was.boughtPails && stage.inPail == 0) takePail()
                // The map took the water elsewhere.
                Place.of(s.place).takeIf { it != _place.value && it.open(_day.value) }?.let(::moveTo)
                _newPlace.value = Place.entries.lastOrNull { it.open(_day.value) }?.takeIf { it.ordinal >= s.seenOpen }
            }
        }
        // The service's word for the pond: what was bought elsewhere, and the day as it reckons it.
        viewModelScope.launch { runCatching { c.pondSync.push() } }
    }

    /**
     * The fish now in the water and what waits in the pail, kept for the next opening; what was let go, counted. One
     * who had lived longest here and went on downstream is carried into the water below (`flowDown`); a guest who
     * stayed is kept as today's for this water.
     */
    fun keep(fish: String) {
        val place = _place.value
        val pail = stage.pailKept()
        val let = stage.drainReleased()
        val down = stage.drainWentDown()
        if (stage.drainStayed()) {
            stayed += place.key
            val day = epochToday
            c.appScope.launch { c.settings.setPondStayed(day, place.key) }
        }
        var opened: Place? = null
        if (let > 0) {
            val was = _day.value.on(today)
            val now = was.letGo(let)
            _day.value = now
            // A place opened just now: it comes up, small, at the top of the pond, and the first fish goes over to it.
            opened = Place.entries.lastOrNull { it.open(now) && !it.open(was) }
            opened?.let { _newPlace.value = it }
            // The day's fifteen let go, or the water full and the next opened: once, the water's fish go round it one
            // behind another.
            val dayRound = was.countedToday < PondDay.COUNTS_DAY && now.countedToday >= PondDay.COUNTS_DAY && roundOn != now.day
            if (dayRound || opened != null) {
                roundOn = now.day
                viewModelScope.launch {
                    delay(ROUND_AFTER_MS)
                    stage.circleRound()
                }
            }
        }
        val dayNow = _day.value
        c.appScope.launch {
            c.settings.setPondFish(place.key, fish)
            // On down the water: into the next open water below that it can live in, its eldest going on in turn.
            if (down.isNotEmpty()) {
                c.settings.movePondFish { now ->
                    down.fold(now + (place.key to fish)) { waters, elder -> flowDown(waters, place, elder) { it.open(dayNow) } }
                }
            }
            // The pail set down by the 七寶池 keeps what it held for other water.
            if (place.keepsCreatures) c.settings.setPondPail(pail)
            c.pondSync.released(let)
        }
        opened?.let { bringFirst(it, fish) }
        if (!place.keepsCreatures) return
        // Room in the pail: what was bought at the market goes in at once.
        if (stage.inPail < PondStage.PAIL_HOLDS && _day.value.waiting.isNotEmpty()) bringWaiting()
        // The last of today's let go: the pail is turned over on the bank to rest and the market's stall sways once.
        // The picture says it; no line tells today's are done (the user, 11-21).
        if (let > 0 && stage.inPail == 0 && _day.value.pailsLeft == 0 && _day.value.waiting.isEmpty()) stage.nudgeStall()
        // The first pail of all emptied: the pail nods once, that a finger can be held on it (what is said over the fish).
        if (let > 0 && stage.inPail == 0) nodPailOnce()
        // The pail emptied: the next comes by itself after a moment, while today has one.
        if (stage.inPail == 0 && !fetching && _day.value.pailsLeft > 0) {
            fetching = true
            viewModelScope.launch {
                delay(NEXT_PAIL_MS)
                fetching = false
                if (stage.inPail == 0) takePail()
            }
        }
    }

    /**
     * A water just opened, with no one in it yet: the one who has lived longest in the water above it and can live
     * there goes over first (`firstOf`), so that the user is met there by a fish they know. From the water on the
     * screen ([here]'s fish, [fish]) it is seen to go round before the pail and out by the gate.
     */
    private fun bringFirst(to: Place, fish: String) {
        val here = _place.value
        val waters = settings.value?.fish.orEmpty() + (here.key to fish)
        if (waters[to.key].orEmpty().isNotBlank()) return
        val (entry, from) = firstOf(waters, to) ?: return
        if (from == here) stage.sendOn(entry)
        c.appScope.launch {
            c.settings.movePondFish { now -> if (now[to.key].orEmpty().isNotBlank()) now else movedOne(now, entry, from, to) }
        }
    }

    /** An empty pail tapped: what was bought, the next of today's, or the market when there is nothing. */
    fun emptyPail() {
        if (fetching || !_place.value.keepsCreatures) return
        if (!bringWaiting() && !takePail()) _market.value = true
    }

    /**
     * A creature bought at the market that cannot go into the pail yet: said once, quietly, so that one paid for is
     * never simply nowhere. It is either waiting for room in the pail, or living in another water, which it names.
     * Said again only when what waits has changed.
     */
    private fun sayWhatWaits() {
        // One already on its way into the pail is not waiting, however the day still reads until its write lands.
        val left = _day.value.waiting.toMutableList().also { for (k in taking) it.remove(k) }
        val here = _place.value
        if (left.isEmpty() || !here.keepsCreatures) {
            toldWaiting = ""
            return
        }
        val mark = left.sorted().joinToString(",") + "@" + here.key
        if (mark == toldWaiting) return
        toldWaiting = mark
        // The water one of them lives in, when that is what keeps it out of the pail; else only that it waits.
        val away = left.mapNotNull(FishLook::of).firstOrNull { !here.holds(it) }
        _waiting.value = away?.let { look -> Place.entries.firstOrNull { it.holds(look) } } ?: here
    }

    /** Looks being taken from those waiting into the pail, until the write is done, so that none goes in twice. */
    private val taking = ArrayList<String>()

    /**
     * Creatures bought at the market into the pail, as many as it has room for and this water holds (one of another
     * water waits until the pond is there). Whether any went in.
     */
    private fun bringWaiting(): Boolean {
        val left = _day.value.waiting.toMutableList()
        for (k in taking) left.remove(k)
        var any = false
        for (key in left) {
            val look = FishLook.of(key) ?: continue
            if (!stage.addToPail(look)) continue
            any = true
            taking += key
            c.appScope.launch {
                c.pondSync.takeFish(key)
                withContext(Dispatchers.Main) { taking.remove(key) }
            }
        }
        if (any) {
            val pail = stage.pailKept()
            c.appScope.launch { c.settings.setPondPail(pail) }
        }
        return any
    }

    /** A pinch of food asked for: whether there is one today, taken at once; if not, the market. */
    fun feed(): Boolean {
        // Nothing lives in the 七寶池 to be fed.
        if (!_place.value.keepsCreatures) return false
        val next = _day.value.on(today).takeFeed()
        if (next == null) {
            _market.value = true
            return false
        }
        _day.value = next
        c.appScope.launch { c.pondSync.take("feed") }
        return true
    }

    /** One of today's pails into the pail, free ones first, then those bought. Whether there was one. */
    private fun takePail(): Boolean {
        val next = _day.value.on(today).takePail() ?: return false
        _day.value = next
        stage.fillPail()
        val pail = stage.pailKept()
        c.appScope.launch {
            c.pondSync.take("pail")
            c.settings.setPondPail(pail)
        }
        return true
    }

    /**
     * The first opening of all: one fish goes over the rim by itself, the jar rocks, then the market's stall, then the
     * boat, so that each is seen to be touched.
     */
    private fun showOnce() {
        viewModelScope.launch {
            delay(1200)
            stage.release()
            delay(1600)
            stage.nudgeJar()
            delay(1400)
            stage.nudgeStall()
            delay(1400)
            stage.nudgeBoat()
            c.settings.setPondShown()
        }
    }

    private var nodded = false

    /** Once ever, after the first pail is let go: the pail nods, a moment after the next comes or it is set to rest. */
    private fun nodPailOnce() {
        if (nodded) return
        nodded = true
        viewModelScope.launch {
            if (c.settings.pondHoldShown.first()) return@launch
            delay(NEXT_PAIL_MS + 900L)
            stage.nudgePail()
            c.settings.setPondHoldShown()
        }
    }

    fun marketShown() {
        _market.value = false
    }

    /**
     * The pond's water moved to [place] (from the map): the fish that live there, and the pail made of its water. A
     * water opened elsewhere and still empty is first given the one from above who can live there, who meets the user.
     */
    private fun moveTo(place: Place) {
        val s = settings.value ?: return
        val from = _place.value
        val waters = s.fish + (from.key to stage.kept())
        val first = if (waters[place.key].orEmpty().isBlank()) firstOf(waters, place) else null
        _place.value = place
        stage.setScene(place, _now.value.monthValue, _now.value.hour)
        stage.stayedToday = place.key in stayed
        val there = first?.let { (entry, up) -> movedOne(waters, entry, up, place) } ?: waters
        stage.restore(if (place.keepsCreatures) there[place.key].orEmpty() else "")
        if (first != null) {
            c.appScope.launch {
                c.settings.movePondFish { now -> if (now[place.key].orEmpty().isNotBlank()) now else movedOne(now, first.first, first.second, place) }
            }
        }
        // Met here by the one from above, or by one come down from it since the user was last here.
        if (first != null || stage.meets) welcomeSoon()
        // To the 七寶池 the pail is set down, what it holds kept; back from it, the pail is taken up again as it was.
        if (!place.keepsCreatures) return
        if (!from.keepsCreatures) stage.restorePail(s.pail)
        val pail = stage.pailKept()
        c.appScope.launch { c.settings.setPondPail(pail) }
        bringWaiting()
    }

    fun setSound(on: Boolean) = viewModelScope.launch { c.settings.setPondSound(on) }
    fun setChant(chant: Chant) = viewModelScope.launch { c.settings.setPondChant(chant.key) }

    /** Whether it has been said once that a long press on the sound chooses the other name. */
    val chantTold: StateFlow<Boolean> = c.settings.pondChantTold.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun chantToldNow() = viewModelScope.launch { c.settings.setPondChantTold() }
}

private const val NEXT_PAIL_MS = 1100L

/** Away this long, and those at home in the water come to meet the user on coming back. */
private const val AWAY_MS = 4 * 60 * 60 * 1000L

/** How long after the page is there the welcome begins, and after the day's fifteenth lands the round. */
private const val WELCOME_AFTER_MS = 900L
private const val ROUND_AFTER_MS = 2200L

/** How often the page looks at the clock again, so that the light follows the hour while it stands open. */
private const val MINUTE_MS = 60_000L

/**
 * The 放生池: a pail at the water's edge, and a jar of food beside it. The page is the picture: a fish let go swims
 * off among the others, and the pond holds only so many, the eldest going out to the river. A day gives three pails
 * and three handfuls (small pails and jars under the pail and the jar say what is left); more are bought at the
 * market, which opens by itself when today's are gone. It says nothing of merit. What else there is lives in the
 * picture: the boat at the water's edge opens the map of places, and a finger held on the pail opens what is said over
 * the fish, with 念佛, 回向 and the masters' words under it. Above, only back and the sound, both drawn.
 */
@Composable
fun PondScreen(
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenCounter: () -> Unit,
    onMarket: () -> Unit,
    onMap: () -> Unit,
) {
    val vm = lotusViewModel { PondViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val day by vm.day.collectAsStateWithLifecycle()
    val place by vm.place.collectAsStateWithLifecycle()
    val market by vm.market.collectAsStateWithLifecycle()
    val newPlace by vm.newPlace.collectAsStateWithLifecycle()
    val waitingAt by vm.waiting.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    // The hour gets on while the page stands open: the light over the water, dusk and night follow it, as does
    // midnight for what the creatures' days have made of them. Only while the page is on the screen.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(vm) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                vm.timePasses()
                delay(MINUTE_MS)
            }
        }
    }
    LaunchedEffect(market) {
        if (market) {
            vm.marketShown()
            onMarket()
        }
    }
    val still = rememberAnimationsOff()
    val context = LocalContext.current
    val s = settings
    val soundOn = s?.sound == true
    // Only once it is asked for, so nothing is loaded for anyone else: a drop on the water.
    val sound = remember(soundOn) { if (soundOn) TapSound(context, R.raw.drop) else null }
    HoldChant()
    DisposableEffect(sound) { onDispose { sound?.release() } }
    var dedicating by rememberSaveable { mutableStateOf(false) }
    var reciting by rememberSaveable { mutableStateOf(false) }
    var named by remember { mutableStateOf<FishLook?>(null) }
    // What a slip names, opened by a tap on it: a creature's own words, or what a 候 is.
    var knowing by remember { mutableStateOf<Species?>(null) }
    var houOpen by remember { mutableStateOf<Sign?>(null) }
    val houSaid by vm.houSaid.collectAsStateWithLifecycle()
    var talks by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Lotus.colors.paper)) {
        val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (ready && s != null) {
            PondCanvas(
                stage = vm.stage,
                animate = !still,
                bank = PondStage.BANK.dp + foot,
                label = stringResource(R.string.pond_title),
                releaseLabel = stringResource(R.string.pond_release),
                feedLabel = stringResource(R.string.pond_feed),
                reciteLabel = stringResource(R.string.pond_recite),
                place = place,
                month = now.monthValue,
                hour = now.hour,
                minute = now.hour * 60 + now.minute,
                modifier = Modifier.fillMaxSize(),
                mapLabel = stringResource(R.string.pond_map),
                onBoat = {
                    // The map unfolds out of the boat, and folds back into it.
                    SceneOrigin.map = vm.stage.originOf(vm.stage.boatX, vm.stage.boatY)
                    onMap()
                },
                // The stall: the market, at any time, opening out of it.
                onStall = {
                    SceneOrigin.market = vm.stage.originOf(vm.stage.stallX, vm.stage.stallMiddleY)
                    onMarket()
                },
                marketLabel = stringResource(R.string.pond_market),
                onSplash = { sound?.play(SPLASH_VOLUME) },
                onChanged = vm::keep,
                onHoldPail = { reciting = true },
                // A finger held on one that swims: a paper slip says only what kind it is, and nothing else.
                onHoldFish = { look -> named = look },
                onHou = vm::houSeen,
                pailsLeft = day.pailsLeft,
                feedsLeft = day.feedsLeft,
                worn = smooth(day.released / PAIL_WEARS),
                // By the 七寶池 the empty pail opens what is said there: 念佛, 回向, 開示.
                onEmptyPail = {
                    // With none left the market opens out of the pail.
                    SceneOrigin.market = vm.stage.originOf(vm.stage.pailX, vm.stage.pailY)
                    if (place.keepsCreatures) vm.emptyPail() else reciting = true
                },
                onFeed = {
                    // Or out of the jar.
                    SceneOrigin.market = vm.stage.originOf(vm.stage.jarX, vm.stage.jarY)
                    vm.feed()
                },
            )
        }
        // Above the water, only back and the sound: a drop with its rings, or the drop alone and pale. On, the name is
        // sung for the fish (`PondChant`); held, the other name is chosen, and one line says for a moment which it is.
        val tones = rememberTones()
        val other = Chant.of(s?.chant).other
        var said by remember { mutableStateOf<Chant?>(null) }
        // The first time the sound is turned on, that one line also says the other name can be chosen by a long press.
        val chantTold by vm.chantTold.collectAsStateWithLifecycle()
        var hinting by remember { mutableStateOf(false) }
        PondBar(onBack = onBack) {
            DrawnButton(
                stringResource(R.string.nianfo_sound),
                {
                    vm.setSound(!soundOn)
                    said = if (!soundOn) chantOf(s?.copy(sound = true)) else null
                    hinting = said != null && !chantTold && place.keepsCreatures
                    if (hinting) vm.chantToldNow()
                },
                on = soundOn,
                longLabel = if (place.keepsCreatures) stringResource(R.string.pond_chant_switch, stringResource(other.label)) else null,
                onLongClick = if (place.keepsCreatures) {
                    {
                        vm.setChant(other)
                        said = other
                        hinting = false
                    }
                } else null,
            ) {
                translate(-24f, -24f) { pictureSound(tones, soundOn) }
            }
        }
        val line = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp)
        QuietLine(
            said?.let { chant ->
                val name = stringResource(chant.label)
                if (hinting) stringResource(R.string.pond_chant_hold_hint, name) else name
            },
            still,
            line,
        ) { said = null }
        // Something bought is waiting: said once, so that a creature paid for is never simply nowhere.
        QuietLine(
            waitingAt?.let { at ->
                if (at == place) stringResource(R.string.pond_waiting) else stringResource(R.string.pond_waiting_away, stringResource(placeName(at)))
            },
            still,
            line,
            onGone = vm::waitingSaid,
        )
        // One that swims, held under a finger: its kind, on a slip, and nothing else — no days, no number, no rank.
        QuietLine(
            named?.let { look -> speciesOf(look)?.let { stringResource(it.title) } }, still, line,
            onTap = { knowing = named?.let { speciesOf(it) } }, tapLabel = stringResource(R.string.pond_know_more),
        ) { named = null }
        // A sign of the 候 seen for the first time today: its term and its name, once; a tap tells what it is.
        val letter = org.foyue.lotus.core.LocalInterfaceScript.current
        QuietLine(
            houSaid?.let { letter(stringResource(R.string.pond_hou_line, org.foyue.lotus.core.Hou.termOf(it.hou), org.foyue.lotus.core.Hou.NAMES[it.hou])) },
            still, line, hold = HOU_LINE_MS,
            onTap = { houOpen = houSaid }, tapLabel = stringResource(R.string.pond_hou_open),
            onGone = vm::houDone,
        )
        // A place just opened: its water, small and round, comes up under the bar; a tap shows it on the map.
        newPlace?.let { p ->
            NewPlace(p, still, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 70.dp), onMap)
        }
    }
    // What is said over the fish, and the masters' words, grow out of the pail as the market's cards out of a basin.
    val pailAt = with(androidx.compose.ui.platform.LocalDensity.current) { Offset(vm.stage.pailX.dp.toPx(), vm.stage.pailY.dp.toPx()) }
    run {
        ReciteSheet(
            open = reciting,
            from = pailAt,
            onOpenArticle = { reciting = false; onOpenArticle(it) },
            onOpenCounter = { reciting = false; onOpenCounter() },
            onDedicate = { reciting = false; dedicating = true },
            onTalks = { reciting = false; talks = true },
            onDismiss = { reciting = false },
        )
    }
    TalksSheet(open = talks, from = pailAt, onOpenArticle = { talks = false; onOpenArticle(it) }, onDismiss = { talks = false })
    val lineAt = with(androidx.compose.ui.platform.LocalDensity.current) { Offset((vm.stage.width / 2f).dp.toPx(), 110.dp.toPx()) }
    KnowCard(knowing, lineAt) { knowing = null }
    HouCard(houOpen, lineAt) { houOpen = null }
    if (dedicating) VowSheet(onOpenArticle = onOpenArticle, onDismiss = { dedicating = false })
}

/** Under the chant, a drop is only a breath of water. */
private const val SPLASH_VOLUME = 0.35f

/**
 * One quiet line under the bar for a moment: the name being sung when the sound is turned on or the other chosen, or
 * that today's pails are done. It comes and goes on the beat and asks nothing.
 */
@Composable
private fun QuietLine(
    text: String?,
    still: Boolean,
    modifier: Modifier,
    hold: Long = QUIET_LINE_MS,
    onTap: (() -> Unit)? = null,
    tapLabel: String? = null,
    onGone: () -> Unit,
) {
    // Said in the game's one way (`PondWords`), for a while, then let go.
    var up by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        up = text
        kotlinx.coroutines.delay(hold)
        up = null
        kotlinx.coroutines.delay(org.foyue.lotus.ui.BEAT_MS.toLong())
        onGone()
    }
    PondWords(up, modifier, onTap, tapLabel)
}

private const val QUIET_LINE_MS = 3200L

/** A 候's line stays a little longer, as it may be tapped. */
private const val HOU_LINE_MS = 6000L

/** One creature's own words, as the market's card has them, without its price: grown out of the slip that named it. */
@Composable
private fun KnowCard(species: Species?, from: Offset, onDismiss: () -> Unit) {
    var shown by remember { mutableStateOf(species) }
    if (species != null) shown = species
    val sp = shown ?: return
    PondCard(species != null, from, onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            androidx.compose.material3.Text(
                stringResource(sp.title),
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                fontFamily = org.foyue.lotus.ui.theme.ReadingFont,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            androidx.compose.material3.Text(stringResource(sp.about), style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
        }
    }
}

/** What a 候 is: its name, its term and which of the three, and a few lines in our own words of what is seen in it. */
@Composable
private fun HouCard(sign: Sign?, from: Offset, onDismiss: () -> Unit) {
    var shown by remember { mutableStateOf(sign) }
    if (sign != null) shown = sign
    val s = shown ?: return
    val letter = org.foyue.lotus.core.LocalInterfaceScript.current
    val part = when (org.foyue.lotus.core.Hou.placeIn(s.hou)) {
        0 -> R.string.pond_hou_first
        1 -> R.string.pond_hou_second
        else -> R.string.pond_hou_third
    }
    PondCard(sign != null, from, onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            androidx.compose.material3.Text(
                letter(org.foyue.lotus.core.Hou.NAMES[s.hou]),
                style = androidx.compose.material3.MaterialTheme.typography.titleLarge,
                fontFamily = org.foyue.lotus.ui.theme.ReadingFont,
            )
            androidx.compose.material3.Text(
                stringResource(R.string.pond_hou_line, letter(org.foyue.lotus.core.Hou.termOf(s.hou)), stringResource(part)),
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
            )
            androidx.compose.material3.Text(stringResource(s.about), style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
        }
    }
}

/** Where ([x], [y]) on the water lies on the page, as a page's scale origin. */
private fun PondStage.originOf(x: Float, y: Float) =
    androidx.compose.ui.graphics.TransformOrigin((x / width).coerceIn(0f, 1f), (y / height).coerceIn(0f, 1f))

/** A place opened and not yet seen on the map, rising into sight once: its own water in a round, nothing written. */
@Composable
private fun NewPlace(place: Place, still: Boolean, modifier: Modifier, onMap: () -> Unit) {
    val rise = remember(place) { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
    LaunchedEffect(place) { rise.animateTo(1f, androidx.compose.animation.core.tween(900)) }
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val tones = remember(dark) { org.foyue.lotus.feature.nianfo.Tones(dark) }
    val name = stringResource(R.string.pond_map_opened, stringResource(placeName(place)))
    Box(
        modifier
            .graphicsLayer {
                alpha = rise.value
                translationY = (1f - rise.value) * 24f * density
            }
            .size(72.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = name, onClick = onMap)
            .semantics { contentDescription = name },
    ) {
        PondStill(Modifier.fillMaxSize(), place = place, fish = stillFishOf(place))
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f / density
            scale(density, density, Offset.Zero) {
                translate(r, r) {
                    brush(oval(0f, 0f, r - 1.5f, r - 1.5f, n = 60, wob = 0.4f, p = 2f), 2.2f, tones.line, closed = true, breath = 7f)
                }
            }
        }
    }
}

/** How many let go before the pail's wood is as handled as it gets. */
private const val PAIL_WEARS = 400f
