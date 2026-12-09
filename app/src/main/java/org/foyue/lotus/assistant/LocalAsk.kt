package org.foyue.lotus.assistant

import org.foyue.lotus.R
import java.time.LocalDate

/**
 * Whether a message is one of the questions the phone answers whole by itself, and what span of
 * days it is about ([LocalAnswer]). Only the deciding is here, with no data behind it, so it can
 * be held to its cases without a database: being wrong here is the one real risk — a question sent
 * to 蓮寶 is only slower, but a question answered here that 蓮寶 should have answered is answered
 * badly.
 */
object LocalAsk {
    /** [name] is the string for the span (今天, 這七天…), for the answer's first word. */
    data class Ask(val kind: Kind, val from: LocalDate, val to: LocalDate, val name: Int)

    enum class Kind { Agenda, Recited }

    fun of(text: String, today: LocalDate): Ask? {
        val line = text.trim().trimEnd('。', '.', '？', '?', '！', '!').trim()
        if (line.isEmpty() || line.length > MAX_LENGTH || '\n' in line) return null
        if (NOT_A_PLAIN_ASK.containsMatchIn(line)) return null
        val kind = when {
            RECITED_ASKS.containsMatchIn(line) && HOW_MANY.containsMatchIn(line) -> Kind.Recited
            AGENDA_ASKS.containsMatchIn(line) -> Kind.Agenda
            else -> return null
        }
        val (from, to, name) = span(line, today)
        return Ask(kind, from, to, name)
    }

    private fun span(line: String, today: LocalDate): Triple<LocalDate, LocalDate, Int> = when {
        TOMORROW.containsMatchIn(line) -> Triple(today.plusDays(1), today.plusDays(1), R.string.local_when_tomorrow)
        THIS_MONTH.containsMatchIn(line) -> Triple(today.withDayOfMonth(1), today.withDayOfMonth(today.lengthOfMonth()), R.string.local_when_month)
        THIS_WEEK.containsMatchIn(line) -> Triple(today, today.plusDays(6), R.string.local_when_week)
        // No day said: today, as 每日一覽 takes it.
        else -> Triple(today, today, R.string.local_when_today)
    }

    /**
     * Longer than this, a question is asking more than this one thing: 「今天有什麼安排我想先把早課
     * 做完再看別的事」 shares its words with 「今天有什麼安排」 and is not the same question at all.
     * The questions this answers are short — 「這個月念了多少佛」 is nine characters.
     */
    const val MAX_LENGTH = 14

    private val AGENDA_ASKS = Regex(
        "有(什麼|什么|啥|哪些)(事|安排|行程|計畫|计划|活動|活动|待辦|待办|日程)|" +
            "(安排|行程|日程|待辦|待办)(是什麼|是什么|有哪些|怎麼樣|怎么样)?$|" +
            "要做(什麼|什么)|什麼(事|安排)|什么(事|安排)|" +
            "what('s| is| do i have)?.{0,12}(on|schedule|plan|to do)",
        RegexOption.IGNORE_CASE,
    )

    private val RECITED_ASKS = Regex("念|誦|诵|拜|佛號|佛号|功課|功课|recit", RegexOption.IGNORE_CASE)
    private val HOW_MANY = Regex("多少|幾(聲|声|遍|拜|次)|几(声|遍|拜|次)|how many|how much", RegexOption.IGNORE_CASE)

    /**
     * What takes a question out of here: a second clause, or anything asking what to do about it
     * rather than what there is. 蓮寶 answers those.
     */
    private val NOT_A_PLAIN_ASK = Regex(
        "[，,；;]|怎麼辦|怎么办|該不該|该不该|可以嗎|可以吗|好不好|為什麼|为什么|幫我|帮我|" +
            "改|刪|删|加|記|记|提醒|should|help me",
    )

    private val TODAY = Regex("今天|今日|本日|today")
    private val TOMORROW = Regex("明天|明日|tomorrow")
    private val THIS_WEEK = Regex("這週|這周|这周|这週|本週|本周|這星期|这星期|this week")
    private val THIS_MONTH = Regex("這個月|这个月|本月|這月|这月|this month")
}
