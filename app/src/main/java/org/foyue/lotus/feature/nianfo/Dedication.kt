package org.foyue.lotus.feature.nianfo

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.lotus.LotusPalms
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/**
 * What is said when a sitting ends, as both teachers ask: 大安法師, that every day's 念佛 be
 * dedicated to rebirth in the West (回向), or it turns of itself into the blessings of men and
 * gods; 印光大師, that one who keeps to the Pure Land take 蓮池大師's 發願文 as the vow. Both are
 * read from the books on the phone, word for word, with where they are found.
 */
internal class Vow(
    val articleId: String,
    @StringRes val name: Int,
    val lines: List<String>,
    /** Set as a verse, line by line and centred; otherwise as prose. */
    val verse: Boolean,
    val book: String,
    val title: String,
)

/** 《嘉言錄》's 回向偈. */
internal const val DEDICATION_ARTICLE = "jy-034"
/** 《印光法師答念佛600問》252, which gives 蓮池大師's 發願文 after its answer. */
internal const val VOW_ARTICLE = "q600-252"

/**
 * The 回向偈 as the book prints it, without stops: its first [lines] × [width] characters laid
 * out two phrases to a line. Null when the text does not begin with that many plain characters.
 */
internal fun verseOf(text: String, lines: Int = 8, width: Int = 5): List<String>? {
    val head = text.take(lines * width)
    if (head.length < lines * width || head.any { !Character.isIdeographic(it.code) }) return null
    val rows = head.chunked(width * 2)
    return rows.mapIndexed { i, row -> row.substring(0, width) + "，" + row.substring(width) + if (i == rows.lastIndex) "。" else "，" }
}

/** The 發願文 after the paragraph that names it ("附：蓮池大師發願文"); null when there is none. */
internal fun vowOf(paragraphs: List<String>): List<String>? {
    val at = paragraphs.indexOfFirst { it.startsWith("附") && ("发愿文" in it || "發願文" in it) }
    if (at < 0) return null
    return paragraphs.drop(at + 1).map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { null }
}

internal suspend fun vows(corpus: CorpusStore): List<Vow> {
    val titles = corpus.titles(listOf(DEDICATION_ARTICLE, VOW_ARTICLE))
    return buildList {
        val dedication = corpus.paragraphTexts(DEDICATION_ARTICLE).firstOrNull()?.first?.let(::verseOf)
        titles[DEDICATION_ARTICLE]?.let { (title, book) ->
            if (dedication != null) add(Vow(DEDICATION_ARTICLE, R.string.vow_dedication, dedication, verse = true, book, title))
        }
        val vow = vowOf(corpus.paragraphTexts(VOW_ARTICLE).map { it.first })
        titles[VOW_ARTICLE]?.let { (title, book) ->
            if (vow != null) add(Vow(VOW_ARTICLE, R.string.vow_lianchi, vow, verse = false, book, title))
        }
    }
}

/**
 * Opened as a sitting ends: the 回向偈, or 蓮池大師's 發願文, to say before going on. Nothing is
 * kept or counted; the sheet goes as any sheet does. Its source opens in the reader.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VowSheet(onOpenArticle: (String) -> Unit, onDismiss: () -> Unit, palms: Boolean = false, sitting: String? = null) {
    val corpus = LocalAppContainer.current.corpus
    val script = LocalScript.current
    val vows by produceState<List<Vow>?>(null) { value = runCatching { vows(corpus) }.getOrDefault(emptyList()) }
    var shown by rememberSaveable { mutableIntStateOf(0) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        val list = vows
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 240.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            // After a sitting 蓮寶 joins its palms above the words; from the 功過格 it is not here.
            if (palms) LotusPalms(Modifier.size(width = 120.dp, height = 96.dp).align(Alignment.CenterHorizontally))
            // What the sitting held, plainly, as a fact: nothing is compared or added up.
            if (sitting != null) {
                Text(
                    sitting,
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                )
            }
            if (list.isNullOrEmpty()) {
                // The books are not ready, or these texts are not in them: the way a sitting ends is the user's own.
                if (list != null) Text(stringResource(R.string.vow_missing), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                return@Column
            }
            val v = list[shown.coerceIn(list.indices)]
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                list.forEachIndexed { i, each -> Choice(stringResource(each.name), i == shown) { shown = i } }
            }
            Spacer(Modifier.height(24.dp))
            if (v.verse) {
                v.lines.forEach { line ->
                    Text(
                        script(line),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = ReadingFont,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    v.lines.forEach { Text(script(it), style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont) }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text(
                "——《${script(v.book)}》〈${script(v.title)}〉",
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                textAlign = if (v.verse) TextAlign.Center else TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.vow_open)) { onOpenArticle(v.articleId) }
                    .padding(vertical = 8.dp),
            )
        }
    }
}
