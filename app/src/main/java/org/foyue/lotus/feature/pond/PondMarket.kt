package org.foyue.lotus.feature.pond

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.feature.nianfo.wash
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.beat
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/** Where buying at the market stands. [item] is "food" or a creature's look's key; [price] what it took. */
sealed interface Buying {
    data object Idle : Buying
    data class Working(val item: String) : Buying
    data class Bought(val item: String, val price: Int) : Buying
    data object NotEnough : Buying
    data object Failed : Buying

    /** The pail holds no more for now: five are in it or waiting for it. */
    data object Full : Buying

    /** Today's ceiling of creatures, or of handfuls, is bought: no more until tomorrow. */
    data object Enough : Buying

    /** A tag tapped before the service has said its price: nothing can be bought, and it is asked again. */
    data object NoPrice : Buying
}

class MarketViewModel(private val c: AppContainer) : ViewModel() {
    val day: StateFlow<PondDay> = c.settings.pond.map { it.day.on(c.pondSync.today()) }.stateIn(viewModelScope, SharingStarted.Eagerly, PondDay())

    /** Where the pond is now: a creature is put in the pail only for the water it is going into. */
    val place: StateFlow<Place> = c.settings.pond.map { s -> Place.of(s.place).takeIf { it.open(s.day.released) } ?: Place.Pond }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Place.Pond)

    /** What is in the pail, then what waits for it, by their looks' keys. */
    val pail: StateFlow<List<String>> = c.settings.pond.map { s -> s.pail.split(',').filter { it.isNotBlank() }.map { it.substringBefore(':') } + s.day.waiting }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val quota: StateFlow<Quota?> get() = c.service.quota
    val prices: StateFlow<PondPrices> get() = c.pondSync.prices

    private val _buying = MutableStateFlow<Buying>(Buying.Idle)
    val buying: StateFlow<Buying> = _buying

    /** What was last asked for, and the id it was asked under, to ask again after a failure under the same id. */
    private var last = "food"
    private var lastId: String? = null

    init {
        load()
    }

    /** True once, on the market's first opening of all: one basin is then tapped by itself, so that it is seen to open. */
    suspend fun firstOpening(): Boolean {
        if (c.settings.pondMarketShown.first()) return false
        c.settings.setPondMarketShown()
        return true
    }

    /** The credits, the prices and the pond as the service keeps them, read again. */
    private fun load() {
        // What waits is sent, and the service's prices and the day as it keeps it come back; then the credits, after,
        // as on a first opening the phone has no token to ask with until the pond has fetched one.
        c.appScope.launch {
            runCatching { c.pondSync.push() }
            runCatching { c.service.refreshQuota() }
        }
    }

    /** The tag turned over, by the item it is for; a second tap while it is turned buys. Left alone, it turns back. */
    private val _armed = MutableStateFlow<String?>(null)
    val armed: StateFlow<String?> = _armed
    private var turnBack: kotlinx.coroutines.Job? = null

    /** What [item] costs, as the service says now: a handful of food ("food"), or a creature by its look's key. */
    fun priceOf(item: String): Int =
        if (item == FOOD) prices.value.food.takeIf { it > 0 } ?: quota.value?.pondFoodPrice ?: 0 else prices.value.fish[item] ?: 0

    /**
     * A tap on [item]'s tag, decided on what holds at this moment (never on what held when a card was opened): with
     * no price yet it is said so; a creature with the pail full is said so; a second tap on a turned tag buys; else
     * the tag turns over, and turns back by itself a little later.
     */
    fun tap(item: String) {
        if (_buying.value is Buying.Working) return
        when {
            priceOf(item) <= 0 -> {
                disarm()
                noPrice()
            }
            item != FOOD && pail.value.size >= PondStage.PAIL_HOLDS -> {
                disarm()
                full()
            }
            // Today's ceiling bought: said at once, and nothing more until tomorrow.
            if (item == FOOD) day.value.foodEnough else day.value.fishEnough -> {
                disarm()
                _buying.value = Buying.Enough
            }
            // Fewer credits than it costs, as last heard: said at once, rather than offering what cannot be done.
            quota.value?.let { it.freeLeft + it.paid < priceOf(item) } == true -> {
                disarm()
                _buying.value = Buying.NotEnough
            }
            _armed.value == item -> {
                turnBack?.cancel()
                buy(item, priceOf(item))
            }
            else -> {
                settle()
                _armed.value = item
            }
        }
        // A tag just turned turns back by itself a little later.
        if (_armed.value != null && _buying.value !is Buying.Working) {
            turnBack?.cancel()
            turnBack = viewModelScope.launch {
                delay(ARMED_MS)
                _armed.value = null
            }
        }
    }

    fun disarm() {
        turnBack?.cancel()
        _armed.value = null
    }

    /** A tag with no price yet: said so, and the service asked again. */
    fun noPrice() {
        if (_buying.value is Buying.Working) return
        _buying.value = Buying.NoPrice
        load()
    }

    /** The pail is full: said so. */
    fun full() {
        if (_buying.value !is Buying.Working) _buying.value = Buying.Full
    }

    /**
     * [item] for [price] credits: a handful of food ("food"), or one creature of the look [item] names, which waits
     * for the pail. Done on the app's own scope, so that leaving the page midway loses nothing.
     */
    fun buy(item: String, price: Int) {
        if (_buying.value is Buying.Working) return
        // What failed is asked again under its id, however the line has changed since.
        val id = lastId?.takeIf { item == last } ?: c.pondSync.newId()
        last = item
        lastId = id
        _buying.value = Buying.Working(item)
        viewModelScope.launch {
            val went = c.appScope.async {
                if (item == FOOD) c.pondSync.buy("buy_food", id) else c.pondSync.buy("buy_fish", id, look = item)
            }.await()
            _buying.value = when (went) {
                "ok" -> Buying.Bought(item, price)
                "not_enough" -> Buying.NotEnough
                "full" -> Buying.Full
                "enough" -> Buying.Enough
                else -> Buying.Failed
            }
            if (went != "failed") lastId = null
        }
    }

    /** Asks again for what failed, under the same id. */
    fun again() {
        if (_buying.value == Buying.Failed) buy(last, priceOf(last))
    }

    /** The line goes, once it has been read. */
    fun settle() {
        if (_buying.value !is Buying.Working) _buying.value = Buying.Idle
    }
}

