package org.foyue.lotus.feature.shop

import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import kotlinx.coroutines.Job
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
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.CreditLine
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.assistant.Redeemed
import org.foyue.lotus.assistant.Shop
import org.foyue.lotus.assistant.creditLines
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.feature.nianfo.CounterCanvas
import org.foyue.lotus.feature.nianfo.CounterStage
import org.foyue.lotus.feature.nianfo.ExchangeDialog
import org.foyue.lotus.feature.nianfo.ExchangeState
import org.foyue.lotus.feature.nianfo.exchangeLotusNow
import org.foyue.lotus.feature.pond.CoinTag
import org.foyue.lotus.feature.pond.PondStill
import org.foyue.lotus.feature.pond.paintCoin
import org.foyue.lotus.feature.pond.rememberTones
import org.foyue.lotus.feature.settings.FoldRow
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus

/*
 * 商店, a section of its own (it was a page among the settings): the credits held, what they are exchanged for,
 * the packs, a redeem code and where credits went. It opens from the side panel's foot, from its row in 設定, and
 * from anything that is exchanged. Nothing here says to buy, is marked better, or is put up for a while only.
 */

/** What the app can draw for the shop; an id the service lists that is not here waits for an app that can. */
internal const val LOTUS = "lotus"

/** Something exchanged once and for good. [price] is only ever the service's, null where it lists none. */
internal class Goods(val id: String, val price: Int?, val owned: Boolean)

/** After paying: the credits being looked for, then come (how many), or not come yet, and why. */
sealed interface Arrival {
    data object Waiting : Arrival
    data class Came(val credits: Int) : Arrival
    data object NotYet : Arrival

    /** Google Play: paid in a way that finishes later; the credits come once Play says it is paid. */
    data object Pending : Arrival

    /** Google Play: paid, and the service not reached yet; told again at the next visit, so nothing is lost. */
    data object Later : Arrival

    /** Google Play did not take the payment; anything it did take is found and counted the next time. */
    data object Failed : Arrival

    /** The payment page could not be made: nothing was paid. */
    data object NotOpened : Arrival
}

/** A pack as this build sells it: the service's pack and what is written on its button (Play's price, in Play's build). */
internal class Offer(val pack: org.foyue.lotus.assistant.Pack, val price: String)

/**
 * The packs to show: in Google Play's build ([playPrices] not null) only those Play sells, at Play's price in the
 * buyer's own money; in the site's, every pack at the service's price. A pack Play has no price for cannot be bought there.
 */
internal fun offersOf(shop: Shop?, playPrices: Map<String, String>?): List<Offer> {
    val packs = shop?.takeIf { it.open }?.packs.orEmpty()
    if (playPrices == null) return packs.map { Offer(it, it.price) }
    return packs.mapNotNull { p -> p.play?.let(playPrices::get)?.let { Offer(p, it) } }
}

/** What stands under 兌換: the counter's lotus, once the service lists it or it is had. */
internal fun goodsOf(shop: Shop?, lotusOwned: Boolean): List<Goods> {
    val price = shop?.items?.firstOrNull { it.id == LOTUS }?.price
    return if (price != null || lotusOwned) listOf(Goods(LOTUS, price, lotusOwned)) else emptyList()
}

/** Coming back from a payment page, the credits are asked for this many times, so long apart: half a minute. */
private const val PAYMENT_LOOKS = 10
private const val PAYMENT_LOOK_MS = 3_000L

/**
 * Why the service refused a redeem code, as a string of the app's; null for a code this version does not know,
 * whose own words (繁體 alone) are shown instead.
 */
internal fun redeemRefusal(code: String?): Int? = when (code) {
    "unknown" -> R.string.redeem_err_unknown
    "used" -> R.string.redeem_err_used
    "too_many_tries" -> R.string.redeem_err_too_many_tries
    else -> null
}

class ShopViewModel(private val c: AppContainer) : ViewModel() {
    /** Credits as the service last said; a key of one's own does not take away what was bought. */
    val quota: StateFlow<Quota?> get() = c.service.quota

    /** What the last redeem code did; null before one is tried. */
    val redeemed = MutableStateFlow<String?>(null)
    val redeeming = MutableStateFlow(false)

