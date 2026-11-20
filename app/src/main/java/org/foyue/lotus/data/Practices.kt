package org.foyue.lotus.data

import java.security.MessageDigest
import java.util.Locale

/**
 * A 功課's id, worked out from the name it was first written down under and then kept for good.
 *
 * The counts hang on the id (`recitation_session.practice`), never on the name, so a name can be written
 * otherwise and the number counted under it stays the same number.
 *
 * It is worked out rather than drawn at random so that two phones of one account, each coming to this
 * from its own older data, arrive at the same id for the same 功課 and sync joins them instead of making
 * two; for the same reason a 功課 taken away and written again finds its old number, as it always has.
 * Once a 功課 exists its id is never worked out again, so renaming it keeps every count it holds.
 */
object PracticeId {
    /** The three every practitioner knows, whose ids are written out so they read plainly in the data. */
    private val BUILT_IN = mapOf(
        "阿彌陀佛" to "amituofo",
        "南無阿彌陀佛" to "namo-amituofo",
        "南無觀世音菩薩" to "namo-guanyin",
    )

    /**
     * Two the app itself once offered and no longer does. A 功課 counted under one of them may be
     * nowhere but in the counts, so its name is kept here and it still reads by its name.
     */
    private val ONCE_OFFERED = listOf("南無大勢至菩薩", "南無地藏王菩薩")

    /** Whether [text] is an id this code wrote, rather than a name kept before ids. */
    fun isId(text: String): Boolean = text in BUILT_IN.values || (text.startsWith(OWN) && text.length == OWN.length + DIGITS)

    /** The id of a 功課 first written down as [name]. */
    fun of(name: String): String = BUILT_IN[name] ?: (OWN + digest(name))

    /** The name a 功課 the app itself offered was written down under, for data that has only the id. */
    fun knownName(id: String): String? = KNOWN[id]

    private val KNOWN: Map<String, String> by lazy {
        BUILT_IN.entries.associate { (name, assigned) -> assigned to name } + ONCE_OFFERED.associateBy(::of)
    }

    private const val OWN = "own-"
    private const val DIGITS = 16

    private fun digest(name: String): String =
        MessageDigest.getInstance("SHA-256").digest(name.toByteArray(Charsets.UTF_8))
            .joinToString("") { String.format(Locale.ROOT, "%02x", it) }
            .take(DIGITS)
}
