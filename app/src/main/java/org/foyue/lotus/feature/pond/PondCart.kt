package org.foyue.lotus.feature.pond

/*
 * The market's cart is the user's own pail (the user, 11-14: 「加個購物車，然後一起結帳」). A tag tapped picks one into it,
 * paid for nothing yet: a creature shown pale in a ring among the pail's rounds, a handful by the sack. One line at the
 * foot says exactly what is picked and what it comes to, beside one pay tag; a tap there pays for all of it in one
 * request (each under its own id, so a failure asked again is never paid twice). A picked one is taken out by a tap
 * on it. Nothing is charged by picking, and leaving the market only leaves the picks where they are.
 */

/** One thing picked into the pail and not yet paid for: a creature's look's key, or [FOOD_ITEM]. [id] is its op's. */
data class Pick(val id: String, val item: String) {
    val food: Boolean get() = item == FOOD_ITEM
}

/** The market's item for a handful of food; anything else is a creature's look's key. */
const val FOOD_ITEM = "food"

/**
 * Why [item] cannot be picked now, or null if it can, decided on what holds at this moment: no price yet, a creature
 * with no room in the pail (in it, waiting, picked: [inPail] counts the first two), today's ceiling with the picks
 * counted, or fewer credits than the picks and this come to (as last heard; unknown, it is left to the service).
 */
internal fun refusal(
    item: String,
    price: Int,
    inPail: Int,
    cart: List<Pick>,
    day: PondDay,
    credits: Int?,
    total: Int,
): Buying? {
    val food = item == FOOD_ITEM
    val pickedFish = cart.count { !it.food }
    val pickedFood = cart.count { it.food }
    return when {
        price <= 0 -> Buying.NoPrice
        !food && inPail + pickedFish >= PondStage.PAIL_HOLDS -> Buying.Full
        food && day.foodToday + pickedFood >= PondDay.FOOD_DAY -> Buying.Enough
        !food && day.fishToday + pickedFish >= PondDay.FISH_DAY -> Buying.Enough
        credits != null && credits < total + price -> Buying.NotEnough
        else -> null
    }
}

/** What a checkout's answers come to: those paid for leave the cart, the rest stay with what is to be said of them. */
internal data class Settled(val paid: List<Pick>, val left: List<Pick>, val said: Buying)

/**
 * The service's [answers] to a checkout of [picks], by id ("ok", "not_enough", "full", "enough", or "failed" when it
 * could not be reached), and what each costs: what was paid is said first; else the first thing that kept the rest.
 */
internal fun settle(picks: List<Pick>, answers: Map<String, String>, priceOf: (String) -> Int): Settled {
    val paid = picks.filter { answers[it.id] == "ok" }
    val left = picks - paid.toSet()
    val said = when {
        paid.isNotEmpty() -> Buying.Bought(paid.map { it.item }, paid.sumOf { priceOf(it.item) })
        left.any { answers[it.id] == "not_enough" } -> Buying.NotEnough
        left.any { answers[it.id] == "full" } -> Buying.Full
        left.any { answers[it.id] == "enough" } -> Buying.Enough
        else -> Buying.Failed
    }
    return Settled(paid, left, said)
}