    fun redeem(code: String, done: () -> Unit) {
        if (code.isBlank() || redeeming.value) return
        redeeming.value = true
        viewModelScope.launch {
            redeemed.value = try {
                when (val r = c.service.redeem(code)) {
                    is Redeemed.Done -> {
                        done()
                        listOfNotNull(
                            r.credits.takeIf { it > 0 }?.let { c.appContext.getString(R.string.redeem_done_credits, it) },
                            r.months.takeIf { it > 0 }?.let { c.appContext.getString(R.string.redeem_done_months, it) },
                        ).joinToString("，")
                    }
                    // Said in the app's own words by the code; the service's own (繁體 alone, so turned for a
                    // simplified interface) only for a code this version does not know.
                    is Redeemed.Refused -> redeemRefusal(r.code)?.let(c.appContext::getString)
                        ?: r.message.takeIf { it.isNotBlank() }?.let(c.interfaceScript()::invoke)
                        ?: c.appContext.getString(R.string.redeem_failed)
                }
            } catch (e: AskFailure) {
                c.appContext.getString(R.string.redeem_failed)
            } finally {
                redeeming.value = false
            }
        }
    }

    /** What the shop sells; null while it is being read or could not be. */
    val shop = MutableStateFlow<Shop?>(null)
    val shopFailed = MutableStateFlow(false)
    /** The pack whose payment page is being made, or whose payment through Google Play is under way. */
    val buying = MutableStateFlow<String?>(null)

    /** Google Play's billing, in Google Play's build only; the site's pays on Waffo's page. */
    private val billing = c.billing

    /** Whether this is Google Play's build, whose packs are paid through Play at Play's prices. */
    val onPlay: Boolean = billing != null

    /** Play's own price for each product it sells, by product id; empty before Play answers or where it sells none. */
    val playPrices = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Play's prices are being read for the first time, so the packs' room is kept rather than saying none are sold. */
    val pricing = MutableStateFlow(billing != null)

    init {
        billing?.let { b ->
            viewModelScope.launch {
                b.outcomes.collect { paid ->
                    buying.value = null
                    arrival.value = when (paid) {
                        is org.foyue.lotus.store.Paid.Came -> Arrival.Came(paid.credits)
                        org.foyue.lotus.store.Paid.Pending -> Arrival.Pending
                        org.foyue.lotus.store.Paid.Later -> Arrival.Later
                        org.foyue.lotus.store.Paid.Failed -> Arrival.Failed
                        org.foyue.lotus.store.Paid.Cancelled -> null
                    }
                }
            }
        }
    }

    fun loadShop() {
        viewModelScope.launch {
            shopFailed.value = false
            shop.value = try { c.service.shop(billing?.store) } catch (e: AskFailure) { shopFailed.value = true; null }
            c.service.refreshQuota()
            billing?.let { b ->
                val ids = shop.value?.packs.orEmpty().mapNotNull { it.play }
                playPrices.value = b.prices(ids)
                pricing.value = false
                // Anything paid on an earlier visit and not yet counted (a run killed, a network gone): counted now.
                b.settle()
            }
        }
    }

    /** Credits held when a payment page was opened, until coming back has looked for what it added. */
    private var paidFrom: Int? = null
    private var watch: Job? = null
    val arrival = MutableStateFlow<Arrival?>(null)

    /**
     * Back on the page after a payment page: Waffo's word to the service often comes a few seconds after the
     * reader is back, so the credits are asked for every few seconds for half a minute, and what came is said.
     * Nothing comes of a payment page closed unpaid but the plain line that nothing has come yet.
     */
    fun lookForPayment() {
        val from = paidFrom ?: return
        if (watch?.isActive == true) return
        arrival.value = Arrival.Waiting
        watch = viewModelScope.launch {
            repeat(PAYMENT_LOOKS) { i ->
                if (i > 0) delay(PAYMENT_LOOK_MS)
                c.service.refreshQuota()
                val now = c.service.quota.value?.total
                if (now != null && now > from) {
                    paidFrom = null
                    arrival.value = Arrival.Came(now - from)
                    return@launch
                }
            }
            paidFrom = null
            arrival.value = Arrival.NotYet
        }
    }

    /** Makes the payment page for [pack] and hands it to [open]; the credits come when it says it is paid. */
    fun buy(pack: String, open: (String) -> Unit) {
        if (buying.value != null) return
        buying.value = pack
        viewModelScope.launch {
            try {
                // The page speaks what the app is shown in: the app's own languages, a per-app choice on Android 13 first.
                val url = c.service.checkout(pack, c.appContext.resources.configuration.locales.toLanguageTags())
                paidFrom = c.service.quota.value?.total
                arrival.value = null
                open(url)
            } catch (e: AskFailure) {
                arrival.value = Arrival.NotOpened
            } finally {
                buying.value = null
            }
        }
    }

