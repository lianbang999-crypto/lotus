package org.foyue.lotus.feature.listen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.LocalDarkTheme
import kotlin.math.PI

/** The record [record], lying still. */
@Composable
internal fun Disc(record: RecordDesign, size: Dp, modifier: Modifier = Modifier) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val res = LocalContext.current.resources
    val image = remember(record, px) { DiscImages.record(res, record, px) }
    Canvas(modifier.size(size)) {
        drawImage(image)
        paintSheen(center, this.size.minDimension / 2)
    }
}

/**
 * The record [record] on [stage]: it turns while [playing], runs down when not, and asks for no frame once it
 * lies still. [touched] says a finger is on it, which moves it by the stage. Under the system's "remove
 * animations" it does not turn by itself.
 */
@Composable
internal fun SpinningDisc(
    record: RecordDesign,
    size: Dp,
    stage: DiscStage,
    playing: Boolean,
    modifier: Modifier = Modifier,
    touched: Boolean = false,
) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val res = LocalContext.current.resources
    val image = remember(record, px) { DiscImages.record(res, record, px) }
    val still = rememberAnimationsOff()
    var frame by remember { mutableLongStateOf(0L) }
    LaunchedEffect(stage, playing, still, touched) {
        stage.playing = playing && !still
        stage.wake()
        while (!stage.atRest) {
            withFrameNanos {
                stage.advanceTo(it)
                frame = it
            }
        }
    }
    Canvas(modifier.size(size)) {
        // Only drawing reads the frame, so a turning record lays nothing out again.
        @Suppress("UNUSED_EXPRESSION")
        frame
        rotate(stage.angle * 180f / PI.toFloat(), center) { drawImage(image) }
        paintSheen(center, this.size.minDimension / 2)
    }
}

/**
 * A series on the wall: its record's painting alone, round as a fan is, on a hairline of warm ground, with
 * a soft shadow under it. The record itself is seen only where it turns: the series' page and the player.
 */
@Composable
internal fun RoundCover(record: RecordDesign, size: Dp, modifier: Modifier = Modifier) {
    val dark = LocalDarkTheme.current
    val style = LocalListenStyle.current
    // On the wall a painting is mounted in a thin ring of its own, as a fan is; on white only its edge shows.
    val edge = if (style.wall) style.mount else if (dark) Color(0xFF3A3631) else Color(0xFFE6E0D6)
    val px = with(LocalDensity.current) { size.roundToPx() }
    val res = LocalContext.current.resources
    val image = remember(record, px) { DiscImages.roundLabel(res, record, px) }
    Box(modifier.size(size).shadow(3.dp, CircleShape).border(if (style.wall) 1.5.dp else 0.5.dp, edge, CircleShape)) {
        Image(image, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}
