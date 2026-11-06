package org.foyue.lotus.core

/**
 * The box during one dictation: the words the recognizer is still changing, and around them what
 * belongs to the user. Whatever the user types or deletes while the words come in stays theirs:
 * an edit beside the heard words moves them along, and an edit into them settles those words as
 * the user's own, with only what is heard after them still to come (at the end of the box).
 */
class DictationText(start: String) {
    private var before = start
    private var heard = ""
    private var after = ""
    /** How much of the recognizer's words the user has already taken as their own. */
    private var settled = 0

    private val shown get() = before + heard + after

    /** The box's new text, given the [words] heard so far and what the box holds [now]. */
    fun heard(words: String, now: String): String {
        take(now)
        heard = words.drop(settled)
        return shown
    }

    /** The recognizer starts over from nothing: its words so far go, the user's stay, and the new words come after them. */
    fun restart(now: String): String {
        take(now)
        before += after
        heard = ""
        after = ""
        settled = 0
        return before
    }

    /** Takes in what the user changed since the box was last written. */
    private fun take(now: String) {
        val was = shown
        if (now == was) return
        val start = was.commonPrefixWith(now).length
        val end = minOf(was.commonSuffixWith(now).length, minOf(was.length, now.length) - start)
        val wordsStart = before.length
        val wordsEnd = wordsStart + heard.length
        when {
            was.length - end <= wordsStart -> before = now.dropLast(heard.length + after.length)
            start >= wordsEnd -> after = now.drop(wordsEnd)
            else -> {
                before = now
                settled += heard.length
                heard = ""
                after = ""
            }
        }
    }
}

/**
 * Where the caret goes when text comes in from outside: at the end if it was at the end; where it
 * was if the change is after it; moved along if the change is before it; else after the change.
 */
fun caretAfter(old: String, caret: Int, new: String): Int {
    if (caret >= old.length) return new.length
    val start = old.commonPrefixWith(new).length
    val end = minOf(old.commonSuffixWith(new).length, minOf(old.length, new.length) - start)
    return when {
        caret <= start -> caret
        caret >= old.length - end -> caret + new.length - old.length
        else -> new.length - end
    }
}