/** The market's item for a handful of food; anything else is a creature's look's key. */
private const val FOOD = "food"

/**
 * The 放生池's market, a page to be touched as the pond is: a stall with the user's own pail on its counter (what is
 * in it or waiting for it, a tap going back to the pond) and a sack of food with its price on a wooden tag; under it
 * what today still gives; then every creature in its basin with what it costs. A tap on a basin opens its card, where
 * it is put into the pail, one at a time, each kind at its own price (the user, 11-13).
 *
 * Everything is bought the one way: a tap turns the tag over, and one line says plainly what a second tap takes
 * ("再點一下：用 2 積分把鯉魚放入桶裡"); the second buys, the coin leaves the purse (−2) and the line says it is done.
 * While the tag stays turned, each further tap puts in one more. Too few credits, a full pail, or no answer is said on
 * that line, and nothing is taken. Everything moves on the app's beat (`BEAT_MS`, Lifebear's 200 ms).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PondMarketScreen(onBack: () -> Unit, onShop: () -> Unit, onPond: () -> Unit) {
    val vm = lotusViewModel { MarketViewModel(it) }
    val day by vm.day.collectAsStateWithLifecycle()
    val place by vm.place.collectAsStateWithLifecycle()
    val pail by vm.pail.collectAsStateWithLifecycle()
    val inPail = pail.size
    val quota by vm.quota.collectAsStateWithLifecycle()
    val buying by vm.buying.collectAsStateWithLifecycle()
    val prices by vm.prices.collectAsStateWithLifecycle()
    val still = rememberAnimationsOff()
    var told by rememberSaveable { mutableStateOf<String?>(null) }
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val tones = remember(dark) { Tones(dark) }
    val credits = quota?.let { it.freeLeft + it.paid }
    val armed by vm.armed.collectAsStateWithLifecycle()
    // For what is shown; what is bought is priced in the view model at the moment of the tap.
    val foodPrice = prices.food.takeIf { it > 0 } ?: quota?.pondFoodPrice ?: 0

    LaunchedEffect(buying) {
        if (buying is Buying.Bought || buying == Buying.NotEnough || buying == Buying.NoPrice || buying == Buying.Full || buying == Buying.Enough) {
            // Every purchase is its own two taps: once one is done the tag turns back, so a stray tap takes nothing.
            vm.disarm()
            delay(NOTE_MS)
            vm.settle()
        }
        // Failed, the tag turns back too; the line stays, with 再試一次, until something else is done.
        if (buying == Buying.Failed) vm.disarm()
    }

    // The first opening of all: after a moment the first basin is pressed as a finger would, twice, its water ringing.
    val nudge = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (!vm.firstOpening() || still) return@LaunchedEffect
        delay(BEAT_MS * 4L)
        repeat(2) {
            nudge.animateTo(1f, beat())
            nudge.animateTo(0f, beat())
        }
    }

    // A coin purse that shakes when it holds too little.
    val shake = remember { Animatable(0f) }
    LaunchedEffect(buying) {
        if (buying == Buying.NotEnough && !still) {
            for (k in 0..3) shake.animateTo(if (k % 2 == 0) 6f else -6f, tween(BEAT_MS / 4))
            shake.animateTo(0f, tween(BEAT_MS / 4))
        }
    }
    val purse: @Composable () -> Unit = {
        val said = stringResource(R.string.pond_market_credits, credits ?: 0)
        Box {
            Row(
                Modifier
                    .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                    .semantics { contentDescription = said }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(20.dp)) { scale(density, density, Offset.Zero) { translate(10f, 10f) { paintCoin(tones, 8f) } } }
                Spacer(Modifier.width(6.dp))
                Text(credits?.toString() ?: "…", style = MaterialTheme.typography.titleMedium)
            }
            // What a purchase took, leaving the purse: up and away in three beats.
            (buying as? Buying.Bought)?.let { b -> Spent(b, still, Modifier.align(Alignment.BottomCenter)) }
        }
    }

    Box(Modifier.fillMaxSize().background(Lotus.colors.paper)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Spacer(Modifier.statusBarsPadding().height(72.dp))
            Stall(
                tones = tones,
                foodPrice = foodPrice,
                pail = pail,
                day = day,
                buying = buying,
                armed = armed,
                still = still,
                onTap = vm::tap,
                onPail = onPond,
            )
            Spacer(Modifier.height(18.dp))
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 3,
            ) {
                for (sp in Species.entries) {
                    val ready = sp.places.any { it.open(day.released) }
                    Basin(tones, sp, ready, prices.fish[sp.sample.key], Modifier.weight(1f), if (sp.ordinal == 0) nudge.value else 0f) {
                        vm.settle()
                        vm.disarm()
                        told = sp.name
                    }
                }
            }
            Spacer(Modifier.height(88.dp))
        }
        // Above it all: back, and the coins one has; with too few, the shop's bag beside them, and after a failure, again.
        PondBar(onBack = onBack) {
            if (buying == Buying.NotEnough) {
                DrawnButton(stringResource(R.string.pond_market_to_shop), onShop) { paintBag(tones) }
                Spacer(Modifier.width(6.dp))
            }
            if (buying == Buying.Failed && told == null) {
                DrawnButton(stringResource(R.string.pond_market_failed), vm::again) { paintAgain(tones) }
                Spacer(Modifier.width(6.dp))
            }
            purse()
        }
        // One line at the foot, saying what a second tap takes, or how it went.
        if (told == null) Note(buying, armed, armed?.let { if (it == FOOD) foodPrice else prices.fish[it] } ?: 0, null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
    }
    told?.let { name -> Species.entries.firstOrNull { it.name == name } }?.let { sp ->
        SpeciesCard(
            tones = tones,
            sp = sp,
            day = day,
            place = place,
            inPail = inPail,
            buying = buying,
            armed = armed,
            still = still,
            fishPrices = prices.fish,
            purse = purse,
            onTap = vm::tap,
            onAgain = vm::again,
            onShop = onShop,
            onDismiss = {
                told = null
                vm.disarm()
                vm.settle()
            },
        )
    }
}

/** "−5", leaving the purse, rising and fading over three beats. */
@Composable
private fun Spent(bought: Buying.Bought, still: Boolean, modifier: Modifier) {
    if (bought.price <= 0) return
    val rise = remember(bought) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(bought) { rise.animateTo(1f, beat(3)) }
    Text(
        stringResource(R.string.pond_spent, bought.price),
        style = MaterialTheme.typography.titleSmall,
        color = Lotus.colors.inkSoft,
        modifier = modifier.graphicsLayer {
            translationY = (1.2f - rise.value * 1.6f) * 24f * density
            alpha = if (rise.value < 0.25f) rise.value * 4f else (1f - (rise.value - 0.25f) / 0.75f)
        },
    )
}

