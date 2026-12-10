package org.foyue.lotus.feature.reader

import android.content.ClipData
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.keepScreenOn
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.share.Poster
import org.foyue.lotus.share.PosterSheet
import org.foyue.lotus.share.passagePoster
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AgentInfo
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.LocalVolumeKeys
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.corpus.Article
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.corpus.Paragraph
import org.foyue.lotus.corpus.ParagraphKind
import org.foyue.lotus.data.ReaderFont
import org.foyue.lotus.data.ReaderInk
import org.foyue.lotus.data.ReaderMargin
import org.foyue.lotus.data.ReaderPaper
import org.foyue.lotus.data.ReaderSettings
import org.foyue.lotus.data.ReadingMode
import org.foyue.lotus.data.Record
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.drawLeftRule
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.text
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.LocalReadingFace
import org.foyue.lotus.ui.theme.LocalReadingInks
import org.foyue.lotus.ui.theme.ReaderTheme
import org.foyue.lotus.ui.theme.ReadingFaces
import org.foyue.lotus.feature.nianfo.VowSheet

/** Item 0 of the list is the article header; paragraph i is item i + 1. */
private const val HEADER_ITEMS = 1

/**
 * A book of the user's own is read in the letters it was written in: we did not publish it, so its
 * 繁簡 is not ours to turn. Every other book follows 設定 › 顯示 › 語言, as the rest of the app does.
 */
@Composable
fun ReaderScreen(
    articleId: String,
    jumpTo: Int?,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    /** A passage of this book at its own paragraph: a 劃線, a note or a bookmark opened from the 目錄. */
    onOpenPassage: (articleId: String, paragraph: Int) -> Unit = { id, _ -> onOpenArticle(id) },
    onAsk: (Quote, Agent) -> Unit,
    recite: Boolean = false,
    onRecite: (articleId: String, on: Boolean) -> Unit = { _, _ -> },
    /** Opened from a citation: 文白對照 for this opening, where the article has a 白話. */
    paired: Boolean = false,
) {
    val corpus = LocalAppContainer.current.corpus
    val own by produceState(false, articleId) {
        value = runCatching { corpus.origin(articleId)?.first == CorpusStore.OWN }.getOrDefault(false)
    }
    CompositionLocalProvider(LocalScript provides if (own) ScriptDisplay.Source else LocalScript.current) {
        ReaderPage(articleId, jumpTo, onBack, onOpenArticle, onOpenPassage, onAsk, recite, onRecite, paired)
    }
}

