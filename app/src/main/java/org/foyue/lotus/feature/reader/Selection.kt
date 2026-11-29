package org.foyue.lotus.feature.reader

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import org.foyue.lotus.R
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.magnifier
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One laid-out piece of a paragraph's text (a line of a passage, a heading), so a
 * finger or a handle can find characters on screen. [base] is where the piece starts
 * in the paragraph's displayed text.
 */
class Piece(val paragraph: Int, val layer: Layer, val base: Int) {
    var layout: TextLayoutResult? = null
    var coords: LayoutCoordinates? = null

    val length: Int get() = layout?.layoutInput?.text?.length ?: 0
}

/**
 * The reader's selection, in displayed offsets. Pieces register themselves while on
 * screen; [texts] gives a paragraph's whole displayed text in a layer.
 */
@Stable
class Selector(val texts: (paragraph: Int, layer: Layer) -> String?) {
    private val pieces = LinkedHashSet<Piece>()

    /** What is selected now; null when nothing is. */
    var span by mutableStateOf<Span?>(null)

    /** The 劃線 or note the selection is exactly, when it was picked by tapping one. */
    var picked by mutableStateOf<Marked?>(null)

    /** The 劃線s and notes on this article, in displayed offsets. */
    var marks by mutableStateOf<List<Marked>>(emptyList())

    /** The terms the book annotates (註釋), where they stand in the text, by paragraph. */
    var footnotes by mutableStateOf<Map<Int, List<Footnote>>>(emptyMap())

    /** The 註釋 open now, after a tap on its term. */
    var footnote by mutableStateOf<Footnote?>(null)

    /** The sentence being read aloud, in displayed offsets. */
    var reading by mutableStateOf<Span?>(null)

    /** Where the words being looked for stand, in displayed offsets, in the order they are read. */
    var found by mutableStateOf<List<Span>>(emptyList())

    /** Which of [found] the page is on; -1 for none. */
    var findAt by mutableStateOf(-1)

    /**
     * While an end of the selection is being moved by hand: where its caret stands on screen, for
     * the glass held over it. Null whenever nothing is being moved, which puts the glass away.
     */
    var dragging by mutableStateOf<Rect?>(null)

    /** A tap on plain text with nothing to pick: the reader shows or hides its bars. */
    var onPlainTap: () -> Unit = {}

    fun add(p: Piece) { pieces += p }
    fun remove(p: Piece) { pieces -= p }

    fun clear() {
        span = null
        picked = null
        dragging = null
    }

    fun select(s: Span) {
        span = s
        picked = marks.firstOrNull { it.span == s }
    }

    /** The character place under [window], in [layer] if given; the nearest piece wins when between lines. */
    fun hit(window: Offset, layer: Layer? = null, exact: Boolean = false): Pair<Layer, Spot>? {
        var best: Piece? = null
        var bestDistance = Float.MAX_VALUE
        for (p in pieces) {
            if (layer != null && p.layer != layer) continue
            val c = p.coords?.takeIf { it.isAttached } ?: continue
            if (p.layout == null) continue
            val b = c.boundsInWindow()
            val dy = when {
                window.y < b.top -> b.top - window.y
                window.y > b.bottom -> window.y - b.bottom
                else -> 0f
            }
            val dx = when {
                window.x < b.left -> b.left - window.x
                window.x > b.right -> window.x - b.right
                else -> 0f
            }
            val d = dy * 4 + dx
            if (d < bestDistance) {
                bestDistance = d
                best = p
            }
        }
        val p = best ?: return null
        if (exact && bestDistance > 0f) return null
        val local = p.coords!!.windowToLocal(window)
        val at = p.layout!!.getOffsetForPosition(local).coerceIn(0, p.length)
        return p.layer to Spot(p.paragraph, p.base + at)
    }