    /**
     * Opens Google Play's own sheet for [pack]; what came of it arrives from Play and is said in one line. The button
     * waits meanwhile, and is free again once Play answers or the sheet could not open.
     */
    fun buyOnPlay(activity: android.app.Activity, pack: org.foyue.lotus.assistant.Pack) {
        val b = billing ?: return
        val product = pack.play ?: return
        if (buying.value != null) return
        buying.value = pack.id
        arrival.value = null
        viewModelScope.launch {
            if (!b.buy(activity, product, shop.value?.buyer)) {
                buying.value = null
                arrival.value = Arrival.Failed
            }
        }
    }

    /** Whether the lotus is this phone's already. */
    val lotusOwned: StateFlow<Boolean> = c.settings.counter.map { it.lotusOwned }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val exchanging = MutableStateFlow<ExchangeState>(ExchangeState.Asking)

    fun resetExchange() {
        exchanging.value = ExchangeState.Asking
    }

    /** Pays for [id] once; it belongs to the app, so leaving the page does not lose what was paid for. */
    fun exchange(id: String, onDone: () -> Unit) {
        exchanging.value = ExchangeState.Working
        viewModelScope.launch {
            val went = c.appScope.async { exchangeLotusNow(c) }.await()
            exchanging.value = went
            if (went == ExchangeState.Done) onDone()
        }
    }

    /** Where credits came from and went, read when asked for; null until then or when it could not be. */
    val history = MutableStateFlow<List<CreditLine>?>(null)
    val historyFailed = MutableStateFlow(false)

    fun loadHistory() {
        viewModelScope.launch {
            historyFailed.value = false
            history.value = try { creditLines(c.service.history(), c.time.now().zone) } catch (e: AskFailure) { historyFailed.value = true; null }
        }
    }
}

/**
 * 積分, as Lifebear keeps its coins: what is held at the top, then what credits are exchanged for (each drawn as
 * it is, its price on a button), then the packs, then a redeem code and where credits went. Every pack is the
 * same rate, so none is marked better, and nothing here says to buy or is put up for a while only.
 * Paying is on the payment page in the browser (Waffo's); the credits come when it says it is paid, read again on return.
 */
@Composable
fun ShopScreen(onBack: () -> Unit, onPond: () -> Unit, onMarket: (() -> Unit)? = null) {
    val vm = lotusViewModel { ShopViewModel(it) }
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
        TopBar(stringResource(R.string.shop_title), onBack = onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) { ShopPage(vm, onPond, onMarket) }
    }
}

