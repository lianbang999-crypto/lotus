package org.foyue.lotus.core

/**
 * Keeping only so much of what was typed or pasted.
 *
 * A limit is counted in UTF-16 units, as a text field and the database count them, but a cut
 * must never fall inside a character: an emoji or a rare 漢字 is a pair of units, and half of
 * one is no longer a letter at all. So the cut steps back to the nearest whole character, and
 * the character is kept whole or left out whole.
 */
object Clip {
    /** [text] cut to at most [limit] UTF-16 units, never through the middle of a character. */
    fun to(text: String, limit: Int): String {
        require(limit >= 0)
        if (text.length <= limit) return text
        // A high surrogate at the end would have lost its low one: step back and leave it out.
        val end = if (limit > 0 && Character.isHighSurrogate(text[limit - 1])) limit - 1 else limit
        return text.substring(0, end)
    }

    /** True when [text] is longer than [limit] and [to] would leave something out. */
    fun over(text: String, limit: Int): Boolean = text.length > limit
}