    /** Where the caret before [spot] stands on screen, or null when its piece is not on screen. */
    fun caret(spot: Spot, layer: Layer): Rect? {
        val p = pieces.firstOrNull {
            it.layer == layer && it.paragraph == spot.paragraph && spot.offset in it.base..it.base + it.length && it.coords?.isAttached == true
        } ?: return null
        val layout = p.layout ?: return null
        val at = (spot.offset - p.base).coerceIn(0, p.length)
        val line = layout.getLineForOffset(at)
        val x = layout.getHorizontalPosition(at, usePrimaryDirection = true)
        val top = layout.getLineTop(line)
        val bottom = layout.getLineBottom(line)
        val origin = p.coords!!.localToWindow(Offset(x, top))
        return Rect(origin.x, origin.y, origin.x, origin.y + (bottom - top))
    }

    /** The sentence at [spot]; when that is already selected, the whole paragraph. */
    fun selectSentence(layer: Layer, spot: Spot) {
        val text = texts(spot.paragraph, layer) ?: return
        val r = sentenceAround(text, spot.offset)
        if (r.isEmpty()) return
        val sentence = Span(layer, Spot(spot.paragraph, r.first), Spot(spot.paragraph, r.last + 1))
        val whole = Span(layer, Spot(spot.paragraph, 0), Spot(spot.paragraph, text.length))
        select(if (span == sentence) whole else sentence)
    }

    fun selectParagraph(paragraph: Int, layer: Layer) {
        val text = texts(paragraph, layer) ?: return
        if (text.isNotEmpty()) select(Span(layer, Spot(paragraph, 0), Spot(paragraph, text.length)))
    }

    /** What a tap does: clear a selection or an open 註釋, pick a 劃線 or a term, or else hand over to [onPlainTap]. */
    fun tap(at: Pair<Layer, Spot>?) {
        when {
            span != null -> clear()
            footnote != null -> footnote = null
            else -> {
                val (layer, spot) = at ?: return onPlainTap()
                val mark = markAt(layer, spot)
                val term = footnotes[spot.paragraph]?.firstOrNull { it.layer == layer && spot.offset in it.range }
                when {
                    mark != null -> select(mark.span)
                    term != null -> footnote = term
                    else -> onPlainTap()
                }
            }
        }
    }

    /** A 劃線 or note under [spot], picked whole. */
    fun markAt(layer: Layer, spot: Spot): Marked? =
        marks.firstOrNull { it.span.layer == layer && spot >= it.span.from && spot < it.span.to }
}

/** A term the book annotates, at [range] (displayed offsets) in a paragraph's [layer]. */
data class Footnote(val layer: Layer, val range: IntRange, val term: String, val body: String)

val LocalSelector = staticCompositionLocalOf<Selector?> { null }

/**
 * A paragraph's text that can be selected: draws the selection and any 劃線 under
 * it and tells [LocalSelector] where its characters are.
 */
