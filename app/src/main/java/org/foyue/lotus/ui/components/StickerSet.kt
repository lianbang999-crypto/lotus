package org.foyue.lotus.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.foyue.lotus.R

/** A theme of stickers, one icon at the tray's foot, as a set is in Lifebear. */
enum class StickerPack(@StringRes val label: Int) {
    Default(R.string.sticker_pack_default),
    Bliss(R.string.sticker_pack_bliss),
}

/**
 * The stickers. Every theme is one page of the tray, scrolled and never paged: the default is the reader's
 * own days as flat objects in Dunhuang colours, 極樂世界 is 蓮寶's days as the 阿彌陀經 tells them. A placed
 * sticker stores its [key], so keys never change and a theme brings keys of its own.
 */
enum class StickerArt(val key: String, val pack: StickerPack, @DrawableRes val image: Int, @StringRes val label: Int) {
    Mala("mala", StickerPack.Default, R.drawable.sticker_mala, R.string.sticker_mala),
    Sunrise("sunrise", StickerPack.Default, R.drawable.sticker_sunrise, R.string.sticker_sunrise),
    Moon("moon", StickerPack.Default, R.drawable.sticker_moon, R.string.sticker_moon),
    Sutra("sutra", StickerPack.Default, R.drawable.sticker_sutra, R.string.sticker_sutra),
    Fish("fish", StickerPack.Default, R.drawable.sticker_fish, R.string.sticker_fish),
    Meal("meal", StickerPack.Default, R.drawable.sticker_meal, R.string.sticker_meal),
    Lotus("lotus", StickerPack.Default, R.drawable.sticker_lotus, R.string.sticker_lotus),
    Heart("heart", StickerPack.Default, R.drawable.sticker_heart, R.string.sticker_heart),
    Home("home", StickerPack.Default, R.drawable.sticker_home, R.string.sticker_home),
    Tea("tea", StickerPack.Default, R.drawable.sticker_tea, R.string.sticker_tea),
    Walk("walk", StickerPack.Default, R.drawable.sticker_walk, R.string.sticker_walk),
    Bike("bike", StickerPack.Default, R.drawable.sticker_bike, R.string.sticker_bike),
    Cake("cake", StickerPack.Default, R.drawable.sticker_cake, R.string.sticker_cake),
    Gift("gift", StickerPack.Default, R.drawable.sticker_gift, R.string.sticker_gift),
    Notebook("notebook", StickerPack.Default, R.drawable.sticker_notebook, R.string.sticker_notebook),
    Basket("basket", StickerPack.Default, R.drawable.sticker_basket, R.string.sticker_basket),
    Travel("travel", StickerPack.Default, R.drawable.sticker_travel, R.string.sticker_travel),
    Medicine("medicine", StickerPack.Default, R.drawable.sticker_medicine, R.string.sticker_medicine),
    Plant("plant", StickerPack.Default, R.drawable.sticker_plant, R.string.sticker_plant),
    Sleep("sleep", StickerPack.Default, R.drawable.sticker_sleep, R.string.sticker_sleep),
    Sun("sun", StickerPack.Default, R.drawable.sticker_sun, R.string.sticker_sun),
    Rain("rain", StickerPack.Default, R.drawable.sticker_rain, R.string.sticker_rain),
    Joy("joy", StickerPack.Default, R.drawable.sticker_joy, R.string.sticker_joy),
    Calm("calm", StickerPack.Default, R.drawable.sticker_calm, R.string.sticker_calm),
    BlissMala("bliss_mala", StickerPack.Bliss, R.drawable.sticker_bliss_mala, R.string.sticker_bliss_mala),
    BlissFlowers("bliss_flowers", StickerPack.Bliss, R.drawable.sticker_bliss_flowers, R.string.sticker_bliss_flowers),
    BlissMeal("bliss_meal", StickerPack.Bliss, R.drawable.sticker_bliss_meal, R.string.sticker_bliss_meal),
    BlissWalk("bliss_walk", StickerPack.Bliss, R.drawable.sticker_bliss_walk, R.string.sticker_bliss_walk),
    BlissWater("bliss_water", StickerPack.Bliss, R.drawable.sticker_bliss_water, R.string.sticker_bliss_water),
    BlissCrane("bliss_crane", StickerPack.Bliss, R.drawable.sticker_bliss_crane, R.string.sticker_bliss_crane),
    BlissMusic("bliss_music", StickerPack.Bliss, R.drawable.sticker_bliss_music, R.string.sticker_bliss_music),
    BlissTree("bliss_tree", StickerPack.Bliss, R.drawable.sticker_bliss_tree, R.string.sticker_bliss_tree),
    BlissRain("bliss_rain", StickerPack.Bliss, R.drawable.sticker_bliss_rain, R.string.sticker_bliss_rain),
    BlissTogether("bliss_together", StickerPack.Bliss, R.drawable.sticker_bliss_together, R.string.sticker_bliss_together);

    companion object {
        fun of(key: String): StickerArt? = entries.firstOrNull { it.key == key }
    }
}
