package org.foyue.lotus.feature.pond

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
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
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.wash
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.Decelerate
import org.foyue.lotus.ui.beat
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import org.foyue.lotus.ui.theme.ground

/** Where buying at the market stands. [items] are "food" or creatures' looks' keys; [price] what they took together. */
sealed interface Buying {
    data object Idle : Buying
    data object Working : Buying
    data class Bought(val items: List<String>, val price: Int) : Buying
    data object NotEnough : Buying
    data object Failed : Buying

    /** As many creatures are waiting for the pail as it holds, picked ones counted: no more until some are let go. */
    data object Full : Buying

    /** A tag tapped before the service has said its price: nothing can be picked, and it is asked again. */
    data object NoPrice : Buying

    /** Picked for other water than the pond is at now (it moved on the map since): left picked, not paid for. */
    data class Away(val items: List<String>) : Buying
}

class MarketViewModel(private val c: AppContainer) : ViewModel() {
    val day: StateFlow<PondDay> = c.settings.pond.map { it.day.on(c.pondSync.today()) }.stateIn(viewModelScope, SharingStarted.Eagerly, PondDay())

    /** Where the pond is now: a creature is put in the pail only for the water it is going into. */
    val place: StateFlow<Place> = c.settings.pond.map { s -> Place.of(s.place).takeIf { it.open(s.day) } ?: Place.Pond }
        .stateIn(viewModelScope, SharingStarted.Eagerly, Place.Pond)

    /**
     * The creatures bought and waiting for the pail, by their looks' keys: the counter's five rounds, and what a
     * pick is refused against, as the service counts it too. What is in the pail is the pond's business, not the
     * market's: one bought here waits and goes in as the pail has room.
     */
    val waiting: StateFlow<List<String>> = c.settings.pond.map { it.day.waiting }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val quota: StateFlow<Quota?> get() = c.service.quota
    val prices: StateFlow<PondPrices> get() = c.pondSync.prices

    /** Picked into the pail and not yet paid for (`PondCart.kt`). */
    val cart: StateFlow<List<Pick>> get() = c.pondSync.cart

    private val _buying = MutableStateFlow<Buying>(Buying.Idle)
    val buying: StateFlow<Buying> = _buying

    /** Counts up with every pick, so what was picked into can hop once for it. */
    private val _picks = MutableStateFlow(0 to "")
    val picks: StateFlow<Pair<Int, String>> = _picks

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

    /** What [item] costs, as the service says now: a handful of food ("food"), or a creature by its look's key. */
    fun priceOf(item: String): Int =
        if (item == FOOD) prices.value.food.takeIf { it > 0 } ?: quota.value?.pondFoodPrice ?: 0 else prices.value.fish[item] ?: 0

    /** What the cart comes to now. */
    fun total(): Int = cart.value.sumOf { priceOf(it.item) }

    /**
     * A tap on [item]'s tag: picked into the pail, paid for nothing yet, unless something at this moment says no (no
     * price, as many waiting as the pail holds, too few credits), which is then said and nothing is picked.
     */
    fun pick(item: String) {
        if (_buying.value == Buying.Working) return
        val credits = quota.value?.let { it.freeLeft + it.paid }
        val no = refusal(item, priceOf(item), waiting.value.size, cart.value, credits, total())
        if (no != null) {
            _buying.value = no
            if (no == Buying.NoPrice) load()
            return
        }
        c.pondSync.cart.value = cart.value + Pick(c.pondSync.newId(), item)
        _picks.value = _picks.value.first + 1 to item
        _buying.value = Buying.Idle
    }

    /** A picked one taken back out of the pail: nothing was paid for it. */
    fun unpick(id: String) {
        if (_buying.value == Buying.Working) return
        c.pondSync.cart.value = cart.value.filterNot { it.id == id }
        _buying.value = Buying.Idle
    }

    /**
     * Pays for all that is picked, in one request, on the app's own scope so that leaving the page midway loses nothing.
     * What was paid for leaves the cart (the creatures to wait for the pail, the food to the day's handfuls); what was
     * not stays, said why, under the same ids, so that 再試一次 never pays twice.
     */
    fun checkout() {
        if (_buying.value == Buying.Working || cart.value.isEmpty()) return
        // Only what lives in the water the pond is at now is paid for; the rest stays picked, said why.
        val here = place.value
        val (picks, away) = cart.value.partition { it.food || FishLook.of(it.item)?.let(here::holds) == true }
        if (picks.isEmpty()) {
            _buying.value = Buying.Away(away.map { it.item })
            return
        }
        val prices = picks.associate { it.item to priceOf(it.item) }
        _buying.value = Buying.Working
        viewModelScope.launch {
            val went = c.appScope.async { c.pondSync.buyAll(picks) }.await()
            val settled = settle(picks, went) { prices[it] ?: 0 }
            c.pondSync.cart.value = cart.value.filterNot { p -> settled.paid.any { it.id == p.id } }
            _buying.value = settled.said
        }
    }

    /** After a failure, the same picks asked again under the same ids. */
    fun again() {
        if (_buying.value == Buying.Failed) checkout()
    }

    /** The line goes, once it has been read. */
    fun settle() {
        if (_buying.value != Buying.Working) _buying.value = Buying.Idle
    }
}

/** The market's item for a handful of food. */
private const val FOOD = FOOD_ITEM