@Composable
fun PieceText(
    text: String,
    style: TextStyle,
    paragraph: Int,
    layer: Layer,
    base: Int,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
) {
    val selector = LocalSelector.current
    val piece = remember(paragraph, layer, base) { Piece(paragraph, layer, base) }
    if (selector != null) {
        DisposableEffect(selector, piece) {
            selector.add(piece)
            onDispose { selector.remove(piece) }
        }
    }
    val fill = Lotus.colors.accent.copy(alpha = 0.16f)
    val readingFill = Lotus.colors.gold.copy(alpha = 0.16f)
    // What is being looked for: every place pale, the one the page is on clear.
    val foundFill = Lotus.colors.gold.copy(alpha = 0.14f)
    val foundHere = Lotus.colors.gold.copy(alpha = 0.34f)
    val termRule = Lotus.colors.inkFaint
    val dots = remember { PathEffect.dashPathEffect(floatArrayOf(4f, 6f)) }
    val rule = Lotus.colors.gold
    val ruleWidth = with(LocalDensity.current) { 1.5.dp.toPx() }
    // TalkBack's double tap is its own: on this text it selects the passage in this text's layer,
    // and the terms the book annotates here are named actions, as a finger's tap cannot reach them.
    val selectHere = stringResource(if (layer == Layer.Trans) R.string.reader_select_vernacular else R.string.reader_select_original)
    val terms = selector?.footnotes?.get(paragraph).orEmpty()
        .filter { it.layer == layer && it.range.first >= base && it.range.first < base + text.length }
        .map { stringResource(R.string.reader_open_note, it.term) to it }
    Text(
        text,
        style = style,
        textAlign = textAlign,
        onTextLayout = { piece.layout = it },
        modifier = modifier
            .then(
                if (selector == null) Modifier
                else Modifier.semantics {
                    onClick(selectHere) {
                        selector.selectParagraph(paragraph, layer)
                        true
                    }
                    if (terms.isNotEmpty()) {
                        customActions = terms.map { (label, note) ->
                            CustomAccessibilityAction(label) {
                                selector.footnote = note
                                true
                            }
                        }
                    }
                },
            )
            .onGloballyPositioned { piece.coords = it }
            .drawBehind {
                val s = selector ?: return@drawBehind
                val layout = piece.layout ?: return@drawBehind
                val end = text.length
                fun local(r: IntRange): IntRange? {
                    val from = (r.first - base).coerceAtLeast(0)
                    val to = (r.last + 1 - base).coerceAtMost(end)
                    return if (to > from) from until to else null
                }
                s.reading?.takeIf { it.layer == layer }?.within(paragraph, Int.MAX_VALUE)?.let(::local)?.let { r ->
                    drawPath(layout.getPathForRange(r.first, r.last + 1), readingFill)
                }
                s.found.forEachIndexed { i, f ->
                    if (f.layer != layer) return@forEachIndexed
                    val r = f.within(paragraph, Int.MAX_VALUE)?.let(::local) ?: return@forEachIndexed
                    drawPath(layout.getPathForRange(r.first, r.last + 1), if (i == s.findAt) foundHere else foundFill)
                }
                fun under(r: IntRange, draw: (Offset, Offset, Float) -> Unit) {
                    val first = layout.getLineForOffset(r.first)
                    val last = layout.getLineForOffset(r.last)
                    for (line in first..last) {
                        val x0 = if (line == first) layout.getHorizontalPosition(r.first, true) else layout.getLineLeft(line)
                        val x1 = if (line == last) layout.getHorizontalPosition(r.last + 1, true) else layout.getLineRight(line)
                        // Just under the characters, not under the line's extra spacing.
                        val y = layout.getLineBaseline(line) + style.fontSize.toPx() * 0.22f
                        draw(Offset(minOf(x0, x1), y), Offset(maxOf(x0, x1), y), y)
                    }
                }
                s.footnotes[paragraph]?.forEach { f ->
                    if (f.layer != layer) return@forEach
                    val r = local(f.range) ?: return@forEach
                    under(r) { a, b, _ -> drawLine(termRule, a, b, strokeWidth = ruleWidth, pathEffect = dots) }
                }
                s.marks.forEach { m ->
                    if (m.span.layer != layer) return@forEach
                    val r = m.span.within(paragraph, Int.MAX_VALUE)?.let(::local) ?: return@forEach
                    under(r) { a, b, _ -> drawLine(rule, a, b, strokeWidth = ruleWidth) }
                }
                val sel = s.span?.takeIf { it.layer == layer }?.within(paragraph, Int.MAX_VALUE)?.let(::local) ?: return@drawBehind
                drawPath(layout.getPathForRange(sel.first, sel.last + 1), fill)
            },
    )
}

/**
 * Selection by hand on a paragraph: a double tap picks the sentence (again: the
 * paragraph), a long press picks it and a drag after it stretches the selection, and a
 * tap clears it or picks the 劃線 under the finger.
 */
