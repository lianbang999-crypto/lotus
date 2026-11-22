package org.foyue.lotus.feature.pond

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.data.PondSettings
import org.foyue.lotus.feature.nianfo.Tones
import org.foyue.lotus.feature.nianfo.brush
import org.foyue.lotus.feature.nianfo.curve
import org.foyue.lotus.feature.nianfo.oval
import org.foyue.lotus.feature.nianfo.wash
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.nav.SceneOrigin
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ground

class PondMapViewModel(private val c: AppContainer) : ViewModel() {
    val pond: StateFlow<PondSettings?> = c.settings.pond.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** The pond's water goes here; the pond page follows it as it comes back. */
    fun go(place: Place) {
        c.appScope.launch { c.settings.setPondPlace(place.key) }
    }

    fun seen(open: Int) {
        c.appScope.launch { c.settings.setPondSeen(open) }
    }
}

/**
 * The 放生池's places as a map: each a round picture of its own water, one under another along a winding path of
 * earth, from the small pond down to the 七寶池. The beads along the path between two places fill as creatures are
 * let go; a place not yet reached lies under mist, and the mist lifts, once, the first time the map is opened after
 * it opens. The pail stands by the place in use; a tap on another open place takes the pond there. The market's stall
 * stands at the path's start, by the first water.
 */
