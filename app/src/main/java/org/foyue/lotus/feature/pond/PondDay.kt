package org.foyue.lotus.feature.pond

/**
 * What the 放生池 gives for a day, and what was bought beyond it: [FREE] pails to let go and [FREE] handfuls of food
 * each day, then whatever was bought at the market, which keeps until it is used. [pails] and [feeds] are what was
 * used of [day]'s free ones; a new day starts them again. Kept on the phone (`Settings.pondDay`); [released] is every
 * creature let go here (from 11-21 to 11-28 counted only up to the day's free pails; since, every one), which opens the
 * places further off as each water before is full (`Place.at`), and [days] the days a whole pail was let go, which
 * opened them from 11-21 to 11-28 and are still counted for an older app.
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
    /** Today's: let go, and creatures and handfuls bought. */
    val countedToday: Int = 0,
    val fishToday: Int = 0,
    val foodToday: Int = 0,
    /**
     * The days on which a whole pail ([DAY_PAIL]) was let go, each counted once and never needing to follow one
     * another (11-21): what opens the places further off (`Place.days`).
     */
    val days: Int = 0,
    /** How many places are open, the small pond the first; it only ever grows, so nothing once open is closed again. */
    val opened: Int = 1,
) {
    /** How many places are open now: those [released] opens, and any opened before. */
    val openCount: Int get() = maxOf(opened, Place.openByFish(released))

    /** As it stands on [today]: a new day's free ones are all there again; what was bought stays. */
    fun on(today: String): PondDay =
        if (day == today) this else copy(day = today, pails = 0, feeds = 0, countedToday = 0, fishToday = 0, foodToday = 0)

    /**
     * [n] let go, every one counted toward the places, bought or given alike (the user, 11-28: 「買的魚算升級」):
     * a place opens as the water before it is full. [days] are still counted, as the service and an older app read them.
     */
    fun letGo(n: Int): PondDay {
        val counted = n.coerceAtLeast(0)
        // The day's first whole pail makes it a day of letting go.
        val day = if (countedToday < DAY_PAIL && countedToday + counted >= DAY_PAIL) 1 else 0
        val next = copy(released = released + counted, countedToday = countedToday + counted, days = days + day)
        return next.copy(opened = next.openCount)
    }

    /** The service's word, kept no shorter than this phone's: days and places only ever grow (as `carryPond`). */
    fun heard(service: PondDay): PondDay =
        service.copy(days = maxOf(service.days, days), opened = maxOf(service.openCount, openCount))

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

        /** A day counts toward the places once a whole pail of it is let go. */
        const val DAY_PAIL = 5

        /**
         * A pond kept before the days were counted (11-21): a day for every fifteen let go, and every place it had
         * opened by creatures let go stays open.
         */
        fun withDays(d: PondDay, hadDays: Boolean): PondDay {
            if (hadDays) return d
            val days = (d.released + COUNTS_DAY - 1) / COUNTS_DAY
            val legacy = Place.entries.count { d.released >= it.legacyAt }
            return d.copy(days = days, opened = maxOf(d.opened, legacy, Place.openBy(days)))
        }
    }
}
