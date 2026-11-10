package org.foyue.lotus.feature.nianfo

import org.foyue.lotus.R
import org.foyue.lotus.data.Chant
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.PracticeUnit

/** The word a count of this 功課 is read with: 聲, 遍 or 拜. */
fun PracticeUnit.label(): Int = when (this) {
    PracticeUnit.Sheng -> R.string.unit_sheng
    PracticeUnit.Bian -> R.string.unit_bian
    PracticeUnit.Bai -> R.string.unit_bai
}

/** The one sound a tap makes on this picture, if any is wanted. */
fun CounterMode.soundRes(): Int = when (this) {
    CounterMode.Mala -> R.raw.bead
    CounterMode.Lotus -> R.raw.drop
    CounterMode.Fish -> R.raw.woodfish
}

fun CounterMode.label(): Int = when (this) {
    CounterMode.Mala -> R.string.nianfo_mode_mala
    CounterMode.Lotus -> R.string.nianfo_mode_lotus
    CounterMode.Fish -> R.string.nianfo_mode_fish
}

/** Daily goals to pick from, as fits the unit; the sheet also takes any number typed. */
fun PracticeUnit.goalChoices(): List<Int> = when (this) {
    PracticeUnit.Sheng -> listOf(0, 1000, 3000, 10000, 30000)
    PracticeUnit.Bian -> listOf(0, 1, 3, 7, 21)
    PracticeUnit.Bai -> listOf(0, 48, 108, 300, 1000)
}

fun Chant.label(): Int = when (this) {
    Chant.Standard -> R.string.chant_standard
    Chant.Together -> R.string.chant_together
}
