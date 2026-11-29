package org.foyue.lotus.feature.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlinx.coroutines.delay
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.corpus.ArticleEntry
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.LocalReadingFace
import org.foyue.lotus.ui.theme.Lotus

/*
 * The small furniture of the reading page: a word that is simply said and goes (never a Toast, which
 * wears the system's paint, not ours), the book's 目錄 within the page, and finding words in the
 * article one is in.
 */

/** How long a word said at the foot of the page stays. */
private const val SAID_MS = 2_200L

/**
 * Something done, said in one quiet line at the foot of the page and gone again: a bookmark put in,
 * a note kept, words copied. It never asks for an answer and never covers the text for long.
 */
@Composable
fun BoxScope.ReaderWord(text: String?, onGone: () -> Unit) {
    var shown by remember { mutableStateOf("") }
    if (text != null) shown = text
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        delay(SAID_MS)
        onGone()
    }
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
    ) {
        Text(
            shown,
            style = MaterialTheme.typography.bodyMedium,
            color = Lotus.colors.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

/**
 * The book's 目錄 without leaving the page one is reading: every article in the book's order, the
 * one open marked and in sight when it opens, and a tap goes there. 文鈔 holds hundreds of letters,
 * and going back to the book's page to find the next one is a long way round.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentsSheet(
    entries: List<ArticleEntry>,
    currentId: String,
    marked: Set<String>,
    fold: (String) -> String,
    onOpen: (String) -> Unit,
    /** A topic inside an article (論心性 …), opened at its paragraph. */
    onOpenAt: (String, Int) -> Unit,
    onFind: () -> Unit,
    onMarks: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val script = LocalScript.current
    val face = LocalReadingFace.current
    // 大安法師問答 holds 820 rows: a word of the title is the way to one of them, not the scrollbar.
    var query by rememberSaveable { mutableStateOf("") }
    val folded = remember(entries, fold) { foldedContents(entries, fold) }
    val rows = remember(entries, folded, query, fold) { filterContents(entries, folded, query, fold) }
    val bare = remember(rows) { untitledParts(rows) }
    val at = remember(rows, currentId) { contentsRow(rows, bare, currentId) }
    val list = rememberLazyListState()
    // The 目錄 is read once the book's rows are there, which may be a moment after the sheet is up:
    // when they come, the article open is brought to the top with the row above it for company.
    var went by remember { mutableStateOf(false) }
    LaunchedEffect(entries, at) {
        if (went || entries.isEmpty() || query.isNotBlank()) return@LaunchedEffect
        went = true
        list.scrollToItem((at - 1).coerceAtLeast(0))
    }
    // What was typed is answered from the first row, not from wherever the list was left.
    LaunchedEffect(query) { if (query.isNotBlank()) list.scrollToItem(0) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheet,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.reader_contents),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            // What one has marked in this book is looked for here too, where one comes to look for
            // something; it is offered only once there is something marked to open.
            if (onMarks != null) {
                TipIconButton(LotusIcons.Highlight, stringResource(R.string.book_marks), onClick = onMarks)
            }
            // Finding words in the article one is reading starts here too, where one comes to look for something.
            TipIconButton(LotusIcons.Search, stringResource(R.string.reader_find), onClick = onFind)
        }
        // A word of the title, in either script, instead of the whole book under the thumb. It waits
        // with the keyboard down: the 目錄 is opened to look as often as to look for something.
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text(stringResource(R.string.reader_contents_filter)) },
            singleLine = true,
            shape = CircleShape,
            trailingIcon = {
                if (query.isNotEmpty()) {
                    TipIconButton(LotusIcons.Close, stringResource(R.string.panel_side_clear), onClick = { query = "" })
                }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        )
        if (rows.isEmpty()) {
            Text(
                stringResource(R.string.reader_contents_none),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
            )
        }
        LazyColumn(state = list, modifier = Modifier.fillMaxWidth()) {
            var part: String? = null
            rows.forEach { e ->
                // A part (卷, 嘉言錄's 一、讚淨土超勝 …) stands over its articles a size larger than they
                // are, so the book's order reads at a glance. A part that is its one article is drawn as a
                // part too, and opens it, or the ten parts of 嘉言錄 would not line up.
                if (e.part in bare) {
                    part = e.part
                    item(key = "p-${e.sort}") {
                        ContentsPart(
                            script(e.part),
                            first = e === rows.first(),
                            here = e.id == currentId,
                            marked = e.id in marked,
                            onClick = { onOpen(e.id) },
                        )
                    }
                } else {
                    if (e.part.isNotBlank() && e.part != part) {
                        part = e.part
                        item(key = "p-${e.sort}") { ContentsPart(script(e.part), first = e === rows.first()) }
                    }
                }
                if (e.part !in bare) item(key = e.id) {
                    val here = e.id == currentId
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(if (here) Lotus.colors.accentSoft else MaterialTheme.colorScheme.surfaceContainerLowest)
                            .semantics { selected = here }
                            .clickable { onOpen(e.id) }
                            .heightIn(min = 48.dp)
                            .padding(horizontal = 24.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            script(e.title),
                            style = MaterialTheme.typography.bodyLarge,
                            fontFamily = face,
                            color = Lotus.colors.ink,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        // The ribbon says what it says everywhere else: this article holds a
                        // bookmark. Where one is reading is the row's own ground, and TalkBack hears
                        // it as the one selected.
                        if (e.id in marked) {
                            Spacer(Modifier.width(12.dp))
                            Icon(
                                LotusIcons.Bookmark,
                                stringResource(R.string.reader_bookmark_added),
                                tint = Lotus.colors.inkFaint,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                // The topics one long article is divided into, under it and set in, each opening at its place.
                // Narrowed by a word, only the topics that hold it stay.
                val q = fold(query.trim())
                e.subheads.filter { q.isEmpty() || q in fold(it.title) || q in fold(e.title) }.forEach { sh ->
                    item(key = "${e.id}#${sh.paragraph}") {
                        Text(
                            script(sh.title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontFamily = face,
                            color = Lotus.colors.inkSoft,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenAt(e.id, sh.paragraph) }
                                .heightIn(min = 48.dp)
                                .wrapContentHeight(Alignment.CenterVertically)
                                .padding(start = 44.dp, end = 24.dp),
                        )
                    }
                }
            }
            item { Spacer(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) }
        }
    }
}

/**
 * A part's name in the 目錄: the largest words in the list, with room above it to begin a new part.
 * Given [onClick] it is the part's one article, a row like any other with its ground when open.
 */
@Composable
private fun ContentsPart(
    text: String,
    first: Boolean,
    here: Boolean = false,
    marked: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = if (first) 4.dp else 16.dp)
            .background(if (here) Lotus.colors.accentSoft else MaterialTheme.colorScheme.surfaceContainerLowest)
            .then(if (onClick != null) Modifier.semantics { selected = here }.clickable(onClick = onClick) else Modifier.semantics { heading() })
            .heightIn(min = 48.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 0.04.em),
            fontFamily = LocalReadingFace.current,
            color = Lotus.colors.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (marked) {
            Spacer(Modifier.width(12.dp))
            Icon(
                LotusIcons.Bookmark,
                stringResource(R.string.reader_bookmark_added),
                tint = Lotus.colors.inkFaint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

/**
 * Finding words in the article one is reading: a line at the foot with what was typed, how many
 * places hold it and which of them the page is on, and the arrows to walk them. It searches what is
 * on the page — original, 白話 or both — and 繁體 and 簡體 alike.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BoxScope.FindBar(
    query: String,
    onQuery: (String) -> Unit,
    count: Int,
    at: Int,
    onStep: (forward: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(
        Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            // Above the keyboard, or above the navigation bar when it is away: the further of the two,
            // never both, which would leave a bar's worth of empty paper under the field.
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)),
    ) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                placeholder = { Text(stringResource(R.string.reader_find_hint)) },
                singleLine = true,
                shape = CircleShape,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); onStep(true) }),
                modifier = Modifier.weight(1f).focusRequester(focus),
            )
            Text(
                if (query.isBlank()) "" else if (count == 0) stringResource(R.string.reader_find_none) else "${at + 1}/$count",
                style = MaterialTheme.typography.labelLarge,
                color = Lotus.colors.inkSoft,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            TipIconButton(LotusIcons.ChevronLeft, stringResource(R.string.reader_find_previous), onClick = { onStep(false) })
            TipIconButton(LotusIcons.ChevronRight, stringResource(R.string.reader_find_next), onClick = { onStep(true) })
            TipIconButton(LotusIcons.Close, stringResource(R.string.close), onClick = onClose)
        }
    }
}

/**
 * Two fingers on the page set the size, as every reading app lets one: each pinch of about an
 * eighth is one step, and the page says which size it has come to. One finger is left alone, so
 * scrolling and selecting are untouched; nothing is consumed until a second finger is down.
 */
fun Modifier.pinchFont(onStep: (Int) -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var zoom = 1f
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.count { it.pressed } >= 2) {
                zoom *= event.calculateZoom()
                while (zoom > PINCH_STEP) {
                    onStep(1)
                    zoom /= PINCH_STEP
                }
                while (zoom < 1f / PINCH_STEP) {
                    onStep(-1)
                    zoom *= PINCH_STEP
                }
                event.changes.forEach { it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

/** How far two fingers travel for one size: about an eighth, which reads as one notch. */
private const val PINCH_STEP = 1.12f