/**
 * The one line: what a second tap will take, plainly, while a tag is turned; then how it went (put in and what it
 * took, too few, a full pail, or no answer and nothing taken). It comes up and goes in a beat; nothing is there
 * otherwise. [elsewhere] is said in place of all that for a creature that cannot be put in here.
 */
@Composable
private fun Note(buying: Buying, armed: String?, price: Int, elsewhere: String?, modifier: Modifier) {
    @Composable fun nameOfLook(key: String): String =
        Species.entries.firstOrNull { sp -> sp.looks.any { it.key == key } }?.let { stringResource(it.title) }.orEmpty()
    val text = when {
        buying is Buying.Working -> stringResource(R.string.pond_note_working)
        buying is Buying.Bought && buying.item == FOOD -> stringResource(R.string.pond_note_bought, stringResource(R.string.pond_note_food_thing), buying.price)
        buying is Buying.Bought -> stringResource(R.string.pond_note_put, nameOfLook(buying.item), buying.price)
        buying == Buying.NotEnough -> stringResource(R.string.pond_note_short)
        buying == Buying.Failed -> stringResource(R.string.pond_note_failed)
        buying == Buying.NoPrice -> stringResource(R.string.pond_note_no_price)
        buying == Buying.Full -> stringResource(R.string.pond_note_full)
        buying == Buying.Enough -> stringResource(R.string.pond_note_enough)
        elsewhere != null -> elsewhere
        armed == FOOD -> stringResource(R.string.pond_note_armed, price, stringResource(R.string.pond_note_food_thing))
        armed != null -> stringResource(R.string.pond_note_armed_fish, price, nameOfLook(armed))
        else -> null
    }
    // The last words stay while the line goes, so it does not go blank on the way out.
    var shown by remember { mutableStateOf("") }
    if (text != null) shown = text
    AnimatedVisibility(
        visible = text != null,
        modifier = modifier,
        enter = fadeIn(beat()) + slideInVertically(beat()) { it / 2 },
        exit = fadeOut(beat()) + slideOutVertically(beat()) { it / 2 },
    ) {
        Text(
            shown,
            style = MaterialTheme.typography.bodyMedium,
            color = Lotus.colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .shadow(6.dp, RoundedCornerShape(22.dp))
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 18.dp, vertical = 12.dp),
        )
    }
}