/**
 * The 放生池's market, a page to be touched as the pond is: a stall with the user's own pail on its counter (what
 * waits to go into it shown under it as small rounds, a tap going back to the pond) and a sack of food with its
 * price on a wooden tag; under it what today still gives; then every creature in its basin with what it costs. A
 * tap on a basin opens its card, where it is picked into the pail, each kind at its own price (the user, 11-13).
 *
 * Everything is bought the one way (the user, 11-14: the pail is the cart): a tap on a tag picks one into it, paid
 * for nothing yet; one line at the foot says what is picked, and the one tag beside it pays for all of it at a tap.
 * A pick is refused at the tap, with nothing picked, when there is no price, when as many are waiting for the pail
 * as it holds (as the service counts it: what is already in the pail does not stop a purchase), or when the credits
 * would not cover the cart; a tag that cannot be picked now stands pale. Everything moves on the app's beat
 * (`BEAT_MS`, Lifebear's 200 ms).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PondMarketScreen(onBack: () -> Unit, onShop: () -> Unit, onPond: () -> Unit) {
    val vm = lotusViewModel { MarketViewModel(it) }
    val day by vm.day.collectAsStateWithLifecycle()
    val place by vm.place.collectAsStateWithLifecycle()
    val waiting by vm.waiting.collectAsStateWithLifecycle()
    val inLine = waiting.size
    val quota by vm.quota.collectAsStateWithLifecycle()
    val buying by vm.buying.collectAsStateWithLifecycle()
    val prices by vm.prices.collectAsStateWithLifecycle()
    val still = rememberAnimationsOff()
    // One clock for every creature on the page (thirteen basins and a card), so the stall keeps one frame loop.
    val swimming = rememberStillClock(!still)
    // The name sung at the pond goes on here, so walking to the stall or the map does not break it.
    HoldChant()
    var told by rememberSaveable { mutableStateOf<String?>(null) }
    // What is picked, looked over and paid for in a card of its own, opened from the pail in the bar (or a creature's card).
    var paying by rememberSaveable { mutableStateOf(false) }
    var payFrom by remember { mutableStateOf(Offset.Unspecified) }
    // Where on the screen the basin tapped is, for its card to grow out of.
    var cardFrom by remember { mutableStateOf(Offset.Unspecified) }
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val tones = remember(dark) { Tones(dark) }
    val credits = quota?.let { it.freeLeft + it.paid }
    val cart by vm.cart.collectAsStateWithLifecycle()
    val picks by vm.picks.collectAsStateWithLifecycle()
    val total = cart.sumOf { vm.priceOf(it.item) }
    // For what is shown; what is bought is priced in the view model at the moment of the tap.
    val foodPrice = prices.food.takeIf { it > 0 } ?: quota?.pondFoodPrice ?: 0

    // Paid, the card goes back into the pail and the market says what went in; emptied by hand, it simply goes.
    LaunchedEffect(buying) { if (buying is Buying.Bought) paying = false }
    LaunchedEffect(cart.isEmpty()) { if (cart.isEmpty() && buying !is Buying.Bought) paying = false }
    val openPaying: (Offset) -> Unit = { at ->
        told = null
        vm.settle()
        payFrom = at
        paying = true
    }
    LaunchedEffect(buying) {
        // What happened is said for a while, then the line goes; a failure stays, with 再試一次, until something is done.
        if (buying is Buying.Bought || buying is Buying.Away || buying == Buying.NotEnough || buying == Buying.NoPrice || buying == Buying.Full) {
            delay(NOTE_MS)
            vm.settle()
        }
    }

    // The small waters a card shows of where each creature goes, painted while the stall is looked at, so a card
    // opens with them in it.
    val screenDensity = androidx.compose.ui.platform.LocalDensity.current.density
    LaunchedEffect(dark, screenDensity) {
        delay(CARD_OPEN_MS.toLong())
        warmStills(Place.entries, PLACE_STILL, screenDensity, dark)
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
    // A tap on it goes to 商店, where credits are had: the coins one holds lead to where they come from, at any time.
    val purse: @Composable () -> Unit = {
        val said = stringResource(R.string.pond_market_purse, credits ?: 0)
        Box {
            Row(
                Modifier
                    .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                    .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onShop)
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

    Box(Modifier.fillMaxSize().ground(Lotus.colors.paper)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Spacer(Modifier.statusBarsPadding().height(72.dp))
            Stall(
                tones = tones,
                foodPrice = foodPrice,
                waiting = waiting,
                day = day,
                buying = buying,
                cart = cart,
                picks = picks,
                still = still,
                onPick = vm::pick,
                onUnpick = vm::unpick,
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
                    val ready = sp.places.any { it.open(day) }
                    val keys = sp.looks.map { it.key }
                    Basin(
                        tones = tones,
                        sp = sp,
                        ready = ready,
                        price = sp.priceIn(prices.fish),
                        varies = sp.variesIn(prices.fish),
                        picked = cart.count { it.item in keys },
                        clock = swimming,
                        modifier = Modifier.weight(1f),
                        pressed = if (sp.ordinal == 0) nudge.value else 0f,
                    ) { at ->
                        vm.settle()
                        cardFrom = at
                        told = sp.name
                    }
                }
            }
            Spacer(Modifier.height(88.dp))
        }
        // Above it all: back, and the coins one has; with too few, the shop's bag beside them, and after a failure, again.
        // Too few is known before any tap once the credits cannot cover the cheapest thing here with what is picked.
        val cheapest = (prices.fish.values + foodPrice).filter { it > 0 }.minOrNull() ?: 0
        val short = credits != null && cheapest > 0 && credits < total + cheapest
        PondBar(onBack = onBack) {
            if (buying == Buying.NotEnough || (short && buying !is Buying.Bought && buying != Buying.Working)) {
                DrawnButton(stringResource(R.string.pond_market_to_shop), onShop) { paintBag(tones) }
                Spacer(Modifier.width(6.dp))
            }
            if (buying == Buying.Failed && told == null && !paying) {
                DrawnButton(stringResource(R.string.pond_market_failed), vm::again) { paintAgain(tones) }
                Spacer(Modifier.width(6.dp))
            }
            // What is picked: the pail with what it comes to, a tap opening it to look over and pay.
            CartChip(tones, cart, total, picks.first, still, onOpen = openPaying)
            Spacer(Modifier.width(6.dp))
            purse()
        }
        // One line at the foot, saying how it went; with nothing done, nothing.
        if (told == null && !paying) {
            Note(buying, null, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
        }
    }
    // The card grows out of the basin tapped and goes back into it (`PondCard`); it stays drawn while it closes.
    var shown by remember { mutableStateOf<String?>(null) }
    if (told != null) shown = told
    val closeCard = {
        told = null
        vm.settle()
    }
    shown?.let { name -> Species.entries.firstOrNull { it.name == name } }?.let { sp ->
        SpeciesCard(
            open = told != null,
            from = cardFrom,
            tones = tones,
            sp = sp,
            day = day,
            place = place,
            inLine = inLine,
            buying = buying,
            cart = cart,
            total = total,
            picks = picks,
            still = still,
            fishPrices = prices.fish,
            clock = swimming,
            purse = purse,
            onPick = vm::pick,
            onOpenCart = openPaying,
            onAgain = vm::again,
            onShop = onShop,
            onDismiss = closeCard,
        )
    }
    // The checkout, out of the pail it was opened from; it stays drawn while it closes.
    var payShown by remember { mutableStateOf(false) }
    if (paying) payShown = true
    if (payShown) {
        CheckoutCard(
            open = paying,
            from = payFrom,
            tones = tones,
            cart = cart,
            total = total,
            buying = buying,
            still = still,
            priceOf = vm::priceOf,
            purse = purse,
            onUnpick = vm::unpick,
            onPay = vm::checkout,
            onAgain = vm::again,
            onShop = onShop,
            onDismiss = {
                paying = false
                vm.settle()
            },
        )
        LaunchedEffect(paying) {
            if (!paying) {
                delay(CARD_CLOSE_MS.toLong() + 40L)
                payShown = false
            }
        }
    }
}


/** The size of a card's small waters, painted ahead at it. */
private const val PLACE_STILL = 44f
private const val CARD_CLOSE_MS = BEAT_MS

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
 * The one line: how it went (put in and what it took, too few, a full pail, today's ceiling, or no answer and nothing
 * taken), else [elsewhere] for a creature that cannot be put in here, else [idle]. Nothing is there otherwise.
 */
