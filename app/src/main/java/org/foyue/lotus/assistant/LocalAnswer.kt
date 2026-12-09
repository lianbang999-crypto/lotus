package org.foyue.lotus.assistant

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import org.foyue.lotus.R
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.Agenda
import java.time.LocalDate

/**
 * The questions whose whole answer is already on the phone, answered there with no model
 * (docs/PERFORMANCE.md, 聊天的延遲). 「這週有什麼事？」 and 「這個月念了多少佛？」 are not questions
 * for a model at all: the answer is a count of rows in the journal and a sum of the counter's own
 * numbers. Asked of the model they cost a round trip of some seconds, three credits and a network;
 * answered here they are instant, free and work with the phone offline — as 每日一覽 and 今日一則
 * are already worked out here (docs/AGENT.md: 手機自己能做的，不用模型).
 *
 * Which questions those are is [LocalAsk]'s to decide, and it answers only where it is sure. The
 * words say the numbers and nothing else: nothing is compared, nothing praised, no days in a row
 * (AGENTS.md).
 */
class LocalAnswer(
    private val agenda: Agenda,
    private val db: LotusDatabase,
    private val counter: Flow<CounterSettings>,
    private val time: TimeSource,
    /** `Context.getString`, so the line is in the interface's own language. */
    private val string: (Int, List<Any>) -> String,
) {
    /** The answer to [text], or null when it is not one of these questions. */
    suspend fun of(text: String): String? {
        val today = time.now().toLocalDate()
        val ask = LocalAsk.of(text, today) ?: return null
        return when (ask.kind) {
            LocalAsk.Kind.Agenda -> agendaWords(ask)
            LocalAsk.Kind.Recited -> recitedWords(ask, today)
        }
    }

    private suspend fun agendaWords(ask: LocalAsk.Ask): String {
        val occ = agenda.occurrences(ask.from, ask.to).first()
            .filter { it.item.type == RecordType.Todo.id || it.item.type == RecordType.Event.id }
            .sortedWith(compareBy({ it.day }, { it.item.time ?: Int.MAX_VALUE }))
        val span = string(ask.name, emptyList())
        if (occ.isEmpty()) return string(R.string.local_agenda_none, listOf(span))
        val said = occ.take(MAX_ITEMS).joinToString("、") { o ->
            val day = if (ask.from == ask.to) "" else string(R.string.local_day, listOf(o.day.monthValue, o.day.dayOfMonth))
            val clock = o.item.time?.let { "%02d:%02d ".format(it / 60, it % 60) }.orEmpty()
            day + clock + o.item.title.ifBlank { string(R.string.local_untitled, emptyList()) }
        }
        val head = string(R.string.local_agenda_some, listOf(span, occ.size, said))
        val rest = occ.size - MAX_ITEMS
        return if (rest <= 0) head else head + string(R.string.local_agenda_rest, listOf(rest))
    }

    private suspend fun recitedWords(ask: LocalAsk.Ask, today: LocalDate): String {
        val rows = db.recitation().practiceTotals(ask.from.toString(), minOf(ask.to, today).toString())
        val span = string(ask.name, emptyList())
        if (rows.isEmpty()) return string(R.string.local_recited_none, listOf(span))
        val units = counter.first()
        fun unit(p: String) = when (units.unitOf(p)) {
            PracticeUnit.Sheng -> string(R.string.local_unit_sheng, emptyList())
            PracticeUnit.Bian -> string(R.string.local_unit_bian, emptyList())
            PracticeUnit.Bai -> string(R.string.local_unit_bai, emptyList())
            PracticeUnit.Own -> units.unitWordOf(p) ?: string(R.string.local_unit_times, emptyList())
        }
        // Counts in different units do not add up, so each 功課 is said in its own.
        val said = rows.groupBy { it.practice }
            .mapValues { (_, l) -> l.sumOf { it.total.toLong() } }
            .entries.sortedByDescending { it.value }
            .joinToString("、") { (p, n) -> string(R.string.local_recited_one, listOf(units.nameOf(p), n, unit(p))) }
        return string(R.string.local_recited_some, listOf(span, said))
    }

    private companion object {
        const val MAX_ITEMS = 8
    }
}
