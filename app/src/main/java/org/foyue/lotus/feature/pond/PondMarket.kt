package org.foyue.lotus.feature.pond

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/** Where buying at the market stands. */
sealed interface Buying {
    data object Idle : Buying
    data class Working(val item: String) : Buying
    data class Bought(val item: String) : Buying
    data object NotEnough : Buying
    data object Failed : Buying
}

class MarketViewModel(private val c: AppContainer) : ViewModel() {
    val day: StateFlow<PondDay> = c.settings.pond.map { it.day.on(c.pondSync.today()) }.stateIn(viewModelScope, SharingStarted.Eagerly, PondDay())
    val owned: StateFlow<Set<String>> = c.settings.pond.map { it.owned }.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val quota: StateFlow<Quota?> get() = c.service.quota
    val prices: StateFlow<Pair<Int, Int>> get() = c.pondSync.prices

    private val _buying = MutableStateFlow<Buying>(Buying.Idle)
    val buying: StateFlow<Buying> = _buying

    /** What was last asked for, to ask again after a failure. */
    var last = "pail"
        private set

    init {
        viewModelScope.launch { runCatching { c.service.refreshQuota() } }
        // What waits is sent, and the service's prices and the day as it keeps it come back.
        c.appScope.launch { runCatching { c.pondSync.push() } }
    }

    /**
     * One more pail ("pail") or handful ("food") for credits, through the service, which keeps it until used. A
     * purchase not heard back from waits and is asked again with the same id, so it is never paid twice. [onPail] is
     * a pail bought, which the pond fills at once.
     */
    fun buy(item: String, onPail: () -> Unit) {
        if (_buying.value is Buying.Working) return
        last = item
        _buying.value = Buying.Working(item)
        viewModelScope.launch {
            // Done on the app's own scope, so that leaving the page midway loses nothing.
            val went = c.appScope.async { c.pondSync.buy(if (item == "pail") "buy_pail" else "buy_food") }.await()
            _buying.value = when (went) {
                "ok" -> Buying.Bought(item)
                "not_enough" -> Buying.NotEnough
                else -> Buying.Failed
            }
            if (went == "ok" && item == "pail") onPail()
        }
    }
}

/**
 * The 放生池's market, a page to be touched as the pond is: a stall with a pail of fish and a sack of food on its
 * counter, each with its price on a wooden tag; a tap buys one. Above, the coins one has; below the counter, what
 * today still gives; then the creatures, each in its basin, a tap telling of it. Pictures say what they can, and
 * words only what they cannot (a creature's story).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PondMarketScreen(onBack: () -> Unit, onShop: () -> Unit, onPail: () -> Unit) {
    val vm = lotusViewModel { MarketViewModel(it) }
    val day by vm.day.collectAsStateWithLifecycle()
    val owned by vm.owned.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val buying by vm.buying.collectAsStateWithLifecycle()
    val prices by vm.prices.collectAsStateWithLifecycle()
    val still = rememberAnimationsOff()
    var told by rememberSaveable { mutableStateOf<String?>(null) }
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val tones = remember(dark) { Tones(dark) }
    val q = quota
    val credits = q?.let { it.freeLeft + it.paid }

    // A coin purse that shakes when it holds too little.
    val shake = remember { Animatable(0f) }
    LaunchedEffect(buying) {
        if (buying == Buying.NotEnough && !still) {
            for (k in 0..5) shake.animateTo(if (k % 2 == 0) 6f else -6f, tween(50))
            shake.animateTo(0f, tween(60))
        }
    }

    Box(Modifier.fillMaxSize().background(Lotus.colors.paper)) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
            Spacer(Modifier.statusBarsPadding().height(72.dp))
            Stall(
                tones = tones,
                pailPrice = prices.first.takeIf { it > 0 } ?: q?.pondPailPrice ?: 0,
                foodPrice = prices.second.takeIf { it > 0 } ?: q?.pondFoodPrice ?: 0,
                buying = buying,
                still = still,
                onBuy = { vm.buy(it, onPail) },
            )
            Spacer(Modifier.height(14.dp))
            TodayRow(tones, day, Modifier.align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(22.dp))
            FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 3,
            ) {
                for (sp in Species.entries) {
                    val ready = (sp.set == null || sp.set in owned) && sp.places.any { it.open(day.released) }
                    Basin(tones, sp, ready, Modifier.weight(1f)) { told = sp.name }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
        // Above it all: back, and the coins one has; with too few, the shop's bag beside them, and after a failure, again.
        PondBar(onBack = onBack) {
            if (buying == Buying.NotEnough) {
                DrawnButton(stringResource(R.string.pond_market_to_shop), onShop) { paintBag(tones) }
                Spacer(Modifier.width(6.dp))
            }
            if (buying == Buying.Failed) {
                DrawnButton(stringResource(R.string.pond_market_failed), { vm.buy(vm.last, onPail) }) { paintAgain(tones) }
                Spacer(Modifier.width(6.dp))
            }
            val purse = stringResource(R.string.pond_market_credits, credits ?: 0)
            Row(
                Modifier
                    .offset { IntOffset(shake.value.dp.roundToPx(), 0) }
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.9f))
                    .semantics { contentDescription = purse }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Canvas(Modifier.size(20.dp)) { scale(density, density, Offset.Zero) { translate(10f, 10f) { paintCoin(tones, 8f) } } }
                Spacer(Modifier.width(6.dp))
                Text(credits?.toString() ?: "…", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    told?.let { name -> Species.entries.firstOrNull { it.name == name } }?.let { sp ->
        SpeciesCard(tones, sp, day, owned, onShop = { told = null; onShop() }, onDismiss = { told = null })
    }
}

/**
 * The stall: awning, poles and counter, with a pail of fish and a sack of food on it, each over its tag. The first
 * tap turns the tag over to its mark (a tick by the coin), and a second tap while it shows buys one; left alone it
 * turns back. While it is being bought it lifts a little, and once bought it gives a small hop.
 */
