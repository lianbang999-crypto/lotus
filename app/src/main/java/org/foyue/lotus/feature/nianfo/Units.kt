package org.foyue.lotus.feature.nianfo

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import org.foyue.lotus.R
import org.foyue.lotus.data.CounterSettings
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.PracticeUnit

/** The word a count in this unit is read with: 聲, 遍 or 拜; a unit of one's own carries its word apart ([unitLabel]). */
fun PracticeUnit.label(): Int = when (this) {
    PracticeUnit.Sheng -> R.string.unit_sheng
    PracticeUnit.Bian -> R.string.unit_bian
    PracticeUnit.Bai -> R.string.unit_bai
    PracticeUnit.Own -> R.string.unit_own
}

/** The word a count is read with: the user's own where it has one, else 聲, 遍 or 拜. */
@Composable
fun labelOf(unit: PracticeUnit, word: String?): String = word?.takeIf { unit == PracticeUnit.Own } ?: stringResource(unit.label())

/** The word this 功課's count is read with. */
@Composable
fun CounterSettings.unitLabel(p: String = practice): String = labelOf(unitOf(p), unitWordOf(p))

/** The same, off screen. */
fun CounterSettings.unitText(context: Context, p: String = practice): String =
    unitWordOf(p) ?: context.getString(unitOf(p).let { if (it == PracticeUnit.Own) PracticeUnit.Sheng else it }.label())

/** The one sound a tap makes on this picture, if any is wanted: recordings for the beads and the fish (tools/sound/SOURCES.md). */
fun CounterMode.soundRes(): Int = when (this) {
    CounterMode.Mala -> R.raw.bead_rosary
    CounterMode.Lotus -> R.raw.lotus
    CounterMode.Fish -> R.raw.woodfish_sansa
}

fun CounterMode.label(): Int = when (this) {
    CounterMode.Mala -> R.string.nianfo_mode_mala
    CounterMode.Lotus -> R.string.nianfo_mode_lotus
    CounterMode.Fish -> R.string.nianfo_mode_fish
}

/** Daily goals to pick from, as fits the unit; the sheet also takes any number typed. */
fun PracticeUnit.goalChoices(): List<Int> = when (this) {
    PracticeUnit.Sheng -> listOf(0, 108, 1000, 3000, 10000)
    PracticeUnit.Bian -> listOf(0, 1, 3, 7, 21)
    PracticeUnit.Bai -> listOf(0, 48, 108, 300, 1000)
    PracticeUnit.Own -> listOf(0, 1, 3, 7, 21)
}