/** [onMarket]: the shop was opened from the 放生池's market; once credits have come, one word leads back there. */
@Composable
private fun ShopPage(vm: ShopViewModel, onPond: () -> Unit, onMarket: (() -> Unit)? = null) {
    val context = LocalContext.current
    val quota by vm.quota.collectAsStateWithLifecycle()
    val shop by vm.shop.collectAsStateWithLifecycle()
    val failed by vm.shopFailed.collectAsStateWithLifecycle()
    val buying by vm.buying.collectAsStateWithLifecycle()
    val playPrices by vm.playPrices.collectAsStateWithLifecycle()
    val pricing by vm.pricing.collectAsStateWithLifecycle()
    val lotusOwned by vm.lotusOwned.collectAsStateWithLifecycle()
    val arrival by vm.arrival.collectAsStateWithLifecycle()
    val activity = androidx.activity.compose.LocalActivity.current
    LifecycleResumeEffect(Unit) {
        vm.loadShop()
        vm.lookForPayment()
        onPauseOrDispose {}
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // What one has: a coin and the number, given and bought alike.
        val tones = rememberTones()
        val have = stringResource(R.string.pond_market_credits, quota?.total ?: 0)
        Row(Modifier.semantics(mergeDescendants = true) { contentDescription = have }, verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(30.dp)) { scale(density, density, Offset.Zero) { translate(15f, 15f) { paintCoin(tones, 13f) } } }
            Spacer(Modifier.width(10.dp))
            Text(quota?.total?.toString() ?: "…", style = MaterialTheme.typography.headlineMedium)
        }
        quota?.memberLeft?.takeIf { it > 0 }?.let {
            Text(stringResource(R.string.settings_usage_member, it), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, modifier = Modifier.padding(top = 4.dp))
        }
        // Back from paying: one quiet line while the credits are looked for, then what came, or that nothing has yet.
        arrival?.let { a ->
            Text(
                when (a) {
                    Arrival.Waiting -> stringResource(R.string.shop_paid_waiting)
                    is Arrival.Came -> stringResource(R.string.shop_paid_came, a.credits)
                    Arrival.NotYet -> stringResource(R.string.shop_paid_not_yet)
                    Arrival.Pending -> stringResource(R.string.shop_paid_pending)
                    Arrival.Later -> stringResource(R.string.shop_paid_later)
                    Arrival.Failed -> stringResource(R.string.shop_paid_failed)
                    Arrival.NotOpened -> stringResource(R.string.shop_checkout_failed)
                },
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkSoft,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp, start = 20.dp, end = 20.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            // Come from the market for them: what was picked there is still in the pail, and this goes back to it.
            if (a is Arrival.Came && onMarket != null) {
                TextButton(onClick = onMarket) { Text(stringResource(R.string.shop_back_to_market)) }
            }
        }
    }

    // Small games, free for good: what they are is seen on their row, and a tap opens them.
    ShopHeading(stringResource(R.string.shop_games))
    PondRow(onPond)

    // What credits are exchanged for, each once and for good, drawn as itself. A game's own things are bought in the
    // game (the 放生池's at its market), so the shop holds only what belongs to no game: today the counter's lotus.
    val s = shop
    var asking by remember { mutableStateOf<Goods?>(null) }
    val goods = goodsOf(s, lotusOwned)
    if (goods.isNotEmpty()) ShopHeading(stringResource(R.string.shop_items))
    goods.forEach { LotusRow(it) { vm.resetExchange(); asking = it } }
    asking?.let { g ->
        val state by vm.exchanging.collectAsStateWithLifecycle()
        ExchangeDialog(
            state = state,
            price = g.price ?: 0,
            have = quota?.total,
            onExchange = { vm.exchange(g.id) { asking = null } },
            onCredits = null,
            onDismiss = { asking = null },
        )
    }

    ShopHeading(stringResource(R.string.shop_packs))
    val offers = offersOf(s, if (vm.onPlay) playPrices else null)
    when {
        offers.isNotEmpty() -> offers.forEachIndexed { i, offer ->
            val pack = offer.pack
            if (i > 0) Hairline()
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                // Every pack reads alike: how a small one may be paid is for the payment page to show, not this row.
                Text(stringResource(R.string.shop_pack, pack.credits), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                OutlinedButton(
                    onClick = {
                        // Google Play's build pays through Play's own sheet; the site's on Waffo's page in the browser.
                        if (vm.onPlay) activity?.let { vm.buyOnPlay(it, pack) }
                        else vm.buy(pack.id) { url -> context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                    },
                    enabled = buying == null,
                ) { Text(if (buying == pack.id) "…" else offer.price) }
            }
        }
        // Play's prices are still being read: the room they will take, so nothing jumps when they come.
        s != null && s.open && pricing -> Box(Modifier.fillMaxWidth().height(64.dp))
        s != null -> Text(stringResource(R.string.shop_closed), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        failed -> Text(stringResource(R.string.shop_failed), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        else -> Box(Modifier.fillMaxWidth().height(64.dp))
    }
    Hairline(Modifier.padding(top = 8.dp))
    var redeeming by rememberSaveable { mutableStateOf(false) }
    FoldRow(stringResource(R.string.redeem_label), redeeming) { redeeming = !redeeming }
    if (redeeming) RedeemRow(vm)
    Hairline()
    var showHistory by rememberSaveable { mutableStateOf(false) }
    FoldRow(stringResource(R.string.shop_history), showHistory) {
        showHistory = !showHistory
        if (showHistory) vm.loadHistory()
    }
    if (showHistory) HistoryList(vm)
    Hairline()
    Text(stringResource(if (vm.onPlay) R.string.shop_note_play else R.string.shop_note), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, modifier = Modifier.padding(top = 8.dp))
}

@Composable
private fun ShopHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkSoft, modifier = Modifier.padding(top = 20.dp))
}

/** A picture, a name and a line of what it is, as every row in the shop is; [end] is what stands at its right. */
@Composable
private fun ShopRow(
    name: String,
    hint: String,
    picture: @Composable () -> Unit,
    onClick: (() -> Unit)?,
    onClickLabel: String? = null,
    /** Drawn in place of [hint], which TalkBack still reads. */
    under: (@Composable () -> Unit)? = null,
    end: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(16.dp))
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick) else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(88.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center,
            ) { picture() }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                if (under != null) Box(Modifier.semantics { contentDescription = hint }) { under() }
                else Text(hint, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
        }
        end()
    }
}

/** The 放生池, free: its picture and words open it, as does the button. */
@Composable
private fun PondRow(onOpen: () -> Unit) {
    val open = stringResource(R.string.shop_open)
    ShopRow(
        stringResource(R.string.shop_item_pond),
        stringResource(R.string.shop_item_pond_hint),
        picture = { PondStill(Modifier.fillMaxSize()) },
        onClick = onOpen,
        onClickLabel = open,
    ) { OutlinedButton(onClick = onOpen) { Text(open) } }
}