/**
 * The stall: awning, poles and counter. On the counter, the user's own pail, the creatures in it or waiting for it
 * shown under it as small rounds, a tap going back to the pond; and the sack of food over its tag (a first tap turns
 * the tag over, a second buys a handful). What is being bought lifts a little, and once bought gives a small hop.
 */
@Composable
private fun Stall(
    tones: Tones,
    foodPrice: Int,
    pail: List<String>,
    day: PondDay,
    buying: Buying,
    armed: String?,
    still: Boolean,
    onTap: (String) -> Unit,
    onPail: () -> Unit,
) {
    val lift = remember { Animatable(0f) }
    val item = (buying as? Buying.Working)?.item ?: (buying as? Buying.Bought)?.item
    LaunchedEffect(buying) {
        if (still) return@LaunchedEffect
        when (buying) {
            is Buying.Working -> lift.animateTo(1f, beat())
            is Buying.Bought -> {
                lift.animateTo(2.2f, beat())
                lift.animateTo(0f, beat())
            }
            else -> lift.animateTo(0f, beat())
        }
    }
    // At night (as the pond's night, 19:00 to 5:00) a lantern hangs from the awning.
    val night = remember { java.time.LocalTime.now().hour.let { it >= 19 || it < 5 } }
    val foodLabel = stringResource(R.string.pond_buy_food_label, foodPrice)
    val pailLabel = stringResource(R.string.pond_market_your_pail, pail.size)
    val again = stringResource(R.string.pond_buy_again)
    BoxWithConstraints(Modifier.fillMaxWidth().height(STALL.dp)) {
        val w = maxWidth.value
        Canvas(Modifier.fillMaxSize()) {
            scale(density, density, Offset.Zero) {
                // At night the stall's back is dusk under the awning, so its lantern reads as evening's.
                if (night) {
                    wash(listOf(Offset(0f, 46f), Offset(w, 46f), Offset(w, COUNTER_TOP + 4f), Offset(0f, COUNTER_TOP + 4f)), tones.clay(0xFF2E3A48), 0.16f)
                }
                paintPoles(tones, w, 40f, COUNTER_TOP + 6f)
                paintAwning(tones, w, 46f)
                paintCounter(tones, w, COUNTER_TOP, 34f)
                if (night) paintLantern(tones, w * 0.52f, 52f)
                // The pail hops as a creature is put in it; the sack as a handful is bought.
                val pailUp = if (item != null && item != FOOD) lift.value * 6f else 0f
                val sackUp = if (item == FOOD) lift.value * 6f else if (armed == FOOD) 3f else 0f
                translate(w * 0.32f, COUNTER_TOP + 4f - pailUp) { paintPailSide(tones, 104f) }
                translate(w * 0.72f, COUNTER_TOP + 4f - sackUp) { paintSack(tones, 74f) }
            }
        }
        // The pail: back to the pond with it.
        Box(
            Modifier
                .offset(x = (w * 0.32f - 60f).dp, y = 30.dp)
                .size(120.dp, (COUNTER_TOP + 40f).dp)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = pailLabel, onClick = onPail)
                .semantics { contentDescription = pailLabel },
        )
        // What is in it, then what waits for it, under it as small rounds; empty places pale.
        Row(
            Modifier.offset(x = (w * 0.32f - 2.5f * 22f).dp, y = (COUNTER_TOP + 48f).dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (k in 0 until PondStage.PAIL_HOLDS) {
                val look = pail.getOrNull(k)?.let(FishLook::of)
                Box(Modifier.size(20.dp).clip(CircleShape).background(tones.water(0xFFDCEBE9).copy(alpha = if (k < pail.size) 1f else 0.4f))) {
                    if (look != null) CreatureStill(look, Modifier.fillMaxSize(), plain = true)
                }
            }
        }
        // The sack's tag, and where a finger buys.
        val turned = armed == FOOD
        val said = if (turned) "$again $foodLabel" else foodLabel
        Box(
            Modifier
                .offset(x = (w * 0.72f - 60f).dp, y = 30.dp)
                .size(120.dp, (COUNTER_TOP + 70f - 30f).dp)
                // No grey square under the finger: the tag turning and the sack lifting are the answer.
                .clickable(interactionSource = null, indication = null, enabled = buying !is Buying.Working, role = Role.Button, onClickLabel = said) { onTap(FOOD) }
                .semantics { contentDescription = said },
        )
        PriceTag(tones, foodPrice, turned, still, Modifier.offset(x = (w * 0.72f - TAG_W / 2f).dp, y = (COUNTER_TOP + 46f).dp))
        // What today still gives, painted small along the counter's front board.
        TodayRow(tones, day, Modifier.fillMaxWidth().offset(y = (COUNTER_TOP + 12f).dp).wrapContentWidth(Alignment.CenterHorizontally))
    }
}

