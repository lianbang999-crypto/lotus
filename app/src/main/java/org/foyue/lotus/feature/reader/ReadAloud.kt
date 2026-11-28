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

    /**
     * Which sentence of the session was handed to the speaker first. The engine has no pause of its
     * own, so stopping and reading again from a sentence is how 暫停, 繼續 and a change of pace work;
     * the part the speaker counts is from there, not from the start of the article.
     */
    private val _from = MutableStateFlow(0)

    private val _paused = MutableStateFlow(false)

    /** Whether the reading is held where it stands, waiting to be taken up again. */
    val paused: StateFlow<Boolean> = _paused.asStateFlow()

    /** The session being read, while the speaker is still reading it or it waits, paused. */
    val session: StateFlow<Session?> =
        combine(_session, speaker.speaking, _paused) { s, speaking, held -> s?.takeIf { speaking == ID || held } }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** Whether a voice is reading the session now (not paused): while it is, the phone keeps the app running and holds the sound. */
    val reading: StateFlow<Boolean> =
        combine(session, _paused) { s, held -> s != null && !held }.stateIn(scope, SharingStarted.Eagerly, false)

    /** The sentence being read now, or the one a paused reading will take up again. */
    val sentence: StateFlow<Sentence?> =
        combine(session, speaker.part, _from) { s, i, from -> s?.sentences?.getOrNull(from + i) }
            .stateIn(scope, SharingStarted.Eagerly, null)

    /** Where the reading stands in its session: the sentence it is on. */
    private fun at(): Int = _from.value + if (_paused.value) 0 else speaker.part.value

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
        read(0)
    }

    /** Hands the session to the speaker from its [i]th sentence on. */
    private fun read(i: Int) {
        val s = _session.value ?: return
        val from = i.coerceIn(0, s.sentences.lastIndex)
        _from.value = from
        _paused.value = false
        speaker.read(ID, s.sentences.drop(from).map { it.text })
    }

    /**
     * Holds the reading where it stands. The engine cannot pause, so the sentence being read is let
     * go of and 繼續 begins it again — a sentence heard twice, never a line lost.
     */
    fun pause() {
        if (_session.value == null || _paused.value) return
        val here = at()
        speaker.stop()
        _from.value = here
        _paused.value = true
    }

    fun resume() {
        if (!_paused.value) return
        read(_from.value)
    }

    /** The pace of the voice, kept for whatever is read next; what is being read goes on from this sentence. */
    fun setRate(rate: Float) {
        speaker.setRate(rate)
        if (_session.value != null && !_paused.value) read(at())
    }

    fun stop() {
        _session.value = null
        _paused.value = false
        _from.value = 0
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