@Composable
private fun Stall(tones: Tones, pailPrice: Int, foodPrice: Int, buying: Buying, still: Boolean, onBuy: (String) -> Unit) {
    val lift = remember { Animatable(0f) }
    var armed by remember { mutableStateOf<String?>(null) }
    val item = (buying as? Buying.Working)?.item ?: (buying as? Buying.Bought)?.item
    LaunchedEffect(buying) {
        if (buying is Buying.Working) armed = null
        if (still) return@LaunchedEffect
        when (buying) {
            is Buying.Working -> lift.animateTo(1f, tween(160))
            is Buying.Bought -> {
                lift.animateTo(2.2f, tween(140))
                lift.animateTo(0f, tween(260))
            }
            else -> lift.animateTo(0f, tween(160))
        }
    }
    // A tag turned over and left goes back by itself.
    LaunchedEffect(armed) {
        if (armed != null) {
            delay(ARMED_MS)
            armed = null
        }
    }
    val pailLabel = stringResource(R.string.pond_buy_pail_label, PondStage.PAIL_HOLDS, pailPrice)
    val foodLabel = stringResource(R.string.pond_buy_food_label, foodPrice)
    val again = stringResource(R.string.pond_buy_again)
    BoxWithConstraints(Modifier.fillMaxWidth().height(STALL.dp)) {
        val w = maxWidth.value
        Canvas(Modifier.fillMaxSize()) {
            scale(density, density, Offset.Zero) {
                paintPoles(tones, w, 40f, COUNTER_TOP + 6f)
                paintAwning(tones, w, 46f)
                paintCounter(tones, w, COUNTER_TOP, 34f)
                val pailUp = if (item == "pail") lift.value * 6f else if (armed == "pail") 3f else 0f
                val sackUp = if (item == "food") lift.value * 6f else if (armed == "food") 3f else 0f
                translate(w * 0.32f, COUNTER_TOP + 4f - pailUp) { paintPailSide(tones, 104f) }
                translate(w * 0.72f, COUNTER_TOP + 4f - sackUp) { paintSack(tones, 74f) }
            }
        }
        // The tags under the counter's edge, and where a finger buys.
        for ((x, price, what, label) in listOf(Quad(0.32f, pailPrice, "pail", pailLabel), Quad(0.72f, foodPrice, "food", foodLabel))) {
            val turned = armed == what
            val said = if (turned) "$again $label" else label
            Box(
                Modifier
                    .offset(x = (w * x - 60f).dp, y = 30.dp)
                    .size(120.dp, (COUNTER_TOP + 70f - 30f).dp)
                    // No grey square under the finger: the tag turning and the item lifting are the answer.
                    .clickable(
                        interactionSource = null,
                        indication = null,
                        enabled = price > 0 && buying !is Buying.Working,
                        role = Role.Button,
                        onClickLabel = said,
                    ) {
                        if (turned) onBuy(what) else armed = what
                    }
                    .semantics { contentDescription = said },
            )
            PriceTag(tones, price, turned, still, Modifier.offset(x = (w * x - TAG_W / 2f).dp, y = (COUNTER_TOP + 46f).dp))
        }
    }
}

private data class Quad(val x: Float, val price: Int, val what: String, val label: String)

/**
 * The wooden tag with a copper coin and the price, or a quiet mark before the service has said it; [turned] it swings
 * over on its string to its back, where a tick stands by the coin: a second tap buys.
 */