/**
 * The wooden tag with a copper coin and the price, or a quiet mark before the service has said it; [turned] it swings
 * over on its string to its back, where a tick stands by the coin: a second tap buys. It turns in one beat.
 */
@Composable
private fun PriceTag(tones: Tones, price: Int, turned: Boolean, still: Boolean, modifier: Modifier, pale: Boolean = false) {
    val turn by animateFloatAsState(if (turned) 180f else 0f, if (still) tween(0) else beat(), label = "tag")
    Box(
        modifier.size(TAG_W.dp, TAG_H.dp).graphicsLayer { rotationY = turn; cameraDistance = 12f * density; alpha = if (pale) 0.45f else 1f },
        contentAlignment = Alignment.Center,
    ) {
        val back = turn > 90f
        Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { paintTag(tones, TAG_W, TAG_H) } }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 4.dp).graphicsLayer { if (back) rotationY = 180f },
        ) {
            if (price > 0 || back) {
                Canvas(Modifier.size(14.dp)) { scale(density, density, Offset.Zero) { translate(7f, 7f) { paintCoin(tones, 6f) } } }
                Spacer(Modifier.width(4.dp))
            }
            if (back) {
                Canvas(Modifier.size(18.dp)) { scale(density, density, Offset.Zero) { paintTick(tones) } }
            } else {
                // Before the service has said the price the board is simply blank.
                Text(if (price > 0) price.toString() else "", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = TAG_INK)
            }
        }
    }
}

/** Ink on the wooden tag, which stays light in either theme. */
private val TAG_INK = androidx.compose.ui.graphics.Color(0xFF4A3424)

/**
 * What today still gives, painted on the counter's front board: a small pail for each pail left and a small jar for
 * each handful, those used pale beside them; what was bought beyond comes after, as many as there are (to six).
 */