@Composable
private fun ReaderPage(
    articleId: String,
    jumpTo: Int?,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onOpenPassage: (articleId: String, paragraph: Int) -> Unit,
    onAsk: (Quote, Agent) -> Unit,
    recite: Boolean,
    onRecite: (articleId: String, on: Boolean) -> Unit,
    paired: Boolean,
) {
    val vm = lotusViewModel(key = "reader-$articleId-$jumpTo") { ReaderViewModel(it, articleId, jumpTo) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val bookmarks by vm.bookmarks.collectAsStateWithLifecycle()
    val contents by vm.contents.collectAsStateWithLifecycle()
    val bookNotes by vm.bookNotes.collectAsStateWithLifecycle()
    val bookBookmarks by vm.bookBookmarks.collectAsStateWithLifecycle()
    val recited by vm.recited.collectAsStateWithLifecycle()
    val counted by vm.counted.collectAsStateWithLifecycle()
    val counting by vm.counting.collectAsStateWithLifecycle()
    val script = LocalScript.current
    var showSettings by remember { mutableStateOf(false) }
    var showContents by remember { mutableStateOf(false) }
    var showMarks by remember { mutableStateOf(false) }
    var finding by rememberSaveable { mutableStateOf(false) }
    /** One quiet line at the foot: what was just done, and gone again. */
    var said by remember { mutableStateOf<String?>(null) }
    /** The paragraph at the top of the page, where a bookmark goes. */
    var top by remember { mutableIntStateOf(0) }
    // 讀誦: the original alone, at its own size (a page held further off), the bars away and the screen kept on.
    // A citation's quote is 文言 and its 白話 stands beside it: opened from one, the page is 對照 until
    // the reader chooses a mode on it, and the choice they keep in 設定 is untouched.
    // Kept through a turn of the phone, or a citation opened 對照 would fall back to the kept mode.
    var pairHere by rememberSaveable { mutableStateOf(paired) }
    val hasTrans = (state as? ReaderState.Ready)?.article?.hasTrans == true
    val shown = when {
        recite -> settings.copy(mode = ReadingMode.Original, fontSize = settings.reciteSize)
        pairHere && hasTrans -> settings.copy(mode = ReadingMode.Paired)
        else -> settings
    }
    LaunchedEffect(recite, state) { if (recite && state is ReaderState.Ready) vm.findRecited() }
    val bookmarkAdded = stringResource(R.string.reader_bookmark_added)
    val bookmarkRemoved = stringResource(R.string.reader_bookmark_removed)
    val sizeSaid = stringResource(R.string.reader_font_size)
    val readAloud = LocalAppContainer.current.readAloud
    val session by readAloud.session.collectAsStateWithLifecycle()
    val paused by readAloud.paused.collectAsStateWithLifecycle()
    val readingHere = session?.articleId == articleId
    /** Bumped to start reading aloud from where the page is. */
    var readFromHere by remember { mutableIntStateOf(0) }
    // The bars give way to the text at a tap on it, and come back at the next.
    var bars by rememberSaveable { mutableStateOf(!recite) }
    var barHeight by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    // The bar's height before it is measured, so the first screen of text never sits under the clock
    // (in 讀誦 the bars begin away, and a bar that never composed could not be measured at all).
    val barDp = if (barHeight > 0) with(density) { barHeight.toDp() } else statusTop + TopBarHeight
    // 讀誦 reads full-screen: the text starts under the clock and the bars, called up, float over it.
    val contentTop = if (recite) statusTop else barDp
    val barTop by animateDpAsState(if (bars) barDp else statusTop, label = "bars")

    ReaderTheme(settings.paper, settings.ink, settings.font) {
        // 讀誦 keeps the screen on. Counted per page, not set on the view: going on to the next piece, the page
        // left is let go after the new one has come, and setting the view's flag off then turned it off for both.
        Box(Modifier.fillMaxSize().background(Lotus.colors.paper).then(if (recite) Modifier.keepScreenOn() else Modifier)) {
            val ready = state as? ReaderState.Ready
            when (val s = state) {
                ReaderState.Loading -> Loading()
                ReaderState.Missing -> Message(stringResource(R.string.not_found))
                is ReaderState.Ready -> ArticleBody(
                    ready = s,
                    settings = shown,
                    recite = recite,
                    finding = finding && !recite,
                    onFindClose = { finding = false },
                    onFontStep = { step ->
                        val size = (shown.fontSize + step)
                        if (recite) vm.setReciteSize(size) else vm.setFontSize(size)
                        said = "$sizeSaid ${size.coerceIn(ReaderSettings.MIN_FONT, if (recite) ReaderSettings.MAX_RECITE else ReaderSettings.MAX_FONT)}"
                    },
                    onTop = { top = it },
                    footer = {
                        if (recite) {
                            ReciteFooter(
                                s.article, shown.margin, recited, counted, counting,
                                onCount = vm::countOnce,
                                onOpenArticle = onOpenArticle,
                                onNext = { onRecite(it, true) },
                            )
                        } else {
                            ArticleFooter(s.article, shown.margin, onOpenArticle)
                        }
                    },
                    notes = notes,
                    contentTop = contentTop,
                    barTop = barTop,
                    readFromHere = readFromHere,
                    onToggleBars = { bars = !bars },
                    onPosition = vm::savePosition,
                    onOpenArticle = onOpenArticle,
                    onAsk = onAsk,
                    onSaveNote = vm::saveNote,
                    onMark = vm::mark,
                    onDeleteNote = vm::deleteNote,
                    onSaid = { said = it },
                    paused = paused,
                    rate = settings.speakRate,
                    onRate = vm::setSpeakRate,
                )
            }
            // The status bar keeps a strip of paper under it, so text never runs under the clock.
            Box(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(Lotus.colors.paper))
            AnimatedVisibility(
                visible = bars,
                enter = fadeIn() + slideInVertically { -it },
                exit = fadeOut() + slideOutVertically { -it },
            ) {
                TopBar(
                    // The article's own title, which opens the book's 目錄 without leaving the page.
                    title = ready?.article?.title?.let { script(it) }.orEmpty(),
                    onBack = onBack,
                    onTitle = if (ready == null) null else ({ showContents = true }),
                    modifier = Modifier.background(Lotus.colors.paper).onSizeChanged { barHeight = it.height },
                ) {
                    if (recite) {
                        TipIconButton(LotusIcons.Book, stringResource(R.string.reader_recite_end), onClick = { onRecite(articleId, false) })
                    } else {
                        if (ready != null) {
                            TipIconButton(
                                if (readingHere) LotusIcons.StopFilled else LotusIcons.Volume,
                                stringResource(if (readingHere) R.string.chat_stop_reading else R.string.reader_read_all),
                                onClick = { if (readingHere) readAloud.stop() else readFromHere++ },
                            )
                        }
                    }
                    if (ready != null) {
                        val marked = top in bookmarks
                        TipIconButton(
                            if (marked) LotusIcons.BookmarkFilled else LotusIcons.Bookmark,
                            stringResource(if (marked) R.string.reader_bookmark_remove else R.string.reader_bookmark_add),
                            onClick = {
                                vm.toggleBookmark(top)
                                said = if (marked) bookmarkRemoved else bookmarkAdded
                            },
                        )
                    }
                    TipIconButton(LotusIcons.Typography, stringResource(R.string.reader_settings), onClick = { showSettings = true })
                }
            }
            if (!finding) ReaderWord(said) { said = null }
        }

        if (showSettings) {
            ReaderSettingsSheet(
                // What the page is actually set in, so a citation opened 對照 shows 對照 ticked.
                settings = shown,
                recite = recite,
                paired = hasTrans,
                onMode = { mode ->
                    pairHere = false
                    vm.setMode(mode)
                },
                onFontSize = if (recite) vm::setReciteSize else vm::setFontSize,
                onLineSpacing = vm::setLineSpacing,
                onPaper = vm::setPaper,
                onMargin = vm::setMargin,
                onFont = vm::setFont,
                onInk = vm::setInk,
                onRecite = if (recite || state !is ReaderState.Ready) null else ({ showSettings = false; onRecite(articleId, true) }),
                onDismiss = { showSettings = false },
            )
        }
        // The 目錄's filter reads 繁體 and 簡體 as one; the table is loaded once for the page.
        val app = LocalAppContainer.current
        val contentsFold by produceState(ScriptFold { it }, app) {
            val table = runCatching { app.script.toSimplified() }.getOrNull()
            if (table != null) value = ScriptFold { table.convert(it) }
        }
        val article = (state as? ReaderState.Ready)?.article
        if (showContents && article != null) {
            ContentsSheet(
                entries = contents,
                currentId = article.id,
                marked = remember(bookBookmarks) { bookBookmarks.map { it.articleId }.toSet() },
                fold = contentsFold.fold,
                onOpen = { id ->
                    showContents = false
                    if (id != article.id) {
                        if (recite) onRecite(id, true) else onOpenArticle(id)
                    }
                },
                onOpenAt = { id, paragraph ->
                    showContents = false
                    if (recite) onRecite(id, true) else onOpenPassage(id, paragraph)
                },
                onFind = {
                    showContents = false
                    finding = true
                },
                onMarks = if (bookNotes.isEmpty() && bookBookmarks.isEmpty()) null else ({
                    showContents = false
                    showMarks = true
                }),
                onDismiss = { showContents = false },
            )
        }
        if (showMarks && article != null) {
            BookNotesSheet(
                book = article.book,
                titles = contents.associate { it.id to it.title },
                notes = bookNotes,
                bookmarks = bookBookmarks,
                onOpenBookmark = { b ->
                    showMarks = false
                    onOpenPassage(b.articleId, b.paragraph)
                },
                onRemoveBookmark = vm::removeBookmark,
                onOpen = { n ->
                    showMarks = false
                    n.refArticle?.let { onOpenPassage(it, n.refParagraph ?: 0) }
                },
                onDismiss = { showMarks = false },
            )
        }
    }
}

/** The bar a reading page wears, before it is measured: `TopBar`'s own least height. */
private val TopBarHeight = 64.dp

fun ReadingMode.label(): Int = when (this) {
    ReadingMode.Original -> R.string.reader_mode_original
    ReadingMode.Paired -> R.string.reader_mode_paired
    ReadingMode.Translation -> R.string.reader_mode_translation
}

@OptIn(FlowPreview::class, ExperimentalMaterial3Api::class)
@Composable
private fun ArticleBody(
    ready: ReaderState.Ready,
    settings: ReaderSettings,
    recite: Boolean,
    /** Whether the find bar is up, and what closes it. */
    finding: Boolean,
    onFindClose: () -> Unit,
    /** Two fingers on the page: one step larger or smaller. */
    onFontStep: (Int) -> Unit,
    onTop: (Int) -> Unit,
    footer: @Composable () -> Unit,
    notes: Map<Int, List<Record>>,
    contentTop: Dp,
    barTop: Dp,
    readFromHere: Int,
    onToggleBars: () -> Unit,
    onPosition: (paragraph: Int, offset: Int) -> Unit,
    onOpenArticle: (String) -> Unit,
    onAsk: (Quote, Agent) -> Unit,
    onSaveNote: (NoteTarget, Record?, String, () -> Unit) -> Unit,
    onMark: (Span, String) -> Unit,
    onDeleteNote: (Record, () -> Unit) -> Unit,
    onSaid: (String) -> Unit,
    paused: Boolean,
    rate: Float,
    onRate: (Float) -> Unit,
) {
    val article = ready.article
    val paragraphs = article.paragraphs
    val list: LazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (ready.startParagraph == 0 && ready.startOffset == 0) 0
        else ready.startParagraph + HEADER_ITEMS,
        initialFirstVisibleItemScrollOffset = ready.startOffset,
    )
    val savePosition by rememberUpdatedState(onPosition)
    val lastIndex = paragraphs.lastIndex

    fun currentPosition(): Pair<Int, Int> {
        val item = list.firstVisibleItemIndex
        return if (item < HEADER_ITEMS) 0 to 0
        else (item - HEADER_ITEMS).coerceAtMost(lastIndex) to list.firstVisibleItemScrollOffset
    }

    LaunchedEffect(list) {
        snapshotFlow { currentPosition() }
            .distinctUntilChanged()
            .debounce(600)
            .collect { (p, o) -> savePosition(p, o) }
    }
    DisposableEffect(list) {
        onDispose { currentPosition().let { (p, o) -> savePosition(p, o) } }
    }
    val tellTop by rememberUpdatedState(onTop)
    LaunchedEffect(list) {
        snapshotFlow { currentPosition().first }.distinctUntilChanged().collect { tellTop(it) }
    }

    // The progress line follows characters, not paragraphs: one long letter is not one short verse.
    // It counts only what this mode shows, so 原文 alone is not read as half an article.
    val length = remember(paragraphs, settings.mode) { ReadingLength.of(paragraphs, settings.mode) }
    var highlight by remember { mutableStateOf(ready.highlight) }
    LaunchedEffect(ready.highlight) {
        if (ready.highlight != null) {
            delay(2_400)
            highlight = null
        }
    }

    // The selection works on the text as shown; what is kept, asked and read aloud is the source text.
    val script = LocalScript.current
    // A turn of the phone builds the page afresh: what was picked is picked up again with it, so a
    // passage held while turning the phone to read it wider is still held when it comes back.
    val keptSpan = rememberSaveable(article.id) { mutableStateOf<IntArray?>(null) }
    val selector = remember(article, script) {
        Selector { i, layer -> paragraphs.getOrNull(i)?.layerText(layer)?.let { script(it) } }
            .apply { span = keptSpan.value?.let(::spanOf) }
    }
    LaunchedEffect(selector) {
        snapshotFlow { selector.span }.collect { s -> keptSpan.value = s?.let(::intsOf) }
    }
    fun mapped(span: Span, toDisplay: Boolean): Span {
        fun move(at: Spot): Spot {
            val source = paragraphs.getOrNull(at.paragraph)?.layerText(span.layer) ?: return at
            val map = ScriptOffsets(source) { script(it) }
            return Spot(at.paragraph, if (toDisplay) map.toDisplay(at.offset) else map.toSource(at.offset))
        }
        return Span(span.layer, move(span.from), move(span.to))
    }
    val marks = remember(notes, article, script) {
        notes.values.flatten().mapNotNull { r -> locate(r, paragraphs)?.let { Marked(r, mapped(it, toDisplay = true)) } }
    }
    // The book's 註釋 marked where their terms stand, in the text that is shown.
    val footnotes = remember(article, script, settings.mode) {
        paragraphs.associate { p ->
            val layer = if (settings.mode == ReadingMode.Translation && p.trans != null) Layer.Trans else Layer.Orig
            val shown = p.layerText(layer)?.let { script(it) }.orEmpty()
            p.index to p.notes.mapNotNull { n ->
                val term = script(n.term)
                val at = shown.indexOf(term).takeIf { term.isNotEmpty() && it >= 0 } ?: return@mapNotNull null
                Footnote(layer, at until at + term.length, term, script(n.body))
            }
        }
    }
    SideEffect {
        selector.marks = marks
        // Which 劃線 the selection is follows the marks themselves: one deleted is no longer picked,
        // and a selection that came back with the page finds its 劃線 again.
        selector.picked = selector.span?.let { s -> marks.firstOrNull { it.span == s } }
        selector.footnotes = footnotes
        selector.onPlainTap = onToggleBars
    }
    // A change of mode moves the words, so what was picked is no longer the same place; the mode the
    // page opened in is not a change, or a turn of the phone would drop what it had just picked up.
    var seenMode by remember { mutableStateOf(settings.mode) }
    LaunchedEffect(settings.mode) {
        if (settings.mode != seenMode) {
            seenMode = settings.mode
            selector.clear()
        }
    }
    BackHandler(enabled = selector.span != null || selector.footnote != null) {
        selector.clear()
        selector.footnote = null
    }

    var selected by remember { mutableStateOf<Paragraph?>(null) }
    var poster by remember { mutableStateOf<Poster?>(null) }
    /** What is being annotated, and the note being edited (null for a new one). */
    var writing by remember { mutableStateOf<Pair<NoteTarget, Record?>?>(null) }
    var removing by remember { mutableStateOf<Record?>(null) }
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val container = LocalAppContainer.current
    val speaker = container.speaker
    val speaking by speaker.speaking.collectAsStateWithLifecycle()
    val savedText = stringResource(R.string.reader_note_saved)
    val deletedText = stringResource(R.string.reader_note_deleted)
    val copiedText = stringResource(R.string.copied)
    val asker = container.agents.forCollection(article.book.collectionId)
    // Copies and shares are in the lettering the reader chose to see.
    val citation = "——${script(article.book.title)}·${script(article.title)}"
    val readingId = "reader:" + article.id
    // A selection read aloud ends with the page; a whole-article reading is ReadAloud's to end.
    DisposableEffect(speaker) { onDispose { if (speaker.speaking.value == readingId) speaker.stop() } }

    // Reading the whole article aloud: from the first paragraph on the page, the sentence being read shown and kept in view.
    val readAloud = container.readAloud
    val session by readAloud.session.collectAsStateWithLifecycle()
    val sentence by readAloud.sentence.collectAsStateWithLifecycle()
    val sleepAt by readAloud.sleepAt.collectAsStateWithLifecycle()
    val readingHere = session?.articleId == article.id
    var page by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current
    /** The top of the text in view, in window terms: under the bars, or under the status bar when they are hidden. */
    fun viewTop(): Float = page?.takeIf { it.isAttached }?.localToWindow(Offset(0f, with(density) { barTop.toPx() }))?.y ?: 0f
    LaunchedEffect(readFromHere) {
        if (readFromHere == 0) return@LaunchedEffect
        selector.clear()
        val layer = if (settings.mode == ReadingMode.Translation) Layer.Trans else Layer.Orig
        // From the first sentence on the page, not the start of its paragraph: some articles are one long paragraph.
        val box = page
        val top = box?.takeIf { it.isAttached }?.let { b -> selector.hit(Offset(b.localToWindow(Offset(b.size.width / 2f, 0f)).x, viewTop() + 8f)) }
        val from = top?.let { (l, spot) ->
            val at = mapped(Span(l, spot, spot), toDisplay = false).from
            val p = paragraphs.getOrNull(at.paragraph)
            val read = p?.layerText(layer) ?: p?.orig
            val seen = p?.layerText(l)
            // A vernacular line in view while the original is read (or the other way): the same share of the way in.
            if (l == layer || read == null || seen.isNullOrEmpty()) at
            else Spot(at.paragraph, (at.offset.toLong() * read.length / seen.length).toInt())
        } ?: Spot(currentPosition().first, 0)
        val all = sentencesOf(paragraphs, from.paragraph, layer)
        readAloud.start(article.id, article.nextId, layer, all.dropWhile { it.span.from.paragraph == from.paragraph && it.span.to.offset <= from.offset }.ifEmpty { all })
    }
    var followed by remember { mutableStateOf(false) }
    LaunchedEffect(session?.articleId) {
        val id = session?.articleId
        if (id == article.id) followed = true
        // The reading went on into the next article: the page goes with it.
        else if (id != null && followed) onOpenArticle(id)
    }
    DisposableEffect(readAloud) { onDispose { readAloud.stopIf(article.id) } }
    val readingSpan = sentence?.takeIf { readingHere }?.span?.let { mapped(it, toDisplay = true) }
    SideEffect { selector.reading = readingSpan }
    // The sentence read stays in view: when it nears the foot of the page (or is off it), it is brought up to a third from the top.
    LaunchedEffect(readingSpan) {
        val span = readingSpan ?: return@LaunchedEffect
        var caret = selector.caret(span.from, span.layer)
        if (caret == null) {
            list.scrollToItem(span.from.paragraph + HEADER_ITEMS)
            withFrameNanos { }
            caret = selector.caret(span.from, span.layer) ?: return@LaunchedEffect
        }
        val box = page?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val top = viewTop()
        val bottom = box.localToWindow(Offset(0f, box.size.height.toFloat())).y - with(density) { 96.dp.toPx() }
        if (caret.top < top || caret.bottom > bottom) list.animateScrollBy(caret.top - (top + (bottom - top) / 3))
    }

    // Finding words in this article: what is shown is searched, 繁體 and 簡體 alike, and the place the
    // page is on is brought into view as the reading sentence is.
    var query by rememberSaveable { mutableStateOf("") }
    var findAt by remember { mutableIntStateOf(0) }
    val folder by produceState(ScriptFold { it }, container) {
        val table = runCatching { container.script.toSimplified() }.getOrNull()
        if (table != null) value = ScriptFold { table.convert(it) }
    }
    val shownTexts = remember(paragraphs, script, settings.mode) {
        paragraphs.filter { it.kind != ParagraphKind.Source }.flatMap { p ->
            buildList {
                if (settings.mode != ReadingMode.Translation || p.trans == null) add(Shown(p.index, Layer.Orig, script(p.orig)))
                p.trans?.takeIf { settings.mode != ReadingMode.Original }?.let { add(Shown(p.index, Layer.Trans, script(it))) }
            }
        }
    }
    val matches = remember(shownTexts, query, folder) {
        if (query.isBlank()) emptyList() else findInArticle(shownTexts, query, folder.fold)
    }
    LaunchedEffect(matches) { findAt = 0 }
    SideEffect {
        selector.found = if (finding) matches else emptyList()
        selector.findAt = if (finding) findAt else -1
    }
    val atMatch = matches.getOrNull(findAt).takeIf { finding }
    LaunchedEffect(atMatch) {
        val span = atMatch ?: return@LaunchedEffect
        var caret = selector.caret(span.from, span.layer)
        if (caret == null) {
            list.scrollToItem(span.from.paragraph + HEADER_ITEMS)
            withFrameNanos { }
            caret = selector.caret(span.from, span.layer) ?: return@LaunchedEffect
        }
        val box = page?.takeIf { it.isAttached } ?: return@LaunchedEffect
        val top = viewTop()
        val bottom = box.localToWindow(Offset(0f, box.size.height.toFloat())).y - with(density) { 160.dp.toPx() }
        if (caret.top < top || caret.bottom > bottom) list.animateScrollBy(caret.top - (top + (bottom - top) / 3))
    }

    // 讀誦 turns a page at a time: a tap on the right or left third, or a volume key (down on, up back),
    // keeping the last line in sight so the place is not lost. The middle brings the bars.
    val turnScope = rememberCoroutineScope()
    val toggleBars by rememberUpdatedState(onToggleBars)
    fun turn(forward: Boolean) {
        turnScope.launch {
            val info = list.layoutInfo
            val line = with(density) { (settings.fontSize * settings.lineSpacing).sp.toPx() }
            val room = info.viewportEndOffset - info.viewportStartOffset - with(density) { (contentTop + 96.dp).toPx() } - line
            list.animateScrollBy(room.coerceAtLeast(line) * if (forward) 1f else -1f)
        }
    }
    val volumeKeys = LocalVolumeKeys.current
    DisposableEffect(recite, volumeKeys) {
        val paging: (Boolean) -> Unit = { up -> turn(!up) }
        if (recite) volumeKeys.claimPaging(paging)
        onDispose { volumeKeys.release(paging) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { page = it }
            .pinchFont(onFontStep)
            .then(
                if (!recite) Modifier
                else Modifier.pointerInput(Unit) {
                    detectTapGestures { at ->
                        when {
                            at.x < size.width / 3f -> turn(false)
                            at.x > size.width * 2f / 3f -> turn(true)
                            else -> toggleBars()
                        }
                    }
                },
            ),
    ) {
        // 讀誦 has no selection: a finger there turns pages.
        CompositionLocalProvider(LocalSelector provides selector.takeUnless { recite }) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = contentTop, bottom = 96.dp),
            ) {
                item(key = "header") { ArticleHeader(article, settings) }
                itemsIndexed(paragraphs, key = { _, p -> p.index }) { _, p ->
                    // A topic begins here (論心性 …): its name stands over the paragraph, in the same item, so
                    // opening at the paragraph from the 目錄 brings the name to the top with it.
                    Column {
                        p.subhead?.let { SubheadView(it, settings) }
                        ParagraphView(
                            p = p,
                            settings = settings,
                            highlighted = p.index == highlight,
                            noteCount = if (recite) 0 else notes[p.index]?.count { it.body.isNotBlank() } ?: 0,
                            onNotes = { selector.clear(); selected = p },
                        )
                    }
                }
                item(key = "footer") { footer() }
            }
        }
        SelectionHandles(selector, list)

        val span = selector.span
        val source = remember(span, script) { span?.let { mapped(it, toDisplay = false) } }
        val quote = remember(source) { source?.let { textOf(paragraphs, it) }.orEmpty() }
        val picked = selector.picked
        val actions = if (source == null || quote.isBlank()) emptyList() else buildList {
            if (picked == null) {
                add(SelectionAction(LotusIcons.Highlight, stringResource(R.string.reader_mark)) {
                    onMark(source, quote)
                    selector.clear()
                })
            } else {
                add(SelectionAction(LotusIcons.Highlight, stringResource(R.string.reader_unmark), active = true) {
                    selector.clear()
                    // A bare 劃線 goes at once; one with words written on it is asked about first.
                    if (picked.record.body.isBlank()) onDeleteNote(picked.record) {} else removing = picked.record
                })
            }
            val hasWords = picked?.record?.body?.isNotBlank() == true
            add(SelectionAction(LotusIcons.FilePencil, stringResource(if (hasWords) R.string.reader_note_edit else R.string.reader_write_note)) {
                writing = NoteTarget(source.from.paragraph, quote, source) to picked?.record
                selector.clear()
            })
            if (asker != null) {
                add(SelectionAction(LotusIcons.Messages, stringResource(R.string.reader_ask)) {
                    selector.clear()
                    onAsk(Quote(article.id, article.sourceRef, source.from.paragraph, article.title, quote), asker.agent)
                })
            }
            val reading = speaking == readingId
            add(SelectionAction(if (reading) LotusIcons.StopFilled else LotusIcons.Volume, stringResource(if (reading) R.string.chat_stop_reading else R.string.chat_read_aloud)) {
                speaker.toggle(readingId, quote)
            })
            add(SelectionAction(LotusIcons.Copy, stringResource(R.string.copy)) {
                scope.launch {
                    clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(article.title, "${script(quote)}\n$citation")))
                    onSaid(copiedText)
                }
                selector.clear()
            })
            // A poster of the sentence, its QR code leading back to this paragraph; its words are offered there too.
            add(SelectionAction(LotusIcons.Share, stringResource(R.string.share)) {
                poster = passagePoster(article.id, source.from.paragraph, article.book.collectionId, script(quote), script(article.book.title), script(article.title))
                selector.clear()
            })
        }
        SelectionBar(visible = actions.isNotEmpty() && !finding, actions = actions)
        FootnoteCard(selector.footnote) { selector.footnote = null }
        if (actions.isEmpty() && selector.footnote == null && !finding) {
            ReadingBar(
                visible = readingHere,
                paused = paused,
                rate = rate,
                sleepAt = sleepAt,
                onPlay = { if (paused) readAloud.resume() else readAloud.pause() },
                // The engine takes a pace only for what it is given next, and the whole article was
                // given at once: so the pace is kept, and the reading taken up again at it from here.
                onRate = { r ->
                    onRate(r)
                    readAloud.setRate(r)
                },
                onStop = readAloud::stop,
                onSleep = { readAloud.cycleSleep(System.currentTimeMillis()) },
            )
        }
        if (finding) {
            FindBar(
                query = query,
                onQuery = { query = it },
                count = matches.size,
                at = findAt,
                onStep = { forward ->
                    if (matches.isNotEmpty()) {
                        findAt = (findAt + if (forward) 1 else -1).let { (it + matches.size) % matches.size }
                    }
                },
                onClose = {
                    query = ""
                    onFindClose()
                },
            )
            BackHandler(enabled = true) {
                query = ""
                onFindClose()
            }
        }
        ProgressLine(list, length, Modifier.padding(top = barTop))
    }

    selected?.let { p ->
        ParagraphSheet(
            article,
            p,
            notes = notes[p.index].orEmpty().filter { it.body.isNotBlank() },
            asker = asker,
            onAsk = {
                selected = null
                // The question carries the source text, never the display conversion, so citations stay checkable.
                val quote = Quote(article.id, article.sourceRef, p.index, article.title, p.orig)
                asker?.let { onAsk(quote, it.agent) }
            },
            onWrite = { existing ->
                selected = null
                writing = NoteTarget(p.index, existing?.refQuote ?: p.orig) to existing
            },
            onRemove = { note ->
                selected = null
                removing = note
            },
            onShare = { words ->
                selected = null
                poster = passagePoster(article.id, p.index, article.book.collectionId, script(words), script(article.book.title), script(article.title))
            },
            onDismiss = { selected = null },
        )
    }
    poster?.let { PosterSheet(it, onDismiss = { poster = null }) }

    writing?.let { (target, existing) ->
        NoteDialog(
            excerpt = target.quote,
            initial = existing?.body.orEmpty(),
            onSave = { text ->
                onSaveNote(target, existing, text) {
                    writing = null
                    onSaid(savedText)
                }
            },
            onDismiss = { writing = null },
        )
    }
    removing?.let { note ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text(stringResource(R.string.reader_note_delete_title)) },
            text = { Text(note.body, maxLines = 6) },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteNote(note) {
                        removing = null
                        onSaid(deletedText)
                    }
                }) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun NoteDialog(excerpt: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    val script = LocalScript.current
    var text by remember { mutableStateOf(initial) }
    var saving by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.reader_note_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    script(excerpt),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = LocalReadingFace.current,
                    color = Lotus.colors.inkSoft,
                    maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(5_000) },
                    placeholder = { Text(stringResource(R.string.reader_note_hint)) },
                    minLines = 4,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { saving = true; onSave(text) },
                enabled = text.isNotBlank() && !saving,
            ) { Text(stringResource(R.string.item_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/**
 * An article opens as a chapter of a printed book does: the book's name small above, the title
 * centred, a small lotus under it, then the 導讀 in a quieter voice. No boxes.
 */
@Composable
private fun ArticleHeader(article: Article, settings: ReaderSettings) {
    val script = LocalScript.current
    val size = settings.fontSize
    Column(
        Modifier.textColumn().padding(start = settings.margin.dp.dp, end = settings.margin.dp.dp, top = 28.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            script(article.book.title),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.2.em),
            color = Lotus.colors.inkFaint,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Text(
            script(article.title),
            fontFamily = LocalReadingFace.current,
            fontWeight = FontWeight.SemiBold,
            fontSize = (size * 1.4f).sp,
            lineHeight = (size * 1.4f * 1.45f).sp,
            letterSpacing = 0.06.em,
            textAlign = TextAlign.Center,
            color = LocalReadingInks.current.ink,
        )
        if (article.translator.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(script(article.translator), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        Ornament(R.drawable.ornament_title, height = 14.dp)
        if (article.summary.isNotBlank()) {
            Spacer(Modifier.height(20.dp))
            Text(
                script(article.summary),
                fontFamily = LocalReadingFace.current,
                fontSize = (size * 0.86f).sp,
                lineHeight = (size * 0.86f * 1.7f).sp,
                color = LocalReadingInks.current.trans,
                style = TextStyle(lineBreak = ReadingBreak),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** The text keeps to a column a book could hold, even on a tablet; its side margin is the reader's (`ReaderMargin`). */
private val TextWidth = 640.dp

private fun Modifier.textColumn(): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = TextWidth)

/** A small line ornament, drawn in ink and tinted with the page, so it reads on white, paper and dark alike. */
@Composable
private fun Ornament(@DrawableRes id: Int, height: Dp, modifier: Modifier = Modifier) {
    Image(
        painterResource(id),
        contentDescription = null,
        colorFilter = ColorFilter.tint(Lotus.colors.inkFaint),
        contentScale = ContentScale.FillHeight,
        modifier = modifier.height(height),
    )
}

/** A topic's name inside a long article, set as a heading in the article is: centred, with a line's room above it. */
@Composable
private fun SubheadView(title: String, settings: ReaderSettings) {
    val size = settings.fontSize.sp
    val density = LocalDensity.current
    Text(
        LocalScript.current(title),
        style = TextStyle(
            fontFamily = LocalReadingFace.current,
            fontSize = size * 1.05f,
            letterSpacing = 0.08.em,
            fontWeight = FontWeight.SemiBold,
            color = LocalReadingInks.current.ink,
            lineBreak = HeadingBreak,
        ),
        textAlign = TextAlign.Center,
        modifier = Modifier
            .textColumn()
            .semantics { heading() }
            .padding(horizontal = settings.margin.dp.dp)
            .padding(top = with(density) { (size * 1.2f).toDp() }, bottom = with(density) { (size * 0.2f).toDp() }),
    )
}

@Composable
private fun ParagraphView(p: Paragraph, settings: ReaderSettings, highlighted: Boolean, noteCount: Int, onNotes: () -> Unit) {
    val script = LocalScript.current
    val selector = LocalSelector.current
    val bg by animateColorAsState(
        if (highlighted) Lotus.colors.accentSoft else Color.Transparent,
        animationSpec = tween(600),
        label = "highlight",
    )
    val size = settings.fontSize.sp
    val inks = LocalReadingInks.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    // A little air between characters, as Chinese is set in print; the line spacing is the reader's,
    // and the breaking is a printed book's (禁則處理), so no 。or 」 ever begins a line.
    val origStyle = TextStyle(
        fontFamily = LocalReadingFace.current,
        fontSize = size,
        lineHeight = size * settings.lineSpacing,
        letterSpacing = 0.03.em,
        color = inks.ink,
        lineBreak = ReadingBreak,
    )
    val transStyle = origStyle.copy(
        fontSize = size * 0.9f,
        lineHeight = size * 0.9f * settings.lineSpacing,
        color = inks.trans,
    )
    val showOrig = settings.mode != ReadingMode.Translation || p.trans == null
    val showTrans = p.trans != null && settings.mode != ReadingMode.Original
    // 繁簡 conversion is work: a paragraph is converted when it or the script changes, not on every
    // recomposition (the highlight's fade alone would redo it sixty times).
    val orig = remember(p, script) { script(p.orig) }
    val trans = remember(p, script) { script(p.trans.orEmpty()) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    Column(
        Modifier
            .textColumn()
            .background(bg)
            .onGloballyPositioned { coords = it }
            .then(
                if (selector == null || p.kind == ParagraphKind.Source) Modifier
                else Modifier.selectable(selector, haptics) { coords },
            )
            // Paragraphs stand apart by a little under half a line, as in a printed page; in sp, so the
            // gaps grow with the type when the phone's own font scale is turned up.
            .padding(horizontal = settings.margin.dp.dp, vertical = with(density) { (size * 0.4f).toDp() }),
    ) {
        when (p.kind) {
            // A heading inside an article is centred, with a line's room above it.
            ParagraphKind.Heading -> PieceText(
                orig,
                style = origStyle.copy(fontWeight = FontWeight.SemiBold, fontSize = size * 1.1f, letterSpacing = 0.08.em, lineBreak = HeadingBreak),
                paragraph = p.index, layer = Layer.Orig, base = 0,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = with(density) { (size * 0.9f).toDp() }, bottom = 2.dp),
            )
            // A 偈 is centred and spaced wider, so its lines read as verse.
            ParagraphKind.Verse -> PieceText(
                orig,
                style = origStyle.copy(letterSpacing = 0.12.em, lineBreak = HeadingBreak),
                paragraph = p.index, layer = Layer.Orig, base = 0,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            )
            ParagraphKind.Source -> Text(
                "——" + orig,
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            // 問 is a small square mark in the margin of the question, as a printed 問答 sets it; no box around the words.
            ParagraphKind.Question -> Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(
                    stringResource(R.string.reader_question),
                    style = origStyle.copy(fontSize = size * 0.78f, lineHeight = size * 0.78f, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
                    color = Lotus.colors.inkSoft,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .padding(top = with(density) { (size * ((settings.lineSpacing - 1f) / 2f)).toDp() + 1.dp })
                        .border(1.dp, Lotus.colors.hairline, RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 3.dp),
                )
                Spacer(Modifier.width(10.dp))
                val asked = orig.removePrefix("问：").removePrefix("問：")
                PieceText(asked, style = origStyle.copy(color = Lotus.colors.inkSoft, fontWeight = FontWeight.Medium), paragraph = p.index, layer = Layer.Orig, base = orig.length - asked.length)
            }
            ParagraphKind.Text, ParagraphKind.Answer -> when {
                showOrig && showTrans -> Paired(p.index, orig, trans, origStyle, transStyle)
                showTrans -> Lines(p.index, Layer.Trans, trans, origStyle)
                else -> Lines(p.index, Layer.Orig, orig, origStyle)
            }
        }
        // 註釋 whose terms are not in the text shown keep the list under the passage.
        val inline = selector?.footnotes?.get(p.index).orEmpty().map { it.term }.toSet()
        val loose = p.notes.filter { script(it.term) !in inline }
        if (loose.isNotEmpty() && showTrans) Notes(loose, transStyle, script)
        if (!p.source.isNullOrBlank()) {
            Text(
                "——" + script(p.source),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        if (noteCount > 0) {
            Row(
                Modifier
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(role = Role.Button, onClick = onNotes)
                    .background(Lotus.colors.gold.copy(alpha = 0.12f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(LotusIcons.FilePencil, null, tint = Lotus.colors.gold, modifier = Modifier.padding(0.dp))
                Text(stringResource(R.string.reader_notes_count, noteCount), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.gold)
            }
        }
    }
}

/**
 * Original with its vernacular. When the source pairs them line for line, each
 * translation sits directly under its sentence; otherwise the translation follows
 * the whole passage.
 */
@Composable
private fun Paired(paragraph: Int, orig: String, trans: String, origStyle: TextStyle, transStyle: TextStyle) {
    val o = orig.split('\n')
    val t = trans.split('\n')
    val gap = with(LocalDensity.current) { (origStyle.fontSize * 0.55f).toDp() }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        if (o.size == t.size) {
            var ob = 0
            var tb = 0
            o.indices.forEach { i ->
                Lines(paragraph, Layer.Orig, o[i], origStyle, base = ob)
                Translation { Lines(paragraph, Layer.Trans, t[i], transStyle, base = tb) }
                ob += o[i].length + 1
                tb += t[i].length + 1
            }
        } else {
            Lines(paragraph, Layer.Orig, orig, origStyle)
            Translation { Lines(paragraph, Layer.Trans, trans, transStyle) }
        }
    }
}

@Composable
private fun Translation(content: @Composable () -> Unit) {
    Box(
        Modifier
            .padding(bottom = 6.dp)
            .drawLeftRule(Lotus.colors.hairline)
            .padding(start = 14.dp),
    ) { content() }
}

/**
 * Lines of one passage, each indented two characters as in printed Chinese and set to both edges, as
 * full-width characters are meant to be. [base] is where [text] starts in the paragraph.
 */
@Composable
private fun Lines(paragraph: Int, layer: Layer, text: String, style: TextStyle, base: Int = 0) {
    val gap = with(LocalDensity.current) { (style.fontSize * 0.55f).toDp() }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        var at = base
        text.split('\n').forEach { line ->
            PieceText(
                line,
                style = style.copy(textIndent = TextIndent(firstLine = 2.em)),
                paragraph = paragraph,
                layer = layer,
                base = at,
                textAlign = TextAlign.Justify,
            )
            at += line.length + 1
        }
    }
}

@Composable
private fun Notes(notes: List<org.foyue.lotus.corpus.Note>, style: TextStyle, script: ScriptDisplay) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 6.dp)) {
        Text(
            "${stringResource(R.string.reader_notes)} · " + notes.joinToString("、") { script(it.term) },
            style = MaterialTheme.typography.labelMedium,
            color = Lotus.colors.gold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { open = !open }
                .padding(vertical = 4.dp, horizontal = 2.dp),
        )
        if (open) {
            notes.forEach { n ->
                Text(
                    "${n.n}. ${script(n.term)}：${script(n.body)}",
                    style = style.copy(fontSize = style.fontSize * 0.92f, lineHeight = style.lineHeight * 0.92f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

/**
 * The end of an article: a small lotus on a cloud closes the text, as a 尾花 ends a printed
 * chapter, then the next article by name, to read on with one tap, and the previous one quietly beneath it.
 */
@Composable
private fun ArticleFooter(article: Article, margin: ReaderMargin, onOpenArticle: (String) -> Unit) {
    val script = LocalScript.current
    val corpus = LocalAppContainer.current.corpus
    val nextTitle by produceState<String?>(null, article.nextId) {
        value = article.nextId?.let { id -> corpus.titles(listOf(id))[id]?.first }
    }
    Column(
        Modifier.textColumn().padding(start = margin.dp.dp, end = margin.dp.dp, top = 40.dp, bottom = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Ornament(R.drawable.ornament_end, height = 30.dp)
        Spacer(Modifier.height(40.dp))
        Hairline()
        article.nextId?.let { id ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button) { onOpenArticle(id) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.reader_next), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint)
                    Text(
                        nextTitle?.let { script(it) }.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = LocalReadingFace.current,
                        color = Lotus.colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint)
            }
        }
        article.previousId?.let { id ->
            TextButton(onClick = { onOpenArticle(id) }, modifier = Modifier.align(Alignment.Start).padding(top = 4.dp)) {
                Icon(LotusIcons.ChevronLeft, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.reader_previous), color = Lotus.colors.inkSoft)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ParagraphSheet(
    article: Article,
    p: Paragraph,
    notes: List<Record>,
    asker: AgentInfo?,
    onAsk: () -> Unit,
    onWrite: (Record?) -> Unit,
    onRemove: (Record) -> Unit,
    /** The paragraph's words, as they stand, for a poster. */
    onShare: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val script = LocalScript.current
    // Copies and shares are in the lettering the reader chose to see.
    val citation = "——${script(article.book.title)}·${script(article.title)}"
    val copied = stringResource(R.string.copied)
    var notice by remember { mutableStateOf<String?>(null) }

    fun copy(text: String) {
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(article.title, "${script(text)}\n$citation")))
            notice = copied
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                script(p.orig.take(80)) + if (p.orig.length > 80) "…" else "",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = LocalReadingFace.current,
                color = Lotus.colors.inkSoft,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            // One row of actions, as in Muse's sheets: asking first, then a note, copying and sharing.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (asker != null) {
                    SheetAction(LotusIcons.Messages, stringResource(R.string.reader_ask), primary = true, onClick = onAsk)
                }
                SheetAction(LotusIcons.FilePencil, stringResource(R.string.reader_write_note)) { onWrite(null) }
                SheetAction(LotusIcons.Copy, stringResource(R.string.copy)) { copy(p.orig.ifBlank { p.trans.orEmpty() }) }
                if (p.trans != null && p.orig.isNotBlank()) {
                    SheetAction(LotusIcons.Copy, stringResource(R.string.reader_copy_translation)) { copy(p.trans) }
                }
                SheetAction(LotusIcons.Share, stringResource(R.string.share)) {
                    // A few passages are in the 白話 column alone; sharing must send the words that
                    // are there, not an empty line with a citation under it.
                    onShare(p.orig.ifBlank { p.trans.orEmpty() })
                }
            }
            if (asker != null) {
                Text(
                    asker.hint.text(),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
            }
            if (notes.isNotEmpty()) Hairline(Modifier.padding(horizontal = 24.dp, vertical = 12.dp))
            val itemColors = ListItemDefaults.colors(containerColor = Color.Transparent)
            notes.forEach { n ->
                ListItem(
                    headlineContent = { Text(n.body, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                    leadingContent = { Icon(LotusIcons.FilePencil, null, tint = Lotus.colors.gold) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { onWrite(n) }) { Icon(LotusIcons.Pencil, stringResource(R.string.reader_note_edit)) }
                            IconButton(onClick = { onRemove(n) }) { Icon(LotusIcons.Trash, stringResource(R.string.delete)) }
                        }
                    },
                    colors = itemColors,
                )
            }
            notice?.let {
                Text(it, color = Lotus.colors.accent, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
        }
    }
}

/** One action in a sheet's row: a round button with its name under it, 64dp wide to touch. */
@Composable
private fun RowScope.SheetAction(icon: ImageVector, label: String, primary: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (primary) Lotus.colors.accent else MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (primary) Lotus.colors.paper else Lotus.colors.ink, modifier = Modifier.size(22.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkSoft, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderSettingsSheet(
    settings: ReaderSettings,
    /** In 讀誦 the size shown and set is 讀誦's own, which is held further off than a page read close. */
    recite: Boolean,
    /** Whether this article has a 白話 at all: with none there is nothing to choose. */
    paired: Boolean,
    onMode: (ReadingMode) -> Unit,
    onFontSize: (Int) -> Unit,
    onLineSpacing: (Float) -> Unit,
    onPaper: (ReaderPaper) -> Unit,
    onMargin: (ReaderMargin) -> Unit,
    onFont: (ReaderFont) -> Unit,
    onInk: (ReaderInk) -> Unit,
    /** Opens this article for 讀誦; null where it is open so already. */
    onRecite: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val size = if (recite) settings.reciteSize else settings.fontSize
    val most = if (recite) ReaderSettings.MAX_RECITE else ReaderSettings.MAX_FONT
    val kai = ReadingFaces.kaiOnPhone
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.reader_settings), style = MaterialTheme.typography.titleLarge)
            if (onRecite != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button, onClick = onRecite)
                        .heightIn(min = 56.dp)
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Icon(LotusIcons.Book, null, tint = Lotus.colors.ink)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.reader_recite), style = MaterialTheme.typography.bodyLarge)
                        Text(stringResource(R.string.reader_recite_line), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                    }
                    Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint)
                }
            }
            // Which text is on the page, beside which letters it is written in: both belong here, and
            // the bar above is then all icons, with the article's own title the room to be read.
            if (paired && !recite) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.reader_mode))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReadingMode.entries.forEach { m -> Choice(stringResource(m.label()), settings.mode == m) { onMode(m) } }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.reader_font_size))
                    // Two fingers do the same on the page itself, which is where one notices the size.
                    Text(stringResource(R.string.reader_font_size_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
                FilledTonalIconButton(
                    onClick = { onFontSize(size - 1) },
                    enabled = size > ReaderSettings.MIN_FONT,
                ) { Icon(LotusIcons.Minus, stringResource(R.string.reader_smaller)) }
                Text("$size", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(48.dp), textAlign = TextAlign.Center)
                FilledTonalIconButton(
                    onClick = { onFontSize(size + 1) },
                    enabled = size < most,
                ) { Icon(LotusIcons.Plus, stringResource(R.string.reader_larger)) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reader_font))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderFont.entries.forEach { f ->
                        val label = when (f) {
                            ReaderFont.Song -> R.string.reader_font_song
                            ReaderFont.Sans -> R.string.reader_font_sans
                            ReaderFont.Kai -> R.string.reader_font_kai
                        }
                        // 楷 is only offered where the phone carries one: better said than quietly set in 宋.
                        Choice(
                            stringResource(label),
                            settings.font == f,
                            enabled = f != ReaderFont.Kai || kai,
                        ) { onFont(f) }
                    }
                }
                if (!kai) {
                    Text(stringResource(R.string.reader_font_kai_missing), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reader_ink))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderInk.entries.forEach { i ->
                        val label = when (i) {
                            ReaderInk.Ink -> R.string.reader_ink_normal
                            ReaderInk.Soft -> R.string.reader_ink_soft
                            ReaderInk.Sepia -> R.string.reader_ink_sepia
                        }
                        Choice(stringResource(label), settings.ink == i) { onInk(i) }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reader_paper))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderPaper.entries.forEach { p ->
                        val label = when (p) {
                            ReaderPaper.White -> R.string.reader_paper_white
                            ReaderPaper.Paper -> R.string.reader_paper_warm
                            ReaderPaper.Night -> R.string.reader_paper_night
                        }
                        Choice(stringResource(label), settings.paper == p) { onPaper(p) }
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reader_margin))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderMargin.entries.forEach { m ->
                        val label = when (m) {
                            ReaderMargin.Narrow -> R.string.reader_margin_narrow
                            ReaderMargin.Usual -> R.string.reader_margin_usual
                            ReaderMargin.Wide -> R.string.reader_margin_wide
                        }
                        Choice(stringResource(label), settings.margin == m) { onMargin(m) }
                    }
                }
            }
            var spacing by remember(settings.lineSpacing) { mutableStateOf(settings.lineSpacing) }
            Column {
                Text(stringResource(R.string.reader_line_spacing))
                Slider(
                    value = spacing,
                    onValueChange = { spacing = it },
                    onValueChangeFinished = { onLineSpacing(spacing) },
                    valueRange = 1.4f..2.2f,
                    steps = 7,
                )
            }
            // The page as it will read: its own ground, its own ink, its own letters.
            Text(
                LocalScript.current(stringResource(R.string.reader_preview_sample)),
                fontFamily = LocalReadingFace.current,
                fontSize = size.sp,
                lineHeight = size.sp * spacing,
                letterSpacing = 0.03.em,
                color = LocalReadingInks.current.ink,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Lotus.colors.paper)
                    .padding(horizontal = settings.margin.dp.dp, vertical = 16.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * How far into the article the page is: a hairline, nothing counted; none when the article fits on
 * the screen. It is measured in characters, so a page through one long letter moves evenly and does
 * not jump as the paragraphs change length.
 */
@Composable
private fun BoxScope.ProgressLine(list: LazyListState, length: ReadingLength, modifier: Modifier = Modifier) {
    val scrolls by remember(list) { derivedStateOf { list.canScrollForward || list.canScrollBackward } }
    if (!scrolls) return
    val progress by remember(list, length) {
        derivedStateOf {
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull()
            val index = list.firstVisibleItemIndex - HEADER_ITEMS
            when {
                first == null -> 0f
                !list.canScrollForward -> 1f
                index < 0 -> 0f
                else -> readingProgress(length, index, list.firstVisibleItemScrollOffset.toFloat() / first.size.coerceAtLeast(1))
            }
        }
    }
    val track = Lotus.colors.hairline
    val fill = Lotus.colors.inkFaint
    Box(
        modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .height(2.dp)
            .drawBehind {
                drawRect(track)
                drawRect(fill, size = Size(size.width * progress, size.height))
            },
    )
}

/** A 註釋 opened from its term, at the foot of the page. */
@Composable
private fun BoxScope.FootnoteCard(note: Footnote?, onClose: () -> Unit) {
    // Kept while it slides away, so the card does not empty as it goes.
    var shown by remember { mutableStateOf(note) }
    if (note != null) shown = note
    AnimatedVisibility(
        visible = note != null,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 16.dp),
    ) {
        val n = shown ?: return@AnimatedVisibility
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            // On the reader's own paper a shadow is not enough to tell the card from the page.
            border = BorderStroke(1.dp, Lotus.colors.hairline),
            shadowElevation = 6.dp,
        ) {
            Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 4.dp, bottom = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${stringResource(R.string.reader_notes)} · ${n.term}",
                        style = MaterialTheme.typography.titleSmall,
                        color = Lotus.colors.gold,
                        modifier = Modifier.weight(1f),
                    )
                    TipIconButton(LotusIcons.Close, stringResource(R.string.close), onClick = onClose)
                }
                Text(
                    n.body,
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = LocalReadingFace.current,
                    color = Lotus.colors.inkSoft,
                    modifier = Modifier
                        .padding(end = 16.dp)
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState())
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
        }
    }
}