/** The counter's lotus: itself, still, with flowers already open, so what is had is what is seen; its price or that it is had. */
@Composable
private fun LotusRow(goods: Goods, onExchange: () -> Unit) {
    ShopRow(
        stringResource(R.string.shop_item_lotus),
        stringResource(R.string.shop_item_lotus_hint),
        picture = {
            val still = remember { CounterStage().also { it.setCount(LOTUS_PREVIEW) } }
            CounterCanvas(still, CounterMode.Lotus, animate = false, modifier = Modifier.fillMaxSize().padding(6.dp))
        },
        onClick = null,
    ) {
        when {
            goods.owned -> CoinTag(null, had = true, label = stringResource(R.string.shop_owned), onClick = null)
            goods.price != null -> CoinTag(goods.price, had = false, label = stringResource(R.string.shop_price, goods.price), onClick = onExchange)
        }
    }
}

/** How many 聲 the preview has counted: two flowers open and a third on its way. */
private const val LOTUS_PREVIEW = 108 * 2 + 60

/** Where credits came from and went, newest first; a day's questions are one line. */
@Composable
private fun HistoryList(vm: ShopViewModel) {
    val lines by vm.history.collectAsStateWithLifecycle()
    val failed by vm.historyFailed.collectAsStateWithLifecycle()
    val l = lines
    when {
        failed -> Text(stringResource(R.string.shop_failed), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft)
        l == null -> Box(Modifier.fillMaxWidth().height(40.dp))
        l.isEmpty() -> Text(stringResource(R.string.shop_history_none), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        else -> Column {
            val zone = remember { java.time.ZoneId.systemDefault() }
            l.forEach { line ->
                val day = java.time.Instant.ofEpochMilli(line.at).atZone(zone).toLocalDate()
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.journal_date, day.monthValue, day.dayOfMonth), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, modifier = Modifier.width(64.dp))
                    Text(historyLabel(line.kind, line.delta), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(if (line.delta > 0) "+${line.delta}" else "${line.delta}", style = MaterialTheme.typography.bodyMedium, color = if (line.delta > 0) Lotus.colors.ink else Lotus.colors.inkSoft)
                }
            }
        }
    }
}

/** A line's words: a creature bought at the pond is named ("pond_fish:r" is 放生池 · 鯉魚). */
@Composable
private fun historyLabel(kind: String, delta: Int): String {
    val look = kind.removePrefix("pond_fish:").takeIf { kind.startsWith("pond_fish:") }
    val species = look?.let { k -> org.foyue.lotus.feature.pond.Species.entries.firstOrNull { sp -> sp.looks.any { it.key == k } } }
    return if (species != null) stringResource(R.string.shop_kind_pond_fish, stringResource(species.title)) else stringResource(kindLabel(kind, delta))
}

private fun kindLabel(kind: String, delta: Int): Int = when (kind) {
    "purchase" -> R.string.shop_kind_purchase
    "redeem" -> R.string.shop_kind_redeem
    "unlock" -> R.string.shop_kind_unlock
    "paid_back" -> R.string.shop_kind_paid_back
    "member" -> R.string.shop_kind_member
    "moved" -> if (delta > 0) R.string.shop_kind_moved_in else R.string.shop_kind_moved_out
    "asking" -> R.string.shop_kind_asking
    "pond_pail", "pond_fish" -> R.string.shop_kind_pond
    "pond_food" -> R.string.shop_kind_pond_food
    "pond_set_refund" -> R.string.shop_kind_pond_refund
    // Given or taken back by the project's hand, as when a fault of ours is made good.
    "admin" -> if (delta > 0) R.string.shop_kind_admin_in else R.string.shop_kind_admin_out
    else -> R.string.shop_kind_other
}

/** A redeem code adds credits or a membership to this phone; what it did is said in words. */
@Composable
private fun RedeemRow(vm: ShopViewModel) {
    var code by remember { mutableStateOf("") }
    val result by vm.redeemed.collectAsStateWithLifecycle()
    val busy by vm.redeeming.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase().take(24) },
            label = { Text(stringResource(R.string.redeem_label)) },
            placeholder = { Text("XXXX-XXXX-XXXX-XXXX") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { vm.redeem(code) { code = "" } }, enabled = code.isNotBlank() && !busy) {
            Text(stringResource(R.string.redeem_action))
        }
    }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft, modifier = Modifier.padding(top = 4.dp)) }
}
