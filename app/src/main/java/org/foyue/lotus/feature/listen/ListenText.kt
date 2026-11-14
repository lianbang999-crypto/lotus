package org.foyue.lotus.feature.listen

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.BookPacks
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus

/**
 * What can be read beside a lecture: the text it explains ([original], an article), and 大安法師's lectures on it as
 * written out in his 文庫 ([notes], a book). Where the written lectures go part by part with the recordings, the same
 * count and each the length its recording would take to say ([partByPart]), the part that is on opens; they are
 * offered under their own titles all the same, and never said to be the recording's words.
 */
internal data class LectureText(val original: String? = null, val notes: String? = null, val partByPart: Boolean = false)

/** By series id, as the catalog keeps it; a series not here has nothing beside it to read. */
internal val LECTURE_TEXTS: Map<String, LectureText> = mapOf(
    "wlsjy" to LectureText(original = "jing-07", notes = "da-s01"),
    "gjszs" to LectureText(original = "jing-06", notes = "da-s11"),
    "ssbdy" to LectureText(original = "jing-07", notes = "da-s04"),
    "amtj" to LectureText(original = "jing-04", notes = "da-s02", partByPart = true),
    "pxxyp" to LectureText(original = "jing-10"),
    "yttz" to LectureText(original = "jing-09", notes = "da-s03"),
    "xyxz" to LectureText(notes = "da-s23", partByPart = true),
    "xyxx" to LectureText(notes = "da-s23"),
    "xffyw" to LectureText(notes = "da-s12", partByPart = true),
    "yhbf" to LectureText(original = "jx-051", notes = "da-s16", partByPart = true),
    "lzsdy" to LectureText(original = "jx-083"),
    "qxjts" to LectureText(notes = "da-s14"),
)

/** The written lecture that stands beside recording [index]: its part of the same number, or the book's first. */
internal fun notesArticle(text: LectureText, index: Int): String? =
    text.notes?.let { "%s-%02d".format(it, if (text.partByPart) index + 1 else 1) }

/** One thing to read, as the menu offers it. */
internal data class ReadRow(val title: String, val kind: Int, val route: Route)

private suspend fun rowsFor(corpus: CorpusStore, books: BookPacks, text: LectureText, index: Int): List<ReadRow> {
    val rows = mutableListOf<ReadRow>()
    val ids = listOfNotNull(text.original, notesArticle(text, index))
    val titles = corpus.titles(ids)
    text.original?.let { id -> titles[id]?.let { rows += ReadRow(it.first, R.string.listen_text_original, Route.Reader(id, tab = Tab.Listen)) } }
    val notes = text.notes ?: return rows
    val part = notesArticle(text, index)!!
    val held = titles[part]
    rows += when {
        // On the phone: the part that is on, or the book from its start.
        held != null && text.partByPart -> ReadRow(held.first, R.string.listen_text_notes, Route.Reader(part, tab = Tab.Listen))
        held != null -> ReadRow(held.second, R.string.listen_text_notes, Route.Reader(part, tab = Tab.Listen))
        // Not taken yet: where books are taken, as the shelf sends one.
        else -> ReadRow(
            runCatching { books.index() }.getOrNull()?.firstOrNull { it.id == notes }?.title ?: "",
            R.string.listen_text_notes_elsewhere,
            Route.Library,
        )
    }
    return rows
}

/** The book in the player's bar, for a lecture that has something beside it to read; nothing at all for one that has not. */
@Composable
internal fun ReadAlong(series: ListenSeries, index: Int, onOpen: (Route) -> Unit) {
    val text = LECTURE_TEXTS[series.id] ?: return
    val app = LocalAppContainer.current
    val rows by produceState<List<ReadRow>>(emptyList(), series.id, index) { value = rowsFor(app.corpus, app.books, text, index) }
    if (rows.isEmpty()) return
    val script = LocalScript.current
    var open by remember { mutableStateOf(false) }
    val press = rememberMenuPress()
    val label = stringResource(R.string.listen_read_along)
    Box(Modifier.menuPress(press) { open = true }) {
        Tip(label) {
            FloatingCircle(onClick = { open = true }, Modifier.semantics { contentDescription = label }) {
                Icon(LotusIcons.Book, null, modifier = Modifier.size(22.dp))
            }
        }
        LotusMenu(expanded = open, onDismissRequest = { open = false }, press = press) {
            rows.forEach { row ->
                LotusMenuItem(
                    text = {
                        Column {
                            Text(stringResource(row.kind), style = MaterialTheme.typography.labelSmall, color = Lotus.colors.inkFaint)
                            if (row.title.isNotEmpty()) Text(script(row.title), maxLines = 2)
                        }
                    },
                    onClick = {
                        open = false
                        onOpen(row.route)
                    },
                )
            }
        }
    }
}