/**
 * While an article is read aloud: held where it stands and taken up again, the pace, a sleep timer
 * that steps 15 → 30 → 60 minutes → off, and stop. The phone's voice cannot truly pause, so 繼續
 * begins the sentence it was on again — a line heard twice rather than a line lost.
 */
@Composable
private fun BoxScope.ReadingBar(
    visible: Boolean,
    paused: Boolean,
    rate: Float,
    sleepAt: Long?,
    onPlay: () -> Unit,
    onRate: (Float) -> Unit,
    onStop: () -> Unit,
    onSleep: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(sleepAt) {
        while (sleepAt != null) {
            now = System.currentTimeMillis()
            delay(20_000)
        }
    }
    val left = sleepAt?.let { ((it - now + 59_999) / 60_000).toInt().coerceAtLeast(1) }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, Lotus.colors.hairline),
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TipIconButton(
                    if (paused) LotusIcons.PlayFilled else LotusIcons.PauseFilled,
                    stringResource(if (paused) R.string.reader_read_resume else R.string.reader_read_pause),
                    onClick = onPlay,
                )
                val rateLabel = stringResource(R.string.reader_read_rate)
                Row(
                    Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button, onClickLabel = rateLabel) { onRate(nextRate(rate)) }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        rateText(rate),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (rate == 1f) Lotus.colors.inkSoft else Lotus.colors.ink,
                    )
                }
                TipIconButton(LotusIcons.StopFilled, stringResource(R.string.chat_stop_reading), onClick = onStop)
                val sleepLabel = stringResource(R.string.reader_sleep)
                Row(
                    Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(role = Role.Button, onClickLabel = sleepLabel, onClick = onSleep)
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(LotusIcons.Clock, null, tint = if (left != null) Lotus.colors.ink else Lotus.colors.inkFaint)
                    Text(
                        if (left != null) stringResource(R.string.reader_sleep_left, left) else sleepLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (left != null) Lotus.colors.ink else Lotus.colors.inkSoft,
                    )
                }
            }
        }
    }
}

