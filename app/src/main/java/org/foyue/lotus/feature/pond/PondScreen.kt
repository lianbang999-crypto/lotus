package org.foyue.lotus.feature.pond

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import org.foyue.lotus.core.TapSound
import org.foyue.lotus.data.PondSettings
import org.foyue.lotus.feature.nianfo.VowSheet
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.oval
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

class PondViewModel(private val c: AppContainer, firstGift: String?) : ViewModel() {
    /** The pond itself, kept here so that turning the phone neither empties the pail nor fills it again. */
    val stage = PondStage()

    /** Null until read, so that the pond opens with its fish in it and not empty for a moment. */
    val settings: StateFlow<PondSettings?> = c.settings.pond.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    /** The month and hour it is, for the season and for dawn and night; read when the page opens. */
    val now = c.time.now()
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
    private val _newPlace = MutableStateFlow<Place?>(null)
    val newPlace: StateFlow<Place?> = _newPlace

    /** A set's free pail, waiting for the pail to be empty if it is not. */
    private var gift: String? = firstGift?.takeIf { it in PondGoods.FISH }

    /** The next pail is on its way, after the last one emptied. */
    private var fetching = false

    init {
        viewModelScope.launch {
            val kept = c.settings.pond.first()
            _day.value = kept.day.on(today)
            val place = Place.of(kept.place).takeIf { it.open(_day.value.released) } ?: Place.Pond
            _place.value = place
            stage.setGoods(kept.owned, null, kept.gifted)
            stage.setScene(place, now.monthValue, now.hour)
            // Fish let go into the 七寶池 before it kept none (11-13) go back to the small pond, the eldest giving way.
            val jewelFish = kept.fish[Place.Jewel.key].orEmpty()
            if (jewelFish.isNotBlank()) {
                val back = (kept.fish[Place.Pond.key].orEmpty().split(',') + jewelFish.split(',')).filter { it.isNotBlank() }.takeLast(PondStage.HOLDS)
                c.settings.setPondFish(Place.Pond.key, back.joinToString(","))
                c.settings.setPondFish(Place.Jewel.key, "")
            }
            stage.restore(if (place.keepsCreatures) kept.fish[place.key].orEmpty() else "")
            if (gift in kept.owned || gift in kept.gifted) gift = null
            when {
                // By the 七寶池 the pail stands empty on the steps; what was in it waits, kept, for other water.
                !place.keepsCreatures -> Unit
                stage.restorePail(kept.pail) > 0 -> bringWaiting()
                gift != null -> giveGift()
                // What was bought at the market comes first, then the day's first pail, the first of its three.
                bringWaiting() -> Unit
                _day.value.pails == 0 -> takePail()
            }
            _ready.value = true
            if (!kept.shown) showOnce()
            c.settings.pond.collect { s ->
                stage.setGoods(s.owned, null, s.gifted)
                val was = _day.value
                _day.value = s.day.on(today)
                // What was bought at the market goes into the pail as it has room.
                bringWaiting()
                // A pail bought at the market (an older app's way), with this one empty, is in it as the pond comes back.
                if (_day.value.boughtPails > was.boughtPails && stage.inPail == 0) takePail()
                // The map took the water elsewhere.
                Place.of(s.place).takeIf { it != _place.value && it.open(_day.value.released) }?.let(::moveTo)
                _newPlace.value = Place.entries.lastOrNull { it.open(_day.value.released) }?.takeIf { it.ordinal >= s.seenOpen }
            }
        }
        // The service's word for the pond: what was bought elsewhere, and the day as it reckons it.
        viewModelScope.launch { runCatching { c.pondSync.push() } }
    }

    /** The fish now in the water and what waits in the pail, kept for the next opening; what was let go, counted. */
    fun keep(fish: String) {
        val place = _place.value
        val pail = stage.pailKept()
        val let = stage.drainReleased()
        if (let > 0) {
            val was = _day.value.released
            val now = _day.value.letGo(let).released
            // A place opened just now: it comes up, small, at the top of the pond.
            Place.entries.lastOrNull { it.open(now) && !it.open(was) }?.let { _newPlace.value = it }
        }
        c.appScope.launch {
            c.settings.setPondFish(place.key, fish)
            // The pail set down by the 七寶池 keeps what it held for other water.
            if (place.keepsCreatures) c.settings.setPondPail(pail)
            c.pondSync.released(let)
        }
        if (!place.keepsCreatures) return
        // Room in the pail: what was bought at the market goes in at once.
        if (stage.inPail < PondStage.PAIL_HOLDS && _day.value.waiting.isNotEmpty()) bringWaiting()
        // The pail emptied: the next comes by itself after a moment, while today has one.
        if (stage.inPail == 0 && !fetching && (gift != null || _day.value.pailsLeft > 0)) {
            fetching = true
            viewModelScope.launch {
                delay(NEXT_PAIL_MS)
                fetching = false
                if (stage.inPail == 0) if (gift != null) giveGift() else takePail()
            }
        }
    }

