package org.foyue.lotus.feature.nianfo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import org.foyue.lotus.ui.theme.ReadingFont
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.LocalAppContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.animation.AnimatedVisibility
import org.foyue.lotus.data.Record
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus

/*
 * A day's beans as rows, the same on today's list and on an earlier day's: a tap on the words writes them, a
 * tap on the bean turns it over to the other colour, and 拿掉 takes it out at once, with ↶ for a little while.
 */

/** One bean: its line, or when it was put down; a tap writes, the bean turns over, and it can be taken out. */
@Composable
internal fun BeanRow(
    bean: Record,
    animate: Boolean,
    onWords: () -> Unit,
    onTurn: () -> Unit,
    onRemove: () -> Unit,
    /** Under the bowl, for a bean taken up: on a slip of paper, with its hour over its words. */
    slip: Boolean = false,
) {
    val tones = stageTones()
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (slip) Modifier.drawBehind { paintSlip(tones, size, 0f) }.padding(horizontal = 4.dp, vertical = 2.dp) else Modifier)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TurnableBean(bean.white, animate, onTurn)
        if (slip) {
            // The hour it was put down, and what was said of it, or a brush to say it.
            Column(
                Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onWords).padding(horizontal = 4.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(bean.whenPut(), style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkFaint)
                if (bean.title.isBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StageMark(WritingBrush, size = 18.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.ledger_add_words), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
                    }
                } else {
                    Text(
                        bean.title,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = ReadingFont),
                        color = Lotus.colors.ink,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            PaperWord(onClick = onRemove) { Text(stringResource(R.string.ledger_remove)) }
            return@Row
        }
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onWords).padding(start = 4.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                bean.title.ifBlank { stringResource(R.string.ledger_time_and_words, bean.whenPut(), stringResource(R.string.ledger_add_words)) },
                style = MaterialTheme.typography.bodyMedium,
                color = if (bean.title.isBlank()) Lotus.colors.inkFaint else Lotus.colors.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PaperWord(onClick = onRemove) { Text(stringResource(R.string.ledger_remove)) }
    }
}

/** A bean that a tap turns over, as a bean is turned in the hand: it shows its other side. */
@Composable
private fun TurnableBean(white: Boolean, animate: Boolean, onTurn: () -> Unit) {
    val name = stringResource(if (white) R.string.ledger_white else R.string.ledger_black)
    val action = stringResource(if (white) R.string.ledger_turn_black else R.string.ledger_turn_white)
    val turn by animateFloatAsState(if (white) 0f else 180f, tween(if (animate) 260 else 0), label = "turn")
    Tip(action) {
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = action, onClick = onTurn)
                .semantics { contentDescription = name },
            contentAlignment = Alignment.Center,
        ) {
            // Halfway round it is edge on; past that, the other side.
            Bean(turn < 90f, 22.dp, Modifier.graphicsLayer { rotationY = if (turn < 90f) turn else turn - 180f })
        }
    }
}

/** Something just done, which for a little while can be taken back. */
@Composable
internal fun UndoRow(said: String, sayIt: Boolean, animate: Boolean, onUndo: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (!sayIt) contentDescription = said
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageUndo(true, stringResource(R.string.ledger_undo), animate, onUndo)
        if (sayIt) {
            Text(said, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
            Spacer(Modifier.width(8.dp))
        }
    }
}

/**
 * One line of words, for a bean or the vow, written on a slip of paper: the bean it is for at its head (none for the
 * vow), the words in the reading face over a brush line, and a brush tick at its end that puts it down, as the
 * keyboard's Done does.
 */
@Composable
internal fun WordsField(
    value: String,
    onChange: (String) -> Unit,
    onDone: () -> Unit,
    hint: String,
    lead: (@Composable () -> Unit)? = null,
    /** The colour of the bean the line is for; null for the vow. */
    white: Boolean? = null,
) {
    val focus = remember { FocusRequester() }
    val tones = stageTones()
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { paintSlip(tones, size, 0f) }
            .padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lead?.invoke()
        white?.let { Bean(it, 18.dp, Modifier.padding(start = 4.dp, end = 10.dp)) }
        val style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont, color = Lotus.colors.ink)
        BasicTextField(
            value = value,
            onValueChange = {
                // A line, as the box says: Enter on a keyboard that has one finishes it, and a pasted break is a space.
                if (it.endsWith('\n')) {
                    onChange(it.trimEnd('\n').replace('\n', ' '))
                    onDone()
                } else {
                    onChange(it.replace('\n', ' '))
                }
            },
            textStyle = style,
            cursorBrush = SolidColor(tones.line),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .focusRequester(focus)
                // The line it is written on: one stroke of the brush, pale, under the words.
                .drawBehind {
                    val y = size.height - 10.dp.toPx()
                    brush(listOf(Offset(0f, y), Offset(size.width, y + 0.8f)), 1.1f * density, tones.line, alpha = 0.35f, taper = 40f)
                },
            decorationBox = { field ->
                Box(Modifier.padding(top = 12.dp, bottom = 14.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, style = style.copy(color = Lotus.colors.inkFaint))
                    field()
                }
            },
        )
        PaperButton(stringResource(R.string.ledger_words_done), onDone, size = 48.dp, picture = Tick)
    }
}

/**
 * What 印光大師 and 大安法師 say of the 功過格 and of keeping watch over one's own thoughts, in the order one might read
 * them; only those whose book is on the phone are shown. Whole in the reader, never summarised, never offered unasked.
 */
internal val LEDGER_TALKS = listOf("jy-011", "jy-012", "jx-007", "jx-070", "q600-130", "q600-562", "da-qa-226")

/**
 * 開示 at the foot of a day's list: a bound book lying shut, which a tap opens into the titles under it, a row each,
 * each opening in the reader. Nothing about it calls for attention, and it is not on the page itself.
 */
@Composable
internal fun LedgerTalks(onOpenArticle: (String) -> Unit) {
    val corpus = LocalAppContainer.current.corpus
    val script = LocalScript.current
    val titles by produceState<Map<String, Pair<String, String>>>(emptyMap()) {
        value = runCatching { corpus.titles(LEDGER_TALKS) }.getOrDefault(emptyMap())
    }
    val shown = LEDGER_TALKS.filter { it in titles }
    if (shown.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    val label = stringResource(R.string.ledger_talks)
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        Row(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(role = Role.Button, onClickLabel = label) { open = !open }
                .heightIn(min = 48.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StageMark(BoundBook, size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont, color = Lotus.colors.inkSoft)
        }
        AnimatedVisibility(open) {
            Column(Modifier.fillMaxWidth().padding(start = 42.dp)) {
                shown.forEach { id ->
                    val (title, book) = titles.getValue(id)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button) { onOpenArticle(id) }
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(script(title), style = MaterialTheme.typography.bodyLarge, fontFamily = ReadingFont, color = Lotus.colors.ink)
                        Text(script(book), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                    }
                }
            }
        }
    }
}
