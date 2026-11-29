package org.foyue.lotus.feature.pond

import androidx.annotation.StringRes
import org.foyue.lotus.R

/*
 * The pond keeps the 七十二候 (the user, 11-28: 「知識性趣味」): of the seventy-two, those that are seen on water
 * are seen on it in their own days, as they are (`Hou`): wild geese passing over (their reflections cross the water),
 * a swallow skimming down to drink, peach petals on the water, a rainbow after a shower, duckweed coming and spreading
 * through the summer, a frog's cheeks swelling as it calls, fireflies, the heavy showers of high summer, autumn's
 * leaves coming down, the first ice at the edges, the ice cracking in the east wind, fish rising under the last of it,
 * the ice at its thickest, a spring stirring on the bed. Those that are of hunting or of killing (獺祭魚, 鷹乃祭鳥,
 * 豺乃祭獸 …) are never shown, and a 候 with nothing on water shows nothing. The first time a sign is seen on a day,
 * one quiet line names its 候; a tap on it tells what it is, in our own words. Nothing is counted or collected.
 */

/** What a 候 shows on the water, by the index of the 候 among the seventy-two ([org.foyue.lotus.core.Hou]). */
enum class Sign(val hou: Int, @StringRes val about: Int) {
    GeeseNorth(0, R.string.pond_hou_geese_north),
    ThickIce(5, R.string.pond_hou_thick_ice),
    Thaw(6, R.string.pond_hou_thaw),
    UnderIce(8, R.string.pond_hou_under_ice),
    GeeseHome(10, R.string.pond_hou_geese_home),
    Peach(12, R.string.pond_hou_peach),
    Swallow(15, R.string.pond_hou_swallow),
    Rainbow(20, R.string.pond_hou_rainbow),
    Duckweed(21, R.string.pond_hou_duckweed),
    Croak(24, R.string.pond_hou_croak),
    Fireflies(39, R.string.pond_hou_fireflies),
    Showers(41, R.string.pond_hou_showers),
    GeeseCome(48, R.string.pond_hou_geese_come),
    SwallowsGo(49, R.string.pond_hou_swallows_go),
    GeeseGuests(54, R.string.pond_hou_geese_guests),
    LeavesFall(58, R.string.pond_hou_leaves_fall),
    FirstIce(60, R.string.pond_hou_first_ice),
    Spring(71, R.string.pond_hou_spring);

    /** Whether [place]'s water shows it: none in the 七寶池, which has no seasons; what is of still water only there. */
    fun shows(place: Place): Boolean = when (this) {
        GeeseNorth, GeeseHome, GeeseCome, GeeseGuests, Rainbow, Showers -> place != Place.Jewel
        Swallow, SwallowsGo, Peach, LeavesFall -> place != Place.Jewel && place != Place.Sea
        Duckweed, Croak, Fireflies, ThickIce, Thaw, UnderIce, FirstIce, Spring -> place == Place.Pond || place == Place.Lake
    }

    val geese: Boolean get() = this == GeeseNorth || this == GeeseHome || this == GeeseCome || this == GeeseGuests

    /** Geese going home to the north fly up the page; those coming south for the winter, down it. */
    val northward: Boolean get() = this == GeeseNorth || this == GeeseHome

    companion object {
        fun of(hou: Int): Sign? = entries.firstOrNull { it.hou == hou }
    }
}

/**
 * Thin ice at the edges of a pond or lake on a cold morning, 1 at first light, by the 候: from 水始冰 (立冬) thin,
 * thicker through the winter, through the whole day at 水澤腹堅 (大寒's last), and cracking up from 東風解凍 to
 * 魚陟負冰 (立春). Running water and the sea do not freeze here. [hou] below 0 (not known) falls back on [season].
 */
internal fun iceAt(place: Place, season: Season, hour: Int, hou: Int = -1): Float {
    if (place != Place.Pond && place != Place.Lake) return 0f
    val most = if (hou < 0) {
        if (season == Season.Winter) 1f else 0f
    } else {
        when (hou) {
            in 60..62 -> 0.55f
            in 63..68 -> 0.8f
            in 69..71, in 0..5 -> 1f
            in 6..8 -> 0.6f
            else -> 0f
        }
    }
    if (most == 0f) return 0f
    // At its thickest it lasts the day, thinning a little once the sun is up.
    if (hou == Sign.ThickIce.hou) return if (hour < 9 || hour >= 17) 1f else 0.75f
    return most * when {
        hour < 7 -> 1f
        hour == 7 -> 0.75f
        hour == 8 -> 0.45f
        else -> 0f
    }
}

/** How many fronds of duckweed float on still water in [hou]: none before 萍始生, spreading to high summer, thinning to 霜降. */
internal fun duckweedIn(hou: Int): Int = when (hou) {
    in Sign.Duckweed.hou..39 -> DUCKWEED_FIRST + (DUCKWEED_MOST - DUCKWEED_FIRST) * (hou - Sign.Duckweed.hou) / (39 - Sign.Duckweed.hou)
    in 40..56 -> DUCKWEED_MOST - (DUCKWEED_MOST - DUCKWEED_FIRST) * (hou - 39) / (56 - 39)
    else -> 0
}

private const val DUCKWEED_FIRST = 7
private const val DUCKWEED_MOST = 34

/** Whether a frog calls now and then in [hou]: from 螻蟈鳴 (立夏) through the summer. */
internal fun croaksIn(hou: Int): Boolean = hou in Sign.Croak.hou..41

/** A swallow over the water: where, which way, how fast, how high (1 in the air, 0 touching the water), and its wings. */
class Swallow(var x: Float, var y: Float, var heading: Float, val dips: Boolean) {
    var speed = SWALLOW_SPEED
    var turn = 0f
    var height = 1f
    var wing = 0f
    internal var dipT = -1f
    internal var dipped = false
    internal var age = 0f
}

/** A skein of wild geese passing high over: its leader, which way, and the beat of their wings; seen only in the water. */
class Skein(var x: Float, var y: Float, val heading: Float, val count: Int) {
    var wing = 0f
}

/** A frond of duckweed: two or three little round leaves together, floating, pushed by what passes. */
class Frond(var x: Float, var y: Float, val size: Float, var rot: Float, val lobes: Int) {
    var vx = 0f
    var vy = 0f
}

/** A bubble from the spring on the bed, rising: 0 as it leaves the bed, 1 as it reaches the top and breaks. */
class Bubble(val x: Float, val y: Float, val size: Float) {
    var t = 0f
}

internal const val SWALLOW_SPEED = 190f
