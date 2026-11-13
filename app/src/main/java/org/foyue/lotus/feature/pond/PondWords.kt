package org.foyue.lotus.feature.pond

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.Unlocked
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.feature.nianfo.ExchangeState
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/*
 * The words that go with the pond: the names of what is exchanged for it, what is said over the fish (念佛 and the
 * three refuges, as 大安法師 says to do when letting a life go), and the masters' own words on 放生, read in full
 * in the reader. Nothing here is counted or kept.
 */

/** The masters' words on 放生, as the bundled books hold them: 大安法師's answers, then 印光大師's 放生池疏. */
internal val POND_TALKS = listOf("da-qa-618", "da-qa-056", "da-qa-090", "da-qa-299", "da-qa-397", "jx-068")

/** Where 大安法師 says to 念佛 and give the three refuges to what is let go. */
internal const val REFUGE_SOURCE = "da-qa-618"

@StringRes
internal fun nameOf(id: String): Int = when (id) {
    PondGoods.GOLDFISH -> R.string.pond_set_gold
    PondGoods.KOI -> R.string.pond_set_koi
    else -> R.string.pond_set_stream
}

@StringRes
internal fun hintOf(id: String): Int = when (id) {
    PondGoods.GOLDFISH -> R.string.pond_set_gold_hint
    PondGoods.KOI -> R.string.pond_set_koi_hint
    else -> R.string.pond_set_stream_hint
}

@StringRes
internal fun placeName(place: Place): Int = when (place) {
    Place.Pond -> R.string.pond_place_pond
    Place.Stream -> R.string.pond_place_stream
    Place.Lake -> R.string.pond_place_lake
    Place.River -> R.string.pond_place_river
    Place.Sea -> R.string.pond_place_sea
    Place.Jewel -> R.string.pond_place_jewel
}

/** How a set of fish is pictured in the shop: the small pond with that set in it. */
internal fun stillOf(id: String): Pair<Place, String> {
    val looks = FishLook.ofSet(id)
    return Place.Pond to looks.take(4).mapIndexed { i, look -> "${look.key}:${i * 7 + 3}:${if (look.kind == Kind.Goldfish) 140 else 115}" }.joinToString(",")
}

/** Exchanges [id] once, from what was bought; it is this phone's from then, and the account's. */
suspend fun exchangePondNow(c: AppContainer, id: String): ExchangeState = try {
    if (c.service.unlock(id) == Unlocked.Done) {
        c.settings.addPondOwned(listOf(id))
        ExchangeState.Done
    } else {
        ExchangeState.NotEnough
    }
} catch (e: AskFailure) {
    ExchangeState.Failed
}

/**
 * What is said over the fish before they go, for whoever wants to: the Buddha's name and the three refuges, large,
 * with where 大安法師 says to. Read aloud by the user, never counted; 念佛 opens the counter for a sitting of one's own.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReciteSheet(onOpenArticle: (String) -> Unit, onOpenCounter: () -> Unit, onDedicate: () -> Unit, onTalks: () -> Unit, onDismiss: () -> Unit) {
    val tones = rememberTones()
    val corpus = LocalAppContainer.current.corpus
    val script = LocalScript.current
    val source by produceState<Pair<String, String>?>(null) { value = runCatching { corpus.titles(listOf(REFUGE_SOURCE))[REFUGE_SOURCE] }.getOrNull() }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.pond_name), style = MaterialTheme.typography.headlineMedium, fontFamily = ReadingFont, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.pond_refuge), style = MaterialTheme.typography.titleMedium, fontFamily = ReadingFont, textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
            source?.let { (title, book) ->
                Text(
                    "——《${script(book)}》〈${script(title)}〉",
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button, onClickLabel = stringResource(R.string.vow_open)) { onOpenArticle(REFUGE_SOURCE) }
                        .padding(vertical = 8.dp),
                )
            }
            // Then, drawn: the beads (念佛, on the counter), a lotus (回向) and a bound book (the masters' words on 放生).
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                for ((label, act, paint) in listOf<Triple<String, () -> Unit, DrawScope.() -> Unit>>(
                    Triple(stringResource(R.string.ledger_recite), onOpenCounter) { pictureRecite(tones, true) },
                    Triple(stringResource(R.string.ledger_dedicate), onDedicate) { pictureDedicate(tones, true) },
                    Triple(stringResource(R.string.pond_talks), onTalks) { pictureTalks(tones, true) },
                )) {
                    DrawnButton(label, act) { scale(0.82f, 0.82f, Offset.Zero) { translate(-24f, -24f) { paint() } } }
                }
            }
        }
    }
}

/** 開示: the masters' words on 放生, a row each, opening in the reader whole. No summary of them is made. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TalksSheet(onOpenArticle: (String) -> Unit, onDismiss: () -> Unit) {
    val corpus = LocalAppContainer.current.corpus
    val script = LocalScript.current
    val titles by produceState<Map<String, Pair<String, String>>?>(null) { value = runCatching { corpus.titles(POND_TALKS) }.getOrDefault(emptyMap()) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 200.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            Text(stringResource(R.string.pond_talks), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
            val list = titles ?: return@Column
            if (list.isEmpty()) {
                Text(stringResource(R.string.vow_missing), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                return@Column
            }
            POND_TALKS.filter { it in list }.forEachIndexed { i, id ->
                val (title, book) = list.getValue(id)
                if (i > 0) Hairline()
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { onOpenArticle(id) }
                        .padding(vertical = 10.dp),
                ) {
                    Text(script(title), style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont)
                    Text(script(book), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
            }
        }
    }
}