fun Modifier.selectable(selector: Selector, haptics: HapticFeedback, coords: () -> LayoutCoordinates?): Modifier =
    pointerInput(selector) {
        detectTapGestures(
            onDoubleTap = { pos ->
                val window = coords()?.localToWindow(pos) ?: return@detectTapGestures
                selector.hit(window)?.let { (layer, spot) ->
                    selector.selectSentence(layer, spot)
                    // The phone answers the finger, as it does for the system's own selection.
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            },
            onTap = { pos ->
                // Only a hit inside a piece of text counts; between lines it is a plain tap.
                val window = coords()?.localToWindow(pos)
                selector.tap(window?.let { selector.hit(it, exact = true) })
            },
        )
    }.pointerInput(selector) {
        var start: Span? = null
        detectDragGesturesAfterLongPress(
            onDragStart = { pos ->
                val window = coords()?.localToWindow(pos) ?: return@detectDragGesturesAfterLongPress
                val (layer, spot) = selector.hit(window) ?: return@detectDragGesturesAfterLongPress
                selector.span = null
                selector.selectSentence(layer, spot)
                start = selector.span
                if (start != null) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            },
            onDrag = { change, _ ->
                val s = start ?: return@detectDragGesturesAfterLongPress
                val window = coords()?.localToWindow(change.position) ?: return@detectDragGesturesAfterLongPress
                val (_, spot) = selector.hit(window, s.layer) ?: return@detectDragGesturesAfterLongPress
                selector.select(Span(s.layer, minOf(s.from, spot), maxOf(s.to, spot)))
                // The finger is on the words it is picking, so the glass stands over them.
                selector.dragging = selector.caret(spot, s.layer)
            },
            onDragEnd = { start = null; selector.dragging = null },
            onDragCancel = { start = null; selector.dragging = null },
        )
    }

/**
 * The two handles of the selection, drawn over the reader. Dragging one moves its end
 * a character at a time, across paragraphs, and scrolls the page at its top and bottom.
 */
@Composable
fun BoxScope.SelectionHandles(selector: Selector, list: LazyListState) {
    val span = selector.span ?: return
    var box by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(
        Modifier
            .matchParentSize()
            .onGloballyPositioned { box = it }
            .glass(selector) { box },
    )
    Handle(selector, list, { box }, start = true, span.layer)
    Handle(selector, list, { box }, start = false, span.layer)
}

/** How large the glass is, and how much nearer it brings the characters under it. */
private val GLASS = DpSize(160.dp, 56.dp)
private const val GLASS_ZOOM = 1.6f

/**
 * The glass the phone itself holds over a selection: while an end is being moved, the line under
 * the finger is shown a little larger above it, so a character can be picked out from under the
 * thumb. The phone's own (`Magnifier`), so it looks and sits exactly where the system's does; on a
 * phone too old for one (the platform's Magnifier is Android 9 and up) nothing is added, and
 * nothing is missed.
 */
private fun Modifier.glass(selector: Selector, box: () -> LayoutCoordinates?): Modifier =
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) this else magnifier(
        sourceCenter = {
            val c = selector.dragging
            val b = box()
            if (c == null || b == null || !b.isAttached) {
                Offset.Unspecified
            } else {
                val at = b.windowToLocal(Offset(c.left, c.center.y))
                // A caret scrolled off the page is no place to look.
                if (at.y < 0f || at.y > b.size.height) Offset.Unspecified else at
            }
        },
        size = GLASS,
        zoom = GLASS_ZOOM,
    )

/** The selection's own haptics: a tick as a handle crosses a character, as the system's selection ticks. */
@Composable
private fun rememberTick(): (Boolean) -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(haptics) { { moved -> if (moved) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) } }
}

private val HANDLE_TOUCH = 48.dp
private val HANDLE_DOT = 14.dp

