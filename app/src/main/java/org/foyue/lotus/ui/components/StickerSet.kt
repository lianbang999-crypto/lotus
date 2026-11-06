package org.foyue.lotus.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.foyue.lotus.R

/** The tray's pages of stickers. */
enum class StickerPack(@StringRes val label: Int) {
    Practice(R.string.sticker_pack_practice),
    Life(R.string.sticker_pack_life),
    Mood(R.string.sticker_pack_mood),
}

/**
 * The built-in stickers: 蓮寶's days in the Land of Bliss, as the Dunhuang murals of the Pure Land
 * draw it and the 阿彌陀經 tells it (flowers raining, a crane to ride, 俱會一處). The names stay the
 * reader's own days. A placed sticker stores its [key]; pictures can be redrawn without touching
 * anyone's journal.
 */
enum class StickerArt(val key: String, val pack: StickerPack, @DrawableRes val image: Int, @StringRes val label: Int) {
    Mala("mala", StickerPack.Practice, R.drawable.sticker_mala, R.string.sticker_mala),
    Sunrise("sunrise", StickerPack.Practice, R.drawable.sticker_sunrise, R.string.sticker_sunrise),
    Moon("moon", StickerPack.Practice, R.drawable.sticker_moon, R.string.sticker_moon),
    Sutra("sutra", StickerPack.Practice, R.drawable.sticker_sutra, R.string.sticker_sutra),
    Fish("fish", StickerPack.Practice, R.drawable.sticker_fish, R.string.sticker_fish),
    Meal("meal", StickerPack.Practice, R.drawable.sticker_meal, R.string.sticker_meal),
    Lotus("lotus", StickerPack.Practice, R.drawable.sticker_lotus, R.string.sticker_lotus),
    Heart("heart", StickerPack.Practice, R.drawable.sticker_heart, R.string.sticker_heart),
    Home("home", StickerPack.Life, R.drawable.sticker_home, R.string.sticker_home),
    Tea("tea", StickerPack.Life, R.drawable.sticker_tea, R.string.sticker_tea),
    Walk("walk", StickerPack.Life, R.drawable.sticker_walk, R.string.sticker_walk),
    Bike("bike", StickerPack.Life, R.drawable.sticker_bike, R.string.sticker_bike),
    Cake("cake", StickerPack.Life, R.drawable.sticker_cake, R.string.sticker_cake),
    Gift("gift", StickerPack.Life, R.drawable.sticker_gift, R.string.sticker_gift),
    Notebook("notebook", StickerPack.Life, R.drawable.sticker_notebook, R.string.sticker_notebook),
    Basket("basket", StickerPack.Life, R.drawable.sticker_basket, R.string.sticker_basket),
    Travel("travel", StickerPack.Life, R.drawable.sticker_travel, R.string.sticker_travel),
    Medicine("medicine", StickerPack.Life, R.drawable.sticker_medicine, R.string.sticker_medicine),
    Plant("plant", StickerPack.Life, R.drawable.sticker_plant, R.string.sticker_plant),
    Sleep("sleep", StickerPack.Mood, R.drawable.sticker_sleep, R.string.sticker_sleep),
    Sun("sun", StickerPack.Mood, R.drawable.sticker_sun, R.string.sticker_sun),
    Rain("rain", StickerPack.Mood, R.drawable.sticker_rain, R.string.sticker_rain),
    Joy("joy", StickerPack.Mood, R.drawable.sticker_joy, R.string.sticker_joy),
    Calm("calm", StickerPack.Mood, R.drawable.sticker_calm, R.string.sticker_calm);

    companion object {
        fun of(key: String): StickerArt? = entries.firstOrNull { it.key == key }
    }
}