@Composable
private fun Note(buying: Buying, elsewhere: String?, modifier: Modifier, idle: String? = null) {
    val text = when {
        buying is Buying.Working -> stringResource(R.string.pond_note_working)
        buying is Buying.Bought -> stringResource(R.string.pond_note_paid, picksSaid(buying.items), buying.price)
        buying is Buying.Away -> stringResource(R.string.pond_note_away, picksSaid(buying.items))
        buying == Buying.NotEnough -> stringResource(R.string.pond_note_short)
        buying == Buying.Failed -> stringResource(R.string.pond_note_failed)
        buying == Buying.NoPrice -> stringResource(R.string.pond_note_no_price)
        buying == Buying.Full -> stringResource(R.string.pond_note_full)
        elsewhere != null -> elsewhere
        else -> idle
    }
    PondWords(text, modifier)
}

/** Picked things as they are said: 鯉魚 ×2、田螺、魚食. */
@Composable
private fun picksSaid(items: List<String>): String {
    val names = items.groupingBy { it }.eachCount().map { (item, n) ->
        val name = if (item == FOOD) stringResource(R.string.pond_cart_food) else Species.entries.firstOrNull { sp -> sp.looks.any { it.key == item } }?.let { stringResource(it.title) }.orEmpty()
        if (n > 1) stringResource(R.string.pond_cart_times, name, n) else name
    }
    return names.joinToString(stringResource(R.string.pond_cart_and))
}

/**
 * The pail in the bar once something is picked: a small pail and what the picks come to, a copper coin beside it. It
 * gives a little hop with each pick, and a tap opens the checkout out of it. Nothing is there while nothing is picked.
 */
@Composable
private fun CartChip(tones: Tones, cart: List<Pick>, total: Int, nod: Int, still: Boolean, onOpen: (Offset) -> Unit) {
    var kept by remember { mutableStateOf(cart) }
    if (cart.isNotEmpty()) kept = cart
    var keptTotal by remember { mutableStateOf(total) }
    if (cart.isNotEmpty()) keptTotal = total
    AnimatedVisibility(
        visible = cart.isNotEmpty(),
        enter = fadeIn(beat()) + scaleIn(beat(), initialScale = 0.6f),
        exit = fadeOut(beat()) + scaleOut(beat(), targetScale = 0.6f),
    ) {
        val said = stringResource(R.string.pond_cart_open, picksSaid(kept.map { it.item }), keptTotal)
        val hop = remember { Animatable(0f) }
        LaunchedEffect(nod) {
            if (nod == 0 || still) return@LaunchedEffect
            // The leap into the pail lands first, then it bobs.
            delay(BEAT_MS * 2L)
            hop.animateTo(1f, beat())
            hop.animateTo(0f, beat())
        }
        var at by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
        Row(
            Modifier
                .onGloballyPositioned { at = it }
                .graphicsLayer { translationY = -hop.value * 5f * density }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = said) {
                    onOpen(at?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: Offset.Unspecified)
                }
                .semantics {
                    contentDescription = said
                    liveRegion = LiveRegionMode.Polite
                }
                .padding(start = 6.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Canvas(Modifier.size(40.dp)) { scale(density, density, Offset.Zero) { translate(20f, 30f) { paintPailSide(tones, 30f) } } }
            Canvas(Modifier.size(18.dp)) { scale(density, density, Offset.Zero) { translate(9f, 9f) { paintCoin(tones, 7.5f) } } }
            Spacer(Modifier.width(5.dp))
            Text(keptTotal.toString(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

/**
 * The checkout, a card grown out of the pail it was opened from: each thing picked as a line (its picture, its name,
 * how many and what they cost), a tap on the line's − taking one back out; under them the purse and the one tag that
 * pays for all of it. How it went is said in the card: a failure with 再試一次, too few with the shop's bag. Paid, the
 * card goes back into the pail.
 */
@Composable
private fun CheckoutCard(
    open: Boolean,
    from: Offset,
    tones: Tones,
    cart: List<Pick>,
    total: Int,
    buying: Buying,
    still: Boolean,
    priceOf: (String) -> Int,
    purse: @Composable () -> Unit,
    onUnpick: (String) -> Unit,
    onPay: () -> Unit,
    onAgain: () -> Unit,
    onShop: () -> Unit,
    onDismiss: () -> Unit,
) {
    var kept by remember { mutableStateOf(cart) }
    if (cart.isNotEmpty()) kept = cart
    var keptTotal by remember { mutableStateOf(total) }
    if (cart.isNotEmpty()) keptTotal = total
    PondCard(open, from, onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // The pail, under the card's grip, its handle clear of the card's edge.
            Box(Modifier.padding(top = 10.dp).size(84.dp, 80.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(42f, 74f) { paintPailSide(tones, 60f) } } }
            }
            Spacer(Modifier.height(8.dp))
            // Grouped by what each is, in the order first picked.
            for ((item, picks) in kept.groupBy { it.item }) {
                CartLine(tones, item, picks.size, priceOf(item), enabled = buying != Buying.Working) { onUnpick(picks.last().id) }
            }
            Spacer(Modifier.height(14.dp))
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
                // The one tag that pays: it dips as it is paid with, and stays down while the service answers.
                val pay = stringResource(R.string.pond_cart_pay, keptTotal)
                Box(
                    Modifier
                        .size(TAG_W.dp + 16.dp, 56.dp)
                        .clickable(interactionSource = null, indication = null, enabled = buying != Buying.Working && cart.isNotEmpty(), role = Role.Button, onClickLabel = pay, onClick = onPay)
                        .semantics { contentDescription = pay },
                    contentAlignment = Alignment.Center,
                ) {
                    val down by animateFloatAsState(if (buying == Buying.Working) 1f else 0f, if (still) tween(0) else beat(), label = "pay")
                    PriceTag(tones, keptTotal, 0, still, Modifier.graphicsLayer { translationY = down * 4f * density; rotationZ = -down * 4f })
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                Note(if (buying is Buying.Bought) Buying.Idle else buying, null, Modifier)
            }
        }
    }
}

/** One line of the checkout: what it is as a picture, its name, ×N, what they come to, and a − taking one back out. */
@Composable
private fun CartLine(tones: Tones, item: String, n: Int, price: Int, enabled: Boolean, onOut: () -> Unit) {
    val look = if (item == FOOD) null else FishLook.of(item)
    val name = if (look == null) stringResource(R.string.pond_cart_food)
    else Species.entries.firstOrNull { sp -> sp.looks.any { it.key == look.key } }?.let { stringResource(it.title) }.orEmpty()
    val out = stringResource(R.string.pond_unpick, name)
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(tones.water(0xFFDCEBE9)), contentAlignment = Alignment.Center) {
            if (look != null) CreatureStill(look, Modifier.size(40.dp), plain = true)
            else Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(22f, 22f) { paintHandfulDish(tones, 17f) } } }
        }
        Spacer(Modifier.width(12.dp))
        Text(name, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.ink, modifier = Modifier.weight(1f))
        if (n > 1) Times(n)
        Spacer(Modifier.width(6.dp))
        if (price > 0) {
            Canvas(Modifier.size(13.dp)) { scale(density, density, Offset.Zero) { translate(6.5f, 6.5f) { paintCoin(tones, 5.8f) } } }
            Spacer(Modifier.width(3.dp))
            Text((price * n).toString(), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        }
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(enabled = enabled, role = Role.Button, onClickLabel = out, onClick = onOut)
                .semantics { contentDescription = out },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(30.dp)) {
                scale(density, density, Offset.Zero) {
                    drawCircle(tones.line.copy(alpha = 0.35f), 13f, Offset(15f, 15f), style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
                    brush(listOf(Offset(9.5f, 15.3f), Offset(15f, 14.8f), Offset(20.5f, 15.2f)), 1.6f, tones.line, taper = 3f)
                }
            }
        }
    }
}