@Composable
private fun Handle(selector: Selector, list: LazyListState, box: () -> LayoutCoordinates?, start: Boolean, layer: Layer) {
    val density = LocalDensity.current
    val tick = rememberTick()
    val touch = with(density) { HANDLE_TOUCH.toPx() }
    val edge = with(density) { 56.dp.toPx() }
    val scope = rememberCoroutineScope()
    val color = Lotus.colors.accent
    var self by remember { mutableStateOf<LayoutCoordinates?>(null) }
    /** How far above the finger the caret it moves sits, so the finger does not cover it. */
    var lift by remember { mutableStateOf(0f) }

    fun caret(): Rect? {
        val s = selector.span ?: return null
        return selector.caret(if (start) s.from else s.to, layer)
    }

    Canvas(
        Modifier
            .size(HANDLE_TOUCH)
            .offset {
                // Read in the placement phase so the handle follows the page as it scrolls.
                list.firstVisibleItemScrollOffset
                list.firstVisibleItemIndex
                val c = caret()
                val b = box()
                if (c == null || b == null || !b.isAttached) return@offset IntOffset(-10_000, -10_000)
                // The start's knob stands above its line and the end's hangs below its own, so neither sits on a
                // line it does not mark (hanging below, the start's read as the start of the line after it).
                val at = b.windowToLocal(Offset(c.left, if (start) c.top else c.bottom))
                if (if (start) at.y < -touch || at.y > b.size.height else at.y < 0 || at.y > b.size.height + touch) {
                    return@offset IntOffset(-10_000, -10_000)
                }
                IntOffset((at.x - touch / 2).roundToInt(), (if (start) at.y - touch else at.y).roundToInt())
            }
            .onGloballyPositioned { self = it }
            .pointerInput(start, layer) {
                detectDragGestures(
                    onDragStart = {
                        // Below the finger for the start, whose knob is above its line; above it for the end.
                        lift = ((caret()?.height ?: 0f) / 2 + HANDLE_DOT.toPx()) * if (start) -1 else 1
                        selector.dragging = caret()
                    },
                    onDragEnd = { selector.dragging = null },
                    onDragCancel = { selector.dragging = null },
                    onDrag = { change, _ ->
                        change.consume()
                        val me = self ?: return@detectDragGestures
                        val window = me.localToWindow(change.position)
                        val (_, spot) = selector.hit(window - Offset(0f, lift), layer) ?: return@detectDragGestures
                        val s = selector.span ?: return@detectDragGestures
                        val other = if (start) s.to else s.from
                        if (spot != other) {
                            val was = selector.span
                            selector.select(Span.of(layer, spot, other))
                            tick(selector.span != was)
                        }
                        selector.dragging = caret()
                        val b = box()
                        if (b != null && b.isAttached) {
                            val y = b.windowToLocal(window).y
                            when {
                                y < edge -> scope.launch { list.scrollBy(-(edge - y) / 3) }
                                y > b.size.height - edge -> scope.launch { list.scrollBy((y - (b.size.height - edge)) / 3) }
                            }
                        }
                    },
                )
            },
    ) {
        val r = HANDLE_DOT.toPx() / 2
        val cx = size.width / 2
        val line = abs(caret()?.height ?: 0f)
        if (start) {
            drawLine(color, Offset(cx, size.height - r), Offset(cx, size.height + line), strokeWidth = 2.dp.toPx())
            drawCircle(color, r, Offset(cx, size.height - r * 2))
        } else {
            drawLine(color, Offset(cx, -line), Offset(cx, r), strokeWidth = 2.dp.toPx())
            drawCircle(color, r, Offset(cx, r * 2))
        }
    }
}

/** One thing to do with the selection, shown as an icon that names itself. */
class SelectionAction(val icon: ImageVector, val label: String, val active: Boolean = false, val onClick: () -> Unit)

/** The selection's actions, floating at the foot of the page: out of the text's way and under the thumb. */
@Composable
fun BoxScope.SelectionBar(visible: Boolean, actions: List<SelectionAction>) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInVertically { it / 2 },
        exit = fadeOut() + slideOutVertically { it / 2 },
        modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            // The bar stands on the reader's own paper, so a shadow alone would leave it edgeless on
            // a 夜 page, where nothing casts one: the hairline is what lifts it off the text.
            border = BorderStroke(1.dp, Lotus.colors.hairline),
            shadowElevation = 6.dp,
            tonalElevation = 0.dp,
        ) {
            // On a narrow phone with large type the row is wider than the screen, so it scrolls.
            Row(
                Modifier
                    .widthIn(max = 560.dp)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                actions.forEach { a ->
                    TipIconButton(a.icon, a.label, a.onClick, tint = if (a.active) Lotus.colors.gold else Lotus.colors.ink)
                }
            }
        }
    }
}
