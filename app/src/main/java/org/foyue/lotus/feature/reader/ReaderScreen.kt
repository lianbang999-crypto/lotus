package org.foyue.lotus.feature.reader

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import org.foyue.lotus.ui.components.Hairline
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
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
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.AgentInfo
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.corpus.Article
import org.foyue.lotus.corpus.Paragraph
import org.foyue.lotus.corpus.ParagraphKind
import org.foyue.lotus.data.ReaderPaper
import org.foyue.lotus.data.ReaderSettings
import org.foyue.lotus.data.ReadingMode
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.Loading
import org.foyue.lotus.ui.components.Message
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.drawLeftRule
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.text
import org.foyue.lotus.ui.theme.LocalDarkTheme
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/** Item 0 of the list is the article header; paragraph i is item i + 1. */
private const val HEADER_ITEMS = 1

@Composable
fun ReaderScreen(
    articleId: String,
    jumpTo: Int?,
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    onAsk: (Quote, Agent) -> Unit,
) {
    val vm = lotusViewModel(key = "reader-$articleId-$jumpTo") { ReaderViewModel(it, articleId, jumpTo) }
    val state by vm.state.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scriptMode by vm.script.collectAsStateWithLifecycle()
    val notes by vm.notes.collectAsStateWithLifecycle()
    val script = LocalScript.current
    var showSettings by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(paperColor(settings.paper))) {
        val ready = state as? ReaderState.Ready
        TopBar(title = script(ready?.article?.book?.title.orEmpty()), onBack = onBack) {
            if (ready?.article?.hasTrans == true) {
                ModeSwitch(settings.mode, vm::setMode)
            }
            IconButton(onClick = { showSettings = true }) {
                Icon(Icons.Outlined.TextFields, contentDescription = stringResource(R.string.reader_settings))
            }
        }
        when (val s = state) {
            ReaderState.Loading -> Loading()
            ReaderState.Missing -> Message(stringResource(R.string.not_found))
            is ReaderState.Ready -> ArticleBody(
                ready = s,
                settings = settings,
                notes = notes,
                onPosition = vm::savePosition,
                onOpenArticle = onOpenArticle,
                onAsk = onAsk,
                onSaveNote = vm::saveNote,
                onDeleteNote = vm::deleteNote,
            )
        }
    }

    if (showSettings) {
        ReaderSettingsSheet(
            settings = settings,
            script = scriptMode,
            onFontSize = vm::setFontSize,
            onLineSpacing = vm::setLineSpacing,
            onScript = vm::setScript,
            onPaper = vm::setPaper,
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun ModeSwitch(mode: ReadingMode, onMode: (ReadingMode) -> Unit) {
    val modes = listOf(
        ReadingMode.Original to R.string.reader_mode_original,
        ReadingMode.Paired to R.string.reader_mode_paired,
        ReadingMode.Translation to R.string.reader_mode_translation,
    )
    SingleChoiceSegmentedButtonRow(Modifier.padding(end = 4.dp)) {
        modes.forEachIndexed { i, (m, label) ->
            SegmentedButton(
                selected = mode == m,
                onClick = { onMode(m) },
                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = Lotus.colors.accentSoft,
                    activeContentColor = Lotus.colors.ink,
                    inactiveContainerColor = Color.Transparent,
                    inactiveContentColor = Lotus.colors.inkSoft,
                ),
            ) { Text(stringResource(label), style = MaterialTheme.typography.labelMedium) }
        }
    }
}

@OptIn(FlowPreview::class, ExperimentalMaterial3Api::class)
@Composable
private fun ArticleBody(
    ready: ReaderState.Ready,
    settings: ReaderSettings,
    notes: Map<Int, List<Record>>,
    onPosition: (paragraph: Int, offset: Int) -> Unit,
    onOpenArticle: (String) -> Unit,
    onAsk: (Quote, Agent) -> Unit,
    onSaveNote: (Paragraph, Record?, String, () -> Unit) -> Unit,
    onDeleteNote: (Record, () -> Unit) -> Unit,
) {
    val article = ready.article
    val list: LazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (ready.startParagraph == 0 && ready.startOffset == 0) 0
        else ready.startParagraph + HEADER_ITEMS,
        initialFirstVisibleItemScrollOffset = ready.startOffset,
    )
    val savePosition by rememberUpdatedState(onPosition)
    val lastIndex = article.paragraphs.lastIndex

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

    var highlight by remember { mutableStateOf(ready.highlight) }
    LaunchedEffect(ready.highlight) {
        if (ready.highlight != null) {
            delay(2_400)
            highlight = null
        }
    }

    var selected by remember { mutableStateOf<Paragraph?>(null) }
    /** The paragraph being annotated, and the note being edited (null for a new one). */
    var writing by remember { mutableStateOf<Pair<Paragraph, Record?>?>(null) }
    var removing by remember { mutableStateOf<Record?>(null) }
    val context = LocalContext.current
    val savedText = stringResource(R.string.reader_note_saved)
    val deletedText = stringResource(R.string.reader_note_deleted)

    LazyColumn(
        state = list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        item(key = "header") { ArticleHeader(article, settings) }
        itemsIndexed(article.paragraphs, key = { _, p -> p.index }) { _, p ->
            ParagraphView(
                p = p,
                settings = settings,
                highlighted = p.index == highlight,
                noteCount = notes[p.index]?.size ?: 0,
                onClick = { selected = p },
            )
        }
        item(key = "footer") {
            ArticleFooter(article, onOpenArticle)
        }
    }

    val agents = LocalAppContainer.current.agents
    selected?.let { p ->
        val asker = agents.forCollection(article.book.collectionId)
        ParagraphSheet(
            article,
            p,
            notes = notes[p.index].orEmpty(),
            asker = asker,
            onAsk = {
                selected = null
                // The question carries the source text, never the display conversion, so citations stay checkable.
                val quote = Quote(article.id, article.sourceRef, p.index, article.title, p.orig)
                asker?.let { onAsk(quote, it.agent) }
            },
            onWrite = { existing ->
                selected = null
                writing = p to existing
            },
            onRemove = { note ->
                selected = null
                removing = note
            },
            onDismiss = { selected = null },
        )
    }

    writing?.let { (p, existing) ->
        NoteDialog(
            excerpt = p.orig,
            initial = existing?.body.orEmpty(),
            onSave = { text ->
                onSaveNote(p, existing, text) {
                    writing = null
                    Toast.makeText(context, savedText, Toast.LENGTH_SHORT).show()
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
                        Toast.makeText(context, deletedText, Toast.LENGTH_SHORT).show()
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
                    fontFamily = ReadingFont,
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

@Composable
private fun ArticleHeader(article: Article, settings: ReaderSettings) {
    val script = LocalScript.current
    Column(
        Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            script(article.title),
            fontFamily = ReadingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = (settings.fontSize + 5).sp,
            lineHeight = (settings.fontSize + 5).sp * 1.4f,
            color = Lotus.colors.ink,
        )
        if (article.translator.isNotBlank()) {
            Text(script(article.translator), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
        }
        if (article.summary.isNotBlank()) {
            Text(
                script(article.summary),
                style = MaterialTheme.typography.bodyMedium,
                color = Lotus.colors.inkSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(12.dp),
            )
        }
    }
}

@Composable
private fun ParagraphView(p: Paragraph, settings: ReaderSettings, highlighted: Boolean, noteCount: Int, onClick: () -> Unit) {
    val script = LocalScript.current
    val bg by animateColorAsState(
        if (highlighted) Lotus.colors.accentSoft else Color.Transparent,
        animationSpec = tween(600),
        label = "highlight",
    )
    val size = settings.fontSize.sp
    val origStyle = TextStyle(
        fontFamily = ReadingFont,
        fontSize = size,
        lineHeight = size * settings.lineSpacing,
        color = Lotus.colors.ink,
    )
    val transStyle = origStyle.copy(
        fontSize = size * 0.9f,
        lineHeight = size * 0.9f * settings.lineSpacing,
        color = Lotus.colors.transInk,
    )
    val showOrig = settings.mode != ReadingMode.Translation || p.trans == null
    val showTrans = p.trans != null && settings.mode != ReadingMode.Original

    Column(
        Modifier
            .fillMaxWidth()
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 6.dp),
    ) {
        when (p.kind) {
            ParagraphKind.Heading -> Text(
                script(p.orig),
                style = origStyle.copy(fontWeight = FontWeight.SemiBold, fontSize = size * 1.08f),
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
            )
            ParagraphKind.Verse -> Text(
                script(p.orig),
                style = origStyle,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            ParagraphKind.Source -> Text(
                script(p.orig),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            ParagraphKind.Question -> Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(12.dp),
            ) {
                Text(stringResource(R.string.reader_question), style = origStyle.copy(color = Lotus.colors.accent, fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.width(10.dp))
                Text(script(p.orig.removePrefix("问：").removePrefix("問：")), style = origStyle.copy(color = Lotus.colors.inkSoft))
            }
            ParagraphKind.Text, ParagraphKind.Answer -> when {
                showOrig && showTrans -> Paired(script(p.orig), script(p.trans.orEmpty()), origStyle, transStyle)
                showTrans -> Lines(script(p.trans.orEmpty()), origStyle)
                else -> Lines(script(p.orig), origStyle)
            }
        }
        if (p.notes.isNotEmpty() && showTrans) Notes(p, transStyle, script)
        if (!p.source.isNullOrBlank()) {
            Text(
                script(p.source),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        if (noteCount > 0) {
            Row(
                Modifier.padding(top = 6.dp).clip(RoundedCornerShape(6.dp)).background(Lotus.colors.gold.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(Icons.Outlined.EditNote, null, tint = Lotus.colors.gold, modifier = Modifier.padding(0.dp))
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
private fun Paired(orig: String, trans: String, origStyle: TextStyle, transStyle: TextStyle) {
    val o = orig.split('\n')
    val t = trans.split('\n')
    val gap = origStyle.fontSize.value.dp * 0.55f
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        if (o.size == t.size) {
            o.indices.forEach { i ->
                Lines(o[i], origStyle)
                Translation { Lines(t[i], transStyle) }
            }
        } else {
            Lines(orig, origStyle)
            Translation { Lines(trans, transStyle) }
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

/** Lines of one passage, each indented two characters as in printed Chinese. */
@Composable
private fun Lines(text: String, style: TextStyle) {
    Column(verticalArrangement = Arrangement.spacedBy(style.fontSize.value.dp * 0.55f)) {
        text.split('\n').forEach { line ->
            Text(line, style = style.copy(textIndent = TextIndent(firstLine = 2.em)))
        }
    }
}

@Composable
private fun Notes(p: Paragraph, style: TextStyle, script: ScriptDisplay) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.padding(top = 6.dp)) {
        Text(
            "${stringResource(R.string.reader_notes)} · " + p.notes.joinToString("、") { script(it.term) },
            style = MaterialTheme.typography.labelMedium,
            color = Lotus.colors.gold,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable { open = !open }
                .padding(vertical = 4.dp, horizontal = 2.dp),
        )
        if (open) {
            p.notes.forEach { n ->
                Text(
                    "${n.n}. ${script(n.term)}：${script(n.body)}",
                    style = style.copy(fontSize = style.fontSize * 0.92f, lineHeight = style.lineHeight * 0.92f),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ArticleFooter(article: Article, onOpenArticle: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp).navigationBarsPadding(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = { article.previousId?.let(onOpenArticle) },
            enabled = article.previousId != null,
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.reader_previous)) }
        OutlinedButton(
            onClick = { article.nextId?.let(onOpenArticle) },
            enabled = article.nextId != null,
            modifier = Modifier.weight(1f),
        ) { Text(stringResource(R.string.reader_next)) }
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
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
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

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                script(p.orig.take(80)) + if (p.orig.length > 80) "…" else "",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = ReadingFont,
                color = Lotus.colors.inkSoft,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            // One row of actions, as in Muse's sheets: asking first, then a note, copying and sharing.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                if (asker != null) {
                    SheetAction(Icons.Outlined.Forum, stringResource(R.string.reader_ask), primary = true, onClick = onAsk)
                }
                SheetAction(Icons.Outlined.EditNote, stringResource(R.string.reader_write_note)) { onWrite(null) }
                SheetAction(Icons.Outlined.ContentCopy, stringResource(R.string.copy)) { copy(p.orig) }
                if (p.trans != null) {
                    SheetAction(Icons.Outlined.ContentCopy, stringResource(R.string.reader_copy_translation)) { copy(p.trans) }
                }
                SheetAction(Icons.Outlined.Share, stringResource(R.string.share)) {
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "${script(p.orig)}\n$citation")
                    context.startActivity(Intent.createChooser(send, null))
                    onDismiss()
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
                    leadingContent = { Icon(Icons.Outlined.EditNote, null, tint = Lotus.colors.gold) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { onWrite(n) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.reader_note_edit)) }
                            IconButton(onClick = { onRemove(n) }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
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
    script: ScriptMode,
    onFontSize: (Int) -> Unit,
    onLineSpacing: (Float) -> Unit,
    onScript: (ScriptMode) -> Unit,
    onPaper: (ReaderPaper) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.reader_settings), style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.reader_font_size), modifier = Modifier.weight(1f))
                FilledTonalIconButton(
                    onClick = { onFontSize(settings.fontSize - 1) },
                    enabled = settings.fontSize > ReaderSettings.MIN_FONT,
                ) { Icon(Icons.Outlined.Remove, stringResource(R.string.reader_smaller)) }
                Text("${settings.fontSize}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.width(48.dp), textAlign = TextAlign.Center)
                FilledTonalIconButton(
                    onClick = { onFontSize(settings.fontSize + 1) },
                    enabled = settings.fontSize < ReaderSettings.MAX_FONT,
                ) { Icon(Icons.Outlined.Add, stringResource(R.string.reader_larger)) }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reader_script))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ScriptMode.entries.forEach { m -> Choice(stringResource(m.label()), script == m) { onScript(m) } }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reader_paper))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReaderPaper.entries.forEach { p ->
                        Choice(stringResource(if (p == ReaderPaper.White) R.string.reader_paper_white else R.string.reader_paper_warm), settings.paper == p) { onPaper(p) }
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
            Text(
                LocalScript.current(stringResource(R.string.reader_preview_sample)),
                fontFamily = ReadingFont,
                fontSize = settings.fontSize.sp,
                lineHeight = settings.fontSize.sp * spacing,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(paperColor(settings.paper))
                    .padding(16.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** The reading ground: white like the rest of the app, or warm paper (a warm dark in dark mode). */
@Composable
private fun paperColor(paper: ReaderPaper): Color = when (paper) {
    ReaderPaper.White -> MaterialTheme.colorScheme.background
    ReaderPaper.Paper -> if (LocalDarkTheme.current) Color(0xFF1E1B16) else Color(0xFFF7F1E3)
}

fun ScriptMode.label(): Int = when (this) {
    ScriptMode.Source -> R.string.script_source
    ScriptMode.Traditional -> R.string.script_traditional
    ScriptMode.Simplified -> R.string.script_simplified
}