@Composable
fun PondMapScreen(onBack: () -> Unit, onMarket: () -> Unit, onOpenArticle: (String) -> Unit) {
    val vm = lotusViewModel { PondMapViewModel(it) }
    val pond by vm.pond.collectAsStateWithLifecycle()
    val s = pond ?: return
    val still = rememberAnimationsOff()
    // The name sung at the pond goes on here, so walking to the stall or the map does not break it.
    HoldChant()
    val warm = rememberPondWarmer()
    val scope = rememberCoroutineScope()
    var going by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var stall by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var talks by rememberSaveable { mutableStateOf(false) }
    var book by remember { mutableStateOf(Offset.Zero) }
    val dark = Lotus.colors.paper.luminance() < 0.5f
    val tones = remember(dark) { Tones(dark) }
    // The places as they are at this hour and season: mist at dawn, the moon at night. Read when the page opens.
    val now = remember { java.time.LocalDateTime.now() }
    val day = s.day
    val days = day.days
    val opened = Place.entries.count { it.open(day) }
    val here = Place.of(s.place).takeIf { it.open(day) } ?: Place.Pond
    // Places opened since the map was last seen: their mist lifts once.
    val mists = remember { Place.entries.associateWith { Animatable(if (it.open(day) && it.ordinal < s.seenOpen) 0f else 1f) } }
    LaunchedEffect(opened) {
        val newly = Place.entries.filter { it.open(day) && mists.getValue(it).value > 0f }
        if (newly.isNotEmpty()) {
            if (!still) delay(500)
            for (p in newly) if (still) mists.getValue(p).snapTo(0f) else mists.getValue(p).animateTo(0f, tween(1400))
        }
        if (opened > s.seenOpen) vm.seen(opened)
    }
    var shaking by remember { mutableStateOf<Place?>(null) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(shaking) {
        if (shaking != null && !still) {
            for (k in 0..5) shake.animateTo(if (k % 2 == 0) 5f else -5f, tween(45))
            shake.animateTo(0f, tween(50))
        }
        shaking = null
    }
    val scroll = rememberScrollState()
    val density = LocalDensity.current.density
    // Opened at the place in use, the one before it a little above.
    LaunchedEffect(Unit) { scroll.scrollTo(((here.ordinal - 0.6f).coerceAtLeast(0f) * STEP * density).toInt()) }

    Box(Modifier.fillMaxSize().ground(Lotus.colors.paper)) {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).navigationBarsPadding()) {
            Spacer(Modifier.statusBarsPadding().height(64.dp))
            BoxWithConstraints(Modifier.fillMaxWidth().height((FIRST * 2 + STEP * (Place.entries.size - 1)).dp)) {
                val w = maxWidth.value
                fun at(i: Int) = Offset(if (i % 2 == 0) w * 0.32f else w * 0.68f, FIRST + i * STEP)
                Canvas(Modifier.fillMaxSize()) {
                    scale(density, density, Offset.Zero) {
                        for (i in 0 until Place.entries.size - 1) {
                            val a = at(i)
                            val b = at(i + 1)
                            val path = curve(a, Offset(a.x, a.y + STEP * 0.55f), Offset(b.x, b.y - STEP * 0.55f), b, 40)
                            // A path of trodden earth, and on it a bead for each day of letting go between the two
                            // waters, filling as the days come (a place opened before keeps its path full).
                            brush(path, 14f, tones.clay(0xFFE9DCC4), taper = 60f, breath = 3f)
                            brush(path, 1.2f, tones.line, alpha = 0.3f, taper = 8f, phase = i.toFloat())
                            val from = Place.entries[i]
                            val to = Place.entries[i + 1]
                            val beads = to.days - from.days
                            val walked = if (to.open(day)) beads else (days - from.days).coerceIn(0, beads)
                            val r = if (beads > 12) 2.8f else 4.2f
                            for (k in 0 until beads) {
                                val u = 0.14f + 0.72f * k / (beads - 1).coerceAtLeast(1)
                                val p = path[(u * (path.size - 1)).toInt()]
                                val full = k < walked
                                if (full) wash(oval(p.x, p.y, r, r, n = 14), tones.clay(0xFFE8A79A))
                                brush(oval(p.x, p.y, r, r, n = 14), 1.1f, tones.line, closed = true, alpha = if (full) 0.8f else 0.35f)
                            }
                        }
                    }
                }
                for (p in Place.entries) {
                    val c = at(p.ordinal)
                    val open = p.open(day)
                    val name = stringResource(placeName(p))
                    val left = (p.days - days).coerceAtLeast(1)
                    val said = if (open) name else stringResource(R.string.pond_map_closed, name, left)
                    Column(
                        Modifier
                            .offset { IntOffset(((c.x - VIGNETTE / 2f) * density + if (shaking == p) shake.value * density else 0f).toInt(), ((c.y - VIGNETTE / 2f) * density).toInt()) }
                            .width(VIGNETTE.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            Modifier
                                .size(VIGNETTE.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClickLabel = said) {
                                    when {
                                        !open -> shaking = p
                                        // Its water is painted first, so the map folds back onto it, not onto paper.
                                        p != here -> going = going ?: scope.launch {
                                            withTimeoutOrNull(WARM_WAIT_MS) { warm(p) }
                                            vm.go(p)
                                            onBack()
                                        }
                                        else -> onBack()
                                    }
                                }
                                .semantics { contentDescription = said },
                        ) {
                            // Who truly lives there now, so that those gone down the water are seen there; a water not
                            // yet reached shows its own kind under the mist.
                            val lives = if (open) residentsOf(s.fish[p.key].orEmpty(), STILL_MOST) else stillFishOf(p)
                            PondStill(Modifier.fillMaxSize(), place = p, fish = lives, month = now.monthValue, hour = now.hour)
                            val mist = mists.getValue(p).value
                            Canvas(Modifier.fillMaxSize()) {
                                scale(density, density, Offset.Zero) {
                                    translate(VIGNETTE / 2f, VIGNETTE / 2f) {
                                        paintMist(tones, VIGNETTE / 2f, mist)
                                        brush(oval(0f, 0f, VIGNETTE / 2f - 1.5f, VIGNETTE / 2f - 1.5f, n = 80, wob = 0.4f, p = p.ordinal.toFloat()), 2.4f, tones.line, closed = true, phase = p.ordinal.toFloat(), breath = 7f)
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(name, style = MaterialTheme.typography.titleSmall, color = if (open) Lotus.colors.ink else Lotus.colors.inkFaint)
                        // The next to open: a pail and how many more days of letting go.
                        if (p == Place.next(day)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Canvas(Modifier.size(18.dp)) { scale(density * 0.19f, density * 0.19f, Offset.Zero) { translate(47f, 47f) { paintPail(tones) } } }
                                Spacer(Modifier.width(4.dp))
                                Text(left.toString(), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                            }
                        }
                    }
                    // Who lives there, at the place's upper outer side, going round in its own round of water: pale
                    // until the place opens, so it is known before it is reached whom one will meet.
                    val who = heraldOf(p)
                    val side = if (p.ordinal % 2 == 0) -1f else 1f
                    if (who != null) Box(
                        Modifier
                            .offset((c.x + side * VIGNETTE * 0.43f - HERALD / 2f).dp, (c.y - VIGNETTE * 0.38f - HERALD / 2f).dp)
                            .size(HERALD.dp),
                    ) {
                        CreatureStill(who, Modifier.fillMaxSize(), alpha = if (open) 1f else 0.4f, swim = true, seed = p.ordinal)
                        Canvas(Modifier.fillMaxSize()) {
                            scale(density, density, Offset.Zero) {
                                translate(HERALD / 2f, HERALD / 2f) {
                                    brush(oval(0f, 0f, HERALD / 2f - 1f, HERALD / 2f - 1f, n = 40, wob = 0.3f, p = p.ordinal + 3f), 1.6f, tones.line, closed = true, breath = 5f, alpha = if (open) 0.9f else 0.4f)
                                }
                            }
                        }
                    }
                    // The market stands by the first water, at the start of the path: a tap goes there.
                    if (p == Place.Pond) {
                        val market = stringResource(R.string.pond_market)
                        Box(
                            Modifier
                                .offset((w * 0.62f).dp, (c.y - 66f).dp)
                                .size(112.dp, 112.dp)
                                .onGloballyPositioned { stall = it }
                                .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = market) {
                                    // The market opens out of its stall here, as at the pond out of the pail.
                                    stall?.takeIf { it.isAttached }?.let { c ->
                                        val at = c.boundsInRoot().center
                                        val page = c.findRootCoordinates().size
                                        SceneOrigin.market = androidx.compose.ui.graphics.TransformOrigin(at.x / page.width, at.y / page.height)
                                    }
                                    onMarket()
                                }
                                .semantics { contentDescription = market },
                        ) {
                            Canvas(Modifier.fillMaxSize()) { scale(density * 2.2f, density * 2.2f, Offset.Zero) { translate(1f, 0f) { pictureMarket(tones, true, night = now.hour >= 19 || now.hour < 5) } } }
                        }
                    }
                    // The pail stands by the place in use.
                    if (p == here) {
                        Canvas(
                            Modifier
                                .offset((c.x + VIGNETTE * 0.28f).dp, (c.y + VIGNETTE * 0.18f).dp)
                                .size(44.dp),
                        ) { scale(density * 0.45f, density * 0.45f, Offset.Zero) { translate(48f, 48f) { paintPail(tones) } } }
                    }
                }
            }
            // At the path's foot: how it is walked, said once as it is (what is bought does not hurry it, so that no
            // one waits for a place that buying would never bring), and the masters' words on 放生 in a bound book.
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(R.string.pond_map_counts),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(12.dp))
                Box(Modifier.onGloballyPositioned { book = it.boundsInRoot().center }) {
                    DrawnButton(stringResource(R.string.pond_talks), { talks = true }) {
                        scale(0.82f, 0.82f, Offset.Zero) { translate(-24f, -24f) { pictureTalks(tones, true) } }
                    }
                }
            }
        }
        PondBar(onBack = onBack)
    }
    TalksSheet(open = talks, from = book, onOpenArticle = { talks = false; onOpenArticle(it) }, onDismiss = { talks = false })
}

/** What swims in a place's picture on the map: the sea's own in the sea, the pond's koi elsewhere. */
internal fun stillFishOf(place: Place): String = when (place) {
    Place.Sea -> "st:3:100,sg:5:110,sr:8:100,sk:4:100"
    Place.Jewel -> ""
    else -> STILL_FISH
}

/**
 * The creature that belongs to each place, shown beside it on the map: always one every pond has, never one of a set
 * that is exchanged, so the map shows no one what to buy.
 */
internal fun heraldOf(place: Place): FishLook? = when (place) {
    Place.Pond -> FishLook.Vermilion
    Place.Stream -> FishLook.Loach
    Place.Lake -> FishLook.Snail
    Place.River -> FishLook.Turtle
    Place.Sea -> FishLook.SeaTurtle
    // No creature lives in the 七寶池.
    Place.Jewel -> null
}

private const val HERALD = 54f

/** At most this many of a water's own are drawn in its small round. */
private const val STILL_MOST = 6
private const val STEP = 230f
private const val FIRST = 100f
private const val VIGNETTE = 136f

/** How long a chosen place's water may take to be painted before the map folds back anyway. */
private const val WARM_WAIT_MS = 450L