/**
 * The stall: awning, poles and counter. On the counter, the user's own pail, the creatures waiting to go into it
 * shown under it as five small rounds (bought ones filled, picked ones in a ring, a tap taking one back out), a tap
 * on the pail going back to the pond; then the stall's sack of food with its price on a wooden tag tied to its neck,
 * and beside it the user's own jar, the celadon one from the bank. Food is one thing wherever it is: a tap on the sack
 * or its tag scoops a handful over into the jar, and under the jar its rounds say what it holds today and what is
 * picked and not yet paid for (a tap on those taking one back out). Nothing grows or scrolls as more is picked.
 */
@Composable
internal fun Stall(
    tones: Tones,
    foodPrice: Int,
    waiting: List<String>,
    day: PondDay,
    buying: Buying,
    cart: List<Pick>,
    picks: Pair<Int, String>,
    still: Boolean,
    onPick: (String) -> Unit,
    onUnpick: (String) -> Unit,
    onPail: () -> Unit,
) {
    // What was picked into hops once: the pail for a creature, the jar for a handful, once the scoop has reached it;
    // both, as what each holds is paid for.
    val pailUp = remember { Animatable(0f) }
    val jarUp = remember { Animatable(0f) }
    val pour = remember { Animatable(1f) }
    LaunchedEffect(picks) {
        if (still || picks.first == 0) return@LaunchedEffect
        if (picks.second == FOOD) {
            pour.snapTo(0f)
            pour.animateTo(1f, tween(BEAT_MS * 2, easing = androidx.compose.animation.core.LinearEasing))
            jarUp.animateTo(1.3f, beat())
            jarUp.animateTo(0f, beat())
        } else {
            pailUp.animateTo(1.6f, beat())
            pailUp.animateTo(0f, beat())
        }
    }
    LaunchedEffect(buying) {
        val bought = buying as? Buying.Bought ?: return@LaunchedEffect
        if (still) return@LaunchedEffect
        launch { if (bought.items.any { it != FOOD }) { pailUp.animateTo(2.2f, beat()); pailUp.animateTo(0f, beat()) } }
        if (bought.items.any { it == FOOD }) { jarUp.animateTo(2.2f, beat()); jarUp.animateTo(0f, beat()) }
    }
    // At night (as the pond's night, 19:00 to 5:00) a lantern hangs from the awning.
    val night = remember { java.time.LocalTime.now().hour.let { it >= 19 || it < 5 } }
    val foodLabel = stringResource(R.string.pond_buy_food_label, foodPrice)
    val pailLabel = stringResource(R.string.pond_market_your_pail, waiting.size)
    val foodPicks = cart.filter { it.food }
    val held = day.feedsLeft
    BoxWithConstraints(Modifier.fillMaxWidth().height(STALL.dp)) {
        val w = maxWidth.value
        val pailX = w * PAIL_AT
        val sackX = w * SACK_AT
        val jarX = w * JAR_AT
        Canvas(Modifier.fillMaxSize()) {
            scale(density, density, Offset.Zero) {
                // At night the stall's back is dusk under the awning, so its lantern reads as evening's.
                if (night) {
                    wash(listOf(Offset(0f, 46f), Offset(w, 46f), Offset(w, COUNTER_TOP + 4f), Offset(0f, COUNTER_TOP + 4f)), tones.clay(0xFF2E3A48), 0.16f)
                }
                paintEarth(tones, w, COUNTER_TOP + 26f, STALL - COUNTER_TOP - 26f)
                paintPoles(tones, w, 40f, COUNTER_TOP + 6f)
                paintAwning(tones, w, 46f)
                paintCounter(tones, w, COUNTER_TOP, 34f)
                if (night) paintLantern(tones, w * 0.45f, 52f)
                translate(pailX, COUNTER_TOP + 4f - pailUp.value * 6f) { paintPailSide(tones, 104f) }
                translate(sackX, COUNTER_TOP + 4f) { paintSack(tones, SACK) }
                translate(jarX, COUNTER_TOP + 8f - jarUp.value * 5f) { paintJarSide(tones, JAR, full = held + foodPicks.size > 0) }
                // A scoop's worth on its way from the heap to the jar's mouth, a few pellets one after another.
                val p = pour.value
                if (p < 1f) {
                    val from = Offset(sackX + SACK * 0.04f, COUNTER_TOP + 4f - SACK * 0.92f)
                    val to = Offset(jarX, COUNTER_TOP + 8f - JAR * 0.92f)
                    for (i in 0 until 4) {
                        val u = ((p - i * 0.09f) / 0.73f).coerceIn(0f, 1f)
                        if (u <= 0f || u >= 1f) continue
                        val x = from.x + (to.x - from.x) * u + (i - 1.5f) * 1.6f
                        val y = from.y + (to.y - from.y) * u - sin(u * Math.PI.toFloat()) * 26f
                        paintGrain(tones, x, y, 2.5f)
                    }
                }
            }
        }
        // The pail: back to the pond with it.
        Box(
            Modifier
                .offset(x = (pailX - 56f).dp, y = 90.dp)
                .size(112.dp, (COUNTER_TOP + 8f - 90f).dp)
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = pailLabel, onClick = onPail)
                .semantics { contentDescription = pailLabel },
        )
        // What is in it and what waits for it, then what is picked and not yet paid for (pale, in a ring, a tap taking it
        // out again), under it as small rounds; empty places pale.
        val fishPicks = cart.filterNot { it.food }
        PailRounds(tones, waiting, fishPicks, Modifier.offset(x = (pailX - 2.5f * 26f).dp, y = (COUNTER_TOP + 44f).dp), onUnpick)
        // The sack and its tag: where a finger picks a handful. No grey square under it: the tag swinging and the
        // scoop going over are the answer.
        Box(
            Modifier
                .offset(x = (sackX - SACK * 0.68f).dp, y = (COUNTER_TOP - SACK * 1.25f).dp)
                .size((SACK * 1.36f).dp, (SACK * 1.25f + 8f).dp)
                .clickable(interactionSource = null, indication = null, enabled = buying != Buying.Working, role = Role.Button, onClickLabel = foodLabel) { onPick(FOOD) }
                .semantics { contentDescription = foodLabel },
        )
        // Its tag tied at the neck, hanging down the sack's left flank and leaning out over its bulge.
        PriceTag(
            tones, foodPrice, if (picks.second == FOOD) picks.first else 0, still,
            Modifier.offset(x = (sackX - SACK * 0.4f - TAG_W / 2f).dp, y = (COUNTER_TOP + 4f - SACK * 0.48f).dp),
            string = SACK * 0.2f,
            lean = 7f,
        )
        // What the jar holds today and what is picked into it, under the sack and the jar.
        FoodRounds(
            tones, held, foodPicks,
            Modifier.fillMaxWidth().offset(x = ((sackX + jarX) / 2f - w / 2f).dp, y = (COUNTER_TOP + 32f).dp).wrapContentWidth(Alignment.CenterHorizontally),
            onUnpick,
        )
    }
}