@Composable
private fun TodayRow(tones: Tones, day: PondDay, modifier: Modifier) {
    val label = stringResource(R.string.pond_market_today, day.pailsLeft, day.feedsLeft)
    Row(modifier.semantics { contentDescription = label }, verticalAlignment = Alignment.CenterVertically) {
        Marks(day.freePails, PondDay.FREE, min(day.boughtPails, 3), PondStage.PAIL_RADIUS) { paintPail(tones) }
        Spacer(Modifier.width(18.dp))
        Marks(day.freeFeeds, PondDay.FREE, min(day.boughtFood, 3), PondStage.JAR_RADIUS + 2f) { paintJar(tones) }
    }
}

@Composable
private fun Marks(left: Int, of: Int, bought: Int, radius: Float, paint: DrawScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (k in 0 until of + bought) {
            val there = k >= of || k < left
            Canvas(Modifier.size(MARK.dp)) {
                // Each drawn to fill its place, whatever its own size.
                val k = (MARK / 2f - 1f) / radius
                scale(density * k, density * k, Offset.Zero) {
                    translate(MARK / 2f / k, MARK / 2f / k) {
                        if (there) paint() else {
                            drawContext.canvas.saveLayer(androidx.compose.ui.geometry.Rect(-radius * 1.6f, -radius * 1.6f, radius * 1.6f, radius * 1.6f), androidx.compose.ui.graphics.Paint().apply { alpha = 0.22f })
                            paint()
                            drawContext.canvas.restore()
                        }
                    }
                }
            }
        }
    }
}

/** A creature in its basin, its name and what one costs under it; one whose waters are not yet reached is pale. A tap opens its card. */
@Composable
private fun Basin(tones: Tones, sp: Species, ready: Boolean, price: Int?, modifier: Modifier, pressed: Float = 0f, onClick: () -> Unit) {
    val name = stringResource(sp.title)
    val said = price?.let { stringResource(R.string.pond_basin_label, name, it) } ?: name
    Column(
        modifier.clickable(role = Role.Button, onClickLabel = said, onClick = onClick).semantics(mergeDescendants = true) { contentDescription = said }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // [pressed] presses it as a finger would, a ring spreading on its water.
        Box(Modifier.size(92.dp).graphicsLayer { scaleX = 1f - pressed * 0.06f; scaleY = 1f - pressed * 0.06f }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                scale(density, density, Offset.Zero) {
                    translate(46f, 46f) {
                        paintBasin(tones, 42f)
                        if (pressed > 0f) drawCircle(tones.line.copy(alpha = 0.35f * (1f - pressed * 0.5f)), 10f + pressed * 22f, Offset.Zero, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f))
                    }
                }
            }
            CreatureStill(sp.sample, Modifier.size(70.dp), plain = true, alpha = if (ready) 1f else 0.35f, swim = true, seed = sp.ordinal)
            if (!ready) Icon(LotusIcons.Lock, contentDescription = null, tint = Lotus.colors.inkFaint, modifier = Modifier.align(Alignment.BottomEnd).size(18.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.bodySmall, color = if (ready) Lotus.colors.ink else Lotus.colors.inkFaint)
            if (price != null) {
                Spacer(Modifier.width(6.dp))
                Canvas(Modifier.size(11.dp)) { scale(density, density, Offset.Zero) { translate(5.5f, 5.5f) { paintCoin(tones, 5f) } } }
                Spacer(Modifier.width(2.dp))
                Text(price.toString(), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft)
            }
        }
    }
}

