package org.foyue.lotus.feature.pond

/**
 * What the 放生池 gives for a day, and what was bought beyond it: [FREE] pails to let go and [FREE] handfuls of food
 * each day, then whatever was bought at the market, which keeps until it is used. [pails] and [feeds] are what was
 * used of [day]'s free ones; a new day starts them again. Kept on the phone (`Settings.pondDay`); [released] is every
 * creature let go here, which opens the places further off (`Place.opensAt`).
 *
 * The limit is the user's own wish (2026-11-13): a gentle stop, so that the pond is not played without end.
 */
data class PondDay(
    val day: String = "",
    val pails: Int = 0,
    val feeds: Int = 0,
    val boughtPails: Int = 0,
    val boughtFood: Int = 0,
    val released: Int = 0,
    /** Creatures bought at the market, by their looks' keys, not yet in the pail: they go in as it has room. */
    val waiting: List<String> = emptyList(),
    /** Today's: let go and counted toward the places (at most [COUNTS_DAY]), and creatures and handfuls bought. */
    val countedToday: Int = 0,
    val fishToday: Int = 0,
    val foodToday: Int = 0,
) {
    /** As it stands on [today]: a new day's free ones are all there again; what was bought stays. */
    fun on(today: String): PondDay =
        if (day == today) this else copy(day = today, pails = 0, feeds = 0, countedToday = 0, fishToday = 0, foodToday = 0)

    /** [n] let go: counted toward the places only up to the day's free pails, so that no place is ever bought. */
    fun letGo(n: Int): PondDay {
        val counted = n.coerceAtMost(COUNTS_DAY - countedToday).coerceAtLeast(0)
        return copy(released = released + counted, countedToday = countedToday + counted)
    }

    /** Whether today's ceiling of creatures, or of handfuls, has been bought. */
    val fishEnough: Boolean get() = fishToday >= FISH_DAY
    val foodEnough: Boolean get() = foodToday >= FOOD_DAY

    val freePails: Int get() = (FREE - pails).coerceAtLeast(0)
    val freeFeeds: Int get() = (FREE - feeds).coerceAtLeast(0)
    val pailsLeft: Int get() = freePails + boughtPails
    val feedsLeft: Int get() = freeFeeds + boughtFood

    /** One pail taken, free ones first; null when there is none left today. */
    fun takePail(): PondDay? = when {
        freePails > 0 -> copy(pails = pails + 1)
        boughtPails > 0 -> copy(boughtPails = boughtPails - 1)
        else -> null
    }

    /** One handful taken, free ones first; null when there is none left today. */
    fun takeFeed(): PondDay? = when {
        freeFeeds > 0 -> copy(feeds = feeds + 1)
        boughtFood > 0 -> copy(boughtFood = boughtFood - 1)
        else -> null
    }

    /** One creature of [look] out of those waiting, into the pail; null when none of it waits. */
    fun takeFish(look: String): PondDay? {
        val at = waiting.indexOf(look)
        return if (at < 0) null else copy(waiting = waiting.filterIndexed { i, _ -> i != at })
    }

    companion object {
        const val FREE = 3

        /** What a day's letting-go counts toward the places: its free pails, five each. */
        const val COUNTS_DAY = FREE * 5

        /** What may be bought in a day, against playing on and on (the user's own reason for the daily pails). */
        const val FISH_DAY = 15
        const val FOOD_DAY = 10
    }
}
