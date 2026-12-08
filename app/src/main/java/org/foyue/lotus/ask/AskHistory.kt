package org.foyue.lotus.ask

import org.foyue.lotus.core.Clip

/**
 * What a book agent is told of the talk before this question.
 *
 * Both books keep only the last six messages of what they are sent (the project's service in
 * `rules.ts`, and foyue.org and wenchao.foyue.org themselves), so the six are all a question has
 * to stand on and none of them may be spent on nothing. Taking the last five or six as they came
 * began the history on an answer as often as not — an answer whose question the book cannot see,
 * which is the one thing 蓮寶 must not do with the Dharma (斷章取義), and which 問 then reads as
 * context it does not have. So the window is whole exchanges: a question with the answer it was
 * given, newest first, beginning at a question and never at a half of one.
 *
 * A past answer's [1] marks name that turn's passages, not this one's, so they are taken out:
 * numbers that lead nowhere invite the book to write more of them.
 *
 * Carrying more than this needs the two books themselves to keep more; nothing here can raise it.
 */
object AskHistory {
    /** Exchanges at most, however many messages the service keeps. */
    const val EXCHANGES = 3

    /** Each message, as the services cut it (`daanBody`, foyue.org's own 800). */
    const val MESSAGE_CHARS = 800

    /** The whole window, so one long paste cannot crowd out the exchanges before it. */
    const val ALL_CHARS = 3_000

    private val marks = Regex("\\[\\d{1,2}(?:\\s*[,，、]\\s*\\d{1,2})*]")

    /**
     * The last whole exchanges of [history] that fit in [slots] messages: what is left of a pair,
     * a word said twice with no answer between, and anything blank are left out.
     */
    fun window(history: List<Turn>, slots: Int): List<Turn> {
        require(slots >= 0)
        val pairs = ArrayDeque<List<Turn>>()
        var messages = 0
        var chars = 0
        var i = history.size - 1
        while (i >= 1 && pairs.size < EXCHANGES) {
            val answer = history[i]
            val question = history[i - 1]
            // Not a pair (a question twice over, an answer with no question): step over this one alone,
            // so a whole exchange standing before it is still found.
            if (answer.fromUser || !question.fromUser) {
                i -= 1
                continue
            }
            i -= 2
            val pair = listOf(short(question), short(answer))
            if (pair.any { it.text.isEmpty() }) continue
            val size = pair.sumOf { it.text.length }
            if (messages + 2 > slots || chars + size > ALL_CHARS) break
            messages += 2
            chars += size
            pairs.addFirst(pair)
        }
        return pairs.flatten()
    }

    private fun short(turn: Turn): Turn {
        val text = if (turn.fromUser) turn.text else marks.replace(turn.text, "")
        return Turn(turn.fromUser, Clip.to(text.trim(), MESSAGE_CHARS))
    }
}