/**
 * A creature's card: large in its water, its colours to choose from if it has more than one, the places it goes as
 * small pictures, its story in words, and at its foot the purse, its tag and the pail, where it is put in one at a
 * time. One whose water is not where the pond is now, or not yet reached, keeps its tag pale and says why.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SpeciesCard(
    tones: Tones,
    sp: Species,
    day: PondDay,
    place: Place,
    inPail: Int,
    buying: Buying,
    armed: String?,
    still: Boolean,
    fishPrices: Map<String, Int>,
    purse: @Composable () -> Unit,
    onTap: (String) -> Unit,
    onAgain: () -> Unit,
    onShop: () -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by rememberSaveable(sp) { mutableStateOf(sp.sample.key) }
    val look = FishLook.of(chosen) ?: sp.sample
    val here = place.holds(look)
    val reached = sp.places.any { it.open(day.released) }
    val home = sp.places.firstOrNull { it.open(day.released) } ?: sp.places.firstOrNull()
    val homeName = home?.let { stringResource(placeName(it)) }.orEmpty()
    val elsewhere = when {
        !reached -> stringResource(R.string.pond_note_not_reached, homeName)
        !here -> stringResource(R.string.pond_note_elsewhere, homeName)
        else -> null
    }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(85f, 85f) { paintBasin(tones, 80f) } } }
                // It comes up nearer as the card opens, and goes on round its water; put in the pail, it hops.
                val near = remember { Animatable(if (still) 1f else 0.6f) }
                LaunchedEffect(Unit) { near.animateTo(1f, beat(2)) }
                val hop = remember { Animatable(0f) }
                LaunchedEffect(buying) {
                    if (buying is Buying.Bought && buying.item != FOOD && !still) {
                        hop.animateTo(1f, beat())
                        hop.animateTo(0f, beat())
                    }
                }
                CreatureStill(
                    look,
                    Modifier.size(134.dp).graphicsLayer {
                        scaleX = near.value * (1f - hop.value * 0.12f)
                        scaleY = near.value * (1f - hop.value * 0.12f)
                        translationY = -hop.value * 14f * density
                        alpha = 0.4f + 0.6f * near.value
                    },
                    plain = true,
                    swim = true,
                    seed = sp.ordinal,
                )
            }
            Text(stringResource(sp.title), style = MaterialTheme.typography.titleLarge, fontFamily = ReadingFont)
            // Its colours, if it has more than one: a tap chooses which is put in the pail.
            if (sp.looks.size > 1) {
                FlowRow(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    maxItemsInEachRow = 6,
                ) {
                    for (l in sp.looks) {
                        val on = l.key == chosen
                        Box(
                            Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.RadioButton, onClickLabel = stringResource(sp.title)) { chosen = l.key }
                                .graphicsLayer { alpha = if (on) 1f else 0.55f },
                        ) {
                            CreatureStill(l, Modifier.fillMaxSize())
                            if (on) Canvas(Modifier.fillMaxSize()) { drawCircle(tones.line, size.minDimension / 2f - 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // Where it goes: each place as itself, those not yet open behind their mist.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (p in sp.places) {
                    val open = p.open(day.released)
                    val name = stringResource(placeName(p))
                    Tip(name) {
                        Box(Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = name }) {
                            PondStill(Modifier.fillMaxSize(), place = p, fish = "")
                            if (!open) Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(22f, 22f) { paintMist(tones, 22f, 0.55f) } } }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(stringResource(sp.about), style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont)
            Spacer(Modifier.height(16.dp))
            // The foot: the purse, the tag, and the pail it goes into, with how many are in it.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                purse()
                Spacer(Modifier.weight(1f))
                if (buying == Buying.Failed) {
                    DrawnButton(stringResource(R.string.pond_market_failed), onAgain) { paintAgain(tones) }
                    Spacer(Modifier.width(6.dp))
                }
                if (buying == Buying.NotEnough) {
                    DrawnButton(stringResource(R.string.pond_market_to_shop), onShop) { paintBag(tones) }
                    Spacer(Modifier.width(6.dp))
                }
                val price = fishPrices[look.key] ?: 0
                val again = stringResource(R.string.pond_buy_again)
                val label = stringResource(R.string.pond_put_label, stringResource(sp.title), price)
                val turned = armed == look.key
                Box(
                    Modifier
                        .size(TAG_W.dp + 16.dp, 56.dp)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            enabled = buying !is Buying.Working && elsewhere == null,
                            role = Role.Button,
                            onClickLabel = if (turned) "$again $label" else label,
                        ) { onTap(look.key) }
                        .semantics { contentDescription = elsewhere ?: if (turned) "$again $label" else label },
                    contentAlignment = Alignment.Center,
                ) { PriceTag(tones, price, turned, still, Modifier, pale = elsewhere != null || inPail >= PondStage.PAIL_HOLDS) }
                Spacer(Modifier.width(4.dp))
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(26f, 36f) { paintPailSide(tones, 40f) } } }
                    // How full it is, as five small dots under it.
                    Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (k in 0 until PondStage.PAIL_HOLDS) {
                            Box(Modifier.size(5.dp).clip(CircleShape).background(Lotus.colors.ink.copy(alpha = if (k < inPail) 0.7f else 0.18f)))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
                Note(buying, armed?.takeIf { it == look.key }, fishPrices[look.key] ?: 0, elsewhere, Modifier)
            }
        }
    }
}

/**
 * One creature as the pond draws it. [plain] leaves out the round of water behind it (for one shown in a basin);
 * [alpha] pales one not yet to be had. [swim] has it go slowly round its water, each kind at its own pace (a snail
 * hardly at all), [seed] where on its round it starts; still under "remove animations".
 */