/**
 * Under the jar, a round of the jar's glaze for each handful it holds today (the day's given ones and any bought), then
 * the ones picked and not yet paid for, pale in the cart's ring of brush dots. Handfuls are all alike, so the picked
 * ones are one place to touch, at least a finger wide, and a tap there takes one back out. More than five in all, each
 * kind stands as one round with how many beside it, so the row never grows past the stall.
 */
@Composable
private fun FoodRounds(tones: Tones, held: Int, picked: List<Pick>, modifier: Modifier, onUnpick: (String) -> Unit) {
    val heldSaid = stringResource(R.string.pond_market_food_left, held)
    val out = stringResource(R.string.pond_unpick, stringResource(R.string.pond_cart_food))
    val few = held + picked.size <= PondStage.PAIL_HOLDS
    Row(modifier.height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        if (held > 0) {
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = heldSaid }, verticalAlignment = Alignment.CenterVertically) {
                Rounds(tones, if (few) held else 1, picked = false)
                if (!few && held > 1) Times(held)
            }
        }
        if (picked.isNotEmpty()) {
            Box(
                Modifier
                    .heightIn(min = 48.dp)
                    .widthIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button, onClickLabel = out) { onUnpick(picked.last().id) }
                    .semantics(mergeDescendants = true) { contentDescription = out }
                    .padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Rounds(tones, if (few) picked.size else 1, picked = true)
                    if (!few && picked.size > 1) Times(picked.size)
                }
            }
        }
    }
}

@Composable
private fun Rounds(tones: Tones, n: Int, picked: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(n) {
            Canvas(Modifier.size(24.dp).graphicsLayer { if (picked) { alpha = 0.62f; compositingStrategy = CompositingStrategy.Offscreen } }) {
                scale(density, density, Offset.Zero) {
                    translate(12f, 12f) { if (picked) paintPicked(tones, 11f) { paintHandfulDish(tones, 9f) } else paintHandfulDish(tones, 11f) }
                }
            }
        }
    }
}

/** How many a round stands for, when it stands for more than one: ×3, in the brush's brown. */
@Composable
private fun Times(n: Int) {
    Text(
        stringResource(R.string.pond_times, n),
        style = MaterialTheme.typography.bodySmall,
        color = TAG_INK.copy(alpha = 0.85f),
        modifier = Modifier.padding(start = 3.dp, end = 4.dp),
    )
}

/**
 * The pail's five places as small rounds: what is in it and waits for it, then what is picked and not yet paid for (the
 * creature pale in a ring of brush dots, a tap taking it out again), then the empty places, pale.
 */