/**
 * The end of an article in 讀誦: the 尾花, then 回向 (the 回向偈 or 發願文, as after a sitting), 記一遍
 * when this finishes one of the user's own 功課 counted in 遍, and the next article, still for 讀誦.
 * Nothing is counted unless 記一遍 is tapped.
 */
@Composable
private fun ReciteFooter(
    article: Article,
    margin: ReaderMargin,
    practice: String?,
    counted: Boolean,
    counting: Boolean,
    onCount: (String) -> Unit,
    onOpenArticle: (String) -> Unit,
    onNext: (String) -> Unit,
) {
    val script = LocalScript.current
    val corpus = LocalAppContainer.current.corpus
    val nextTitle by produceState<String?>(null, article.nextId) {
        value = article.nextId?.let { id -> corpus.titles(listOf(id))[id]?.first }
    }
    var vow by remember { mutableStateOf(false) }
    Column(
        Modifier.textColumn().padding(start = margin.dp.dp, end = margin.dp.dp, top = 40.dp, bottom = 24.dp).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Ornament(R.drawable.ornament_end, height = 30.dp)
        Spacer(Modifier.height(32.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { vow = true }) { Text(stringResource(R.string.reader_recite_dedicate)) }
            if (practice != null) {
                OutlinedButton(onClick = { onCount(practice) }, enabled = !counted && !counting) {
                    Text(if (counted) stringResource(R.string.reader_recite_counted) else stringResource(R.string.reader_recite_count, script(practice)))
                }
            }
        }
        Spacer(Modifier.height(32.dp))
        Hairline()
        article.nextId?.let { id ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(role = Role.Button) { onNext(id) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.reader_next), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint)
                    Text(
                        nextTitle?.let { script(it) }.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = LocalReadingFace.current,
                        color = Lotus.colors.ink,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint)
            }
        }
    }
    if (vow) VowSheet(onOpenArticle = { vow = false; onOpenArticle(it) }, onDismiss = { vow = false })
}