@Composable
internal fun CreatureStill(look: FishLook, modifier: Modifier = Modifier, plain: Boolean = false, alpha: Float = 1f, swim: Boolean = false, seed: Int = 0) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val tones = remember(dark) { Tones(dark) }
    val fishTones = remember(tones) { FishTones(tones) }
    val shape = remember { FishShape() }
    val circle = remember { Path() }
    val fish = remember(look) {
        Fish(look, 5, 1f).also {
            it.where = Where.Water
            it.heading = -0.6f
            it.bend = 0.2f
            it.phase = 1f
        }
    }
    val moving = swim && !rememberAnimationsOff()
    val clock = remember { mutableFloatStateOf(0f) }
    if (moving) {
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { clock.floatValue = (it - start) / 1e9f }
        }
    }
    Canvas(modifier) {
        val unit = density
        val w = size.width / unit
        val h = size.height / unit
        val r = min(w, h) / 2f
        circle.rewind()
        circle.addOval(Rect(Offset(size.width / 2f, size.height / 2f), r * unit))
        clipPath(circle) {
            scale(unit, unit, Offset.Zero) {
                if (!plain) drawCircle(tones.water(0xFFDCEBE9), r, Offset(w / 2f, h / 2f))
                // Each as large as the round lets it be seen whole, a fish's tail reaching past its length.
                val length = r * 2f * when {
                    look.kind == Kind.Snail -> 0.42f
                    look.kind.shelled -> 0.62f
                    look.kind == Kind.Goldfish -> 0.4f
                    else -> 0.5f
                } * if (moving) 0.86f else 1f
                if (moving) {
                    // Read here, in drawing, so only drawing is done again as it goes round.
                    val time = clock.floatValue
                    val (pace, tail) = when {
                        look.kind == Kind.Snail -> 0.06f to 1f
                        look.kind.shelled -> 0.16f to 2f
                        else -> 0.42f to 6f
                    }
                    val a = seed * 1.7f + time * pace
                    val orbit = r * 0.17f
                    fish.heading = a + HALF_TURN
                    fish.phase = time * tail + seed
                    fish.bend = 0.18f + sin(time * 1.1f + seed) * 0.08f
                    drawCreature(fish, shape, fishTones, length, w / 2f + cos(a) * orbit, h / 2f + sin(a) * orbit * 0.8f, alpha, 0.3f * alpha)
                } else {
                    drawCreature(fish, shape, fishTones, length, w / 2f + length * 0.08f, h / 2f, alpha, 0.3f * alpha)
                }
            }
        }
    }
}

private const val HALF_TURN = 1.5708f

private const val STALL = 300f

/** The size of each of today's small pails and jars on the counter's front. */
private const val MARK = 20f
private const val COUNTER_TOP = 214f
private const val TAG_W = 64f
private const val TAG_H = 34f
private const val ARMED_MS = 4000L

/** How long what a purchase came to stays said at the foot. */
private const val NOTE_MS = 2600L

/**
 * A wooden tag for the shop's rows, as the stall's are: a copper coin and the price, a tap exchanging ([onClick]); or,
 * once had, a tick and no tap. [label] is what TalkBack and a long press say.
 */
@Composable
internal fun CoinTag(price: Int?, had: Boolean, label: String, onClick: (() -> Unit)?) {
    val tones = rememberTones()
    Tip(label) {
        Box(
            Modifier
                .padding(top = 10.dp)
                .size(COIN_TAG_W.dp, COIN_TAG_H.dp)
                .then(if (onClick != null && !had) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onClick) else Modifier)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { paintTag(tones, COIN_TAG_W, COIN_TAG_H) } }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                if (had) {
                    Canvas(Modifier.size(20.dp)) { scale(density, density, Offset.Zero) { translate(1f, 1f) { paintTick(tones) } } }
                } else {
                    Canvas(Modifier.size(15.dp)) { scale(density, density, Offset.Zero) { translate(7.5f, 7.5f) { paintCoin(tones, 6.5f) } } }
                    Spacer(Modifier.width(4.dp))
                    Text(price?.toString() ?: "…", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = TAG_INK)
                }
            }
        }
    }
}

private const val COIN_TAG_W = 72f
private const val COIN_TAG_H = 38f