@Composable
private fun PailRounds(tones: Tones, waiting: List<String>, picked: List<Pick>, modifier: Modifier, onUnpick: (String) -> Unit) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (k in 0 until PondStage.PAIL_HOLDS) {
            val pick = picked.getOrNull(k - waiting.size)
            val look = (waiting.getOrNull(k) ?: pick?.item)?.let(FishLook::of)
            val name = look?.let { l -> Species.entries.firstOrNull { sp -> sp.looks.any { it.key == l.key } } }?.let { stringResource(it.title) }.orEmpty()
            val out = stringResource(R.string.pond_unpick, name)
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .then(if (pick != null) Modifier.clickable(role = Role.Button, onClickLabel = out) { onUnpick(pick.id) }.semantics { contentDescription = out } else Modifier)
                    .background(tones.water(0xFFDCEBE9).copy(alpha = if (k < waiting.size) 1f else if (pick != null) 0.55f else 0.4f)),
                contentAlignment = Alignment.Center,
            ) {
                if (look != null) CreatureStill(look, Modifier.size(22.dp), plain = true, alpha = if (pick != null) 0.6f else 1f)
                if (pick != null) Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(12f, 12f) { paintPicked(tones, 11f) {} } } }
            }
        }
    }
}

/** A round of brush dots about what is picked and not yet paid for, around [inside]. */
internal fun DrawScope.paintPicked(t: Tones, r: Float, inside: DrawScope.() -> Unit) {
    inside()
    for (i in 0 until 14) {
        val a = i * 6.283f / 14f
        drawCircle(t.line.copy(alpha = 0.7f), 0.9f, Offset(r * kotlin.math.cos(a), r * kotlin.math.sin(a)))
    }
}

/**
 * The wooden tag with a copper coin and the price, or blank before the service has said it, hung by a [string]. When
 * something is picked from it ([nod] counting up) it swings once on its string, in one beat: the tap answered where
 * the finger is.
 */
@Composable
private fun PriceTag(tones: Tones, price: Int, nod: Int, still: Boolean, modifier: Modifier, pale: Boolean = false, string: Float = 10f, lean: Float = 0f) {
    // Something picked from it, it swings once on its string: the tap answered where the finger is.
    val swing = remember { Animatable(0f) }
    LaunchedEffect(nod) {
        if (nod == 0 || still) return@LaunchedEffect
        swing.animateTo(-9f, tween(BEAT_MS / 2, easing = Decelerate))
        swing.animateTo(5f, tween(BEAT_MS / 2))
        swing.animateTo(0f, beat())
    }
    Box(
        modifier.size(TAG_W.dp, TAG_H.dp).graphicsLayer {
            rotationZ = swing.value + lean
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0f)
            alpha = if (pale) 0.45f else 1f
        },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { paintTag(tones, TAG_W, TAG_H, string) } }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            if (price > 0) {
                Canvas(Modifier.size(14.dp)) { scale(density, density, Offset.Zero) { translate(7f, 7f) { paintCoin(tones, 6f) } } }
                Spacer(Modifier.width(4.dp))
            }
            // Before the service has said the price the board is simply blank.
            Text(if (price > 0) price.toString() else "", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = TAG_INK)
        }
    }
}

/** Ink on the wooden tag, which stays light in either theme. */
private val TAG_INK = androidx.compose.ui.graphics.Color(0xFF4A3424)

/**
 * A creature in its basin, its name and the cheapest of its colours under it (「N 起」 where they differ). One whose
 * waters are not yet reached stands under mist rather than behind a lock, as the map's places do, and does not swim;
 * one picked into the cart wears the round of brush dots the pail's own rounds wear. A tap opens its card.
 */
