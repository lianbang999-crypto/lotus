package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import kotlin.math.min
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.ui.nav.StageOrigin
import org.foyue.lotus.ui.theme.Lotus

/*
 * The 功課 tab's windows, one to a row: the 念佛 counter as it was left, its picture the way it is told now (changed
 * inside the counter, in its 設定), and, apart, the 功過格's own once it is turned on: two practices, never mixed.
 * They only open: nothing counts here and nothing is put down, so a thumb passing over the page changes nothing.
 */

/**
 * The 功過格's own window, apart from the ways of telling a name: it is another practice, and is not mixed among them.
 * Its name and an empty bowl or still water, nothing of what the day holds, for anyone may be looking over a shoulder.
 */
@Composable
internal fun LedgerWindow(vessel: Vessel, onOpen: () -> Unit) {
    val name = stringResource(R.string.journal_section_reflection)
    StageWindow(label = name, onOpen = onOpen, picture = { LedgerPicture(vessel) }) {
        Text(name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Lotus.colors.ink)
    }
}

/** The 功過格's picture: an empty bowl or still water, nothing of what the day holds, for anyone may be looking over a shoulder. */
@Composable
internal fun BoxScope.LedgerPicture(vessel: Vessel) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    Canvas(Modifier.fillMaxSize()) { paintEmptyVessel(vessel, dark) }
}

@Composable
private fun StageWindow(
    label: String,
    onOpen: () -> Unit,
    current: Boolean = false,
    picture: @Composable BoxScope.() -> Unit,
    words: @Composable ColumnScope.() -> Unit,
) {
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (current) Modifier.border(1.dp, Lotus.colors.inkSoft, shape) else Modifier)
            .onGloballyPositioned { placed[0] = it }
            .clickable(role = Role.Button) {
                // The page opens out of this window, and goes back into it.
                placed[0]?.takeIf { it.isAttached }?.let { c ->
                    val at = c.boundsInRoot().center
                    val page = c.findRootCoordinates().size
                    StageOrigin.value = TransformOrigin(at.x / page.width, at.y / page.height)
                }
                onOpen()
            }
            .semantics(mergeDescendants = true) { contentDescription = label }
            .heightIn(min = 148.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(start = 20.dp, top = 16.dp, bottom = 16.dp, end = 8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) { words() }
        Box(Modifier.width(132.dp).height(148.dp).padding(end = 12.dp, top = 10.dp, bottom = 10.dp), contentAlignment = Alignment.Center, content = picture)
    }
}

/** Today's count of a 功課 counted in 遍 or 拜, with its plain ring: such a one has no other picture to choose. */
@Composable
internal fun CounterWindow(
    phrase: String,
    unit: PracticeUnit,
    mode: CounterMode,
    today: Int,
    goal: Int,
    lifetime: Long,
    still: CounterStage,
    onOpen: () -> Unit,
) {
    val number = remember { NumberFormat.getIntegerInstance() }
    val unitLabel = stringResource(unit.label())
    val name = LocalInterfaceScript.current(phrase)
    LaunchedEffect(still, today) { still.setCount(today) }
    StageWindow(
        label = stringResource(R.string.practice_window, name, number.format(today), unitLabel),
        onOpen = onOpen,
        picture = {
            if (unit == PracticeUnit.Sheng) {
                CounterCanvas(still, mode, animate = false, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.size(84.dp)) { GoalRing(today = today, goal = goal, round = 0) }
            }
        },
    ) {
        Text(name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = Lotus.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(number.format(today), fontSize = 40.sp, fontWeight = FontWeight.Light, color = Lotus.colors.ink, maxLines = 1)
        Text(
            if (goal > 0) stringResource(R.string.nianfo_goal, number.format(goal), unitLabel) else unitLabel,
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkFaint,
        )
        // The whole count only once there is more of it than today's.
        if (lifetime > today) {
            Text(stringResource(R.string.nianfo_lifetime, number.format(lifetime), unitLabel), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintEmptyVessel(vessel: Vessel, dark: Boolean) {
    val box = if (vessel == Vessel.Water) androidx.compose.ui.geometry.Rect(8f, 28f, 332f, 250f) else androidx.compose.ui.geometry.Rect(26f, 62f, 314f, 268f)
    val s = min(size.width / box.width, size.height / box.height)
    val tones = Tones(dark)
    withTransform({
        translate((size.width - box.width * s) / 2f, (size.height - box.height * s) / 2f)
        scale(s, s, Offset.Zero)
        translate(-box.left, -box.top)
    }) {
        if (vessel == Vessel.Water) paintPond(tones) else paintBowl(tones)
    }
}
