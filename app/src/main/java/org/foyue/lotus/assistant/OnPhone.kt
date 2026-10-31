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
    data class Thing(val type: RecordType, val title: String, val date: LocalDate, val time: Int?, val remind: Int? = null)

    fun of(text: String, today: LocalDate): Thing? {
        var line = text.trim().trimEnd('。', '.', '！', '!')
        if (line.isEmpty() || line.length > MAX_LENGTH || '\n' in line) return null
        // "，提前一小時提醒我" at the end is the reminder of this one thing, not a second thing.
        val before = AHEAD.find(line)?.let { m ->
            line = line.substring(0, m.range.first)
            minutes(m.groupValues[1], m.groupValues[2])
        }
        val asked = ASKED.find(line)
        val rest = line.removePrefix(asked?.value.orEmpty())
        if (NOT_ONE_THING.containsMatchIn(rest)) return null
        val g = QuickParse.parse(rest, today)
        val date = g.date ?: return null
        if (date.isBefore(today)) return null
        // A day and a time say it is something to keep; a day alone needs the user's "remind me".
        if (g.time == null && asked == null) return null
        if (g.kind != RecordType.Event && g.kind != RecordType.Todo) return null
        val title = g.title.trim()
        if (title.length < 2 || title == rest) return null
        // A reminder ahead of something needs its time.
        if (before != null && g.time == null) return null
        return Thing(g.kind, title, date, g.time, before)
    }

    /** At the end: "，提前一小時提醒我", "提前半小时", "提前 30 分鐘提醒", "提前兩天". */
    private val AHEAD = Regex(
        "[，,]?\\s*提前\\s*(\\d{1,3}|[一二兩两三四五六七八九十]{1,3}|半)\\s*(?:個|个)?\\s*(分鐘|分钟|分|小時|小时|鐘頭|钟头|天)\\s*(?:提醒(?:我)?)?$",
    )

    private fun minutes(count: String, unit: String): Int? {
        val n = when (count) {
            "半" -> return when (unit) { "小時", "小时", "鐘頭", "钟头" -> 30; "天" -> 720; else -> null }
            else -> count.toIntOrNull() ?: chinese(count)
        }
        val m = when (unit) {
            "天" -> n * 1440
            "小時", "小时", "鐘頭", "钟头" -> n * 60
            else -> n
        }
        return m.takeIf { it in 1..10_080 }
    }

    /** 一 to 九十九, 兩 and 两 included. */
    private fun chinese(s: String): Int {
        val d = mapOf('一' to 1, '二' to 2, '兩' to 2, '两' to 2, '三' to 3, '四' to 4, '五' to 5, '六' to 6, '七' to 7, '八' to 8, '九' to 9)
        val ten = s.indexOf('十')
        if (ten < 0) return d[s.single()] ?: 0
        return (if (ten == 0) 1 else d[s[ten - 1]] ?: 1) * 10 + (s.getOrNull(ten + 1)?.let { d[it] } ?: 0)
    }

    /** Up to this many characters, words of greeting and thanks are small talk. */
    const val SMALL_TALK_LENGTH = 16

    /**
     * Greeting, thanks, a word of agreement: nothing to look up, keep or change, so the
     * small model answers it, free. Anything naming a day, a record, the practice or the
     * scriptures, or asking anything, is not; and the small model can still hand it on.
     */
    fun isSmallTalk(text: String): Boolean {
        val t = text.trim()
        return t.isNotEmpty() && t.length <= SMALL_TALK_LENGTH && '\n' !in t && t.none { it.isDigit() } && !NOT_SMALL_TALK.containsMatchIn(t)
    }

    private val NOT_SMALL_TALK = Regex(
        "[？?]|嗎|吗|呢|什麼|什么|怎|為何|为何|如何|哪|幾|几|誰|谁|請|请|幫|帮|要|想|能|可以" +
            "|今|明|昨|後天|后天|週|周|星期|禮拜|礼拜|月|號|号|點|点|時|时|早課|晚課|早课|晚课" +
            "|提醒|記|记|待辦|待办|日程|日記|日记|筆記|笔记|手帳|手帐|安排|改|刪|删|取消|完成" +
            "|念|聲|声|經|经|法|書|书|讀|读|查|找|搜|問|问|看",
    )

    /** "提醒我", "記得", "記一下": the user asking for it to be kept, at the start. */
    private val ASKED = Regex("^(請|请)?(提醒我|幫我記|帮我记|記一下|记一下|記得|记得|別忘了|别忘了|記下|记下)[：:，, ]?")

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