@Composable
private fun Basin(
    tones: Tones,
    sp: Species,
    ready: Boolean,
    price: Int,
    varies: Boolean,
    picked: Int,
    clock: androidx.compose.runtime.FloatState,
    modifier: Modifier,
    pressed: Float = 0f,
    onClick: (Offset) -> Unit,
) {
    val name = stringResource(sp.title)
    val said = when {
        !ready -> stringResource(R.string.pond_basin_locked, name)
        price > 0 -> stringResource(R.string.pond_basin_label, name, price)
        else -> name
    }
    // Under a finger it gives a little, as the 功課 page's paintings do, and its card opens on letting go, out of it.
    val touch = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val down by touch.collectIsPressedAsState()
    val sink by animateFloatAsState(if (down) 1f else 0f, tween(if (down) BEAT_MS / 2 else BEAT_MS, easing = Decelerate), label = "basin")
    var water by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    Column(
        modifier
            .clickable(interactionSource = touch, indication = null, role = Role.Button, onClickLabel = said) {
                onClick(water?.takeIf { it.isAttached }?.boundsInRoot()?.center ?: Offset.Unspecified)
            }
            .semantics(mergeDescendants = true) { contentDescription = said }
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // [pressed] presses it as a finger would, a ring spreading on its water.
        val press = maxOf(pressed, sink)
        Box(Modifier.size(92.dp).onGloballyPositioned { water = it }.graphicsLayer { scaleX = 1f - press * 0.06f; scaleY = 1f - press * 0.06f }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                // The bowl is the same in every basin: painted once, and laid down here as a picture each frame.
                drawImage(BasinArt.of(tones, density).bowl)
                scale(density, density, Offset.Zero) {
                    translate(46f, 46f) {
                        if (pressed > 0f) drawCircle(tones.line.copy(alpha = 0.35f * (1f - pressed * 0.5f)), 10f + pressed * 22f, Offset.Zero, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f))
                    }
                }
            }
            // It swims only where its water is reached; under mist it lies still, so a page of thirteen rests.
            CreatureStill(sp.sample, Modifier.size(76.dp), plain = true, alpha = if (ready) 1f else 0.5f, swim = ready, seed = sp.ordinal, clock = clock)
            Canvas(Modifier.fillMaxSize()) {
                // Not yet reached: the mist the map lays over a place not yet opened, painted once for all of them.
                if (!ready) drawImage(BasinArt.of(tones, density).mist)
                scale(density, density, Offset.Zero) {
                    translate(46f, 46f) {
                        // Picked into the cart and not yet paid for: the pail's own round of brush dots.
                        if (picked > 0) paintPicked(tones, 40f) {}
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.bodySmall, color = if (ready) Lotus.colors.ink else Lotus.colors.inkFaint)
            if (price > 0) {
                Spacer(Modifier.width(6.dp))
                Canvas(Modifier.size(11.dp)) { scale(density, density, Offset.Zero) { translate(5.5f, 5.5f) { paintCoin(tones, 5f) } } }
                Spacer(Modifier.width(2.dp))
                Text(
                    if (varies) stringResource(R.string.pond_basin_from, price) else price.toString(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkSoft,
                )
            }
        }
    }
}

/**
 * The basin's bowl and the mist over one not yet reached, painted once at the screen's density (every basin is the same
 * bowl), so a stall of thirteen lays down pictures each frame rather than painting thirteen bowls with the brush.
 */
private class BasinArt(val bowl: androidx.compose.ui.graphics.ImageBitmap, val mist: androidx.compose.ui.graphics.ImageBitmap) {
    companion object {
        private var kept: Triple<Boolean, Float, BasinArt>? = null

        fun of(t: Tones, density: Float): BasinArt {
            kept?.let { (dark, d, art) -> if (dark == t.dark && d == density) return art }
            return BasinArt(paint(density) { paintBasin(t, 42f) }, paint(density) { paintMist(t, 40f, 0.72f) })
                .also { kept = Triple(t.dark, density, it) }
        }

        private fun paint(density: Float, picture: DrawScope.() -> Unit): androidx.compose.ui.graphics.ImageBitmap {
            val side = kotlin.math.ceil(92f * density).toInt()
            val image = androidx.compose.ui.graphics.ImageBitmap(side, side)
            androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(
                androidx.compose.ui.unit.Density(1f), androidx.compose.ui.unit.LayoutDirection.Ltr,
                androidx.compose.ui.graphics.Canvas(image), androidx.compose.ui.geometry.Size(side.toFloat(), side.toFloat()),
            ) { scale(density, density, Offset.Zero) { translate(46f, 46f) { picture() } } }
            return image
        }
    }
}

/** What a colour is called for TalkBack: its own name where it has one, else its kind's. */
@Composable
private fun lookSaid(sp: Species, look: FishLook): String =
    lookName(look)?.let { stringResource(it) } ?: stringResource(sp.title)

/**
 * A creature's card: large in its water, its colours to choose from if it has more than one, the places it goes as
 * small pictures, its story in words, and at its foot the purse, its tag and the pail, where it is put in one at a
 * time. One whose water is not where the pond is now, or not yet reached, keeps its tag pale and says why.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SpeciesCard(
    open: Boolean,
    from: Offset,
    tones: Tones,
    sp: Species,
    day: PondDay,
    place: Place,
    inLine: Int,
    buying: Buying,
    cart: List<Pick>,
    total: Int,
    picks: Pair<Int, String>,
    still: Boolean,
    fishPrices: Map<String, Int>,
    clock: androidx.compose.runtime.FloatState,
    purse: @Composable () -> Unit,
    onPick: (String) -> Unit,
    onOpenCart: (Offset) -> Unit,
    onAgain: () -> Unit,
    onShop: () -> Unit,
    onDismiss: () -> Unit,
) {
    var chosen by rememberSaveable(sp) { mutableStateOf(sp.sample.key) }
    val look = FishLook.of(chosen) ?: sp.sample
    val here = place.holds(look)
    val reached = sp.places.any { it.open(day) }
    val home = sp.places.firstOrNull { it.open(day) } ?: sp.places.firstOrNull()
    val homeName = home?.let { stringResource(placeName(it)) }.orEmpty()
    val elsewhere = when {
        !reached -> stringResource(R.string.pond_note_not_reached, homeName)
        !here -> stringResource(R.string.pond_note_elsewhere, homeName)
        else -> null
    }
    // Picked, one leaps out of the water in an arc and drops into the pail at the card's foot, which bobs as it lands;
    // the one in the basin stays, going round as before. Nothing of it under "remove animations".
    var cardAt by remember { mutableStateOf(Offset.Zero) }
    var basinAt by remember { mutableStateOf(Offset.Unspecified) }
    var pailAt by remember { mutableStateOf(Offset.Unspecified) }
    val leap = remember { Animatable(1f) }
    val bob = remember { Animatable(0f) }
    var leaping by remember { mutableStateOf<FishLook?>(null) }
    LaunchedEffect(picks) {
        if (picks.first == 0 || still || sp.looks.none { it.key == picks.second }) return@LaunchedEffect
        leaping = FishLook.of(picks.second)
        leap.snapTo(0f)
        leap.animateTo(1f, tween(BEAT_MS * 2, easing = androidx.compose.animation.core.LinearEasing))
        leaping = null
        bob.animateTo(1f, tween(BEAT_MS / 2, easing = Decelerate))
        bob.animateTo(0f, beat())
    }
    PondCard(open, from, onDismiss) {
        Box(Modifier.fillMaxWidth().onGloballyPositioned { cardAt = it.boundsInRoot().topLeft }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(170.dp).onGloballyPositioned { basinAt = it.boundsInRoot().center }, contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(85f, 85f) { paintBasin(tones, 80f) } } }
                // It comes with the card, and goes on round its water; as one leaps out, the water dips a little.
                CreatureStill(
                    look,
                    Modifier.size(134.dp).graphicsLayer {
                        val dip = if (leaping != null) sin(leap.value * Math.PI.toFloat()) * 0.05f else 0f
                        scaleX = 1f - dip
                        scaleY = 1f - dip
                    },
                    plain = true,
                    swim = true,
                    seed = sp.ordinal,
                    clock = clock,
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
                                .clickable(role = Role.RadioButton, onClickLabel = lookSaid(sp, l)) { chosen = l.key }
                                .graphicsLayer { alpha = if (on) 1f else 0.55f },
                        ) {
                            CreatureStill(l, Modifier.fillMaxSize(), clock = clock)
                            if (on) Canvas(Modifier.fillMaxSize()) { drawCircle(tones.line, size.minDimension / 2f - 1.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx())) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            // Where it goes: each place as itself, those not yet open behind their mist.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (p in sp.places) {
                    val open = p.open(day)
                    val name = stringResource(placeName(p))
                    Tip(name) {
                        Box(Modifier.size(PLACE_STILL.dp).clip(CircleShape).semantics { contentDescription = name }) {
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
                val label = stringResource(R.string.pond_put_label, stringResource(sp.title), price)
                val pickedFish = cart.count { !it.food }
                val room = inLine + pickedFish < PondStage.PAIL_HOLDS
                Box(
                    Modifier
                        .size(TAG_W.dp + 16.dp, 56.dp)
                        .clickable(
                            interactionSource = null,
                            indication = null,
                            enabled = buying != Buying.Working && elsewhere == null,
                            role = Role.Button,
                            onClickLabel = label,
                        ) { onPick(look.key) }
                        .semantics { contentDescription = elsewhere ?: label },
                    contentAlignment = Alignment.Center,
                ) { PriceTag(tones, price, if (picks.second == look.key) picks.first else 0, still, Modifier, pale = elsewhere != null || !room) }
                Spacer(Modifier.width(4.dp))
                // The pail: with something picked, a tap opens the checkout out of it.
                val payLabel = stringResource(R.string.pond_cart_open, picksSaid(cart.map { it.item }), total)
                Box(
                    Modifier
                        .size(52.dp)
                        .onGloballyPositioned { pailAt = it.boundsInRoot().center }
                        .graphicsLayer { translationY = -bob.value * 5f * density }
                        .then(
                            if (cart.isEmpty()) Modifier
                            else Modifier
                                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = payLabel) { onOpenCart(pailAt) }
                                .semantics { contentDescription = payLabel },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(26f, 36f) { paintPailSide(tones, 40f) } } }
                    // How many wait for it, as five small dots under it: bought, then picked (a ring), then room.
                    Row(Modifier.align(Alignment.BottomCenter), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        for (k in 0 until PondStage.PAIL_HOLDS) {
                            val ring = k >= inLine && k < inLine + pickedFish
                            Box(
                                Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (ring) Modifier.border(1.dp, Lotus.colors.ink.copy(alpha = 0.7f), CircleShape)
                                        else Modifier.background(Lotus.colors.ink.copy(alpha = if (k < inLine) 0.7f else 0.18f)),
                                    ),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                Note(buying, elsewhere, Modifier)
            }
        }
        // The one leaping, from the water to the pail, over everything in the card.
        val flying = leaping
        if (flying != null && basinAt.isSpecified && pailAt.isSpecified) {
            Box(
                Modifier
                    .size(56.dp)
                    .graphicsLayer {
                        val u = leap.value
                        val e = 1f - (1f - u) * (1f - u)
                        val half = 28f * density
                        translationX = basinAt.x + (pailAt.x - basinAt.x) * e - cardAt.x - half
                        translationY = basinAt.y + (pailAt.y - basinAt.y) * u - cardAt.y - half - sin(u * Math.PI.toFloat()) * 90f * density
                        val k = 1.4f - 0.8f * u
                        scaleX = k
                        scaleY = k
                        rotationZ = -40f + 120f * u
                        alpha = if (u > 0.85f) (1f - u) / 0.15f else 1f
                    },
            ) { CreatureStill(flying, Modifier.fillMaxSize(), plain = true) }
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
internal fun CreatureStill(
    look: FishLook,
    modifier: Modifier = Modifier,
    plain: Boolean = false,
    alpha: Float = 1f,
    swim: Boolean = false,
    seed: Int = 0,
    /** The clock a page of these share (`rememberStillClock`); by itself one keeps its own. */
    clock: androidx.compose.runtime.FloatState? = null,
) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val tones = remember(dark) { Tones(dark) }
    val fishTones = remember(tones) { FishTones.of(tones) }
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
    // Its own clock only where a page did not give it one; a page of them shares one, so a stall of thirteen
    // creatures keeps one frame loop and not thirteen.
    val own = remember { mutableFloatStateOf(0f) }
    if (moving && clock == null) {
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { own.floatValue = (it - start) / 1e9f }
        }
    }
    val ticking = clock ?: own
    // Pale as one picture, so that no part of it shows through another.
    Canvas(
        if (alpha < 1f) {
            modifier.graphicsLayer {
                this.alpha = alpha
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            }
        } else {
            modifier
        },
    ) {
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
                // Large enough to be seen for what it is (the user, 11-14: the creatures were small in their water).
                val length = r * 2f * when {
                    look.kind == Kind.Snail -> 0.5f
                    look.kind.shelled -> 0.68f
                    look.kind == Kind.Goldfish -> 0.44f
                    else -> 0.6f
                } * if (moving) 0.86f else 1f
                if (moving) {
                    // Read here, in drawing, so only drawing is done again as it goes round.
                    val time = ticking.floatValue
                    val (pace, tail) = when {
                        look.kind == Kind.Snail -> 0.06f to 1f
                        look.kind.shelled -> 0.16f to 2f
                        else -> 0.42f to 6f
                    }
                    val a = seed * 1.7f + time * pace
                    val orbit = r * 0.1f
                    fish.heading = a + HALF_TURN
                    fish.phase = time * tail + seed
                    fish.bend = 0.18f + sin(time * 1.1f + seed) * 0.08f
                    drawCreature(fish, shape, fishTones, length, w / 2f + cos(a) * orbit, h / 2f + sin(a) * orbit * 0.8f, 1f, 0.3f, deep = false)
                } else {
                    drawCreature(fish, shape, fishTones, length, w / 2f + length * 0.08f, h / 2f, 1f, 0.3f, deep = false)
                }
            }
        }
    }
}

private const val HALF_TURN = 1.5708f

/**
 * One clock for all the creatures a page shows, so that a stall of them asks for one frame loop and not one each.
 * It runs only while [on]; read in drawing alone, so a tick draws them again and lays nothing out.
 */
@Composable
internal fun rememberStillClock(on: Boolean): androidx.compose.runtime.FloatState {
    val clock = remember { mutableFloatStateOf(0f) }
    if (on) {
        LaunchedEffect(Unit) {
            val start = withFrameNanos { it }
            while (true) withFrameNanos { clock.floatValue = (it - start) / 1e9f }
        }
    }
    return clock
}

private const val STALL = 300f

/** Where on the counter, across its width, the pail, the sack and the jar stand. */
private const val PAIL_AT = 0.28f
private const val SACK_AT = 0.62f
private const val JAR_AT = 0.86f

/** The sack's height to its cuff, and the jar's. */
private const val SACK = 74f
private const val JAR = 40f
private const val COUNTER_TOP = 214f
private const val TAG_W = 64f
private const val TAG_H = 34f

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
