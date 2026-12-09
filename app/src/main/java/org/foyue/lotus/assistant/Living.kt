package org.foyue.lotus.assistant

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.foyue.lotus.core.Clip
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.Agenda
import java.time.LocalDate

/**
 * 實況: what the phone already knows of the user, put into a few lines for 蓮寶's instructions
 * (`PromptBrief.living`). 關於我 holds what 蓮寶 was told; this holds what is simply true — the
 * week ahead, the 功課 of the last month, what they are reading, what they have been writing
 * about — and it is worked out here, on the phone, with no model, no credit and no network, so a
 * question that asks nothing of the journal is still answered by someone who knows the user.
 *
 * It is a 概況, and the service's words say so: an exact number comes from a tool, never from here.
 * Nothing in it is a judgement — no streak, no rate kept, nothing compared with anyone, and the
 * 功過格's beans are left out of it altogether (AGENTS.md: the ten deeds are 蓮寶's own rule and
 * never a measure of the user). It is sent only while 讓蓮寶了解我 is on.
 */
class Living(
    private val agenda: Agenda,
    private val db: LotusDatabase,
    private val corpus: CorpusStore,
    private val counter: Flow<CounterSettings>,
    private val time: TimeSource,
) {
    private val lock = Mutex()
    private var cached: List<String> = emptyList()
    private var cachedAt = 0L
    private var cachedDay: LocalDate? = null

    /**
     * How much of the 實況 a question wants. A 請教 is not helped by knowing how many to-dos are
     * left — that is noise in front of a question about the Dharma — but it is helped a great deal
     * by knowing how the user actually practises and what they are reading, which is often what the
     * question grew out of. So a 請教 gets [Much.Practice] and everything else [Much.All].
     */
    enum class Much { All, Practice }

    /**
     * The lines as they stand, worked out again at most every [FRESH_MS] (a question's rounds share
     * one reckoning) and always on a new day. [much] picks how many of them the question wants.
     */
    suspend fun lines(much: Much = Much.All): List<String> = lock.withLock {
        val now = time.now()
        val today = now.toLocalDate()
        val at = now.toInstant().toEpochMilli()
        if (today != cachedDay || at - cachedAt >= FRESH_MS) {
            cached = runCatching { reckon(today) }.getOrDefault(emptyList())
            cachedAt = at
            cachedDay = today
        }
        return when (much) {
            Much.All -> cached
            Much.Practice -> cached.filter { it.startsWith(PRACTICE_HEAD) || it.startsWith(READING_HEAD) }
        }
    }

    private suspend fun reckon(today: LocalDate): List<String> = buildList {
        week(today)?.let { add(it) }
        undone(today)?.let { add(it) }
        practice(today)?.let { add(it) }
        reading()?.let { add(it) }
        writing(today)?.let { add(it) }
        where(today)?.let { add(it) }
    }.take(MAX_LINES)

    /** Today and the six days after it: how much is on, so 蓮寶 knows whether the week is full. */
    private suspend fun week(today: LocalDate): String? {
        val occ = agenda.occurrences(today, today.plusDays(6)).first()
        if (occ.isEmpty()) return null
        val mine = occ.filter { it.day == today }
        val todos = mine.count { it.item.type == RecordType.Todo.id }
        val left = mine.count { it.item.type == RecordType.Todo.id && !it.done }
        val events = mine.count { it.item.type == RecordType.Event.id }
        val todayPart = when {
            todos == 0 && events == 0 -> "今天沒有安排"
            todos == 0 -> "今天 $events 件日程"
            events == 0 -> "今天 $todos 件待辦（$left 件還沒做）"
            else -> "今天 $todos 件待辦（$left 件還沒做）、$events 件日程"
        }
        return "$todayPart；這七天共 ${occ.size} 件"
    }

    /** What is waiting: a count only, and the oldest day, with no word about being behind. */
    private suspend fun undone(today: LocalDate): String? {
        val list = agenda.undoneTodos().first()
        if (list.isEmpty()) return null
        val past = list.filter { it.day.isBefore(today) }
        if (past.isEmpty()) return null
        return "還沒做完的待辦 ${past.size} 件，最早的在 ${past.minOf { it.day }}"
    }

    /** The 功課 of the last month: each by the name the user keeps it under, in its own unit. */
    private suspend fun practice(today: LocalDate): String? {
        val from = today.minusDays(PRACTICE_DAYS - 1)
        val rows = db.recitation().practiceTotals(from.toString(), today.toString())
        if (rows.isEmpty()) return null
        val units = counter.first()
        fun unit(p: String) = when (units.unitOf(p)) {
            PracticeUnit.Sheng -> "聲"
            PracticeUnit.Bian -> "遍"
            PracticeUnit.Bai -> "拜"
            PracticeUnit.Own -> units.unitWordOf(p) ?: "次"
        }
        val totals = rows.groupBy { it.practice }
            .mapValues { (_, l) -> l.sumOf { it.total.toLong() } }
            .entries.sortedByDescending { it.value }.take(MAX_PRACTICES)
        val days = rows.map { it.day }.distinct().size
        val said = totals.joinToString("、") { (p, n) -> "「${units.nameOf(p)}」$n${unit(p)}" }
        return "$PRACTICE_HEAD：近 $PRACTICE_DAYS 天 $said，有記的 $days 天"
    }

    /** What they are reading, by the article's own title: where a 請教 may already be pointed. */
    private suspend fun reading(): String? {
        val recent = db.reading().recent(MAX_READING).first()
        if (recent.isEmpty()) return null
        val titles = corpus.titles(recent.map { it.articleId })
        val said = recent.mapNotNull { titles[it.articleId] }
            .map { (title, book) -> if (book.isBlank()) title else "《$book》〈$title〉" }
        if (said.isEmpty()) return null
        return "$READING_HEAD：" + said.joinToString("、")
    }

    /**
     * What they have been writing about: the titles and days of recent diary pages and notes, never
     * a word of what is in them. 蓮寶 reads one with a tool when the talk calls for it.
     */
    private suspend fun writing(today: LocalDate): String? {
        val from = today.minusDays(WRITING_DAYS - 1).toString()
        val rows = db.records().readable(null, from, today.toString(), null, MAX_WRITING * 3)
            .filter { it.type == RecordType.Diary.id || it.type == RecordType.Note.id }
            .take(MAX_WRITING)
        if (rows.isEmpty()) return null
        val said = rows.joinToString("、") { r ->
            val name = r.title.ifBlank { r.body }.trim()
            if (name.isEmpty()) r.date.drop(5) else "${r.date.drop(5)}〈${Clip.to(name, TITLE_CHARS)}〉"
        }
        return "最近寫的：$said"
    }

    /** Which parts of their life the journal is mostly about, by the categories they made. */
    private suspend fun where(today: LocalDate): String? {
        val spread = db.records().categorySpread(today.minusDays(SPREAD_DAYS - 1).toString(), MAX_SPREAD + 1)
        val names = agenda.categoriesNow().associate { it.id to it.name }
        val said = spread.mapNotNull { names[it.id] }.take(MAX_SPREAD)
        if (said.isEmpty()) return null
        return "記得最多的分類：" + said.joinToString("、")
    }

    companion object {
        /** A question's rounds share one reckoning; past this it is worked out again. */
        const val FRESH_MS = 60_000L

        /** What a 功課 line and a 讀 line start with, so [Much.Practice] can pick them out. */
        private const val PRACTICE_HEAD = "功課"
        private const val READING_HEAD = "最近在讀"

        private const val PRACTICE_DAYS = 30L
        private const val WRITING_DAYS = 14L
        private const val SPREAD_DAYS = 60L
        private const val MAX_LINES = 8
        private const val MAX_PRACTICES = 3
        private const val MAX_READING = 2
        private const val MAX_WRITING = 3
        private const val MAX_SPREAD = 3
        private const val TITLE_CHARS = 14
    }
}