    /** An empty pail tapped: what was bought, the next of today's, or the market when there is nothing. */
    fun emptyPail() {
        if (fetching || !_place.value.keepsCreatures) return
        if (gift != null) giveGift() else if (!bringWaiting() && !takePail()) _market.value = true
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

    /** A set's one free pail: its fish, kept as the pond's own once let go; none of today's is used. */
    private fun giveGift() {
        val set = gift ?: return
        gift = null
        stage.setGoods(settings.value?.owned.orEmpty(), null, settings.value?.gifted.orEmpty() + set)
        stage.fillPail(only = set)
        val pail = stage.pailKept()
        c.appScope.launch {
            c.settings.addPondGifted(set)
            c.settings.setPondPail(pail)
        }
    }

    /** The first opening of all: one fish goes over the rim by itself, and the jar rocks, so that both are seen to be touched. */
    private fun showOnce() {
        viewModelScope.launch {
            delay(1200)
            stage.release()
            delay(1600)
            stage.nudgeJar()
            c.settings.setPondShown()
        }
    }

    fun marketShown() {
        _market.value = false
    }

    /** The pond's water moved to [place] (from the map): the fish that live there, and the pail made of its water. */
    private fun moveTo(place: Place) {
        val s = settings.value ?: return
        val from = _place.value
        _place.value = place
        stage.setScene(place, now.monthValue, now.hour)
        stage.restore(if (place.keepsCreatures) s.fish[place.key].orEmpty() else "")
        // To the 七寶池 the pail is set down, what it holds kept; back from it, the pail is taken up again as it was.
        if (!place.keepsCreatures) return
        if (!from.keepsCreatures) stage.restorePail(s.pail)
        val pail = stage.pailKept()
        c.appScope.launch { c.settings.setPondPail(pail) }
        bringWaiting()
    }

    fun setSound(on: Boolean) = viewModelScope.launch { c.settings.setPondSound(on) }
}

private const val NEXT_PAIL_MS = 1100L

/**
 * The 放生池: a pail at the water's edge, and a jar of food beside it. The page is the picture: a fish let go swims
 * off among the others, and the pond holds only so many, the eldest going out to the river. A day gives three pails
 * and three handfuls (small pails and jars under the pail and the jar say what is left); more are bought at the
 * market, which opens by itself when today's are gone. It says nothing of merit. What else there is lives in the
 * picture: the signpost on the bank opens the map of places, and a finger held on the pail opens what is said over
 * the fish, with 念佛, 回向 and the masters' words under it. Above, only back and the sound, both drawn.
 */
@Composable
fun PondScreen(
    gift: String?,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenCounter: () -> Unit,
    onMarket: () -> Unit,
    onMap: () -> Unit,
) {
    val vm = lotusViewModel { PondViewModel(it, gift) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val day by vm.day.collectAsStateWithLifecycle()
    val place by vm.place.collectAsStateWithLifecycle()
    val market by vm.market.collectAsStateWithLifecycle()
    val newPlace by vm.newPlace.collectAsStateWithLifecycle()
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
    DisposableEffect(sound) { onDispose { sound?.release() } }
    var dedicating by rememberSaveable { mutableStateOf(false) }
    var reciting by rememberSaveable { mutableStateOf(false) }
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
                month = vm.now.monthValue,
                hour = vm.now.hour,
                modifier = Modifier.fillMaxSize(),
                mapLabel = stringResource(R.string.pond_map),
                onSign = onMap,
                onSplash = { sound?.play(SPLASH_VOLUME) },
                onChanged = vm::keep,
                onHoldPail = { reciting = true },
                pailsLeft = day.pailsLeft,
                feedsLeft = day.feedsLeft,
                // By the 七寶池 the empty pail opens what is said there: 念佛, 回向, 開示.
                onEmptyPail = { if (place.keepsCreatures) vm.emptyPail() else reciting = true },
                onFeed = vm::feed,
            )
        }
        // Above the water, only back and the sound: a drop with its rings, or the drop alone and pale.
        val tones = rememberTones()
        PondBar(onBack = onBack) {
            DrawnButton(stringResource(R.string.nianfo_sound), { vm.setSound(!soundOn) }, on = soundOn) {
                translate(-24f, -24f) { pictureSound(tones, soundOn) }
            }
        }
        // A place just opened: its water, small and round, comes up under the bar; a tap shows it on the map.
        newPlace?.let { p ->
            NewPlace(p, still, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 70.dp), onMap)
        }
    }
    if (reciting) {
        ReciteSheet(
            onOpenArticle = { reciting = false; onOpenArticle(it) },
            onOpenCounter = { reciting = false; onOpenCounter() },
            onDedicate = { reciting = false; dedicating = true },
            onTalks = { reciting = false; talks = true },
            onDismiss = { reciting = false },
        )
    }
    if (talks) TalksSheet(onOpenArticle = { talks = false; onOpenArticle(it) }, onDismiss = { talks = false })
    if (dedicating) VowSheet(onOpenArticle = onOpenArticle, onDismiss = { dedicating = false })
}

private const val SPLASH_VOLUME = 0.6f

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
