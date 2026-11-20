package org.foyue.lotus.feature.pond

import androidx.annotation.StringRes
import org.foyue.lotus.R

/**
 * The kinds of creature the 放生池 lets go, as the market's list tells of them: what each is, where it lives and,
 * where it matters, what is not to be let go (an invasive kind that looks like it). [looks] are the pond's own
 * pictures of it; [sample] is the one shown. The words are our own, from common knowledge of each kind, checked
 * against China's 重點管理外來入侵物種名錄 for what must not be let go; no number of them is ever counted.
 */
enum class Species(@StringRes val title: Int, @StringRes val about: Int, val looks: List<FishLook>) {
    Carp(
        R.string.pond_sp_carp, R.string.pond_sp_carp_about,
        listOf(
            FishLook.Vermilion, FishLook.Kohaku, FishLook.Ink, FishLook.Gold, FishLook.Azure, FishLook.White, FishLook.Tricolour,
            FishLook.Tancho, FishLook.Showa, FishLook.Platinum, FishLook.Asagi,
        ),
    ),
    Turtle(R.string.pond_sp_turtle, R.string.pond_sp_turtle_about, listOf(FishLook.Turtle)),
    Snail(R.string.pond_sp_snail, R.string.pond_sp_snail_about, listOf(FishLook.Snail)),
    Loach(R.string.pond_sp_loach, R.string.pond_sp_loach_about, listOf(FishLook.Loach)),
    Goldfish(R.string.pond_sp_goldfish, R.string.pond_sp_goldfish_about, listOf(FishLook.Ryukin, FishLook.Ranchu, FishLook.Moor, FishLook.Calico)),
    Crucian(R.string.pond_sp_crucian, R.string.pond_sp_crucian_about, listOf(FishLook.Crucian)),
    Bream(R.string.pond_sp_bream, R.string.pond_sp_bream_about, listOf(FishLook.Bream)),
    Barbel(R.string.pond_sp_barbel, R.string.pond_sp_barbel_about, listOf(FishLook.Barbel)),
    Minnow(R.string.pond_sp_minnow, R.string.pond_sp_minnow_about, listOf(FishLook.Minnow)),
    SeaTurtle(R.string.pond_sp_sea_turtle, R.string.pond_sp_sea_turtle_about, listOf(FishLook.SeaTurtle)),
    Grouper(R.string.pond_sp_grouper, R.string.pond_sp_grouper_about, listOf(FishLook.Grouper)),
    BlackBream(R.string.pond_sp_black_bream, R.string.pond_sp_black_bream_about, listOf(FishLook.BlackBream)),
    RedBream(R.string.pond_sp_red_bream, R.string.pond_sp_red_bream_about, listOf(FishLook.RedBream));

    val sample: FishLook get() = looks.first()

    /** The cheapest of its colours, as [prices] has them, or 0 before the service has said; what its basin shows. */
    fun priceIn(prices: Map<String, Int>): Int = looks.mapNotNull { prices[it.key]?.takeIf { p -> p > 0 } }.minOrNull() ?: 0

    /** Whether its colours differ in price, so that its basin says 「起」 rather than one price. */
    fun variesIn(prices: Map<String, Int>): Boolean =
        looks.mapNotNull { prices[it.key]?.takeIf { p -> p > 0 } }.distinct().size > 1

    /** The places it is let go into. */
    val places: List<Place> get() = Place.entries.filter { it.holds(sample) }

}

/**
 * What a colour is called, for TalkBack where a card shows several to choose from; null where a kind has but one,
 * whose name is its species'. Nothing on the screen says these: the pictures do (the user, 11-13: pictures, not words).
 */
@StringRes
internal fun lookName(look: FishLook): Int? = when (look) {
    FishLook.Vermilion -> R.string.pond_look_vermilion
    FishLook.Kohaku -> R.string.pond_look_kohaku
    FishLook.Ink -> R.string.pond_look_ink
    FishLook.Gold -> R.string.pond_look_gold
    FishLook.Azure -> R.string.pond_look_azure
    FishLook.White -> R.string.pond_look_white
    FishLook.Tricolour -> R.string.pond_look_tricolour
    FishLook.Tancho -> R.string.pond_look_tancho
    FishLook.Showa -> R.string.pond_look_showa
    FishLook.Platinum -> R.string.pond_look_platinum
    FishLook.Asagi -> R.string.pond_look_asagi
    FishLook.Ryukin -> R.string.pond_look_ryukin
    FishLook.Ranchu -> R.string.pond_look_ranchu
    FishLook.Moor -> R.string.pond_look_moor
    FishLook.Calico -> R.string.pond_look_calico
    else -> null
}
