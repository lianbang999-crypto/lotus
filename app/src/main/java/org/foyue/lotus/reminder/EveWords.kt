package org.foyue.lotus.reminder

import java.time.LocalDate
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays

/**
 * One line of the hand-chosen list for 齋日提醒 (`assets/daily/eve.txt`): which kind of day it is
 * read on, the paragraph it stands in, and its words exactly as the book has them. The note shows
 * the words only once they are found in that paragraph on the phone, so nothing is shown as the
 * masters' that the book does not hold.
 */
data class EveRef(
    val kind: String,
    val articleId: String,
    val paragraph: Int,
    val words: String,
    /** What the line speaks to (地藏, 吃素, 放生…), in 簡體, to meet what the user keeps on the phone. */
    val about: List<String> = emptyList(),
) {
    /** The line's name in what is kept of a cycle: its place and its words, so a line rewritten is a new one. */
    val key: String get() = "$articleId#$paragraph#${words.hashCode()}"
}

/** The kind for the six and ten fast days. */
const val EVE_FAST = "齋"

/** The kind for a holy day that has no lines of its own. */
const val EVE_HOLY = "聖"

/** The lines of the list; a comment, a blank line or a line that is not one is passed over. */
fun parseEveList(text: String): List<EveRef> = text.lineSequence().mapNotNull { raw ->
    val line = raw.trim()
    val parts = line.split('|', limit = 5)
    val paragraph = parts.getOrNull(2)?.toIntOrNull()
    if (line.startsWith("#") || parts.size < 4 || paragraph == null || parts[3].isBlank()) null
    else EveRef(
        parts[0].trim(), parts[1].trim(), paragraph, parts[3].trim(),
        parts.getOrNull(4)?.split(',', '，')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty(),
    )
}.toList()

/**
 * Whether [ref] speaks to what the user keeps: one of its words found in [kept], what is on the phone
 * of the user's own (their 功課 and 定課, 關於我, what they read lately), folded to 簡體 as [ref]'s are.
 */
fun speaksTo(ref: EveRef, kept: String): Boolean = ref.about.any { kept.contains(it) }

/**
 * The kinds of [day], in the order their lines are looked for: the holy day's own (a kind its
 * name begins with, 觀世音 for 觀世音菩薩成道日), then the fast day's, then any holy day's.
 * Empty on a day that is neither.
 */
fun eveKinds(day: LocalDate, fast: FastDays, kinds: Set<String>): List<String> {
    val holy = HolyDays.on(day)?.name
    return buildList {
        if (holy != null) kinds.filter { it != EVE_FAST && it != EVE_HOLY && holy.startsWith(it) }.maxByOrNull { it.length }?.let(::add)
        if (HolyDays.isFastDay(day, fast)) add(EVE_FAST)
        if (holy != null) add(EVE_HOLY)
    }
}

/** Tonight's line, the kind it was read as, and what is kept of that kind's cycle once it is read. */
data class EvePick(val ref: EveRef, val kind: String, val read: Set<String>)

/**
 * The line to read tonight: from the first of [kinds] that has a line [found] on the phone, one not yet
 * read in that kind's cycle ([read], by [EveRef.key]), and of those the first that [likes] (what the
 * user keeps), else the first in the list's order. Once every line of a kind is read the cycle begins
 * again, so each comes once before any comes again, and what speaks to the user comes early in each.
 */
fun pickEve(
    refs: List<EveRef>,
    kinds: List<String>,
    read: (String) -> Set<String>,
    found: (EveRef) -> Boolean,
    likes: (EveRef) -> Boolean = { false },
): EvePick? {
    for (kind in kinds) {
        val lines = refs.filter { it.kind == kind && found(it) }
        if (lines.isEmpty()) continue
        val keys = lines.map { it.key }.toSet()
        val before = read(kind).intersect(keys)
        val fresh = lines.filter { it.key !in before }
        val (open, kept) = if (fresh.isEmpty()) lines to emptySet() else fresh to before
        val ref = open.firstOrNull(likes) ?: open.first()
        return EvePick(ref, kind, kept + ref.key)
    }
    return null
}
