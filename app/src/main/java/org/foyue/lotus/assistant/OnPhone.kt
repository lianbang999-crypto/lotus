package org.foyue.lotus.assistant

import org.foyue.lotus.core.QuickParse
import org.foyue.lotus.data.RecordType
import java.time.LocalDate

/**
 * The plain sentences 蓮寶 can turn into a card on the phone, with no model: one
 * thing, on a day the words name, as in "明天下午三點看醫生" or "提醒我後天交報告".
 * Only when it is sure: a question, several things, a repeat, a feeling or anything
 * longer goes to the model as before. The card is the same one the model would
 * propose, so the user confirms or adjusts it the same way.
 */
object OnPhone {
    /** Longer than this, a sentence usually says more than one plain thing. */
    const val MAX_LENGTH = 30

    /** [remind] is how many minutes before, when the user said ("提前一小時提醒我"); null leaves it to the card's default. */
    data class Thing(
        val type: RecordType,
        val title: String,
        val date: LocalDate,
        val time: Int?,
        val remind: Int? = null,
        val endTime: Int? = null,
        val endDate: LocalDate? = null,
    )

    fun of(text: String, today: LocalDate): Thing? {
        var line = unquoted(text.trim()).trimEnd('。', '.', '！', '!')
        if (line.isEmpty() || line.length > MAX_LENGTH || '\n' in line) return null
        // "，提前一小時提醒我" at the end is the reminder of this one thing, not a second thing.
        val before = QuickParse.AHEAD.find(line)?.let { m ->
            line = line.substring(0, m.range.first)
            QuickParse.minutesAhead(m)
        }
        val asked = ASKED.find(line)
        val rest = line.removePrefix(asked?.value.orEmpty())
        if (NOT_ONE_THING.containsMatchIn(rest)) return null
        val g = QuickParse.parse(rest, today)
        val date = g.date ?: return null
        if (date.isBefore(today)) return null
        // A day and a time say it is something to keep; a day alone needs the user's "remind me".
        if (g.time == null && g.endDate == null && asked == null) return null
        if (g.kind != RecordType.Event && g.kind != RecordType.Todo) return null
        val title = g.title.trim()
        if (title.length < 2 || title == rest) return null
        // A reminder ahead of something needs its time.
        if (before != null && g.time == null) return null
        // "提醒我" with no "提前" is a reminder at the time itself, wherever in the sentence it is said.
        val remind = before ?: g.remind ?: 0.takeIf { asked?.value?.contains(REMIND) == true }
        return Thing(g.kind, title, date, g.time, remind.takeIf { g.time != null }, g.endTime, g.endDate)
    }

    /**
     * A sentence handed over from another app comes into the box in 「」 (and one may be typed so): the quotes are
     * not part of what is kept, so a card for it is titled 去醫院看奶奶 and not 「 去醫院看奶奶」.
     */
    private fun unquoted(line: String): String {
        for ((open, close) in QUOTES) {
            if (line.length > 2 && line.first() == open && line.last() == close &&
                line.count { it == open } == 1 && line.count { it == close } == 1
            ) return line.substring(1, line.length - 1).trim()
        }
        return line
    }

    private val QUOTES = listOf('「' to '」', '『' to '』', '“' to '”', '"' to '"')

    /** Up to this many characters, words of greeting and thanks are small talk. */
    const val SMALL_TALK_LENGTH = 16

    /**
     * Greeting, thanks, a word of agreement: nothing to look up, keep or change, so the
     * small model answers it, free. Anything naming a day, a record, the practice or the
     * scriptures, or asking anything, is not; and the small model can still hand it on.
     * Neither is a word about how the user is ([FEELING]): short as 「心裡好亂」 is, taking
     * up what was said is 蓮寶's own work, not a greeting's.
     */
    fun isSmallTalk(text: String): Boolean {
        val t = text.trim()
        return t.isNotEmpty() && t.length <= SMALL_TALK_LENGTH && '\n' !in t && t.none { it.isDigit() } &&
            !NOT_SMALL_TALK.containsMatchIn(t) && !FEELING.containsMatchIn(t)
    }

    /**
     * How the user is: a feeling, the body, home, something hard. These lines are what 蓮寶 is
     * there for (the user, 11-28), so they go to 蓮寶 itself, never to the small model. 苦 is left
     * out, as 辛苦了 is a word of thanks, and 往生 as it is the teaching's own word.
     */
    private val FEELING = Regex(
        "累|煩|烦|亂|乱|怕|慌|悶|闷|哭|痛|病|委屈|壓力|压力|焦慮|焦虑|難過|难过|傷心|伤心|難受|难受|痛苦" +
            "|孤單|孤单|孤獨|孤独|生氣|生气|後悔|后悔|自責|自责|迷茫|空虛|空虚|失眠|睡不|吃不下|撐不|撑不" +
            "|受不了|放不下|想不開|想不开|不想活|沒意思|没意思|沒勁|没劲|不舒服|想家|吵架|離婚|离婚",
    )

    private val NOT_SMALL_TALK = Regex(
        "[？?]|嗎|吗|呢|什麼|什么|怎|為何|为何|如何|哪|幾|几|誰|谁|請|请|幫|帮|要|想|能|可以" +
            "|今|明|昨|後天|后天|週|周|星期|禮拜|礼拜|月|號|号|點|点|時|时|早課|晚課|早课|晚课" +
            "|提醒|記|记|待辦|待办|日程|日記|日记|筆記|笔记|手帳|手帐|安排|改|刪|删|取消|完成" +
            "|念|聲|声|經|经|法|書|书|讀|读|查|找|搜|問|问|看",
    )

    /** "提醒我", "記得", "記一下": the user asking for it to be kept, at the start. */
    private val REMIND = Regex("提醒")
    private val ASKED = Regex("^(請|请)?(提醒我|幫我記下|帮我记下|幫我記一下|帮我记一下|幫我記|帮我记|記一下|记一下|記得|记得|別忘了|别忘了|記下|记下)[：:，, ]?")

    /**
     * Words that make it more than one plain thing: a question, a second thing, a repeat,
     * an end date, a change to something already kept, or a reminder of its own.
     */
    private val NOT_ONE_THING = Regex(
        "[？?，,；;、]|嗎|吗|呢|什麼|什么|怎麼|怎么|為什麼|为什么|如何|哪|幾|几|誰|谁|是不是|有沒有|有没有|可不可以|能不能" +
            "|和|跟|還有|还有|然後|然后|以及|再" +
            "|每|天天|週週|周周|初一十五|到.{0,4}為止|到.{0,4}为止|直到" +
            "|改|取消|刪|删|延後|延后|提前|不用|不要|別|别了|完成|做完|已經|已经" +
            "|查|找|搜|問|问|看看|告訴|告诉",
    )
}
