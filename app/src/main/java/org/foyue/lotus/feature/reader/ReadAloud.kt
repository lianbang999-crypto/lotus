package org.foyue.lotus.feature.reader

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.core.Speaker
import org.foyue.lotus.corpus.Article
import org.foyue.lotus.corpus.Paragraph
import org.foyue.lotus.corpus.ParagraphKind

/** One sentence to read aloud: where it lies (source offsets) and its words. */
data class Sentence(val span: Span, val text: String)

/** The sentences of [paragraphs] from [from] on, in [layer] where a paragraph has it, else in the original. */
fun sentencesOf(paragraphs: List<Paragraph>, from: Int, layer: Layer): List<Sentence> =
    paragraphs.drop(from.coerceAtLeast(0)).flatMap { p ->
        if (p.kind == ParagraphKind.Source) return@flatMap emptyList()
        val l = if (p.layerText(layer) != null) layer else Layer.Orig
        val text = p.layerText(l).orEmpty()
        buildList {
            var i = 0
            while (i < text.length) {
                if (text[i].isWhitespace()) { i++; continue }
                val r = sentenceAround(text, i)
                if (r.isEmpty() || r.last < i) { i++; continue }
                val words = text.substring(r.first, r.last + 1)
                if (words.any { it.isLetterOrDigit() }) add(Sentence(Span(l, Spot(p.index, r.first), Spot(p.index, r.last + 1)), words))
                i = r.last + 1
            }
        }
    }

/**
 * Reading a whole article aloud, kept app-wide so it can run on into the next
 * article when this one ends. Nothing here is a recitation: it is never counted.
 */
class ReadAloud(
    private val speaker: Speaker,
    private val scope: CoroutineScope,
    private val load: suspend (articleId: String) -> Article?,
) {
    class Session(val articleId: String, val nextId: String?, val layer: Layer, val sentences: List<Sentence>)

    private val _session = MutableStateFlow<Session?>(null)

    /** The session being read, while the speaker is still reading it. */
    val session: StateFlow<Session?> = combine(_session, speaker.speaking) { s, speaking -> s?.takeIf { speaking == ID } }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** The sentence being read now. */
    val sentence: StateFlow<Sentence?> = combine(session, speaker.part) { s, i -> s?.sentences?.getOrNull(i) }
        .stateIn(scope, SharingStarted.Eagerly, null)

    /** When the sleep timer stops the reading (epoch millis), or null when it is off. */
    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()
    private var sleep: Job? = null

    init {
        // At the end of an article the next one is read on here, not by the screen,
        // so it carries on with the screen off; the reader follows when it is shown.
        scope.launch {
            speaker.completed.collect { id ->
                val done = _session.value
                if (id != ID || done == null) return@collect
                val next = done.nextId?.let { load(it) }
                if (next == null || _session.value !== done) {
                    if (_session.value === done) stop()
                    return@collect
                }
                start(next.id, next.nextId, done.layer, sentencesOf(next.paragraphs, 0, done.layer))
            }
        }
    }

    fun start(articleId: String, nextId: String?, layer: Layer, sentences: List<Sentence>) {
        if (sentences.isEmpty()) return
        _session.value = Session(articleId, nextId, layer, sentences)
        speaker.read(ID, sentences.map { it.text })
    }

    fun stop() {
        _session.value = null
        cancelSleep()
        if (speaker.speaking.value == ID) speaker.stop()
    }

    /** Stops only if [articleId] is what is being read: leaving an article for the next must not end it. */
    fun stopIf(articleId: String) {
        if (_session.value?.articleId == articleId) stop()
    }

    /** Cycles the sleep timer: off → 15 → 30 → 60 minutes → off. */
    fun cycleSleep(now: Long) {
        val left = _sleepAt.value?.let { ((it - now) / 60_000).toInt() + 1 }
        val next = when {
            left == null -> 15
            left <= 15 -> 30
            left <= 30 -> 60
            else -> null
        }
        cancelSleep()
        if (next == null) return
        _sleepAt.value = now + next * 60_000L
        sleep = scope.launch {
            delay(next * 60_000L)
            _sleepAt.value = null
            stop()
        }
    }

    private fun cancelSleep() {
        sleep?.cancel()
        sleep = null
        _sleepAt.value = null
    }

    private companion object {
        const val ID = "reader:article"
    }
}
