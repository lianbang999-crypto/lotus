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

    /** The places it is let go into. */
    val places: List<Place> get() = Place.entries.filter { it.holds(sample) }

    /** The set to exchange before it comes in the pail, if it is not every pond's. */
    val set: String? get() = looks.mapNotNull { it.set }.distinct().singleOrNull().takeIf { looks.all { l -> l.set != null } }
}