@Composable
private fun PriceTag(tones: Tones, price: Int, turned: Boolean, still: Boolean, modifier: Modifier) {
    val turn by animateFloatAsState(if (turned) 180f else 0f, tween(if (still) 0 else 260), label = "tag")
    Box(
        modifier.size(TAG_W.dp, TAG_H.dp).graphicsLayer { rotationY = turn; cameraDistance = 12f * density },
        contentAlignment = Alignment.Center,
    ) {
        val back = turn > 90f
        Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { paintTag(tones, TAG_W, TAG_H) } }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(top = 4.dp).graphicsLayer { if (back) rotationY = 180f },
        ) {
            Canvas(Modifier.size(14.dp)) { scale(density, density, Offset.Zero) { translate(7f, 7f) { paintCoin(tones, 6f) } } }
            Spacer(Modifier.width(4.dp))
            if (back) {
                Canvas(Modifier.size(18.dp)) { scale(density, density, Offset.Zero) { paintTick(tones) } }
            } else {
                Text(if (price > 0) price.toString() else "…", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, color = TAG_INK)
            }
        }
    }
}

/** Ink on the wooden tag, which stays light in either theme. */
private val TAG_INK = androidx.compose.ui.graphics.Color(0xFF4A3424)

/**
 * What today still gives, drawn: a small pail for each pail left and a small jar for each handful, those used
 * pale beside them; what was bought beyond comes after, as many as there are (to six).
 */
@Composable
private fun TodayRow(tones: Tones, day: PondDay, modifier: Modifier) {
    val label = stringResource(R.string.pond_market_today, day.pailsLeft, day.feedsLeft)
    Row(modifier.semantics { contentDescription = label }, verticalAlignment = Alignment.CenterVertically) {
        Marks(day.freePails, PondDay.FREE, min(day.boughtPails, 3), PondStage.PAIL_RADIUS) { paintPail(tones) }
        Spacer(Modifier.width(22.dp))
        Marks(day.freeFeeds, PondDay.FREE, min(day.boughtFood, 3), PondStage.JAR_RADIUS + 2f) { paintJar(tones) }
    }
}

@Composable
private fun Marks(left: Int, of: Int, bought: Int, radius: Float, paint: DrawScope.() -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (k in 0 until of + bought) {
            val there = k >= of || k < left
            Canvas(Modifier.size(26.dp)) {
                // Each drawn to fill its 26dp, whatever its own size.
                val k = 12f / radius
                scale(density * k, density * k, Offset.Zero) {
                    translate(13f / k, 13f / k) {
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

/** A creature in its basin, its name under it; one not yet in the pail is pale. A tap tells of it. */
@Composable
private fun Basin(tones: Tones, sp: Species, ready: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val name = stringResource(sp.title)
    Column(
        modifier.clickable(role = Role.Button, onClickLabel = name, onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(46f, 46f) { paintBasin(tones, 42f) } } }
            CreatureStill(sp.sample, Modifier.size(70.dp), plain = true, alpha = if (ready) 1f else 0.35f, swim = true, seed = sp.ordinal)
            if (!ready) Icon(LotusIcons.Lock, contentDescription = null, tint = Lotus.colors.inkFaint, modifier = Modifier.align(Alignment.BottomEnd).size(18.dp))
        }
        Text(name, style = MaterialTheme.typography.bodySmall, color = if (ready) Lotus.colors.ink else Lotus.colors.inkFaint)
    }
}

/** A creature told of: large in its water, the places it goes as small pictures, and its story in words. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SpeciesCard(tones: Tones, sp: Species, day: PondDay, owned: Set<String>, onShop: () -> Unit, onDismiss: () -> Unit) {
    val still = rememberAnimationsOff()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(170.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(85f, 85f) { paintBasin(tones, 80f) } } }
                // It comes up nearer as the card opens, and goes on round its water.
                val near = remember { Animatable(if (still) 1f else 0.6f) }
                LaunchedEffect(Unit) { near.animateTo(1f, tween(700)) }
                CreatureStill(
                    sp.sample,
                    Modifier.size(134.dp).graphicsLayer { scaleX = near.value; scaleY = near.value; alpha = 0.4f + 0.6f * near.value },
                    plain = true,
                    swim = true,
                    seed = sp.ordinal,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(stringResource(sp.title), style = MaterialTheme.typography.titleLarge, fontFamily = ReadingFont)
            Spacer(Modifier.height(12.dp))
            // Where it goes: each place as itself, those not yet open behind their mist.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                for (p in sp.places) {
                    val open = p.open(day.released)
                    val name = stringResource(placeName(p))
                    Tip(name) {
                        Box(Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = name }) {
                            PondStill(Modifier.fillMaxSize(), place = p, fish = "")
                            if (!open) Canvas(Modifier.fillMaxSize()) { scale(density, density, Offset.Zero) { translate(22f, 22f) { paintMist(tones, 22f, 1f) } } }
                        }
                    }
                }
                val set = sp.set
                if (set != null && set !in owned) {
                    Spacer(Modifier.width(6.dp))
                    DrawnButton(stringResource(R.string.pond_sp_needs_set, stringResource(nameOf(set))), onShop) { paintBag(tones) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(stringResource(sp.about), style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont)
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
private const val COUNTER_TOP = 214f
private const val TAG_W = 64f
private const val TAG_H = 34f
private const val ARMED_MS = 3500L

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
