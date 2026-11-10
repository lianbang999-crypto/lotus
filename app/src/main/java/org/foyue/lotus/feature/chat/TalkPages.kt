package org.foyue.lotus.feature.chat

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Words closer than this are one talk, across midnight too. */
internal val TALK_GOES_ON: Duration = Duration.ofHours(1)

/** One earlier day of a long conversation, folded to a line: its messages are `from until until`. */
internal data class TalkDay(val date: LocalDate, val from: Int, val until: Int)

/** Where a long conversation is folded: the earlier days, and the index the page in hand starts at. */
internal data class TalkPages(val earlier: List<TalkDay>, val current: Int)

/**
 * Today's page and the days before it, from when each message ([at], in order) was said. Today is what
 * was said since midnight, and a talk still going on at midnight stays whole: the page reaches back through it,
 * so nothing folds under a person in the middle of a sentence, and an answer under way is never folded.
 */
internal fun talkPages(at: List<Long>, now: Long, zone: ZoneId): TalkPages {
    fun dayOf(t: Long) = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
    val today = dayOf(now)
    var start = at.indexOfFirst { !dayOf(it).isBefore(today) }.let { if (it < 0) at.size else it }
    var next = if (start < at.size) at[start] else now
    while (start > 0 && next - at[start - 1] < TALK_GOES_ON.toMillis()) {
        start -= 1
        next = at[start]
    }
    val days = ArrayList<TalkDay>()
    var i = 0
    while (i < start) {
        val day = dayOf(at[i])
        var end = i + 1
        while (end < start && dayOf(at[end]) == day) end += 1
        days += TalkDay(day, i, end)
        i = end
    }
    return TalkPages(days, start)
}

/**
 * A book's conversation has no page of today to open on, so with nothing said today its last day stays open:
 * asked again, it goes on from where it was.
 */
internal fun TalkPages.lastDayOpen(size: Int): TalkPages =
    if (current < size || earlier.isEmpty()) this else TalkPages(earlier.dropLast(1), earlier.last().from)

/** A line of the time chain above today's page: a day, or a whole month of older days. */
internal sealed interface ChainRow {
    data class Day(val day: TalkDay) : ChainRow
    data class Month(val month: YearMonth, val days: List<TalkDay>) : ChainRow
}

/** How many days back stand each on a line of their own; before that they are gathered by the month. */
internal const val CHAIN_RECENT_DAYS = 7L

/** The earlier days as lines: the last week a day to a line, and before it a line to a month, so that a year is a dozen lines more. */
internal fun timeChain(earlier: List<TalkDay>, today: LocalDate): List<ChainRow> {
    val since = today.minusDays(CHAIN_RECENT_DAYS)
    val rows = ArrayList<ChainRow>()
    for (d in earlier) {
        if (!d.date.isBefore(since)) {
            rows += ChainRow.Day(d)
            continue
        }
        val month = YearMonth.from(d.date)
        val last = rows.lastOrNull() as? ChainRow.Month
        if (last?.month == month) rows[rows.lastIndex] = last.copy(days = last.days + d) else rows += ChainRow.Month(month, listOf(d))
    }
    return rows
}

/** All of a conversation that is not folded by the day. */
internal val UNFOLDED = TalkPages(emptyList(), 0)

/**
 * The line a folded day stands for: the first thing the user said that day, or else the first thing said. A greeting or a
 * thanks says nothing of the day, so the first words that are more than that are taken when there are any.
 */
internal fun dayWords(messages: List<MessageUi>): String {
    val said = messages.filter { it.fromUser && it.text.isNotBlank() }.map { ownWords(it.text) }
    return said.firstOrNull { !isGreeting(it) } ?: said.firstOrNull()
        ?: messages.firstOrNull { it.text.isNotBlank() }?.text?.let(::ownWords).orEmpty()
}

private val greetings = setOf(
    "阿彌陀佛", "阿弥陀佛", "南無阿彌陀佛", "南无阿弥陀佛", "你好", "您好", "早安", "早上好", "午安", "晚安", "晚上好",
    "謝謝", "谢谢", "多謝", "多谢", "感恩", "好的", "好", "嗯", "在嗎", "在吗", "哈囉", "嗨", "hi", "hello",
)

/** Words that only greet or thank, whatever stops or marks follow them. */
internal fun isGreeting(words: String): Boolean {
    val bare = words.trim().trimEnd('。', '！', '!', '，', ',', '～', '~', '.', ' ', '？', '?').lowercase()
    return bare.isEmpty() || bare in greetings || bare.split(Regex("[，, 。！!～~\\s]+")).filter { it.isNotEmpty() }.all { it in greetings }
}

/**
 * What the person themself said, on one line: a passage or a reply quoted ahead of it is left out, as it is
 * not what the day was about. Words that are nothing but a quote stay as they are.
 */
internal fun ownWords(text: String): String {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val quoted = lines.size > 1 && (lines.first().startsWith("「") || lines.first().startsWith("關於《") || lines.first().startsWith("关于《"))
    return (if (quoted) lines.drop(1) else lines).joinToString(" ")
}

/** A little of [text] round the first of [terms] in it, on one line, for a search result. */
internal fun excerptAround(text: String, terms: List<String>, reach: Int = 24): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    val at = terms.filter { it.isNotBlank() }.map { flat.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0
    val from = (at - reach).coerceAtLeast(0)
    val to = (at + reach * 2).coerceAtMost(flat.length)
    return (if (from > 0) "…" else "") + flat.substring(from, to) + (if (to < flat.length) "…" else "")
}

/** A message the side panel's search found, on its way to the conversation that holds it. */
data class SoughtMessage(val thread: String, val message: String)

class ChatJump {
    private val _sought = MutableStateFlow<SoughtMessage?>(null)
    val sought: StateFlow<SoughtMessage?> = _sought.asStateFlow()

    fun seek(thread: String, message: String) {
        _sought.value = SoughtMessage(thread, message)
    }

    fun clear() {
        _sought.value = null
    }
}
